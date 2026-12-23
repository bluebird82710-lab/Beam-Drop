package com.example.transfer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.crypto.E2eeEngine
import com.example.util.FileCategory
import com.example.util.FileCategorizer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.RandomAccessFile
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.nio.charset.StandardCharsets
import java.security.KeyPair
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean

object TransferProtocol {
    const val DEFAULT_PORT = 45821
    const val PROTOCOL_VERSION = 1
    const val MAX_FRAME_BYTES = 8 * 1024 * 1024 // 8 MB strict cap per frame

    const val FRAME_HELLO: Byte = 1
    const val FRAME_OFFER: Byte = 2
    const val FRAME_RESUME_ACK: Byte = 3
    const val FRAME_CHUNK: Byte = 4
    const val FRAME_FILE_DONE: Byte = 5
    const val FRAME_CANCEL: Byte = 6
    const val FRAME_ERROR: Byte = 7

    fun writeFrame(out: DataOutputStream, type: Byte, payload: ByteArray) {
        out.writeByte(type.toInt())
        out.writeInt(payload.size)
        out.write(payload)
        out.flush()
    }

    fun writeJsonFrame(out: DataOutputStream, type: Byte, json: JSONObject) {
        writeFrame(out, type, json.toString().toByteArray(StandardCharsets.UTF_8))
    }

    fun readFrame(input: DataInputStream): Pair<Byte, ByteArray> {
        val type = input.readByte()
        val length = input.readInt()
        require(length in 0..MAX_FRAME_BYTES) { "Invalid protocol frame length: $length" }
        val payload = ByteArray(length)
        input.readFully(payload)
        return type to payload
    }

    fun readJsonPayload(payload: ByteArray): JSONObject {
        return JSONObject(String(payload, StandardCharsets.UTF_8))
    }
}

data class OutgoingFileItem(
    val id: String = UUID.randomUUID().toString(),
    val batchId: String,
    val uri: Uri,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: FileCategory,
    val resumeFromBytes: Long = 0L
)

data class TransferProgressEvent(
    val transferId: String,
    val batchId: String,
    val fileName: String,
    val mimeType: String,
    val category: FileCategory,
    val totalBytes: Long,
    val transferredBytes: Long,
    val speedBytesPerSec: Long,
    val peerName: String,
    val peerFingerprint: String,
    val localPath: String? = null,
    val sha256Hex: String? = null,
    val status: String,
    val errorMessage: String? = null
)

/**
 * Chunked TCP socket transfer engine with real ECDH + AES-256-GCM end-to-end encryption,
 * SHA-256 post-transfer integrity check, and byte-level resume support via `.part` files.
 */
class SocketTransferEngine(
    private val context: Context,
    private val identityProvider: () -> KeyPair,
    private val deviceNameProvider: () -> String
) {
    private var serverSocket: ServerSocket? = null
    private val serverRunning = AtomicBoolean(false)

    fun isServerRunning(): Boolean = serverRunning.get()

    fun stopServer() {
        serverRunning.set(false)
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    suspend fun startServer(
        port: Int = TransferProtocol.DEFAULT_PORT,
        onServerStateChanged: (Boolean, String) -> Unit,
        onIncomingOffer: suspend (peerName: String, fileName: String, sizeBytes: Long, sasCode: String, fingerprint: String) -> Boolean,
        onProgress: suspend (TransferProgressEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        stopServer()
        val socket = try {
            ServerSocket().apply {
                reuseAddress = true
                bind(InetSocketAddress(port))
            }
        } catch (e: Exception) {
            onServerStateChanged(false, "Unable to bind port $port: ${e.message}")
            return@withContext
        }
        serverSocket = socket
        serverRunning.set(true)
        onServerStateChanged(true, "Listening securely on ${QrPairingManager.getLocalWifiIpAddress()}:$port")

        try {
            while (serverRunning.get() && currentCoroutineContext().isActive) {
                val client = try {
                    socket.accept()
                } catch (_: Exception) {
                    break
                }
                try {
                    handleIncomingClient(client, onIncomingOffer, onProgress)
                } catch (_: Exception) {
                    // Continue serving future connections after a single client failure
                } finally {
                    runCatching { client.close() }
                }
            }
        } finally {
            serverRunning.set(false)
            runCatching { socket.close() }
            onServerStateChanged(false, "Receiver stopped")
        }
    }

    private suspend fun handleIncomingClient(
        client: Socket,
        onIncomingOffer: suspend (String, String, Long, String, String) -> Boolean,
        onProgress: suspend (TransferProgressEvent) -> Unit
    ) {
        client.soTimeout = 30_000
        client.tcpNoDelay = true
        val input = DataInputStream(BufferedInputStream(client.getInputStream(), 128 * 1024))
        val output = DataOutputStream(BufferedOutputStream(client.getOutputStream(), 128 * 1024))

        // 1. Exchange ECDH public keys + session salt
        val (helloType, helloPayload) = TransferProtocol.readFrame(input)
        if (helloType != TransferProtocol.FRAME_HELLO) return
        val remoteHello = TransferProtocol.readJsonPayload(helloPayload)
        val peerName = remoteHello.optString("name", "BeamDrop Peer").take(40)
        val remotePkBase64 = remoteHello.getString("pk")
        val remotePublicKey = E2eeEngine.decodePublicKey(remotePkBase64)
        val saltBase64 = remoteHello.getString("salt")
        val sessionSalt = android.util.Base64.decode(saltBase64, android.util.Base64.NO_WRAP)

        val localKp = identityProvider()
        val myHello = JSONObject().apply {
            put("v", TransferProtocol.PROTOCOL_VERSION)
            put("name", deviceNameProvider())
            put("pk", E2eeEngine.encodePublicKey(localKp.public))
        }
        TransferProtocol.writeJsonFrame(output, TransferProtocol.FRAME_HELLO, myHello)

        val session = E2eeEngine.deriveSessionKeys(localKp, remotePublicKey, sessionSalt)

        // 2. Receive file offers in the batch loop
        while (currentCoroutineContext().isActive) {
            val (type, payload) = try {
                TransferProtocol.readFrame(input)
            } catch (_: Exception) {
                break
            }
            if (type != TransferProtocol.FRAME_OFFER) break

            val offer = TransferProtocol.readJsonPayload(payload)
            val transferId = offer.getString("id")
            val batchId = offer.optString("batchId", transferId)
            val rawName = offer.getString("name")
            val safeName = E2eeEngine.sanitizeFileName(rawName)
            val mimeType = offer.optString("mime", "application/octet-stream")
            val totalBytes = offer.getLong("size").coerceAtLeast(0L)
            val chunkSize = offer.optInt("chunkSize", 512 * 1024).coerceIn(16 * 1024, 2 * 1024 * 1024)
            val category = FileCategorizer.categorize(safeName, mimeType)

            val accepted = onIncomingOffer(peerName, safeName, totalBytes, session.sasCode, session.fingerprint)
            if (!accepted) {
                TransferProtocol.writeJsonFrame(
                    output,
                    TransferProtocol.FRAME_ERROR,
                    JSONObject().put("msg", "Transfer declined by receiver")
                )
                continue
            }

            // Prepare organized category folder inside app vault (strict path confinement)
            val categoryDir = File(context.filesDir, "vault/${category.folderName}")
            val finalFile = E2eeEngine.resolveSafeDestinationFile(categoryDir, safeName)
            val partFile = E2eeEngine.resolveSafeDestinationFile(categoryDir, "$safeName.part")

            // Byte-level resume: if a .part file already exists and is smaller than totalBytes, resume from chunk boundary
            val existingLength = if (partFile.exists()) partFile.length() else 0L
            val resumeOffset = if (existingLength in 1 until totalBytes) {
                (existingLength / chunkSize) * chunkSize
            } else {
                if (partFile.exists() && existingLength >= totalBytes) partFile.delete()
                0L
            }

            TransferProtocol.writeJsonFrame(
                output,
                TransferProtocol.FRAME_RESUME_ACK,
                JSONObject()
                    .put("id", transferId)
                    .put("resumeOffset", resumeOffset)
            )

            var transferred = resumeOffset
            var lastTickMs = System.currentTimeMillis()
            var bytesSinceTick = 0L

            onProgress(
                TransferProgressEvent(
                    transferId = transferId,
                    batchId = batchId,
                    fileName = safeName,
                    mimeType = mimeType,
                    category = category,
                    totalBytes = totalBytes,
                    transferredBytes = transferred,
                    speedBytesPerSec = 0L,
                    peerName = peerName,
                    peerFingerprint = session.fingerprint,
                    localPath = partFile.absolutePath,
                    status = "TRANSFERRING"
                )
            )

            try {
                RandomAccessFile(partFile, "rw").use { raf ->
                    raf.seek(resumeOffset)
                    while (true) {
                        val (frameType, frameData) = TransferProtocol.readFrame(input)
                        when (frameType) {
                            TransferProtocol.FRAME_CHUNK -> {
                                val buf = java.nio.ByteBuffer.wrap(frameData)
                                val chunkIndex = buf.long
                                val cipherLen = buf.int
                                require(cipherLen in 16..(frameData.size - 12)) { "Corrupt chunk length" }
                                val ciphertext = ByteArray(cipherLen)
                                buf.get(ciphertext)

                                val plaintext = E2eeEngine.decryptChunk(session, transferId, chunkIndex, ciphertext)
                                raf.write(plaintext)
                                transferred += plaintext.size
                                bytesSinceTick += plaintext.size

                                val now = System.currentTimeMillis()
                                if (now - lastTickMs >= 250L || transferred >= totalBytes) {
                                    val elapsed = (now - lastTickMs).coerceAtLeast(1L)
                                    val speed = (bytesSinceTick * 1000L) / elapsed
                                    lastTickMs = now
                                    bytesSinceTick = 0L
                                    onProgress(
                                        TransferProgressEvent(
                                            transferId = transferId,
                                            batchId = batchId,
                                            fileName = safeName,
                                            mimeType = mimeType,
                                            category = category,
                                            totalBytes = totalBytes,
                                            transferredBytes = transferred,
                                            speedBytesPerSec = speed,
                                            peerName = peerName,
                                            peerFingerprint = session.fingerprint,
                                            localPath = partFile.absolutePath,
                                            status = "TRANSFERRING"
                                        )
                                    )
                                }
                            }

                            TransferProtocol.FRAME_FILE_DONE -> {
                                val doneMeta = TransferProtocol.readJsonPayload(frameData)
                                val expectedHash = doneMeta.optString("sha256", "")
                                val actualHash = E2eeEngine.sha256Hex(partFile)
                                if (expectedHash.isNotEmpty() && !expectedHash.equals(actualHash, ignoreCase = true)) {
                                    throw SecurityException("SHA-256 integrity mismatch")
                                }
                                if (finalFile.exists()) finalFile.delete()
                                partFile.renameTo(finalFile)
                                onProgress(
                                    TransferProgressEvent(
                                        transferId = transferId,
                                        batchId = batchId,
                                        fileName = safeName,
                                        mimeType = mimeType,
                                        category = category,
                                        totalBytes = totalBytes,
                                        transferredBytes = totalBytes,
                                        speedBytesPerSec = 0L,
                                        peerName = peerName,
                                        peerFingerprint = session.fingerprint,
                                        localPath = finalFile.absolutePath,
                                        sha256Hex = actualHash,
                                        status = "COMPLETED"
                                    )
                                )
                                break
                            }

                            TransferProtocol.FRAME_CANCEL -> {
                                onProgress(
                                    TransferProgressEvent(
                                        transferId = transferId,
                                        batchId = batchId,
                                        fileName = safeName,
                                        mimeType = mimeType,
                                        category = category,
                                        totalBytes = totalBytes,
                                        transferredBytes = transferred,
                                        speedBytesPerSec = 0L,
                                        peerName = peerName,
                                        peerFingerprint = session.fingerprint,
                                        localPath = partFile.absolutePath,
                                        status = "PAUSED"
                                    )
                                )
                                return
                            }

                            else -> throw IllegalStateException("Unexpected frame type: $frameType")
                        }
                    }
                }
            } catch (e: Exception) {
                onProgress(
                    TransferProgressEvent(
                        transferId = transferId,
                        batchId = batchId,
                        fileName = safeName,
                        mimeType = mimeType,
                        category = category,
                        totalBytes = totalBytes,
                        transferredBytes = transferred,
                        speedBytesPerSec = 0L,
                        peerName = peerName,
                        peerFingerprint = session.fingerprint,
                        localPath = partFile.absolutePath,
                        status = "PAUSED",
                        errorMessage = "Interrupted (${e.message ?: "connection lost"}) — resume ready"
                    )
                )
                return
            }
        }
    }

    suspend fun sendBatch(
        hostIp: String,
        port: Int,
        peerName: String,
        items: List<OutgoingFileItem>,
        chunkSizeBytes: Int,
        isPaused: (String) -> Boolean,
        isCancelled: (String) -> Boolean,
        onProgress: suspend (TransferProgressEvent) -> Unit
    ) = withContext(Dispatchers.IO) {
        require(QrPairingManager.isAllowedLocalIpv4(hostIp)) {
            "Refusing to connect outside local Wi-Fi / Wi-Fi Direct subnet"
        }

        val socket = Socket()
        try {
            socket.connect(InetSocketAddress(hostIp, port), 7_000)
            socket.soTimeout = 30_000
            socket.tcpNoDelay = true

            val output = DataOutputStream(BufferedOutputStream(socket.getOutputStream(), 128 * 1024))
            val input = DataInputStream(BufferedInputStream(socket.getInputStream(), 128 * 1024))

            val localKp = identityProvider()
            val salt = ByteArray(32).also { SecureRandom().nextBytes(it) }
            TransferProtocol.writeJsonFrame(
                output,
                TransferProtocol.FRAME_HELLO,
                JSONObject().apply {
                    put("v", TransferProtocol.PROTOCOL_VERSION)
                    put("name", deviceNameProvider())
                    put("pk", E2eeEngine.encodePublicKey(localKp.public))
                    put("salt", android.util.Base64.encodeToString(salt, android.util.Base64.NO_WRAP))
                }
            )

            val (helloType, helloPayload) = TransferProtocol.readFrame(input)
            if (helloType != TransferProtocol.FRAME_HELLO) {
                throw IllegalStateException("Peer did not complete E2EE handshake")
            }
            val remoteHello = TransferProtocol.readJsonPayload(helloPayload)
            val resolvedPeerName = remoteHello.optString("name", peerName)
            val remotePk = E2eeEngine.decodePublicKey(remoteHello.getString("pk"))
            val session = E2eeEngine.deriveSessionKeys(localKp, remotePk, salt)

            for (item in items) {
                if (isCancelled(item.id)) continue
                TransferProtocol.writeJsonFrame(
                    output,
                    TransferProtocol.FRAME_OFFER,
                    JSONObject().apply {
                        put("id", item.id)
                        put("batchId", item.batchId)
                        put("name", E2eeEngine.sanitizeFileName(item.displayName))
                        put("mime", item.mimeType)
                        put("size", item.sizeBytes)
                        put("chunkSize", chunkSizeBytes)
                    }
                )

                val (ackType, ackPayload) = TransferProtocol.readFrame(input)
                if (ackType == TransferProtocol.FRAME_ERROR) {
                    val msg = TransferProtocol.readJsonPayload(ackPayload).optString("msg", "Declined")
                    onProgress(
                        TransferProgressEvent(
                            transferId = item.id,
                            batchId = item.batchId,
                            fileName = item.displayName,
                            mimeType = item.mimeType,
                            category = item.category,
                            totalBytes = item.sizeBytes,
                            transferredBytes = 0L,
                            speedBytesPerSec = 0L,
                            peerName = resolvedPeerName,
                            peerFingerprint = session.fingerprint,
                            status = "FAILED",
                            errorMessage = msg
                        )
                    )
                    continue
                }
                val ackJson = TransferProtocol.readJsonPayload(ackPayload)
                val resumeOffset = maxOf(item.resumeFromBytes, ackJson.optLong("resumeOffset", 0L))

                sendSingleFile(
                    item = item,
                    session = session,
                    peerName = resolvedPeerName,
                    chunkSizeBytes = chunkSizeBytes,
                    resumeOffset = resumeOffset,
                    output = output,
                    isPaused = isPaused,
                    isCancelled = isCancelled,
                    onProgress = onProgress
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            items.forEach { item ->
                onProgress(
                    TransferProgressEvent(
                        transferId = item.id,
                        batchId = item.batchId,
                        fileName = item.displayName,
                        mimeType = item.mimeType,
                        category = item.category,
                        totalBytes = item.sizeBytes,
                        transferredBytes = item.resumeFromBytes,
                        speedBytesPerSec = 0L,
                        peerName = peerName,
                        peerFingerprint = "",
                        status = "FAILED",
                        errorMessage = "Could not reach $hostIp:$port (${e.message ?: "offline"})"
                    )
                )
            }
        } finally {
            runCatching { socket.close() }
        }
    }

    private suspend fun sendSingleFile(
        item: OutgoingFileItem,
        session: E2eeEngine.SessionKeys,
        peerName: String,
        chunkSizeBytes: Int,
        resumeOffset: Long,
        output: DataOutputStream,
        isPaused: (String) -> Boolean,
        isCancelled: (String) -> Boolean,
        onProgress: suspend (TransferProgressEvent) -> Unit
    ) {
        var sent = resumeOffset
        var chunkIndex = if (chunkSizeBytes > 0) resumeOffset / chunkSizeBytes else 0L
        val buffer = ByteArray(chunkSizeBytes)
        var lastTick = System.currentTimeMillis()
        var bytesSinceTick = 0L
        val digest = java.security.MessageDigest.getInstance("SHA-256")

        openInputStream(item.uri)?.use { rawStream ->
            // Advance hash and skip to resume offset
            var toSkip = resumeOffset
            while (toSkip > 0L) {
                val read = rawStream.read(buffer, 0, minOf(buffer.size.toLong(), toSkip).toInt())
                if (read <= 0) break
                digest.update(buffer, 0, read)
                toSkip -= read
            }

            while (currentCoroutineContext().isActive) {
                if (isCancelled(item.id) || isPaused(item.id)) {
                    TransferProtocol.writeFrame(output, TransferProtocol.FRAME_CANCEL, ByteArray(0))
                    onProgress(
                        TransferProgressEvent(
                            transferId = item.id,
                            batchId = item.batchId,
                            fileName = item.displayName,
                            mimeType = item.mimeType,
                            category = item.category,
                            totalBytes = item.sizeBytes,
                            transferredBytes = sent,
                            speedBytesPerSec = 0L,
                            peerName = peerName,
                            peerFingerprint = session.fingerprint,
                            status = if (isCancelled(item.id)) "CANCELLED" else "PAUSED"
                        )
                    )
                    return
                }
                val read = rawStream.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)

                val encrypted = E2eeEngine.encryptChunk(session, item.id, chunkIndex, buffer, 0, read)
                val frame = java.nio.ByteBuffer.allocate(12 + encrypted.size)
                    .putLong(chunkIndex)
                    .putInt(encrypted.size)
                    .put(encrypted)
                    .array()
                TransferProtocol.writeFrame(output, TransferProtocol.FRAME_CHUNK, frame)

                chunkIndex++
                sent += read
                bytesSinceTick += read

                val now = System.currentTimeMillis()
                if (now - lastTick >= 250L || sent >= item.sizeBytes) {
                    val elapsed = (now - lastTick).coerceAtLeast(1L)
                    val speed = (bytesSinceTick * 1000L) / elapsed
                    lastTick = now
                    bytesSinceTick = 0L
                    onProgress(
                        TransferProgressEvent(
                            transferId = item.id,
                            batchId = item.batchId,
                            fileName = item.displayName,
                            mimeType = item.mimeType,
                            category = item.category,
                            totalBytes = item.sizeBytes,
                            transferredBytes = sent,
                            speedBytesPerSec = speed,
                            peerName = peerName,
                            peerFingerprint = session.fingerprint,
                            status = "TRANSFERRING"
                        )
                    )
                }
            }
        }

        val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
        TransferProtocol.writeJsonFrame(
            output,
            TransferProtocol.FRAME_FILE_DONE,
            JSONObject().put("id", item.id).put("sha256", shaHex)
        )
        onProgress(
            TransferProgressEvent(
                transferId = item.id,
                batchId = item.batchId,
                fileName = item.displayName,
                mimeType = item.mimeType,
                category = item.category,
                totalBytes = item.sizeBytes,
                transferredBytes = item.sizeBytes,
                speedBytesPerSec = 0L,
                peerName = peerName,
                peerFingerprint = session.fingerprint,
                sha256Hex = shaHex,
                status = "COMPLETED"
            )
        )
    }

    private fun openInputStream(uri: Uri): java.io.InputStream? {
        return when (uri.scheme) {
            "file" -> uri.path?.let { FileInputStream(File(it)).buffered(64 * 1024) }
            else -> context.contentResolver.openFileDescriptor(uri, "r")?.let { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).buffered(64 * 1024)
            }
        }
    }
}
