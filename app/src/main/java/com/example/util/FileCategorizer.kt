package com.example.util

import java.text.DecimalFormat
import kotlin.math.log10
import kotlin.math.pow

enum class FileCategory(
    val id: String,
    val label: String,
    val folderName: String
) {
    PHOTOS("photos", "Photos", "Photos"),
    VIDEOS("videos", "Videos", "Videos"),
    AUDIO("audio", "Audio", "Audio"),
    DOCUMENTS("documents", "Documents", "Documents"),
    APPS("apps", "Apps & APKs", "Apps"),
    ARCHIVES_OTHER("other", "Archives & Other", "Other");

    companion object {
        fun fromId(id: String): FileCategory = entries.find { it.id == id } ?: ARCHIVES_OTHER
    }
}

object FileCategorizer {
    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "gif", "heic", "heif", "bmp", "svg", "raw", "dng")
    private val videoExt = setOf("mp4", "mkv", "mov", "avi", "webm", "3gp", "m4v", "wmv", "flv")
    private val audioExt = setOf("mp3", "wav", "flac", "aac", "ogg", "m4a", "opus", "wma", "mid")
    private val docExt = setOf(
        "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "csv", "json", "xml",
        "rtf", "epub", "odt", "ods", "html", "kt", "java", "py", "js", "ts"
    )
    private val appExt = setOf("apk", "xapk", "apks", "aab", "exe", "dmg", "deb", "msi")

    fun categorize(fileName: String, mimeType: String?): FileCategory {
        val mime = mimeType?.lowercase().orEmpty()
        val ext = fileName.substringAfterLast('.', "").lowercase()

        return when {
            mime.startsWith("image/") || ext in imageExt -> FileCategory.PHOTOS
            mime.startsWith("video/") || ext in videoExt -> FileCategory.VIDEOS
            mime.startsWith("audio/") || ext in audioExt -> FileCategory.AUDIO
            mime == "application/vnd.android.package-archive" || ext in appExt -> FileCategory.APPS
            mime.startsWith("text/") ||
                mime == "application/pdf" ||
                mime.contains("document") ||
                mime.contains("sheet") ||
                mime.contains("presentation") ||
                mime.contains("msword") ||
                mime.contains("ms-excel") ||
                mime.contains("ms-powerpoint") ||
                ext in docExt -> FileCategory.DOCUMENTS
            else -> FileCategory.ARCHIVES_OTHER
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val units = arrayOf("B", "KB", "MB", "GB", "TB")
        val digitGroups = (log10(bytes.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
        val value = bytes / 1024.0.pow(digitGroups.toDouble())
        val pattern = if (digitGroups == 0) "#,##0" else "#,##0.0"
        return "${DecimalFormat(pattern).format(value)} ${units[digitGroups]}"
    }

    fun formatSpeed(bytesPerSec: Long): String {
        if (bytesPerSec <= 0L) return "—"
        return "${formatBytes(bytesPerSec)}/s"
    }

    fun formatEta(remainingBytes: Long, bytesPerSec: Long): String {
        if (remainingBytes <= 0L) return "Done"
        if (bytesPerSec <= 0L) return "Calculating..."
        val seconds = (remainingBytes / bytesPerSec).coerceAtLeast(1L)
        return when {
            seconds < 60 -> "${seconds}s left"
            seconds < 3600 -> "${seconds / 60}m ${seconds % 60}s left"
            else -> "${seconds / 3600}h ${(seconds % 3600) / 60}m left"
        }
    }

    fun formatRelativeTime(timestampMs: Long): String {
        val diffMs = (System.currentTimeMillis() - timestampMs).coerceAtLeast(0L)
        val mins = diffMs / 60_000L
        val hours = mins / 60L
        val days = hours / 24L
        return when {
            mins < 1 -> "Just now"
            mins < 60 -> "${mins}m ago"
            hours < 24 -> "${hours}h ago"
            days < 7 -> "${days}d ago"
            else -> "${days / 7}w ago"
        }
    }
}
