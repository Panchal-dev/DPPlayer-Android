package org.dpplayer.android.core.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "watch_history")
data class HistoryEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val folderId: String?,
    val durationMs: Long,
    val positionMs: Long,
    val sizeBytes: Long,
    val lastPlayedMs: Long,
    val isAudio: Boolean,
    val isNetwork: Boolean,
    val completed: Boolean = false,
)

@Entity(tableName = "file_playback_state")
data class FilePlaybackStateEntity(
    @PrimaryKey val uri: String,
    val speed: Float = 1.0f,
    val audioTrackKey: String? = null, // null = auto, "off" = disabled
    val subtitleTrackKey: String? = null, // null = auto, "off" = disabled
    val audioOffsetMs: Long = 0L,
    val updatedAtMs: Long = 0L,
)

@Entity(
    tableName = "bookmarks",
    indices = [Index(value = ["uri"])],
)
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val uri: String,
    val positionMs: Long,
    val label: String = "",
    val createdAtMs: Long = 0L,
)

@Entity(
    tableName = "playlists",
    indices = [Index(value = ["name"], unique = true)],
)
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val isSystemFavourites: Boolean = false,
    val createdAtMs: Long = 0L,
)

@Entity(
    tableName = "playlist_items",
    primaryKeys = ["playlistId", "uri"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["playlistId"]), Index(value = ["uri"])],
)
data class PlaylistItemEntity(
    val playlistId: Long,
    val uri: String,
    val positionOrder: Int = 0,
    val addedAtMs: Long = 0L,
)

@Entity(tableName = "audio_fx_profiles")
data class AudioFxEntity(
    @PrimaryKey val deviceKey: String,
    val deviceLabel: String,
    val cardName: String,
    val eqEnabled: Boolean,
    val presetIndex: Int,
    val bandsCsv: String,
    val reverbIndex: Int,
    val bassBoostPct: Int,
    val virtualizerPct: Int,
)

@Entity(
    tableName = "recycle_bin",
    indices = [Index(value = ["expiresAtMs"])],
)
data class TrashItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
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

@Entity(tableName = "private_vault")
data class PrivateItemEntity(
    @PrimaryKey val uri: String,
    val title: String,
    val folderName: String,
    val sizeBytes: Long,
    val durationMs: Long,
    val isAudio: Boolean,
    val addedAtMs: Long,
)

@Entity(tableName = "network_connections")
data class NetworkConnectionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val protocolName: String,
    val host: String,
    val port: Int,
    val shareOrPath: String,
    val username: String,
    val password: String,
    val useTls: Boolean,
)

@Entity(tableName = "recent_streams")
data class RecentStreamEntity(
    @PrimaryKey val url: String,
    val title: String,
    val lastPlayedMs: Long,
)
