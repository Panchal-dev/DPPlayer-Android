package org.dpplayer.android.core.data.media

import android.content.ContentUris
import android.content.Context
import android.database.ContentObserver
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import org.dpplayer.android.core.data.db.PrivateVaultDao
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.model.FolderModel
import org.dpplayer.android.core.model.HistoryEntry
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.SortOrder
import org.dpplayer.android.core.model.StorageVolumeModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class LibrarySnapshot(
    val loaded: Boolean = false,
    val videoFolders: List<FolderModel> = emptyList(),
    val audioFolders: List<FolderModel> = emptyList(),
    val allVideos: List<MediaItemModel> = emptyList(),
    val allAudio: List<MediaItemModel> = emptyList(),
) {
    fun findFolder(id: String?): FolderModel? =
        videoFolders.firstOrNull { it.id == id } ?: audioFolders.firstOrNull { it.id == id }

    fun findItem(uri: String): MediaItemModel? =
        allVideos.firstOrNull { it.uri == uri } ?: allAudio.firstOrNull { it.uri == uri }
}

private data class LibraryQuerySettings(
    val sortOrder: SortOrder,
    val sortAscending: Boolean,
    val hideFileExtensions: Boolean,
    val newBadgeDays: Int,
    val showHiddenFolders: Boolean,
    val hideShortVideosSec: Int,
    val hiddenFolderIds: Set<String>,
    val showSrtBadge: Boolean,
)

class MediaLibraryRepository(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val playbackRepo: PlaybackDataRepository,
    private val privateVaultDao: PrivateVaultDao,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val rawVideos = MutableStateFlow<List<MediaItemModel>>(emptyList())
    private val rawAudio = MutableStateFlow<List<MediaItemModel>>(emptyList())
    private val hasScanned = MutableStateFlow(false)

    private val _snapshot = MutableStateFlow(LibrarySnapshot())
    val snapshot: StateFlow<LibrarySnapshot> = _snapshot.asStateFlow()

    private val observerRegistered = AtomicBoolean(false)
    private val scanInFlight = AtomicBoolean(false)
    private val scanPendingAgain = AtomicBoolean(false)
    private var debounceJob: Job? = null

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleRescan()
        }
    }

    init {
        val librarySettingsFlow = settingsRepo.settingsFlow
            .map { s ->
                LibraryQuerySettings(
                    sortOrder = s.sortOrder,
                    sortAscending = s.sortAscending,
                    hideFileExtensions = s.hideFileExtensions,
                    newBadgeDays = s.newBadgeDays,
                    showHiddenFolders = s.showHiddenFolders,
                    hideShortVideosSec = s.hideShortVideosSec,
                    hiddenFolderIds = s.hiddenFolderIds,
                    showSrtBadge = s.showSrtBadge,
                )
            }
            .distinctUntilChanged()

        val hiddenUrisFlow = privateVaultDao.observeHiddenUris()
            .map { it.toSet() }
            .distinctUntilChanged()

        val playedUrisFlow = playbackRepo.observePlayedUris()
            .distinctUntilChanged()

        val lastPlayedFolderFlow = playbackRepo.observeMostRecent()
            .map { it?.folderId }
            .distinctUntilChanged()

        scope.launch {
            combine(
                rawVideos,
                rawAudio,
                hasScanned,
                librarySettingsFlow,
                hiddenUrisFlow,
                playedUrisFlow,
                lastPlayedFolderFlow,
            ) { arr ->
                @Suppress("UNCHECKED_CAST")
                val vids = arr[0] as List<MediaItemModel>
                @Suppress("UNCHECKED_CAST")
                val auds = arr[1] as List<MediaItemModel>
                val scanned = arr[2] as Boolean
                val settings = arr[3] as LibraryQuerySettings
                @Suppress("UNCHECKED_CAST")
                val hiddenUris = arr[4] as Set<String>
                @Suppress("UNCHECKED_CAST")
                val playedUris = arr[5] as Set<String>
                val lastPlayedFolderId = arr[6] as String?

                val filteredVideos = filterAndDecorate(vids, settings, hiddenUris, playedUris, isAudio = false)
                val filteredAudio = filterAndDecorate(auds, settings, hiddenUris, playedUris, isAudio = true)

                val vFolders = groupIntoFolders(filteredVideos, settings, lastPlayedFolderId, isAudio = false)
                val aFolders = groupIntoFolders(filteredAudio, settings, lastPlayedFolderId, isAudio = true)

                LibrarySnapshot(
                    loaded = scanned,
                    videoFolders = vFolders,
                    audioFolders = aFolders,
                    allVideos = sortItems(filteredVideos, settings.sortOrder, settings.sortAscending),
                    allAudio = sortItems(filteredAudio, settings.sortOrder, settings.sortAscending),
                )
            }.collect { snap ->
                _snapshot.value = snap
            }
        }
    }

    // Compare against the unfiltered scan so hiding short videos or sorting a folder
    // never deletes watch progress. A mounted volume or a permission may return later.
    fun availableHistory() = combine(
        playbackRepo.observeHistory(200), rawVideos, rawAudio, hasScanned,
    ) { history, videos, audio, scanned ->
        val candidates = history.mapTo(HashSet()) { it.uri }
        val available = HashSet<String>()
        for (item in videos) if (item.uri in candidates) available.add(item.uri)
        for (item in audio) if (item.uri in candidates) available.add(item.uri)
        playableRecents(history, available) { uri ->
            scanned && runCatching {
                context.contentResolver.query(android.net.Uri.parse(uri), arrayOf("_display_name"), null, null, null)
                    ?.use { it.moveToFirst() } == true
            }.getOrDefault(false)
        }
    }.flowOn(Dispatchers.IO)

    fun startObservingAndScan() {
        if (observerRegistered.compareAndSet(false, true)) {
            runCatching {
                context.contentResolver.registerContentObserver(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    true,
                    observer,
                )
                context.contentResolver.registerContentObserver(
                    MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                    true,
                    observer,
                )
            }
        }
        if (!hasScanned.value) refreshNow()
    }

    fun refreshNow() {
        debounceJob?.cancel()
        scope.launch { performCoalescedScan() }
    }

    private fun scheduleRescan() {
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(500L)
            performCoalescedScan()
        }
    }

    private suspend fun performCoalescedScan() = withContext(Dispatchers.IO) {
        if (!scanInFlight.compareAndSet(false, true)) {
            scanPendingAgain.set(true)
            return@withContext
        }
        try {
            do {
                scanPendingAgain.set(false)
                val vids = runCatching { queryVideos() }.getOrDefault(emptyList())
                val auds = runCatching { queryAudio() }.getOrDefault(emptyList())
                rawVideos.value = vids
                rawAudio.value = auds
                hasScanned.value = true
            } while (scanPendingAgain.get())
        } finally {
            scanInFlight.set(false)
        }
    }

    private fun filterAndDecorate(
        items: List<MediaItemModel>,
        settings: LibraryQuerySettings,
        privateUris: Set<String>,
        playedUris: Set<String>,
        isAudio: Boolean,
    ): List<MediaItemModel> {
        val minDurMs = settings.hideShortVideosSec * 1000L
        val nowSec = System.currentTimeMillis() / 1000L
        val badgeWindowSec = settings.newBadgeDays * 86_400L
        val out = ArrayList<MediaItemModel>(items.size)
        for (item in items) {
            if (item.folderId in settings.hiddenFolderIds) continue
            if (item.uri in privateUris) continue
            if (!settings.showHiddenFolders && item.folderName.startsWith(".")) continue
            if (!isAudio && item.durationMs > 0L && item.durationMs < minDurMs) continue

            val display = if (settings.hideFileExtensions && item.title.contains('.')) {
                item.title.substringBeforeLast('.')
            } else {
                item.title
            }
            val isNewItem = !isAudio &&
                settings.newBadgeDays > 0 &&
                (nowSec - item.dateAddedSec) <= badgeWindowSec &&
                item.uri !in playedUris
            out += item.copy(displayTitle = display, isNew = isNewItem)
        }
        return out
    }

    private fun groupIntoFolders(
        items: List<MediaItemModel>,
        settings: LibraryQuerySettings,
        lastPlayedFolderId: String?,
        isAudio: Boolean,
    ): List<FolderModel> {
        val folders = items.groupBy { it.folderId }.map { (id, list) ->
            val sorted = sortItems(list, settings.sortOrder, settings.sortAscending)
            val first = sorted.first()
            var totalBytes = 0L
            var totalDur = 0L
            var latestSec = 0L
            var newCount = 0
            for (v in sorted) {
                totalBytes += v.sizeBytes
                totalDur += v.durationMs
                if (v.dateAddedSec > latestSec) latestSec = v.dateAddedSec
                if (v.isNew) newCount++
            }
            FolderModel(
                id = id,
                name = first.folderName,
                path = first.relativePath,
                itemCount = sorted.size,
                totalSizeBytes = totalBytes,
                totalDurationMs = totalDur,
                latestAddedSec = latestSec,
                newUnplayedCount = newCount,
                isAudio = isAudio,
                isLastPlayed = id == lastPlayedFolderId,
                items = sorted,
            )
        }
        return sortFolders(folders, settings.sortOrder, settings.sortAscending)
    }

    fun sortItems(items: List<MediaItemModel>, order: SortOrder, asc: Boolean): List<MediaItemModel> {
        val base = when (order) {
            SortOrder.DATE, SortOrder.LAST_PLAYED -> items.sortedByDescending { it.dateAddedSec }
            SortOrder.SIZE -> items.sortedByDescending { it.sizeBytes }
            SortOrder.DURATION -> items.sortedByDescending { it.durationMs }
            SortOrder.NAME -> items.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.displayTitle })
        }
        return if (asc) base else base.reversed()
    }

    fun sortFolders(folders: List<FolderModel>, order: SortOrder, asc: Boolean): List<FolderModel> {
        val base = when (order) {
            SortOrder.DATE, SortOrder.LAST_PLAYED -> folders.sortedByDescending { it.latestAddedSec }
            SortOrder.SIZE -> folders.sortedByDescending { it.totalSizeBytes }
            SortOrder.DURATION -> folders.sortedByDescending { it.totalDurationMs }
            SortOrder.NAME -> folders.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })
        }
        return if (asc) base else base.reversed()
    }

    private fun queryVideos(): List<MediaItemModel> {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else legacyDataCol()
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.DATE_ADDED,
            MediaStore.Video.Media.DATE_MODIFIED,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.BUCKET_ID,
            MediaStore.Video.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Video.Media.MIME_TYPE,
            pathCol,
            legacyDataCol(),
        )
        val out = ArrayList<MediaItemModel>(256)
        val dirSubtitleStems = HashMap<String, Set<String>>()
        val checkSrt = settingsRepo.settingsFlow.value.showSrtBadge

        context.contentResolver.query(collection, projection, null, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val title = c.getString(1) ?: "video"
                val bucket = c.getString(8) ?: "0"
                val relPath = normalizeDir(c.getString(11))
                val fullPath = runCatching { c.getString(12) }.getOrNull()
                if (fullPath != null && fullPath.contains("dp_recycle_bin")) continue

                val hasSub = if (checkSrt && !fullPath.isNullOrBlank()) {
                    hasCachedCompanionSubtitle(fullPath, dirSubtitleStems)
                } else {
                    false
                }
                out += MediaItemModel(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id).toString(),
                    title = title,
                    displayTitle = title,
                    folderId = "v_$bucket",
                    folderName = c.getString(9) ?: "Internal memory",
                    relativePath = relPath,
                    durationMs = c.getLong(2),
                    sizeBytes = c.getLong(3),
                    dateAddedSec = c.getLong(4),
                    dateModifiedSec = c.getLong(5),
                    width = c.getInt(6),
                    height = c.getInt(7),
                    mimeType = c.getString(10) ?: "video/*",
                    isAudio = false,
                    hasExternalSubtitle = hasSub,
                )
            }
        }
        return out
    }

    private fun hasCachedCompanionSubtitle(filePath: String, cache: HashMap<String, Set<String>>): Boolean {
        val lastSlash = filePath.lastIndexOf(File.separatorChar)
        if (lastSlash <= 0) return false
        val parentPath = filePath.substring(0, lastSlash)
        val fileName = filePath.substring(lastSlash + 1)
        val stem = fileName.substringBeforeLast('.', fileName).lowercase()
        val stems = cache.getOrPut(parentPath) {
            runCatching {
                File(parentPath).list()
                    ?.asSequence()
                    ?.filter { name ->
                        val ext = name.substringAfterLast('.', "").lowercase()
                        ext == "srt" || ext == "vtt" || ext == "ass" || ext == "ssa"
                    }
                    ?.map { it.substringBeforeLast('.').lowercase() }
                    ?.toHashSet()
                    ?: emptySet()
            }.getOrDefault(emptySet())
        }
        return stem in stems
    }

    private fun queryAudio(): List<MediaItemModel> {
        val collection = if (Build.VERSION.SDK_INT >= 29) {
            MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        }
        val pathCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.MediaColumns.RELATIVE_PATH else legacyDataCol()
        val bucketCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.BUCKET_ID else MediaStore.Audio.Media.ALBUM_ID
        val bucketNameCol = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.BUCKET_DISPLAY_NAME else MediaStore.Audio.Media.ALBUM
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.SIZE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            bucketCol,
            bucketNameCol,
            MediaStore.Audio.Media.MIME_TYPE,
            pathCol,
            MediaStore.Audio.Media.TITLE,
        )
        val selection = "${MediaStore.Audio.Media.IS_RINGTONE} = 0 AND " +
            "${MediaStore.Audio.Media.IS_NOTIFICATION} = 0 AND " +
            "${MediaStore.Audio.Media.IS_ALARM} = 0"

        val out = ArrayList<MediaItemModel>(128)
        context.contentResolver.query(collection, projection, selection, null, null)?.use { c ->
            while (c.moveToNext()) {
                val id = c.getLong(0)
                val title = c.getString(1) ?: c.getString(12) ?: "audio"
                val relDir = normalizeDir(c.getString(11))
                val bucket = if (Build.VERSION.SDK_INT >= 29) (c.getString(8) ?: "0") else relDir.hashCode().toString()
                val folderName = if (Build.VERSION.SDK_INT >= 29) {
                    c.getString(9) ?: "Music"
                } else {
                    File(relDir).name.ifBlank { "Music" }
                }
                val artist = c.getString(6)?.takeIf { it != "<unknown>" && it.isNotBlank() }
                out += MediaItemModel(
                    id = id,
                    uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString(),
                    title = title,
                    displayTitle = title,
                    folderId = "a_$bucket",
                    folderName = folderName,
                    relativePath = relDir,
                    durationMs = c.getLong(2),
                    sizeBytes = c.getLong(3),
                    dateAddedSec = c.getLong(4),
                    dateModifiedSec = c.getLong(5),
                    mimeType = c.getString(10) ?: "audio/*",
                    isAudio = true,
                    artist = artist,
                    album = c.getString(7)?.takeIf { it != "<unknown>" },
                )
            }
        }
        return out
    }

    fun listStorageVolumes(): List<StorageVolumeModel> {
        val result = ArrayList<StorageVolumeModel>()
        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists()) {
            val stats = statVolume(primary)
            result += StorageVolumeModel(
                id = "primary",
                label = "Phone Storage",
                rootPath = primary.absolutePath,
                usedBytes = stats.first,
                totalBytes = stats.second,
                isRemovable = false,
            )
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val sm = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            sm?.storageVolumes?.forEach { vol ->
                val dir = vol.directory ?: return@forEach
                if (!vol.isPrimary && dir.exists()) {
                    val stats = statVolume(dir)
                    result += StorageVolumeModel(
                        id = vol.uuid ?: dir.absolutePath,
                        label = vol.getDescription(context) ?: "External Storage",
                        rootPath = dir.absolutePath,
                        usedBytes = stats.first,
                        totalBytes = stats.second,
                        isRemovable = vol.isRemovable,
                    )
                }
            }
        }
        return result
    }

    private fun statVolume(dir: File): Pair<Long, Long> = runCatching {
        val sf = StatFs(dir.absolutePath)
        val total = sf.totalBytes
        val avail = sf.availableBytes
        (total - avail).coerceAtLeast(0L) to total
    }.getOrDefault(0L to 0L)

    @Suppress("DEPRECATION")
    private fun legacyDataCol() = MediaStore.MediaColumns.DATA

    private fun normalizeDir(raw: String?): String {
        val r = raw ?: return ""
        return if (Build.VERSION.SDK_INT >= 29) r.trimEnd('/') else (File(r).parent ?: r)
    }
}

internal fun playableRecents(
    history: List<HistoryEntry>,
    indexed: Set<String>,
    documentExists: (String) -> Boolean,
): List<HistoryEntry> = history.asSequence().filter { entry ->
    val uri = entry.uri
    when {
        entry.isNetwork || uri in indexed -> true
        uri.startsWith("content://media/external/video/media/") ||
            uri.startsWith("content://media/external/audio/media/") -> false
        uri.startsWith("file:") -> runCatching { File(java.net.URI(uri)).isFile }.getOrDefault(false)
        uri.startsWith("/") -> File(uri).isFile
        uri.startsWith("content:") -> documentExists(uri)
        else -> true
    }
}.take(50).toList()
