package org.dpplayer.android.core.network.util

/**
 * Recognizes playable video/audio files on remote SMB, FTP, and WebDAV shares
 * and parses HTTP Range headers for the local streaming proxy.
 */
object MediaFileFilter {

    private val videoExts = setOf(
        "mp4", "mkv", "webm", "avi", "mov", "m4v", "3gp", "flv", "ts", "m2ts",
        "mts", "vob", "mpg", "mpeg", "wmv", "ogv", "m3u8",
    )

    private val audioExts = setOf(
        "mp3", "m4a", "aac", "flac", "opus", "ogg", "oga", "wav", "alac",
        "ac3", "eac3", "dts", "wma", "amr",
    )

    fun isPlayableMedia(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in videoExts || ext in audioExts
    }

    fun isAudioFile(fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return ext in audioExts
    }

    fun guessMimeType(fileName: String): String = when (fileName.substringAfterLast('.', "").lowercase()) {
        "mp4", "m4v" -> "video/mp4"
        "mkv" -> "video/x-matroska"
        "webm" -> "video/webm"
        "avi" -> "video/x-msvideo"
        "mov" -> "video/quicktime"
        "3gp" -> "video/3gpp"
        "flv" -> "video/x-flv"
        "ts", "m2ts", "mts" -> "video/mp2t"
        "m3u8" -> "application/x-mpegURL"
        "mp3" -> "audio/mpeg"
        "m4a", "aac" -> "audio/mp4"
        "flac" -> "audio/flac"
        "opus" -> "audio/opus"
        "ogg", "oga" -> "audio/ogg"
        "wav" -> "audio/wav"
        else -> "application/octet-stream"
    }

    data class ByteRange(val start: Long, val endInclusive: Long, val isPartial: Boolean)

    /**
     * Parses RFC 9110 single byte range header (e.g. "bytes=0-1023", "bytes=1048576-", "bytes=-500").
     */
    fun parseRangeHeader(header: String?, totalLength: Long): ByteRange {
        val safeTotal = totalLength.coerceAtLeast(0L)
        if (safeTotal == 0L) return ByteRange(0L, -1L, false)
        if (header.isNullOrBlank() || !header.startsWith("bytes=", ignoreCase = true)) {
            return ByteRange(0L, safeTotal - 1L, false)
        }
        val spec = header.substringAfter("=", "").substringBefore(',').trim()
        val dash = spec.indexOf('-')
        if (dash < 0) return ByteRange(0L, safeTotal - 1L, false)

        val startPart = spec.substring(0, dash).trim()
        val endPart = spec.substring(dash + 1).trim()

        return if (startPart.isEmpty()) {
            val suffix = endPart.toLongOrNull()?.coerceAtLeast(1L) ?: return ByteRange(0L, safeTotal - 1L, false)
            val start = (safeTotal - suffix).coerceAtLeast(0L)
            ByteRange(start, safeTotal - 1L, true)
        } else {
            val start = startPart.toLongOrNull()?.coerceIn(0L, safeTotal - 1L) ?: 0L
            val end = if (endPart.isEmpty()) {
                safeTotal - 1L
            } else {
                endPart.toLongOrNull()?.coerceIn(start, safeTotal - 1L) ?: (safeTotal - 1L)
            }
            ByteRange(start, end, true)
        }
    }
}
