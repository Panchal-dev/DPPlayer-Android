package org.dpplayer.android.core.model

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

object MediaFormatters {

    fun formatTime(ms: Long): String {
        val totalSec = (if (ms < 0L) 0L else ms) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    fun formatVerboseDuration(ms: Long): String {
        val totalSec = (if (ms < 0L) 0L else ms) / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return when {
            h > 0L -> "${h}h ${m}m ${s}s"
            m > 0L -> "${m}m ${s}s"
            else -> "${s}s"
        }
    }

    fun formatRemaining(posMs: Long, durMs: Long): String {
        val rem = (durMs - posMs).coerceAtLeast(0L)
        return "-${formatTime(rem)}"
    }

    fun formatSignedDelta(deltaMs: Long): String {
        val sign = if (deltaMs >= 0L) "+" else "-"
        return "$sign${formatTime(abs(deltaMs))}"
    }

    fun formatSize(bytes: Long): String = when {
        bytes <= 0L -> "0 B"
        bytes >= 1L shl 30 -> String.format(Locale.US, "%.2f GB", bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> String.format(Locale.US, "%.1f MB", bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> String.format(Locale.US, "%d KB", bytes / 1024L)
        else -> "$bytes B"
    }

    fun formatBitrate(bps: Int): String = when {
        bps <= 0 -> "Unknown"
        bps >= 1_000_000 -> String.format(Locale.US, "%.2f Mbps", bps / 1_000_000.0)
        else -> "${bps / 1000} kbps"
    }

    fun formatSpeedChip(speed: Float): String {
        val rounded = (speed * 100f).roundToInt() / 100f
        return if (rounded == rounded.toInt().toFloat()) {
            "${rounded.toInt()}X"
        } else {
            String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.') + "X"
        }
    }

    fun formatSpeedDetailed(speed: Float): String = String.format(Locale.US, "%.2fx", speed)

    fun formatSpeedStep(speed: Float): String = if (speed == .25f) "0.25x" else String.format(Locale.US, "%.1fx", speed)

    fun formatDateTime(epochSec: Long): String {
        if (epochSec <= 0L) return "Unknown"
        val fmt = SimpleDateFormat("MMMM d, yyyy, h:mm a", Locale.US)
        return fmt.format(Date(epochSec * 1000L))
    }

    fun formatDaysLeft(expiresAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        val diff = (expiresAtMs - nowMs).coerceAtLeast(0L)
        val days = (diff / 86_400_000L).toInt()
        return when {
            days <= 0 -> "Expires today"
            days == 1 -> "1 day left"
            else -> "$days days left"
        }
    }
}
