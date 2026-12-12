package org.dpplayer.android.core.data.repository

import org.dpplayer.android.core.data.privacy.LanSecretCrypto
import org.dpplayer.android.core.data.db.AudioFxDao
import org.dpplayer.android.core.data.db.AudioFxEntity
import org.dpplayer.android.core.data.db.BookmarkDao
import org.dpplayer.android.core.data.db.BookmarkEntity
import org.dpplayer.android.core.data.db.FilePlaybackStateEntity
import org.dpplayer.android.core.data.db.FileStateDao
import org.dpplayer.android.core.data.db.HistoryDao
import org.dpplayer.android.core.data.db.HistoryEntity
import org.dpplayer.android.core.data.db.NetworkConnectionEntity
import org.dpplayer.android.core.data.db.NetworkDao
import org.dpplayer.android.core.data.db.PlaylistDao
import org.dpplayer.android.core.data.db.PlaylistEntity
import org.dpplayer.android.core.data.db.PlaylistItemEntity
import org.dpplayer.android.core.data.db.RecentStreamEntity
import org.dpplayer.android.core.model.AudioEffectCard
import org.dpplayer.android.core.model.AudioFxConfig
import org.dpplayer.android.core.model.BookmarkItem
import org.dpplayer.android.core.model.HistoryEntry
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.NetworkProtocol
import org.dpplayer.android.core.model.PlaylistModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/**
 * Unified async repository over Room DAOs for History, Resume, Per-file Playback State,
 * Bookmarks, Playlists/Favourites, Per-device AudioFx, and LAN/Stream History.
 */
class PlaybackDataRepository(
    private val historyDao: HistoryDao,
    private val fileStateDao: FileStateDao,
    private val bookmarkDao: BookmarkDao,
    private val playlistDao: PlaylistDao,
    private val audioFxDao: AudioFxDao,
    private val networkDao: NetworkDao,
) {
    // -------------------- Watch History & Resume --------------------

    fun observeHistory(limit: Int = 50): Flow<List<HistoryEntry>> =
        historyDao.observeHistory(limit).map { rows -> rows.map { it.toModel() } }

    fun observeMostRecent(): Flow<HistoryEntry?> =
        historyDao.observeMostRecent().map { it?.toModel() }

    fun observePlayedUris(): Flow<Set<String>> =
        historyDao.observePlayedUris().map { it.toSet() }

    suspend fun getResumePosition(uri: String): Long {
        val row = historyDao.getByUri(uri) ?: return 0L
        return if (row.completed) 0L else row.positionMs
    }

    suspend fun saveHistoryProgress(
        uri: String,
        title: String,
        folderId: String?,
        durationMs: Long,
        positionMs: Long,
        sizeBytes: Long = 0L,
        isAudio: Boolean = false,
        isNetwork: Boolean = false,
    ) {
        val finished = durationMs > 0L && positionMs >= (durationMs - 3000L).coerceAtLeast(0L)
        val savedPos = if (finished) 0L else positionMs.coerceAtLeast(0L)
        val existing = historyDao.getByUri(uri)
        historyDao.upsert(
            HistoryEntity(
                uri = uri,
                title = title.ifBlank { existing?.title ?: "Video" },
                folderId = folderId ?: existing?.folderId,
                durationMs = if (durationMs > 0L) durationMs else (existing?.durationMs ?: 0L),
                positionMs = savedPos,
                sizeBytes = if (sizeBytes > 0L) sizeBytes else (existing?.sizeBytes ?: 0L),
                lastPlayedMs = System.currentTimeMillis(),
                isAudio = isAudio,
                isNetwork = isNetwork,
                completed = finished,
            )
        )
    }

    /** Immediately marks an opened video as seen so NEW badge & folder count clear on click. */
    suspend fun markItemSeen(
        uri: String,
        title: String,
        folderId: String?,
        durationMs: Long,
        sizeBytes: Long,
        isAudio: Boolean,
    ) {
        val existing = historyDao.getByUri(uri)
        if (existing != null) return
        historyDao.upsert(
            HistoryEntity(
                uri = uri,
                title = title,
                folderId = folderId,
                durationMs = durationMs,
                positionMs = 0L,
                sizeBytes = sizeBytes,
                lastPlayedMs = System.currentTimeMillis(),
                isAudio = isAudio,
                isNetwork = false,
                completed = false,
            )
        )
    }

    suspend fun removeFromHistory(uri: String) = historyDao.deleteByUri(uri)

    suspend fun clearAllHistory() {
        historyDao.clearAll()
        fileStateDao.clearAll()
    }

    // -------------------- Per-File Playback State --------------------

    suspend fun getFileState(uri: String): FilePlaybackStateEntity =
        fileStateDao.getState(uri) ?: FilePlaybackStateEntity(uri = uri)

    suspend fun updateFileState(uri: String, transform: (FilePlaybackStateEntity) -> FilePlaybackStateEntity) {
        val current = getFileState(uri)
        fileStateDao.upsert(transform(current).copy(uri = uri, updatedAtMs = System.currentTimeMillis()))
    }

    // -------------------- Bookmarks --------------------

    fun observeBookmarks(uri: String): Flow<List<BookmarkItem>> =
        bookmarkDao.observeForUri(uri).map { list ->
            list.map { BookmarkItem(it.id, it.uri, it.positionMs, it.label, it.createdAtMs) }
        }

    suspend fun addBookmark(uri: String, positionMs: Long, label: String = "") {
        bookmarkDao.insert(
            BookmarkEntity(
                uri = uri,
                positionMs = positionMs.coerceAtLeast(0L),
                label = label,
                createdAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeBookmark(id: Long) = bookmarkDao.deleteById(id)

    suspend fun clearBookmarks(uri: String) = bookmarkDao.clearForUri(uri)

    // -------------------- Playlists & Favourites --------------------

    suspend fun ensureFavouritesPlaylist(): Long {
        val existing = playlistDao.getFavouritesPlaylist()
        if (existing != null) return existing.id
        val inserted = playlistDao.insertPlaylist(
            PlaylistEntity(name = "Favourites", isSystemFavourites = true, createdAtMs = System.currentTimeMillis())
        )
        return if (inserted > 0L) inserted else (playlistDao.getFavouritesPlaylist()?.id ?: 1L)
    }

    fun observePlaylists(): Flow<List<PlaylistModel>> =
        playlistDao.observePlaylists().map { rows ->
            rows.map { PlaylistModel(it.id, it.name, it.isSystemFavourites, it.itemCount, it.createdAtMs) }
        }

    fun observePlaylistUris(playlistId: Long): Flow<List<String>> = playlistDao.observePlaylistUris(playlistId)

    suspend fun createPlaylist(name: String): Long {
        val clean = name.trim()
        if (clean.isEmpty() || clean.equals("Favourites", ignoreCase = true)) return -1L
        return playlistDao.insertPlaylist(
            PlaylistEntity(name = clean, isSystemFavourites = false, createdAtMs = System.currentTimeMillis())
        )
    }

    suspend fun renamePlaylist(id: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isNotEmpty()) playlistDao.renamePlaylist(id, clean)
    }

    suspend fun deletePlaylist(id: Long) = playlistDao.deletePlaylist(id)

    suspend fun addToPlaylist(playlistId: Long, uri: String) {
        val order = playlistDao.nextOrder(playlistId)
        playlistDao.addItem(
            PlaylistItemEntity(
                playlistId = playlistId,
                uri = uri,
                positionOrder = order,
                addedAtMs = System.currentTimeMillis(),
            )
        )
    }

    suspend fun removeFromPlaylist(playlistId: Long, uri: String) = playlistDao.removeItem(playlistId, uri)

    fun observeIsFavourite(uri: String): Flow<Boolean> = playlistDao.observeIsFavourite(uri)

    suspend fun toggleFavourite(uri: String): Boolean {
        val favId = ensureFavouritesPlaylist()
        return if (playlistDao.isFavourite(uri)) {
            playlistDao.removeItem(favId, uri)
            false
        } else {
            addToPlaylist(favId, uri)
            true
        }
    }

    // -------------------- Per-Output-Device AudioFx --------------------

    suspend fun getAudioFx(deviceKey: String, deviceLabel: String): AudioFxConfig {
        val row = audioFxDao.getForDevice(deviceKey) ?: return AudioFxConfig(deviceKey = deviceKey, deviceLabel = deviceLabel)
        return row.toModel(deviceLabel)
    }

    fun observeAudioFx(deviceKey: String, deviceLabel: String): Flow<AudioFxConfig> =
        audioFxDao.observeForDevice(deviceKey).map { it?.toModel(deviceLabel) ?: AudioFxConfig(deviceKey, deviceLabel) }

    suspend fun saveAudioFx(config: AudioFxConfig) {
        audioFxDao.upsert(
            AudioFxEntity(
                deviceKey = config.deviceKey,
                deviceLabel = config.deviceLabel,
                cardName = config.card.name,
                eqEnabled = config.eqEnabled,
                presetIndex = config.presetIndex,
                bandsCsv = config.bandsDb.take(5).joinToString(","),
                reverbIndex = config.reverbIndex.coerceIn(0, 6),
                bassBoostPct = config.bassBoostPct.coerceIn(0, 100),
                virtualizerPct = config.virtualizerPct.coerceIn(0, 100),
            )
        )
    }

    // -------------------- LAN Network Connections & Recent Streams --------------------

    fun observeNetworkConnections(): Flow<List<NetworkConnection>> =
        networkDao.observeConnections().map { list ->
            list.map {
                NetworkConnection(
                    id = it.id,
                    name = it.name,
                    protocol = runCatching { NetworkProtocol.valueOf(it.protocolName) }.getOrDefault(NetworkProtocol.SMB),
                    host = it.host,
                    port = it.port,
                    shareOrPath = it.shareOrPath,
                    username = it.username,
                    password = LanSecretCrypto.decrypt(it.password),
                    useTls = it.useTls,
                )
            }
        }

    suspend fun saveNetworkConnection(conn: NetworkConnection): Long =
        networkDao.upsertConnection(
            NetworkConnectionEntity(
                id = conn.id,
                name = conn.name.ifBlank { conn.host },
                protocolName = conn.protocol.name,
                host = conn.host.trim(),
                port = conn.port,
                shareOrPath = conn.shareOrPath.trim(),
                username = conn.username.trim(),
                password = LanSecretCrypto.encrypt(conn.password),
                useTls = conn.useTls,
            )
        )

    suspend fun deleteNetworkConnection(id: Long) = networkDao.deleteConnection(id)

    fun observeRecentStreams(): Flow<List<Pair<String, String>>> =
        networkDao.observeRecentStreams().map { rows -> rows.map { it.url to it.title } }

    suspend fun recordRecentStream(url: String, title: String = url) {
        networkDao.upsertRecentStream(
            RecentStreamEntity(url = url, title = title.ifBlank { url }, lastPlayedMs = System.currentTimeMillis())
        )
    }

    suspend fun deleteRecentStream(url: String) = networkDao.deleteRecentStream(url)

    // -------------------- Mappers --------------------

    private fun HistoryEntity.toModel() = HistoryEntry(
        uri = uri,
        title = title,
        folderId = folderId,
        durationMs = durationMs,
        positionMs = positionMs,
        sizeBytes = sizeBytes,
        lastPlayedMs = lastPlayedMs,
        isAudio = isAudio,
        isNetwork = isNetwork,
    )

    private fun AudioFxEntity.toModel(fallbackLabel: String): AudioFxConfig {
        val parsedBands = bandsCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        val bands = if (parsedBands.size == 5) parsedBands else listOf(0, 0, 0, 0, 0)
        val parsedCard = runCatching { AudioEffectCard.valueOf(cardName) }.getOrDefault(AudioEffectCard.ORIGINAL)
        return AudioFxConfig(
            deviceKey = deviceKey,
            deviceLabel = deviceLabel.ifBlank { fallbackLabel },
            card = parsedCard,
            eqEnabled = eqEnabled,
            presetIndex = presetIndex,
            bandsDb = bands,
            reverbIndex = reverbIndex.coerceIn(0, 6),
            bassBoostPct = bassBoostPct.coerceIn(0, 100),
            virtualizerPct = virtualizerPct.coerceIn(0, 100),
        )
    }
}
