package com.example.transfer

import com.example.crypto.E2eeEngine
import java.io.BufferedOutputStream
import java.io.InputStream
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Snapshot of an active or recent zero-storage PC-to-PC direct relay transfer.
 */
data class DirectRelayInfo(
    val id: String,
    val fileName: String,
    val mimeType: String,
    val totalBytes: Long,
    val bytesRelayed: Long,
    val senderIp: String,
    val senderName: String,
    val receiverIp: String?,
    val receiverName: String?,
    val state: String, // WAITING, STREAMING, PAUSED, COMPLETED, CANCELLED, FAILED
    val speedBytesPerSec: Long,
    val chunkSizeBytes: Int,
    val createdAtMs: Long,
    val lastUpdateMs: Long
)

/**
 * Manages zero-storage, chunked direct streaming relays between two Windows PCs
 * through the Android phone's RAM (supports 100 GB+ / up to 1 TB files using only
 * a single chunk buffer in memory — typically 8 MB, max 16 MB — and 0 bytes of phone disk).
 */
class DirectRelayManager(
    private val onRelaysChanged: () -> Unit
) {
    private val sessions = ConcurrentHashMap<String, RelaySession>()

    fun createSession(
        rawFileName: String,
        mimeType: String,
        totalBytes: Long,
        senderIp: String,
        senderName: String,
        preferredChunkBytes: Int
    ): Result<DirectRelayInfo> {
        if (totalBytes <= 0L || totalBytes > MAX_RELAY_FILE_BYTES) {
            return Result.failure(IllegalArgumentException("File size must be between 1 byte and 1 TB"))
        }
        pruneOldSessions()
        val activeCount = sessions.values.count {
            it.state == STATE_WAITING || it.state == STATE_STREAMING || it.state == STATE_PAUSED
        }
        if (activeCount >= MAX_ACTIVE_RELAYS) {
            return Result.failure(IllegalStateException("Up to $MAX_ACTIVE_RELAYS active direct relays allowed at once"))
        }

        val safeName = E2eeEngine.sanitizeFileName(rawFileName)
        val safeMime = mimeType.ifBlank { "application/octet-stream" }
            .replace("\r", "")
            .replace("\n", "")
            .take(128)
        val chunkBytes = preferredChunkBytes.coerceIn(MIN_RELAY_CHUNK_BYTES, MAX_RELAY_CHUNK_BYTES)
        val now = System.currentTimeMillis()
        val id = UUID.randomUUID().toString()

        val session = RelaySession(
            id = id,
            fileName = safeName,
            mimeType = safeMime,
            totalBytes = totalBytes,
            senderIp = senderIp,
            senderName = senderName,
            chunkSizeBytes = chunkBytes,
            createdAtMs = now
        )
        sessions[id] = session
        onRelaysChanged()
        return Result.success(session.snapshot())
    }

    fun listSnapshots(): List<DirectRelayInfo> {
        pruneOldSessions()
        return sessions.values
            .map { it.snapshot() }
            .sortedByDescending { it.lastUpdateMs }
    }

    fun getStatus(id: String): DirectRelayInfo? = sessions[id]?.snapshot()

    fun cancel(id: String): Boolean {
        val session = sessions[id] ?: return false
        val changed = session.cancel()
        if (changed) onRelaysChanged()
        return changed
    }

    fun clearAll() {
        sessions.values.forEach { it.cancel() }
        sessions.clear()
        onRelaysChanged()
    }

    fun cancelAllActive() {
        sessions.values.forEach {
            if (it.state == STATE_WAITING || it.state == STATE_STREAMING || it.state == STATE_PAUSED) {
                it.cancel()
            }
        }
        onRelaysChanged()
    }

    data class ChunkAcceptResult(
        val statusCode: Int,
        val ok: Boolean,
        val nextOffset: Long,
        val state: String,
        val message: String
    )

    /**
     * Accepts one chunk from PC #1 and blocks with backpressure until PC #2 drains it
     * straight out of RAM (so peak memory stays bounded to a single chunk).
     */
    fun acceptChunk(
        id: String,
        offset: Long,
        contentLength: Long,
        senderIp: String,
        input: InputStream,
        isServerRunning: () -> Boolean
    ): ChunkAcceptResult {
        val session = sessions[id]
            ?: return ChunkAcceptResult(404, false, 0L, STATE_CANCELLED, "Relay session not found")

        if (session.senderIp != senderIp) {
            return ChunkAcceptResult(403, false, session.currentRequestedOffset(), session.state, "Only the sending PC may upload chunks")
        }
        if (contentLength <= 0L || contentLength > MAX_RELAY_CHUNK_BYTES) {
            return ChunkAcceptResult(400, false, session.currentRequestedOffset(), session.state, "Chunk must be 1 byte to 16 MB")
        }
        if (offset < 0L || offset >= session.totalBytes || offset + contentLength > session.totalBytes) {
            return ChunkAcceptResult(400, false, session.currentRequestedOffset(), session.state, "Chunk offset out of range")
        }

        // Fast check before reading chunk bytes into RAM
        synchronized(session.lock) {
            if (session.state == STATE_CANCELLED || session.state == STATE_FAILED) {
                return ChunkAcceptResult(410, false, session.requestedOffset, session.state, "Relay stopped")
            }
            if (session.state == STATE_COMPLETED) {
                return ChunkAcceptResult(200, true, session.totalBytes, STATE_COMPLETED, "Already completed")
            }
            if (session.state != STATE_STREAMING) {
                return ChunkAcceptResult(409, false, session.requestedOffset, session.state, "Waiting for receiver PC")
            }
            if (offset != session.requestedOffset) {
                return ChunkAcceptResult(409, false, session.requestedOffset, session.state, "Resync offset")
            }
        }

        val chunkBytes = readExact(input, contentLength.toInt())
            ?: return ChunkAcceptResult(400, false, session.currentRequestedOffset(), session.state, "Incomplete chunk received")

        val waitDeadlineMs = System.currentTimeMillis() + 90_000L
        synchronized(session.lock) {
            // Wait if previous chunk hasn't finished draining yet
            while (session.pendingChunkBytes != null &&
                session.state == STATE_STREAMING &&
                isServerRunning() &&
                System.currentTimeMillis() < waitDeadlineMs
            ) {
                session.lock.wait(500L)
            }
            if (session.state != STATE_STREAMING || !isServerRunning()) {
                return ChunkAcceptResult(409, false, session.requestedOffset, session.state, "Receiver paused or disconnected")
            }
            if (offset != session.requestedOffset) {
                return ChunkAcceptResult(409, false, session.requestedOffset, session.state, "Resync offset")
            }

            session.pendingChunkOffset = offset
            session.pendingChunkBytes = chunkBytes
            session.lastUpdateMs = System.currentTimeMillis()
            session.lock.notifyAll()

            // Backpressure: wait until receiver flushes this exact chunk before returning 200 OK
            val expectedAfter = offset + chunkBytes.size
            while (session.bytesRelayed < expectedAfter &&
                session.state == STATE_STREAMING &&
                session.pendingChunkBytes != null &&
                isServerRunning() &&
                System.currentTimeMillis() < waitDeadlineMs
            ) {
                session.lock.wait(500L)
            }

            val finalOffset = session.requestedOffset
            val finalState = session.state
            return if (session.bytesRelayed >= expectedAfter || finalState == STATE_COMPLETED) {
                ChunkAcceptResult(200, true, finalOffset, finalState, "OK")
            } else {
                ChunkAcceptResult(409, false, finalOffset, finalState, "Receiver paused")
            }
        }
    }

    /**
     * Streams a relay directly from PC #1's incoming RAM chunks to PC #2's open HTTP download.
     * Supports HTTP Byte-Range requests for resuming interrupted 100 GB+ transfers.
     */
    fun streamToReceiver(
        id: String,
        receiverIp: String,
        receiverName: String,
        rangeHeader: String?,
        output: BufferedOutputStream,
        isServerRunning: () -> Boolean,
        onCompleted: (DirectRelayInfo) -> Unit
    ): Pair<Int, String> {
        val session = sessions[id] ?: return 404 to "Relay session no longer exists."
        val total = session.totalBytes

        var start = 0L
        var end = total - 1L
        var partial = false
        if (rangeHeader != null && rangeHeader.startsWith("bytes=") && total > 0L) {
            val spec = rangeHeader.removePrefix("bytes=").substringBefore(',').trim()
            val dash = spec.indexOf('-')
            if (dash >= 0) {
                val parsedStart = spec.substring(0, dash).trim().toLongOrNull()
                val parsedEnd = spec.substring(dash + 1).trim().toLongOrNull()
                if (parsedStart != null && parsedStart in 0 until total) {
                    start = parsedStart
                    end = (parsedEnd ?: (total - 1L)).coerceIn(start, total - 1L)
                    partial = true
                }
            }
        }

        synchronized(session.lock) {
            if (session.state == STATE_CANCELLED) {
                return 410 to "Relay was cancelled by sender."
            }
            if (session.state == STATE_STREAMING && session.receiverIp != null && session.receiverIp != receiverIp) {
                return 409 to "Another PC is currently downloading this live relay."
            }
            session.receiverIp = receiverIp
            session.receiverName = receiverName
            session.requestedOffset = start
            session.bytesRelayed = start
            session.pendingChunkBytes = null
            session.pendingChunkOffset = -1L
            session.state = STATE_STREAMING
            session.speedWindowStartNs = System.nanoTime()
            session.speedWindowBytes = 0L
            session.lastUpdateMs = System.currentTimeMillis()
            session.lock.notifyAll()
        }
        onRelaysChanged()

        val lengthToSend = (end - start + 1L).coerceAtLeast(0L)
        val asciiSafeName = session.fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").ifBlank { "relay_file.bin" }
        val encodedName = java.net.URLEncoder.encode(session.fileName, "UTF-8").replace("+", "%20")

        val header = buildString {
            append(if (partial) "HTTP/1.1 206 Partial Content\r\n" else "HTTP/1.1 200 OK\r\n")
            append("Content-Type: ${session.mimeType}\r\n")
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

        try {
            output.write(header.toByteArray(StandardCharsets.UTF_8))
            output.flush()
        } catch (_: Exception) {
            markPaused(session)
            return 0 to "Disconnected"
        }

        var remaining = lengthToSend
        var lastUiEmitMs = System.currentTimeMillis()
        var lastChunkReceivedMs = System.currentTimeMillis()

        try {
            while (remaining > 0L && isServerRunning()) {
                val chunk: ByteArray?
                val expectedOffset: Long
                synchronized(session.lock) {
                    expectedOffset = session.bytesRelayed
                    while (session.state == STATE_STREAMING &&
                        isServerRunning() &&
                        (session.pendingChunkBytes == null || session.pendingChunkOffset != expectedOffset) &&
                        (System.currentTimeMillis() - lastChunkReceivedMs) < IDLE_TIMEOUT_MS
                    ) {
                        session.lock.wait(500L)
                    }
                    if (session.state != STATE_STREAMING || !isServerRunning()) {
                        chunk = null
                    } else if (session.pendingChunkBytes != null && session.pendingChunkOffset == expectedOffset) {
                        chunk = session.pendingChunkBytes
                        // Immediately release reference so phone RAM stays bounded to <= 1 chunk
                        session.pendingChunkBytes = null
                        session.pendingChunkOffset = -1L
                        session.lock.notifyAll()
                    } else {
                        chunk = null
                    }
                }

                if (chunk == null) {
                    if (session.state == STATE_STREAMING) {
                        markPaused(session)
                    }
                    return 0 to "Paused"
                }

                lastChunkReceivedMs = System.currentTimeMillis()
                val toWrite = minOf(chunk.size.toLong(), remaining).toInt()
                var pos = 0
                while (pos < toWrite) {
                    val slice = minOf(WRITE_SLICE_BYTES, toWrite - pos)
                    output.write(chunk, pos, slice)
                    pos += slice
                }
                output.flush()
                remaining -= toWrite

                val nowMs = System.currentTimeMillis()
                val completedNow: Boolean
                synchronized(session.lock) {
                    session.bytesRelayed += toWrite
                    session.requestedOffset = session.bytesRelayed
                    session.speedWindowBytes += toWrite
                    session.lastUpdateMs = nowMs

                    val nowNs = System.nanoTime()
                    val elapsedNs = nowNs - session.speedWindowStartNs
                    if (elapsedNs >= 500_000_000L) {
                        session.speedBytesPerSec = ((session.speedWindowBytes * 1_000_000_000L) / elapsedNs)
                        session.speedWindowStartNs = nowNs
                        session.speedWindowBytes = 0L
                    }
                    completedNow = session.bytesRelayed >= session.totalBytes
                    if (completedNow) {
                        session.state = STATE_COMPLETED
                        session.pendingChunkBytes = null
                    }
                    session.lock.notifyAll()
                }

                if (completedNow) {
                    onRelaysChanged()
                    onCompleted(session.snapshot())
                    return 0 to "Completed"
                }
                if (nowMs - lastUiEmitMs >= 300L) {
                    onRelaysChanged()
                    lastUiEmitMs = nowMs
                }
            }
        } catch (_: Exception) {
            markPaused(session)
            return 0 to "Disconnected"
        }

        if (session.bytesRelayed < session.totalBytes && session.state == STATE_STREAMING) {
            markPaused(session)
        }
        return 0 to "Done"
    }

    private fun markPaused(session: RelaySession) {
        synchronized(session.lock) {
            if (session.state == STATE_STREAMING) {
                session.state = STATE_PAUSED
                session.pendingChunkBytes = null
                session.pendingChunkOffset = -1L
                session.speedBytesPerSec = 0L
                session.lastUpdateMs = System.currentTimeMillis()
                session.lock.notifyAll()
            }
        }
        onRelaysChanged()
    }

    private fun readExact(input: InputStream, length: Int): ByteArray? {
        val out = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val read = input.read(out, offset, length - offset)
            if (read <= 0) return null
            offset += read
        }
        return out
    }

    private fun pruneOldSessions() {
        val cutoff = System.currentTimeMillis() - COMPLETED_TTL_MS
        sessions.entries.removeIf { (_, s) ->
            (s.state == STATE_COMPLETED || s.state == STATE_CANCELLED || s.state == STATE_FAILED) &&
                s.lastUpdateMs < cutoff
        }
        if (sessions.size > MAX_HISTORY_ENTRIES) {
            val oldest = sessions.values
                .filter { it.state == STATE_COMPLETED || it.state == STATE_CANCELLED }
                .sortedBy { it.lastUpdateMs }
            for (item in oldest) {
                if (sessions.size <= MAX_HISTORY_ENTRIES) break
                sessions.remove(item.id)
            }
        }
    }

    private class RelaySession(
        val id: String,
        val fileName: String,
        val mimeType: String,
        val totalBytes: Long,
        val senderIp: String,
        val senderName: String,
        val chunkSizeBytes: Int,
        val createdAtMs: Long
    ) {
        val lock = Object()

        @Volatile var receiverIp: String? = null
        @Volatile var receiverName: String? = null
        @Volatile var state: String = STATE_WAITING
        @Volatile var requestedOffset: Long = 0L
        @Volatile var bytesRelayed: Long = 0L
        @Volatile var pendingChunkOffset: Long = -1L
        @Volatile var pendingChunkBytes: ByteArray? = null
        @Volatile var speedBytesPerSec: Long = 0L
        @Volatile var lastUpdateMs: Long = createdAtMs
        var speedWindowStartNs: Long = System.nanoTime()
        var speedWindowBytes: Long = 0L

        fun currentRequestedOffset(): Long = synchronized(lock) { requestedOffset }

        fun cancel(): Boolean {
            synchronized(lock) {
                if (state == STATE_CANCELLED || state == STATE_COMPLETED) return false
                state = STATE_CANCELLED
                pendingChunkBytes = null
                pendingChunkOffset = -1L
                speedBytesPerSec = 0L
                lastUpdateMs = System.currentTimeMillis()
                lock.notifyAll()
                return true
            }
        }

        fun snapshot(): DirectRelayInfo = synchronized(lock) {
            DirectRelayInfo(
                id = id,
                fileName = fileName,
                mimeType = mimeType,
                totalBytes = totalBytes,
                bytesRelayed = bytesRelayed,
                senderIp = senderIp,
                senderName = senderName,
                receiverIp = receiverIp,
                receiverName = receiverName,
                state = state,
                speedBytesPerSec = speedBytesPerSec,
                chunkSizeBytes = chunkSizeBytes,
                createdAtMs = createdAtMs,
                lastUpdateMs = lastUpdateMs
            )
        }
    }

    companion object {
        const val STATE_WAITING = "WAITING"
        const val STATE_STREAMING = "STREAMING"
        const val STATE_PAUSED = "PAUSED"
        const val STATE_COMPLETED = "COMPLETED"
        const val STATE_CANCELLED = "CANCELLED"
        const val STATE_FAILED = "FAILED"

        const val MAX_RELAY_FILE_BYTES = 1_099_511_627_776L // 1 TB
        const val MIN_RELAY_CHUNK_BYTES = 1 * 1024 * 1024 // 1 MB
        const val DEFAULT_RELAY_CHUNK_BYTES = 8 * 1024 * 1024 // 8 MB
        const val MAX_RELAY_CHUNK_BYTES = 16 * 1024 * 1024 // 16 MB
        private const val WRITE_SLICE_BYTES = 256 * 1024
        private const val IDLE_TIMEOUT_MS = 180_000L
        private const val COMPLETED_TTL_MS = 15 * 60_000L
        private const val MAX_ACTIVE_RELAYS = 3
        private const val MAX_HISTORY_ENTRIES = 10
    }
}
