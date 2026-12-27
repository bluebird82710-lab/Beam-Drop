package com.example.transfer

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.example.crypto.E2eeEngine
import com.example.util.FileCategory
import com.example.util.FileCategorizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean

data class WebSharedFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val category: FileCategory,
    val sourceLabel: String, // "Queued", "Vault", or "PC: <name>"
    val uri: Uri? = null,
    val localFile: File? = null
)

data class ConnectedPcClient(
    val ip: String,
    val name: String,
    val lastSeenMs: Long,
    val uploadsCount: Int = 0,
    val downloadsCount: Int = 0,
    val lastDownloadMbps: Double? = null,
    val lastUploadMbps: Double? = null,
    val lastPingMs: Double? = null
)

data class PcTextNote(
    val id: String,
    val sender: String,
    val text: String,
    val timestampMs: Long
)

data class LiveSpeedTestSample(
    val peerIp: String,
    val peerName: String,
    val direction: String, // "DOWNLOAD" (Phone -> PC) or "UPLOAD" (PC -> Phone)
    val currentMbps: Double,
    val progressFraction: Float,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val active: Boolean
)

data class SpeedTestRecord(
    val id: String,
    val peerIp: String,
    val peerName: String,
    val downloadMbps: Double,
    val uploadMbps: Double,
    val pingMs: Double,
    val payloadBytes: Long,
    val timestampMs: Long
)

/**
 * Lightweight, zero-dependency local HTTP hub enabling multi-device file and text sharing:
 * - Android Phone <-> Windows PC
 * - Windows PC #1 <-> Windows PC #2 (and more) on the same Wi-Fi / hotspot
 *
 * Security safeguards:
 * - Restricts incoming client connections to private LAN / link-local IPv4 ranges.
 * - Protects every route with a 128-bit SecureRandom session token checked in constant time.
 * - Serves files strictly by registered ID (never raw filesystem paths).
 * - Sanitizes uploaded filenames and enforces canonical containment inside the Vault folder.
 * - Supports HTTP Byte-Range downloads for browser pause/resume of large files.
 * - Bounds text-note payload size (8 KB) and history count (30 notes).
 */
class WebDropServer(
    private val context: Context,
    private val deviceNameProvider: () -> String,
    private val sharedFilesProvider: () -> List<WebSharedFile>
) {
    private var serverSocket: ServerSocket? = null
    private val running = AtomicBoolean(false)
    private val connectedClients = ConcurrentHashMap<String, ConnectedPcClient>()
    private val textNotes = CopyOnWriteArrayList<PcTextNote>()
    private val speedHistory = CopyOnWriteArrayList<SpeedTestRecord>()
    @Volatile
    private var relayManager: DirectRelayManager? = null
    private val speedTestChunk: ByteArray = ByteArray(64 * 1024).also { buf ->
        // Deterministic pseudo-random payload prevents transparent compression skewing speeds
        var x = 0x5EED_CAFE_1234_5678L
        for (i in buf.indices) {
            x = x xor (x shl 13)
            x = x xor (x ushr 7)
            x = x xor (x shl 17)
            buf[i] = (x and 0xFFL).toByte()
        }
    }

    @Volatile
    var sessionToken: String = generateToken()
        private set

    @Volatile
    var activePort: Int = DEFAULT_WEB_PORT
        private set

    fun isRunning(): Boolean = running.get()

    fun regenerateToken(): String {
        sessionToken = generateToken()
        connectedClients.clear()
        textNotes.clear()
        speedHistory.clear()
        relayManager?.clearAll()
        return sessionToken
    }

    fun clearSpeedHistory() {
        speedHistory.clear()
    }

    fun cancelRelay(id: String): Boolean = relayManager?.cancel(id) ?: false

    fun getPortalUrl(): String {
        val ip = QrPairingManager.getLocalWifiIpAddress()
        return "http://$ip:$activePort/$sessionToken/"
    }

    fun getActiveClients(): List<ConnectedPcClient> {
        val cutoff = System.currentTimeMillis() - CLIENT_TTL_MS
        connectedClients.entries.removeIf { it.value.lastSeenMs < cutoff }
        return connectedClients.values.sortedByDescending { it.lastSeenMs }
    }

    fun stop() {
        running.set(false)
        connectedClients.clear()
        relayManager?.cancelAllActive()
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    suspend fun start(
        preferredPort: Int = DEFAULT_WEB_PORT,
        onStateChanged: (running: Boolean, url: String, message: String) -> Unit,
        onPeersUpdated: (List<ConnectedPcClient>) -> Unit,
        onUploadProgress: suspend (TransferProgressEvent) -> Unit,
        onDownloadCompleted: suspend (fileName: String, clientLabel: String) -> Unit,
        onSpeedProgress: (LiveSpeedTestSample?) -> Unit = {},
        onSpeedHistoryUpdated: (List<SpeedTestRecord>) -> Unit = {},
        onRelaysUpdated: (List<DirectRelayInfo>) -> Unit = {},
        onRelayCompleted: (DirectRelayInfo) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        stop()
        val manager = DirectRelayManager {
            onRelaysUpdated(relayManager?.listSnapshots().orEmpty())
        }
        relayManager = manager
        val socket = bindAvailablePort(preferredPort)
        if (socket == null) {
            onStateChanged(false, "", "Unable to start PC Web Hub port")
            return@withContext
        }
        serverSocket = socket
        activePort = socket.localPort
        running.set(true)
        val url = getPortalUrl()
        onStateChanged(true, url, "Open this URL on one or more Windows PCs to share directly")

        try {
            coroutineScope {
                while (running.get() && isActive) {
                    val client = try {
                        socket.accept()
                    } catch (_: Exception) {
                        break
                    }
                    launch(Dispatchers.IO) {
                        try {
                            handleClient(
                                client = client,
                                relays = manager,
                                onPeersUpdated = onPeersUpdated,
                                onUploadProgress = onUploadProgress,
                                onDownloadCompleted = onDownloadCompleted,
                                onSpeedProgress = onSpeedProgress,
                                onSpeedHistoryUpdated = onSpeedHistoryUpdated,
                                onRelayCompleted = onRelayCompleted
                            )
                        } catch (_: Exception) {
                            // Keep serving other browser requests
                        } finally {
                            runCatching { client.close() }
                        }
                    }
                }
            }
        } finally {
            running.set(false)
            connectedClients.clear()
            manager.cancelAllActive()
            onPeersUpdated(emptyList())
            onSpeedProgress(null)
            onRelaysUpdated(manager.listSnapshots())
            runCatching { socket.close() }
            onStateChanged(false, "", "PC Web Hub stopped")
        }
    }

    private suspend fun handleClient(
        client: Socket,
        relays: DirectRelayManager,
        onPeersUpdated: (List<ConnectedPcClient>) -> Unit,
        onUploadProgress: suspend (TransferProgressEvent) -> Unit,
        onDownloadCompleted: suspend (String, String) -> Unit,
        onSpeedProgress: (LiveSpeedTestSample?) -> Unit,
        onSpeedHistoryUpdated: (List<SpeedTestRecord>) -> Unit,
        onRelayCompleted: (DirectRelayInfo) -> Unit
    ) {
        client.soTimeout = 30_000
        val clientIp = client.inetAddress?.hostAddress.orEmpty()
        if (!QrPairingManager.isAllowedLocalIpv4(clientIp) && clientIp != "127.0.0.1") {
            return
        }

        val input = BufferedInputStream(client.getInputStream(), 64 * 1024)
        val output = BufferedOutputStream(client.getOutputStream(), 64 * 1024)

        val requestLine = readAsciiLine(input) ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0].uppercase()
        val rawTarget = parts[1]

        val headers = HashMap<String, String>()
        while (true) {
            val line = readAsciiLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) {
                headers[line.substring(0, colon).trim().lowercase()] =
                    line.substring(colon + 1).trim()
            }
        }

        val pathPart = rawTarget.substringBefore('?')
        val queryPart = rawTarget.substringAfter('?', "")

        val segments = pathPart.trimStart('/').split('/', limit = 3)
        val providedToken = segments.getOrNull(0).orEmpty()
        if (!constantTimeEquals(providedToken, sessionToken)) {
            writeTextResponse(output, 403, "Forbidden", "text/plain", "Invalid or expired BeamDrop PC session link.")
            return
        }

        val subPath = "/" + segments.drop(1).joinToString("/")
        val currentPeer = touchClient(clientIp, headers["x-pc-name"])
        onPeersUpdated(getActiveClients())

        when {
            method == "GET" && (subPath == "/" || subPath.isEmpty()) -> {
                val html = WebPortalHtml.buildHtml(deviceNameProvider(), sessionToken, activePort, clientIp)
                writeTextResponse(output, 200, "OK", "text/html; charset=utf-8", html)
            }

            method == "GET" && subPath == "/api/peers" -> {
                val arr = JSONArray()
                getActiveClients().forEach { peer ->
                    arr.put(
                        JSONObject().apply {
                            put("ip", peer.ip)
                            put("name", peer.name)
                            put("isSelf", peer.ip == clientIp)
                            put("uploads", peer.uploadsCount)
                            put("downloads", peer.downloadsCount)
                            peer.lastDownloadMbps?.let { put("dlMbps", it) }
                            peer.lastUploadMbps?.let { put("ulMbps", it) }
                            peer.lastPingMs?.let { put("pingMs", it) }
                        }
                    )
                }
                val resp = JSONObject().apply {
                    put("host", deviceNameProvider())
                    put("selfIp", clientIp)
                    put("selfName", currentPeer.name)
                    put("peers", arr)
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", resp.toString())
            }

            method == "POST" && subPath == "/api/rename" -> {
                val body = readBodyLimited(input, headers["content-length"]?.toLongOrNull() ?: 0L, 1024)
                val requested = runCatching {
                    JSONObject(String(body, StandardCharsets.UTF_8)).optString("name", "")
                }.getOrDefault("")
                val cleanName = sanitizePcName(requested, clientIp)
                connectedClients.compute(clientIp) { _, existing ->
                    (existing ?: currentPeer).copy(name = cleanName, lastSeenMs = System.currentTimeMillis())
                }
                onPeersUpdated(getActiveClients())
                writeTextResponse(output, 200, "OK", "application/json", JSONObject().put("name", cleanName).toString())
            }

            method == "GET" && subPath == "/api/notes" -> {
                val arr = JSONArray()
                textNotes.forEach { note ->
                    arr.put(
                        JSONObject().apply {
                            put("id", note.id)
                            put("sender", note.sender)
                            put("text", note.text)
                            put("ts", note.timestampMs)
                        }
                    )
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", arr.toString())
            }

            method == "POST" && subPath == "/api/notes" -> {
                val len = headers["content-length"]?.toLongOrNull() ?: 0L
                if (len <= 0L || len > MAX_NOTE_BYTES) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Text must be 1–8192 bytes"}""")
                    return
                }
                val body = readBodyLimited(input, len, MAX_NOTE_BYTES)
                val text = runCatching {
                    JSONObject(String(body, StandardCharsets.UTF_8)).optString("text", "")
                }.getOrDefault("").trim()
                if (text.isEmpty()) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Empty text"}""")
                    return
                }
                textNotes.add(
                    0,
                    PcTextNote(
                        id = UUID.randomUUID().toString(),
                        sender = currentPeer.name,
                        text = text.take(4000),
                        timestampMs = System.currentTimeMillis()
                    )
                )
                while (textNotes.size > MAX_NOTES_HISTORY) {
                    textNotes.removeAt(textNotes.lastIndex)
                }
                writeTextResponse(output, 200, "OK", "application/json", """{"ok":true}""")
            }

            method == "GET" && subPath == "/api/files" -> {
                val jsonArray = JSONArray()
                sharedFilesProvider().forEach { item ->
                    jsonArray.put(
                        JSONObject().apply {
                            put("id", item.id)
                            put("name", item.name)
                            put("mime", item.mimeType)
                            put("size", item.sizeBytes)
                            put("category", item.category.label)
                            put("source", item.sourceLabel)
                        }
                    )
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", jsonArray.toString())
            }

            method == "GET" && subPath.startsWith("/download/") -> {
                val fileId = URLDecoder.decode(subPath.removePrefix("/download/"), "UTF-8")
                val target = sharedFilesProvider().firstOrNull { it.id == fileId }
                if (target == null) {
                    writeTextResponse(output, 404, "Not Found", "text/plain", "File no longer shared.")
                    return
                }
                serveFileWithRange(target, headers["range"], output)
                connectedClients.compute(clientIp) { _, existing ->
                    val base = existing ?: currentPeer
                    base.copy(lastSeenMs = System.currentTimeMillis(), downloadsCount = base.downloadsCount + 1)
                }
                onPeersUpdated(getActiveClients())
                onDownloadCompleted(target.name, currentPeer.name)
            }

            method == "POST" && subPath == "/api/upload" -> {
                val queryParams = parseQueryParams(queryPart)
                val rawName = queryParams["name"] ?: "pc_upload_${System.currentTimeMillis()}"
                val safeName = E2eeEngine.sanitizeFileName(rawName)
                val mimeType = queryParams["type"].orEmpty().ifBlank { "application/octet-stream" }
                val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                val success = receiveUploadFromPc(
                    input = input,
                    output = output,
                    safeName = safeName,
                    mimeType = mimeType,
                    contentLength = contentLength,
                    senderLabel = currentPeer.name,
                    onUploadProgress = onUploadProgress
                )
                if (success) {
                    connectedClients.compute(clientIp) { _, existing ->
                        val base = existing ?: currentPeer
                        base.copy(lastSeenMs = System.currentTimeMillis(), uploadsCount = base.uploadsCount + 1)
                    }
                    onPeersUpdated(getActiveClients())
                }
            }

            method == "GET" && subPath == "/api/speed/ping" -> {
                val payload = JSONObject().put("t", System.currentTimeMillis()).toString()
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", payload)
            }

            method == "GET" && subPath == "/api/speed/download" -> {
                val queryParams = parseQueryParams(queryPart)
                val requested = queryParams["bytes"]?.toLongOrNull() ?: DEFAULT_SPEED_TEST_BYTES
                val totalBytes = requested.coerceIn(MIN_SPEED_TEST_BYTES, MAX_SPEED_TEST_BYTES)
                val dlMbps = serveSpeedDownload(
                    totalBytes = totalBytes,
                    output = output,
                    peer = currentPeer,
                    onSpeedProgress = onSpeedProgress
                )
                if (dlMbps > 0.0) {
                    connectedClients.compute(clientIp) { _, existing ->
                        (existing ?: currentPeer).copy(
                            lastSeenMs = System.currentTimeMillis(),
                            lastDownloadMbps = dlMbps
                        )
                    }
                    onPeersUpdated(getActiveClients())
                }
            }

            method == "POST" && subPath == "/api/speed/upload" -> {
                val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                val ulMbps = receiveSpeedUpload(
                    input = input,
                    output = output,
                    contentLength = contentLength,
                    peer = currentPeer,
                    onSpeedProgress = onSpeedProgress
                )
                if (ulMbps > 0.0) {
                    connectedClients.compute(clientIp) { _, existing ->
                        (existing ?: currentPeer).copy(
                            lastSeenMs = System.currentTimeMillis(),
                            lastUploadMbps = ulMbps
                        )
                    }
                    onPeersUpdated(getActiveClients())
                }
            }

            method == "GET" && subPath == "/api/speed/results" -> {
                val arr = JSONArray()
                speedHistory.forEach { rec ->
                    arr.put(
                        JSONObject().apply {
                            put("id", rec.id)
                            put("ip", rec.peerIp)
                            put("name", rec.peerName)
                            put("downloadMbps", rec.downloadMbps)
                            put("uploadMbps", rec.uploadMbps)
                            put("pingMs", rec.pingMs)
                            put("payloadBytes", rec.payloadBytes)
                            put("ts", rec.timestampMs)
                        }
                    )
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", arr.toString())
            }

            method == "POST" && subPath == "/api/speed/results" -> {
                val len = headers["content-length"]?.toLongOrNull() ?: 0L
                if (len <= 0L || len > 2048L) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Invalid payload"}""")
                    return
                }
                val body = readBodyLimited(input, len, 2048L)
                val obj = runCatching { JSONObject(String(body, StandardCharsets.UTF_8)) }.getOrNull()
                if (obj == null) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Malformed JSON"}""")
                    return
                }
                val dl = sanitizeSpeedMetric(obj.optDouble("downloadMbps", 0.0), 100_000.0)
                val ul = sanitizeSpeedMetric(obj.optDouble("uploadMbps", 0.0), 100_000.0)
                val ping = sanitizeSpeedMetric(obj.optDouble("pingMs", 0.0), 10_000.0)
                val payloadBytes = obj.optLong("payloadBytes", DEFAULT_SPEED_TEST_BYTES)
                    .coerceIn(MIN_SPEED_TEST_BYTES, MAX_SPEED_TEST_BYTES)
                val record = SpeedTestRecord(
                    id = UUID.randomUUID().toString(),
                    peerIp = clientIp,
                    peerName = currentPeer.name,
                    downloadMbps = dl,
                    uploadMbps = ul,
                    pingMs = ping,
                    payloadBytes = payloadBytes,
                    timestampMs = System.currentTimeMillis()
                )
                speedHistory.add(0, record)
                while (speedHistory.size > MAX_SPEED_HISTORY) {
                    speedHistory.removeAt(speedHistory.lastIndex)
                }
                connectedClients.compute(clientIp) { _, existing ->
                    (existing ?: currentPeer).copy(
                        lastSeenMs = System.currentTimeMillis(),
                        lastDownloadMbps = if (dl > 0.0) dl else existing?.lastDownloadMbps,
                        lastUploadMbps = if (ul > 0.0) ul else existing?.lastUploadMbps,
                        lastPingMs = if (ping > 0.0) ping else existing?.lastPingMs
                    )
                }
                onPeersUpdated(getActiveClients())
                onSpeedHistoryUpdated(speedHistory.toList())
                writeTextResponse(output, 200, "OK", "application/json", """{"ok":true}""")
            }

            method == "GET" && subPath == "/api/relays" -> {
                val arr = JSONArray()
                relays.listSnapshots().forEach { r ->
                    arr.put(relayToJson(r))
                }
                writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", arr.toString())
            }

            method == "POST" && subPath == "/api/relay/create" -> {
                val len = headers["content-length"]?.toLongOrNull() ?: 0L
                if (len <= 0L || len > 4096L) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Invalid relay metadata"}""")
                    return
                }
                val body = readBodyLimited(input, len, 4096L)
                val obj = runCatching { JSONObject(String(body, StandardCharsets.UTF_8)) }.getOrNull()
                if (obj == null) {
                    writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Malformed JSON"}""")
                    return
                }
                val name = obj.optString("name", "large_file.bin")
                val size = obj.optLong("size", -1L)
                val mime = obj.optString("mime", "application/octet-stream")
                val chunkBytes = obj.optInt("chunkBytes", DirectRelayManager.DEFAULT_RELAY_CHUNK_BYTES)
                val result = relays.createSession(
                    rawFileName = name,
                    mimeType = mime,
                    totalBytes = size,
                    senderIp = clientIp,
                    senderName = currentPeer.name,
                    preferredChunkBytes = chunkBytes
                )
                result.onSuccess { info ->
                    writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", relayToJson(info).toString())
                }.onFailure { err ->
                    val msg = JSONObject().put("error", err.message ?: "Unable to create relay").toString()
                    writeTextResponse(output, 400, "Bad Request", "application/json; charset=utf-8", msg)
                }
            }

            method == "GET" && subPath.startsWith("/api/relay/status/") -> {
                val id = runCatching { URLDecoder.decode(subPath.removePrefix("/api/relay/status/"), "UTF-8") }
                    .getOrDefault("")
                val info = relays.getStatus(id)
                if (info == null) {
                    writeTextResponse(output, 404, "Not Found", "application/json", """{"error":"Relay not found"}""")
                } else {
                    writeTextResponse(output, 200, "OK", "application/json; charset=utf-8", relayToJson(info).toString())
                }
            }

            method == "POST" && subPath.startsWith("/api/relay/chunk/") -> {
                client.soTimeout = 120_000
                val id = runCatching { URLDecoder.decode(subPath.removePrefix("/api/relay/chunk/"), "UTF-8") }
                    .getOrDefault("")
                val queryParams = parseQueryParams(queryPart)
                val offset = queryParams["offset"]?.toLongOrNull() ?: -1L
                val contentLength = headers["content-length"]?.toLongOrNull() ?: -1L
                val res = relays.acceptChunk(
                    id = id,
                    offset = offset,
                    contentLength = contentLength,
                    senderIp = clientIp,
                    input = input,
                    isServerRunning = { running.get() }
                )
                val json = JSONObject().apply {
                    put("ok", res.ok)
                    put("nextOffset", res.nextOffset)
                    put("state", res.state)
                    put("message", res.message)
                }
                val reason = when (res.statusCode) {
                    200 -> "OK"
                    403 -> "Forbidden"
                    404 -> "Not Found"
                    409 -> "Conflict"
                    410 -> "Gone"
                    else -> "Bad Request"
                }
                writeTextResponse(output, res.statusCode, reason, "application/json; charset=utf-8", json.toString())
            }

            method == "POST" && subPath.startsWith("/api/relay/cancel/") -> {
                val id = runCatching { URLDecoder.decode(subPath.removePrefix("/api/relay/cancel/"), "UTF-8") }
                    .getOrDefault("")
                val cancelled = relays.cancel(id)
                writeTextResponse(output, 200, "OK", "application/json", """{"ok":$cancelled}""")
            }

            method == "GET" && subPath.startsWith("/relay/download/") -> {
                client.soTimeout = 120_000
                val id = runCatching { URLDecoder.decode(subPath.removePrefix("/relay/download/"), "UTF-8") }
                    .getOrDefault("")
                val queryParams = parseQueryParams(queryPart)
                val explicitOffset = queryParams["offset"]?.toLongOrNull()
                val effectiveRange = headers["range"] ?: explicitOffset?.takeIf { it > 0L }?.let { "bytes=$it-" }
                val (errCode, errMsg) = relays.streamToReceiver(
                    id = id,
                    receiverIp = clientIp,
                    receiverName = currentPeer.name,
                    rangeHeader = effectiveRange,
                    output = output,
                    isServerRunning = { running.get() },
                    onCompleted = { info ->
                        connectedClients.compute(clientIp) { _, existing ->
                            val base = existing ?: currentPeer
                            base.copy(lastSeenMs = System.currentTimeMillis(), downloadsCount = base.downloadsCount + 1)
                        }
                        onPeersUpdated(getActiveClients())
                        onRelayCompleted(info)
                    }
                )
                if (errCode >= 400) {
                    val reason = when (errCode) {
                        404 -> "Not Found"
                        409 -> "Conflict"
                        410 -> "Gone"
                        else -> "Bad Request"
                    }
                    writeTextResponse(output, errCode, reason, "text/plain", errMsg)
                }
            }

            else -> {
                writeTextResponse(output, 404, "Not Found", "text/plain", "Not found")
            }
        }
    }

    private fun relayToJson(r: DirectRelayInfo): JSONObject = JSONObject().apply {
        put("id", r.id)
        put("name", r.fileName)
        put("mime", r.mimeType)
        put("size", r.totalBytes)
        put("bytesRelayed", r.bytesRelayed)
        put("requestedOffset", r.bytesRelayed)
        put("senderIp", r.senderIp)
        put("senderName", r.senderName)
        put("receiverIp", r.receiverIp ?: JSONObject.NULL)
        put("receiverName", r.receiverName ?: JSONObject.NULL)
        put("state", r.state)
        put("speedBps", r.speedBytesPerSec)
        put("chunkSizeBytes", r.chunkSizeBytes)
        put("createdAt", r.createdAtMs)
        put("updatedAt", r.lastUpdateMs)
    }

    private fun touchClient(ip: String, headerName: String?): ConnectedPcClient {
        val now = System.currentTimeMillis()
        val defaultLabel = "PC ${ip.substringAfterLast('.')}"
        return connectedClients.compute(ip) { _, existing ->
            val name = if (!headerName.isNullOrBlank()) {
                val decoded = runCatching { URLDecoder.decode(headerName, "UTF-8") }.getOrDefault(headerName)
                sanitizePcName(decoded, ip)
            } else {
                existing?.name ?: defaultLabel
            }
            ConnectedPcClient(
                ip = ip,
                name = name,
                lastSeenMs = now,
                uploadsCount = existing?.uploadsCount ?: 0,
                downloadsCount = existing?.downloadsCount ?: 0,
                lastDownloadMbps = existing?.lastDownloadMbps,
                lastUploadMbps = existing?.lastUploadMbps,
                lastPingMs = existing?.lastPingMs
            )
        } ?: ConnectedPcClient(ip, defaultLabel, now)
    }

    private fun sanitizePcName(raw: String, ip: String): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().take(28)
        return cleaned.ifBlank { "PC ${ip.substringAfterLast('.')}" }
    }

    private fun sanitizeSpeedMetric(value: Double, max: Double): Double {
        if (value.isNaN() || value.isInfinite() || value < 0.0) return 0.0
        return (Math.round(value.coerceAtMost(max) * 10.0) / 10.0)
    }

    private fun serveSpeedDownload(
        totalBytes: Long,
        output: BufferedOutputStream,
        peer: ConnectedPcClient,
        onSpeedProgress: (LiveSpeedTestSample?) -> Unit
    ): Double {
        val headers = buildString {
            append("HTTP/1.1 200 OK\r\n")
            append("Content-Type: application/octet-stream\r\n")
            append("Content-Length: $totalBytes\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.UTF_8))

        var sent = 0L
        val startNs = System.nanoTime()
        var lastEmitNs = startNs
        try {
            while (sent < totalBytes) {
                val toWrite = minOf(speedTestChunk.size.toLong(), totalBytes - sent).toInt()
                output.write(speedTestChunk, 0, toWrite)
                sent += toWrite

                val nowNs = System.nanoTime()
                if (nowNs - lastEmitNs >= 180_000_000L || sent >= totalBytes) {
                    val elapsedSec = ((nowNs - startNs).coerceAtLeast(1L)) / 1_000_000_000.0
                    val mbps = (sent * 8.0) / (elapsedSec * 1_000_000.0)
                    onSpeedProgress(
                        LiveSpeedTestSample(
                            peerIp = peer.ip,
                            peerName = peer.name,
                            direction = "DOWNLOAD",
                            currentMbps = sanitizeSpeedMetric(mbps, 100_000.0),
                            progressFraction = (sent.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f),
                            bytesTransferred = sent,
                            totalBytes = totalBytes,
                            active = sent < totalBytes
                        )
                    )
                    lastEmitNs = nowNs
                }
            }
            output.flush()
        } catch (_: Exception) {
            onSpeedProgress(null)
            return 0.0
        }
        val elapsedSec = ((System.nanoTime() - startNs).coerceAtLeast(1L)) / 1_000_000_000.0
        return sanitizeSpeedMetric((sent * 8.0) / (elapsedSec * 1_000_000.0), 100_000.0)
    }

    private fun receiveSpeedUpload(
        input: BufferedInputStream,
        output: BufferedOutputStream,
        contentLength: Long,
        peer: ConnectedPcClient,
        onSpeedProgress: (LiveSpeedTestSample?) -> Unit
    ): Double {
        if (contentLength <= 0L || contentLength > MAX_SPEED_TEST_BYTES) {
            writeTextResponse(
                output,
                400,
                "Bad Request",
                "application/json",
                """{"error":"Speed test upload must be 1 byte to 64 MB"}"""
            )
            return 0.0
        }

        val drain = ByteArray(64 * 1024)
        var received = 0L
        val startNs = System.nanoTime()
        var lastEmitNs = startNs
        try {
            while (received < contentLength) {
                val toRead = minOf(drain.size.toLong(), contentLength - received).toInt()
                val read = input.read(drain, 0, toRead)
                if (read <= 0) break
                received += read

                val nowNs = System.nanoTime()
                if (nowNs - lastEmitNs >= 180_000_000L || received >= contentLength) {
                    val elapsedSec = ((nowNs - startNs).coerceAtLeast(1L)) / 1_000_000_000.0
                    val mbps = (received * 8.0) / (elapsedSec * 1_000_000.0)
                    onSpeedProgress(
                        LiveSpeedTestSample(
                            peerIp = peer.ip,
                            peerName = peer.name,
                            direction = "UPLOAD",
                            currentMbps = sanitizeSpeedMetric(mbps, 100_000.0),
                            progressFraction = (received.toFloat() / contentLength.toFloat()).coerceIn(0f, 1f),
                            bytesTransferred = received,
                            totalBytes = contentLength,
                            active = received < contentLength
                        )
                    )
                    lastEmitNs = nowNs
                }
            }
        } catch (_: Exception) {
            onSpeedProgress(null)
            return 0.0
        }

        val elapsedNs = (System.nanoTime() - startNs).coerceAtLeast(1L)
        val elapsedMs = elapsedNs / 1_000_000.0
        val mbps = sanitizeSpeedMetric((received * 8.0) / ((elapsedNs / 1_000_000_000.0) * 1_000_000.0), 100_000.0)
        val resp = JSONObject().apply {
            put("ok", true)
            put("bytes", received)
            put("elapsedMs", Math.round(elapsedMs * 10.0) / 10.0)
            put("mbps", mbps)
        }
        writeTextResponse(output, 200, "OK", "application/json", resp.toString())
        return mbps
    }

    private fun serveFileWithRange(
        file: WebSharedFile,
        rangeHeader: String?,
        output: BufferedOutputStream
    ) {
        val total = file.sizeBytes.coerceAtLeast(0L)
        var start = 0L
        var end = if (total > 0L) total - 1L else 0L
        var partial = false

        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && total > 0L) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val sStr = spec.substring(0, dash).trim()
                val eStr = spec.substring(dash + 1).trim()
                val parsedStart = sStr.toLongOrNull()
                val parsedEnd = eStr.toLongOrNull()
                if (parsedStart != null && parsedStart in 0 until total) {
                    start = parsedStart
                    end = (parsedEnd ?: (total - 1L)).coerceIn(start, total - 1L)
                    partial = true
                }
            }
        }

        val lengthToSend = if (total == 0L) 0L else (end - start + 1L)
        val asciiSafeName = file.name.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "download.bin" }
        val encodedName = java.net.URLEncoder.encode(file.name, "UTF-8").replace("+", "%20")

        val header = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${file.mimeType.ifBlank { "application/octet-stream" }}\r\n")
            append("Content-Length: $lengthToSend\r\n")
            append("Accept-Ranges: bytes\r\n")
            if (partial) {
                append("Content-Range: bytes $start-$end/$total\r\n")
            }
            append("Content-Disposition: attachment; filename=\"$asciiSafeName\"; filename*=UTF-8''$encodedName\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(header.toByteArray(StandardCharsets.UTF_8))

        openInputStream(file)?.use { stream ->
            var remainingSkip = start
            val buf = ByteArray(64 * 1024)
            while (remainingSkip > 0L) {
                val skipped = stream.skip(remainingSkip)
                if (skipped <= 0L) {
                    val read = stream.read(buf, 0, minOf(buf.size.toLong(), remainingSkip).toInt())
                    if (read <= 0) break
                    remainingSkip -= read
                } else {
                    remainingSkip -= skipped
                }
            }
            var remaining = lengthToSend
            while (remaining > 0L) {
                val toRead = minOf(buf.size.toLong(), remaining).toInt()
                val read = stream.read(buf, 0, toRead)
                if (read <= 0) break
                output.write(buf, 0, read)
                remaining -= read
            }
        }
        output.flush()
    }

    private suspend fun receiveUploadFromPc(
        input: BufferedInputStream,
        output: BufferedOutputStream,
        safeName: String,
        mimeType: String,
        contentLength: Long,
        senderLabel: String,
        onUploadProgress: suspend (TransferProgressEvent) -> Unit
    ): Boolean {
        if (contentLength <= 0L) {
            writeTextResponse(output, 400, "Bad Request", "application/json", """{"error":"Missing Content-Length"}""")
            return false
        }
        val transferId = UUID.randomUUID().toString()
        val category = FileCategorizer.categorize(safeName, mimeType)
        val categoryDir = File(context.filesDir, "vault/${category.folderName}")
        val finalFile = E2eeEngine.resolveSafeDestinationFile(categoryDir, safeName)
        val partFile = E2eeEngine.resolveSafeDestinationFile(categoryDir, "$safeName.part")

        var received = 0L
        var lastTick = System.currentTimeMillis()
        var bytesSinceTick = 0L
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)

        return try {
            FileOutputStream(partFile).buffered(64 * 1024).use { out ->
                while (received < contentLength) {
                    val toRead = minOf(buf.size.toLong(), contentLength - received).toInt()
                    val read = input.read(buf, 0, toRead)
                    if (read <= 0) break
                    out.write(buf, 0, read)
                    digest.update(buf, 0, read)
                    received += read
                    bytesSinceTick += read

                    val now = System.currentTimeMillis()
                    if (now - lastTick >= 250L || received >= contentLength) {
                        val elapsed = (now - lastTick).coerceAtLeast(1L)
                        val speed = (bytesSinceTick * 1000L) / elapsed
                        lastTick = now
                        bytesSinceTick = 0L
                        onUploadProgress(
                            TransferProgressEvent(
                                transferId = transferId,
                                batchId = transferId,
                                fileName = safeName,
                                mimeType = mimeType,
                                category = category,
                                totalBytes = contentLength,
                                transferredBytes = received,
                                speedBytesPerSec = speed,
                                peerName = senderLabel,
                                peerFingerprint = "LAN-PC",
                                localPath = partFile.absolutePath,
                                status = "TRANSFERRING"
                            )
                        )
                    }
                }
            }
            if (received == contentLength) {
                if (finalFile.exists()) finalFile.delete()
                partFile.renameTo(finalFile)
                val shaHex = digest.digest().joinToString("") { "%02x".format(it) }
                onUploadProgress(
                    TransferProgressEvent(
                        transferId = transferId,
                        batchId = transferId,
                        fileName = safeName,
                        mimeType = mimeType,
                        category = category,
                        totalBytes = contentLength,
                        transferredBytes = contentLength,
                        speedBytesPerSec = 0L,
                        peerName = senderLabel,
                        peerFingerprint = "LAN-PC",
                        localPath = finalFile.absolutePath,
                        sha256Hex = shaHex,
                        status = "COMPLETED"
                    )
                )
                writeTextResponse(output, 200, "OK", "application/json", """{"ok":true,"sha256":"$shaHex"}""")
                true
            } else {
                onUploadProgress(
                    TransferProgressEvent(
                        transferId = transferId,
                        batchId = transferId,
                        fileName = safeName,
                        mimeType = mimeType,
                        category = category,
                        totalBytes = contentLength,
                        transferredBytes = received,
                        speedBytesPerSec = 0L,
                        peerName = senderLabel,
                        peerFingerprint = "LAN-PC",
                        localPath = partFile.absolutePath,
                        status = "FAILED",
                        errorMessage = "PC upload interrupted"
                    )
                )
                writeTextResponse(output, 499, "Client Closed", "application/json", """{"error":"Interrupted"}""")
                false
            }
        } catch (_: Exception) {
            writeTextResponse(output, 500, "Server Error", "application/json", """{"error":"Upload failed"}""")
            false
        }
    }

    private fun readBodyLimited(input: InputStream, contentLength: Long, maxBytes: Long): ByteArray {
        val toRead = contentLength.coerceIn(0L, maxBytes).toInt()
        val out = ByteArray(toRead)
        var offset = 0
        while (offset < toRead) {
            val read = input.read(out, offset, toRead - offset)
            if (read <= 0) break
            offset += read
        }
        return if (offset == toRead) out else out.copyOf(offset)
    }

    private fun openInputStream(file: WebSharedFile): InputStream? {
        file.localFile?.let { local ->
            if (local.exists() && local.canRead()) {
                return FileInputStream(local).buffered(64 * 1024)
            }
        }
        val uri = file.uri ?: return null
        return when (uri.scheme) {
            "file" -> uri.path?.let { FileInputStream(File(it)).buffered(64 * 1024) }
            else -> context.contentResolver.openFileDescriptor(uri, "r")?.let { pfd ->
                ParcelFileDescriptor.AutoCloseInputStream(pfd).buffered(64 * 1024)
            }
        }
    }

    private fun bindAvailablePort(preferredPort: Int): ServerSocket? {
        val candidates = listOf(preferredPort, 8088, 8888, 0)
        for (port in candidates) {
            val bound = runCatching {
                ServerSocket().apply {
                    reuseAddress = true
                    bind(InetSocketAddress("0.0.0.0", port))
                }
            }.getOrNull()
            if (bound != null) return bound
        }
        return null
    }

    private fun readAsciiLine(input: InputStream): String? {
        val baos = ByteArrayOutputStream(128)
        while (true) {
            val ch = input.read()
            if (ch == -1) return if (baos.size() == 0) null else baos.toString("UTF-8")
            if (ch == '\n'.code) break
            if (ch != '\r'.code) baos.write(ch)
            if (baos.size() > 16 * 1024) return null
        }
        return baos.toString("UTF-8")
    }

    private fun parseQueryParams(query: String): Map<String, String> {
        if (query.isBlank()) return emptyMap()
        return query.split('&').mapNotNull { pair ->
            val idx = pair.indexOf('=')
            if (idx <= 0) null
            else {
                val key = URLDecoder.decode(pair.substring(0, idx), "UTF-8")
                val value = URLDecoder.decode(pair.substring(idx + 1), "UTF-8")
                key to value
            }
        }.toMap()
    }

    private fun writeTextResponse(
        output: BufferedOutputStream,
        status: Int,
        reason: String,
        contentType: String,
        body: String
    ) {
        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        val headers = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
            append("Cache-Control: no-store\r\n")
            append("Connection: close\r\n\r\n")
        }
        output.write(headers.toByteArray(StandardCharsets.UTF_8))
        output.write(bytes)
        output.flush()
    }

    private fun constantTimeEquals(a: String, b: String): Boolean {
        return MessageDigest.isEqual(
            a.toByteArray(StandardCharsets.UTF_8),
            b.toByteArray(StandardCharsets.UTF_8)
        )
    }

    private fun generateToken(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    companion object {
        const val DEFAULT_WEB_PORT = 8080
        private const val CLIENT_TTL_MS = 90_000L
        private const val MAX_NOTE_BYTES = 8192L
        private const val MAX_NOTES_HISTORY = 30
        private const val MIN_SPEED_TEST_BYTES = 1L * 1024L * 1024L
        private const val DEFAULT_SPEED_TEST_BYTES = 16L * 1024L * 1024L
        private const val MAX_SPEED_TEST_BYTES = 64L * 1024L * 1024L
        private const val MAX_SPEED_HISTORY = 20
    }
}
