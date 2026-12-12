package org.dpplayer.android.core.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class PlaylistWithCountRow(
    val id: Long,
    val name: String,
    val isSystemFavourites: Boolean,
    val createdAtMs: Long,
    val itemCount: Int,
)

@Dao
interface HistoryDao {
    @Query("SELECT * FROM watch_history WHERE lastPlayedMs > 0 ORDER BY lastPlayedMs DESC LIMIT :limit")
    fun observeHistory(limit: Int = 50): Flow<List<HistoryEntity>>

    @Query("SELECT * FROM watch_history WHERE uri = :uri LIMIT 1")
    suspend fun getByUri(uri: String): HistoryEntity?

    @Query("SELECT uri FROM watch_history")
    fun observePlayedUris(): Flow<List<String>>

    @Query("SELECT * FROM watch_history WHERE lastPlayedMs > 0 ORDER BY lastPlayedMs DESC LIMIT 1")
    fun observeMostRecent(): Flow<HistoryEntity?>

    @Upsert
    suspend fun upsert(entity: HistoryEntity)

    @Query("UPDATE watch_history SET positionMs = :positionMs, completed = :completed WHERE uri = :uri")
    suspend fun updatePosition(uri: String, positionMs: Long, completed: Boolean)

    @Query("DELETE FROM watch_history WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)

    @Query("DELETE FROM watch_history")
    suspend fun clearAll()
}

@Dao
interface FileStateDao {
    @Query("SELECT * FROM file_playback_state WHERE uri = :uri LIMIT 1")
    suspend fun getState(uri: String): FilePlaybackStateEntity?

    @Upsert
    suspend fun upsert(state: FilePlaybackStateEntity)

    @Query("DELETE FROM file_playback_state")
    suspend fun clearAll()
}

@Dao
interface BookmarkDao {
    @Query("SELECT * FROM bookmarks WHERE uri = :uri ORDER BY positionMs ASC")
    fun observeForUri(uri: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE uri = :uri ORDER BY positionMs ASC")
    suspend fun getForUri(uri: String): List<BookmarkEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: BookmarkEntity): Long

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM bookmarks WHERE uri = :uri")
    suspend fun clearForUri(uri: String)
}

@Dao
interface PlaylistDao {
    @Query(
        "SELECT p.id, p.name, p.isSystemFavourites, p.createdAtMs, COUNT(pi.uri) AS itemCount " +
            "FROM playlists p " +
            "LEFT JOIN playlist_items pi ON p.id = pi.playlistId " +
            "GROUP BY p.id " +
            "ORDER BY p.isSystemFavourites DESC, p.name COLLATE NOCASE ASC"
    )
    fun observePlaylists(): Flow<List<PlaylistWithCountRow>>

    @Query("SELECT * FROM playlists WHERE isSystemFavourites = 1 LIMIT 1")
    suspend fun getFavouritesPlaylist(): PlaylistEntity?

    @Query("SELECT * FROM playlists WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): PlaylistEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :newName WHERE id = :id AND isSystemFavourites = 0")
    suspend fun renamePlaylist(id: Long, newName: String)

    @Query("DELETE FROM playlists WHERE id = :id AND isSystemFavourites = 0")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT uri FROM playlist_items WHERE playlistId = :playlistId ORDER BY positionOrder ASC, addedAtMs DESC")
    fun observePlaylistUris(playlistId: Long): Flow<List<String>>

    @Query("SELECT uri FROM playlist_items WHERE playlistId = :playlistId ORDER BY positionOrder ASC, addedAtMs DESC")
    suspend fun getPlaylistUris(playlistId: Long): List<String>

    @Query(
        "SELECT EXISTS(" +
            "SELECT 1 FROM playlist_items pi " +
            "INNER JOIN playlists p ON p.id = pi.playlistId " +
            "WHERE p.isSystemFavourites = 1 AND pi.uri = :uri)"
    )
    fun observeIsFavourite(uri: String): Flow<Boolean>

    @Query(
        "SELECT EXISTS(" +
            "SELECT 1 FROM playlist_items pi " +
            "INNER JOIN playlists p ON p.id = pi.playlistId " +
            "WHERE p.isSystemFavourites = 1 AND pi.uri = :uri)"
    )
    suspend fun isFavourite(uri: String): Boolean

    @Query("SELECT COALESCE(MAX(positionOrder), -1) + 1 FROM playlist_items WHERE playlistId = :playlistId")
    suspend fun nextOrder(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addItem(item: PlaylistItemEntity)

    @Query("DELETE FROM playlist_items WHERE playlistId = :playlistId AND uri = :uri")
    suspend fun removeItem(playlistId: Long, uri: String)
}

@Dao
interface AudioFxDao {
    @Query("SELECT * FROM audio_fx_profiles WHERE deviceKey = :deviceKey LIMIT 1")
    suspend fun getForDevice(deviceKey: String): AudioFxEntity?

    @Query("SELECT * FROM audio_fx_profiles WHERE deviceKey = :deviceKey LIMIT 1")
    fun observeForDevice(deviceKey: String): Flow<AudioFxEntity?>

    @Upsert
    suspend fun upsert(entity: AudioFxEntity)
}

@Dao
interface TrashDao {
    @Query("SELECT * FROM recycle_bin ORDER BY deletedAtMs DESC")
    fun observeAll(): Flow<List<TrashItemEntity>>

    @Query("SELECT * FROM recycle_bin WHERE expiresAtMs <= :nowMs")
    suspend fun getExpired(nowMs: Long): List<TrashItemEntity>

    @Query("SELECT * FROM recycle_bin WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TrashItemEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: TrashItemEntity): Long

    @Query("DELETE FROM recycle_bin WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM recycle_bin")
    suspend fun clearAll()
}

@Dao
interface PrivateVaultDao {
    @Query("SELECT * FROM private_vault ORDER BY addedAtMs DESC")
    fun observeAll(): Flow<List<PrivateItemEntity>>

    @Query("SELECT uri FROM private_vault")
    fun observeHiddenUris(): Flow<List<String>>

    @Upsert
    suspend fun upsert(entity: PrivateItemEntity)

    @Query("DELETE FROM private_vault WHERE uri = :uri")
    suspend fun deleteByUri(uri: String)
}

@Dao
interface NetworkDao {
    @Query("SELECT * FROM network_connections ORDER BY name COLLATE NOCASE ASC")
    fun observeConnections(): Flow<List<NetworkConnectionEntity>>

    @Upsert
    suspend fun upsertConnection(entity: NetworkConnectionEntity): Long

    @Query("DELETE FROM network_connections WHERE id = :id")
    suspend fun deleteConnection(id: Long)

    @Query("SELECT * FROM recent_streams ORDER BY lastPlayedMs DESC LIMIT 20")
    fun observeRecentStreams(): Flow<List<RecentStreamEntity>>

    @Upsert
    suspend fun upsertRecentStream(entity: RecentStreamEntity)

    @Query("DELETE FROM recent_streams WHERE url = :url")
    suspend fun deleteRecentStream(url: String)
}
