package org.dpplayer.android.feature.settings

data class SettingsSearchEntry(
    val title: String,
    val keywords: String,
    val sectionId: String,
    val sectionLabel: String,
)

object SettingsSearchIndex {
    const val SEC_ROOT = "root"
    const val SEC_LIST = "list"
    const val SEC_PLAYER = "player"
    const val SEC_GESTURES = "gestures"
    const val SEC_DECODER = "decoder"
    const val SEC_AUDIO = "audio"
    const val SEC_SUBTITLE = "subtitle"
    const val SEC_GENERAL = "general"
    const val SEC_DEV = "dev"
    const val SEC_SHORTCUTS = "shortcuts"

    val entries: List<SettingsSearchEntry> = listOf(
        // List
        SettingsSearchEntry("Sort order & direction", "sort name date size duration ascending descending", SEC_LIST, "List"),
        SettingsSearchEntry("Grid columns & layout", "grid list columns view all videos", SEC_LIST, "List"),
        SettingsSearchEntry("Folder row size", "folder density small medium large custom height dp", SEC_LIST, "List"),
        SettingsSearchEntry("Show folder size", "folder size bytes mb gb toggle", SEC_LIST, "List"),
        SettingsSearchEntry("History card size", "local history strip scale small medium large custom", SEC_LIST, "List"),
        SettingsSearchEntry("Show Local History strip", "continue watching history home", SEC_LIST, "List"),
        SettingsSearchEntry("Show thumbnails", "thumbnails preview video frames", SEC_LIST, "List"),
        SettingsSearchEntry("Show SRT badge", "subtitle srt badge green", SEC_LIST, "List"),
        SettingsSearchEntry("Hide file extensions", "extension mp4 mkv title", SEC_LIST, "List"),
        SettingsSearchEntry("New video badge days", "red badge unplayed days", SEC_LIST, "List"),
        SettingsSearchEntry("Show hidden folders", "dot folders hidden", SEC_LIST, "List"),
        SettingsSearchEntry("Hide short videos", "short duration filter seconds", SEC_LIST, "List"),
        SettingsSearchEntry("30-day Recycle Bin", "trash delete recycle bin retention days", SEC_LIST, "List"),
        SettingsSearchEntry("Unhide all folders", "restore hidden folders blacklist", SEC_LIST, "List"),
        // Player
        SettingsSearchEntry("Screen orientation", "auto landscape portrait sensor rotate", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Default aspect ratio", "zoom fit stretch crop 100%", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Customize player controls", "buttons move size transparency opacity position speed layout", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Keep screen on", "wake lock display awake", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Controls auto-hide timeout", "hide controls seconds timeout", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Show remaining time", "remaining total time toggle", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Resume playback", "continue last position remember", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Play next automatically", "auto next queue", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Seekbar thickness & thumb", "thin progress bar line dp thumb size", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Smart Enhance & Decoder badges", "top bar sparkle hw sw icon", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Long-press lock to unlock", "lock mode padlock unlock", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Auto picture-in-picture", "pip home button youtube floating", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Back button enters PiP", "pip back press", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Show PiP controls", "pip prev play next buttons", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Play with screen off", "power button lock screen off pause music audio", SEC_PLAYER, "Player"),
        SettingsSearchEntry("Customise & reorder shortcuts", "chip row buttons tools order", SEC_SHORTCUTS, "Player Shortcuts"),
        // Gestures & Scrubbing
        SettingsSearchEntry("Double tap seek & play", "double tap 10s skip chain", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Seek step duration", "skip seconds double tap arrow keys", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Brightness / Volume / Seek / Pinch", "swipe gestures zoom", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Edge touch guard zone", "edge 24dp system gesture ignore", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Gesture sensitivity", "swipe speed multiplier", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Haptic feedback", "vibration long press tick", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Seekbar thumbnail preview", "scrubbing hover storyboard preview size", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Swipe-up filmstrip timeline", "youtube swipe up filmstrip frames", SEC_GESTURES, "Gestures & Scrubbing"),
        SettingsSearchEntry("Long-press speed (0.25x - 4.0x)", "hold 2x speed remember reset global", SEC_GESTURES, "Gestures & Scrubbing"),
        // Decoder
        SettingsSearchEntry("Local files decoder", "hw hw+ sw ffmpeg local", SEC_DECODER, "Decoder"),
        SettingsSearchEntry("Network streams decoder", "hw hw+ sw ffmpeg stream", SEC_DECODER, "Decoder"),
        SettingsSearchEntry("SW audio decoder first", "ac3 eac3 dts truehd ffmpeg audio", SEC_DECODER, "Decoder"),
        SettingsSearchEntry("Enable HW for 4K", "4k hardware mediacodec", SEC_DECODER, "Decoder"),
        SettingsSearchEntry("Zero-copy SurfaceView", "surfaceview textureview battery hdr", SEC_DECODER, "Decoder"),
        // Audio
        SettingsSearchEntry("Background play", "screen off headphone audio service", SEC_AUDIO, "Audio"),
        SettingsSearchEntry("Pause on headphone unplug", "noisy bluetooth disconnect", SEC_AUDIO, "Audio"),
        SettingsSearchEntry("Volume boost above 100%", "loudness enhancer boost db", SEC_AUDIO, "Audio"),
        SettingsSearchEntry("Keep voice pitch on speed change", "pitch correction speed", SEC_AUDIO, "Audio"),
        SettingsSearchEntry("Stereo mode", "mono reverse left right channel", SEC_AUDIO, "Audio"),
        SettingsSearchEntry("Default audio language", "preferred audio track language", SEC_AUDIO, "Audio"),
        // Subtitle
        SettingsSearchEntry("Auto-show subtitles", "default subtitle enabled", SEC_SUBTITLE, "Subtitle"),
        SettingsSearchEntry("Subtitle text size", "small medium large custom font size", SEC_SUBTITLE, "Subtitle"),
        SettingsSearchEntry("Subtitle text colour", "color white yellow cyan green", SEC_SUBTITLE, "Subtitle"),
        SettingsSearchEntry("Subtitle outline & background box", "edge shadow background box", SEC_SUBTITLE, "Subtitle"),
        SettingsSearchEntry("Subtitle bottom margin", "position vertical padding", SEC_SUBTITLE, "Subtitle"),
        // Appearance & General
        SettingsSearchEntry("Theme & Accent colour", "amoled black navy charcoal accent blue", SEC_GENERAL, "General"),
        SettingsSearchEntry("YouTube default quality", "1080p 720p 480p 360p audio only", SEC_GENERAL, "General"),
        SettingsSearchEntry("Privacy Vault biometric unlock", "fingerprint face pin secure", SEC_GENERAL, "General"),
        SettingsSearchEntry("Notification settings", "media notification android", SEC_GENERAL, "General"),
        SettingsSearchEntry("Clear watch history", "delete history resume positions", SEC_GENERAL, "General"),
        SettingsSearchEntry("Clear thumbnail cache", "disk cache memory thumbnails", SEC_GENERAL, "General"),
        SettingsSearchEntry("Back up & restore settings", "export import json allowlist", SEC_GENERAL, "General"),
        SettingsSearchEntry("Reset all settings", "factory defaults", SEC_GENERAL, "General"),
        // Development
        SettingsSearchEntry("Debug logs", "logcat dpplayer diagnostics", SEC_DEV, "Development"),
        SettingsSearchEntry("Export error & crash logs", "export crash error bug log file report", SEC_DEV, "Development"),
        SettingsSearchEntry("All files access (no delete prompts)", "manage storage permission delete popup", SEC_GENERAL, "General"),
        SettingsSearchEntry("Buffer size", "exoplayer buffer seconds ram", SEC_DEV, "Development"),
        SettingsSearchEntry("Network timeout", "http connect read timeout", SEC_DEV, "Development"),
    )

    fun search(query: String): List<SettingsSearchEntry> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return entries.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.keywords.contains(q, ignoreCase = true) ||
                it.sectionLabel.contains(q, ignoreCase = true)
        }
    }

    fun sectionTitle(sectionId: String): String = when (sectionId) {
        SEC_LIST -> "List"
        SEC_PLAYER -> "Player"
        SEC_GESTURES -> "Gestures & Scrubbing"
        SEC_DECODER -> "Decoder"
        SEC_AUDIO -> "Audio"
        SEC_SUBTITLE -> "Subtitle"
        SEC_GENERAL -> "General"
        SEC_DEV -> "Development"
        SEC_SHORTCUTS -> "Customise Player Shortcuts"
        else -> "Settings"
    }
}

object ShortcutOrderHelper {
    fun normalizedOrder(current: List<String>): List<String> {
        val valid = org.dpplayer.android.core.model.PlayerAction.entries.map { it.key }
        val kept = current.filter { it in valid }.distinct()
        return kept + valid.filter { it !in kept }
    }

    fun moveUp(order: List<String>, key: String): List<String> {
        val list = normalizedOrder(order).toMutableList()
        val idx = list.indexOf(key)
        if (idx > 0) {
            val tmp = list[idx - 1]
            list[idx - 1] = list[idx]
            list[idx] = tmp
        }
        return list
    }

    fun moveDown(order: List<String>, key: String): List<String> {
        val list = normalizedOrder(order).toMutableList()
        val idx = list.indexOf(key)
        if (idx in 0 until list.lastIndex) {
            val tmp = list[idx + 1]
            list[idx + 1] = list[idx]
            list[idx] = tmp
        }
        return list
    }
}
