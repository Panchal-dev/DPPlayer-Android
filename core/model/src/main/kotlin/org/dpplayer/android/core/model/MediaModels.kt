package org.dpplayer.android.core.model

import kotlinx.serialization.Serializable

/** Unified local or network playable item (video or audio). */
@Serializable
data class MediaItemModel(
    val id: Long = 0L,
    val uri: String,
    val title: String,
    val displayTitle: String = title,
    val folderId: String = "",
    val folderName: String = "",
    val relativePath: String = "",
    val durationMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val dateAddedSec: Long = 0L,
    val dateModifiedSec: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val mimeType: String = "",
    val isAudio: Boolean = false,
    val artist: String? = null,
    val album: String? = null,
    val hasExternalSubtitle: Boolean = false,
    val isNetwork: Boolean = false,
    val isPrivate: Boolean = false,
    val isNew: Boolean = false,
) {
    val resolutionBadge: String
        get() = when {
            isAudio || height <= 0 -> ""
            minOf(width, height) >= 2160 -> "4K"
            minOf(width, height) >= 1440 -> "2K"
            else -> "${minOf(width, height)}p"
        }
}

/** MediaStore bucket / directory grouping for Local & Music tabs. */
@Serializable
data class FolderModel(
    val id: String,
    val name: String,
    val path: String,
    val itemCount: Int,
    val totalSizeBytes: Long,
    val totalDurationMs: Long,
    val latestAddedSec: Long,
    val newUnplayedCount: Int = 0,
    val isAudio: Boolean = false,
    val isHidden: Boolean = false,
    val isLastPlayed: Boolean = false,
    val items: List<MediaItemModel> = emptyList(),
)

/** Watch history record for Local History strip & Recents tab. */
@Serializable
data class HistoryEntry(
    val uri: String,
    val title: String,
    val folderId: String? = null,
    val durationMs: Long = 0L,
    val positionMs: Long = 0L,
    val sizeBytes: Long = 0L,
    val lastPlayedMs: Long = 0L,
    val isAudio: Boolean = false,
    val isNetwork: Boolean = false,
) {
    val progressFraction: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
}

/** Per-video saved timestamp bookmark rendered as white dot on the seekbar. */
@Serializable
data class BookmarkItem(
    val id: Long = 0L,
    val uri: String,
    val positionMs: Long,
    val label: String = "",
    val createdAtMs: Long = 0L,
)

/** User playlist (plus built-in Favourites list). */
@Serializable
data class PlaylistModel(
    val id: Long = 0L,
    val name: String,
    val isSystemFavourites: Boolean = false,
    val itemCount: Int = 0,
    val createdAtMs: Long = 0L,
)

/** 30-day Recycle Bin entry (MX Player Move to Recycle Bin workflow). */
@Serializable
data class TrashItemModel(
    val id: Long = 0L,
    val originalUri: String,
    val trashFilePath: String,
    val displayName: String,
    val originalFolder: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val isAudio: Boolean,
    val deletedAtMs: Long,
    val expiresAtMs: Long,
)

/** Detailed file/stream properties dialog model (MX Information / Properties). */
@Serializable
data class MediaProperties(
    val title: String,
    val path: String,
    val folderName: String = "",
    val sizeBytes: Long = 0L,
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val videoCodec: String = "",
    val audioCodec: String = "",
    val frameRate: Float = 0f,
    val bitrateBps: Int = 0,
    val sampleRateHz: Int = 0,
    val channelCount: Int = 0,
    val dateModifiedSec: Long = 0L,
    val itemCount: Int = 1,
    val isFolder: Boolean = false,
)

/** Storage volume summary for MX-style Move / Copy target picker. */
@Serializable
data class StorageVolumeModel(
    val id: String,
    val label: String,
    val rootPath: String,
    val usedBytes: Long,
    val totalBytes: Long,
    val isRemovable: Boolean,
)
