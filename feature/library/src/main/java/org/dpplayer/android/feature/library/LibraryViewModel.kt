package org.dpplayer.android.feature.library

import android.content.IntentSender
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.dpplayer.android.core.data.files.FileOpResult
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.files.FileOperationsManager
import org.dpplayer.android.core.data.media.LibrarySnapshot
import org.dpplayer.android.core.data.media.MediaLibraryRepository
import org.dpplayer.android.core.data.privacy.PrivacyVaultManager
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.media.workers.MediaTransformScheduler
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.FolderModel
import org.dpplayer.android.core.model.HistoryEntry
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.MediaProperties
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.PlaylistModel
import org.dpplayer.android.core.model.RemoteMediaNode
import org.dpplayer.android.core.model.SortOrder
import org.dpplayer.android.core.model.StorageVolumeModel
import org.dpplayer.android.core.model.TrashItemModel
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import org.dpplayer.android.core.network.NetworkBrowserRepository
import org.dpplayer.android.core.network.youtube.YouTubeExtractionException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class LibraryTab(val index: Int, val label: String) {
    LOCAL(0, "Local"),
    MUSIC(1, "Music"),
    RECENTS(2, "Recents"),
    NETWORK(3, "Network"),
    ;

    companion object {
        fun fromIndex(idx: Int): LibraryTab = entries.firstOrNull { it.index == idx } ?: LOCAL
    }
}

sealed interface ActiveLibraryDialog {
    data class VideoActions(val item: MediaItemModel, val isFavourite: Boolean) : ActiveLibraryDialog
    data class DeleteConfirm(val items: List<MediaItemModel>, val label: String, val isFolder: Boolean) : ActiveLibraryDialog
    data class Rename(val item: MediaItemModel) : ActiveLibraryDialog
    data class Properties(val props: MediaProperties) : ActiveLibraryDialog
    data class MoveCopy(val items: List<MediaItemModel>, val move: Boolean, val volumes: List<StorageVolumeModel>) : ActiveLibraryDialog
    data class AddToPlaylist(val items: List<MediaItemModel>) : ActiveLibraryDialog
    data class QuickCut(val item: MediaItemModel) : ActiveLibraryDialog
    data class YouTubeQualityPicker(val info: YouTubeVideoInfo, val selectedIndex: Int) : ActiveLibraryDialog
    data class AddNetworkServer(val editing: NetworkConnection? = null) : ActiveLibraryDialog
}

data class LanBrowserState(
    val connection: NetworkConnection? = null,
    val currentPath: String = "",
    val nodes: List<RemoteMediaNode> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

data class LibraryUiState(
    val settings: AppSettings = AppSettings(),
    val library: LibrarySnapshot = LibrarySnapshot(),
    val history: List<HistoryEntry> = emptyList(),
    val playlists: List<PlaylistModel> = emptyList(),
    val recycleBin: List<TrashItemModel> = emptyList(),
    val networkConnections: List<NetworkConnection> = emptyList(),
    val recentStreams: List<Pair<String, String>> = emptyList(),
    val activeTab: LibraryTab = LibraryTab.LOCAL,
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val selectedFolderIds: Set<String> = emptySet(),
    val selectedItemUris: Set<String> = emptySet(),
    val activeDialog: ActiveLibraryDialog? = null,
    val extractingYouTube: Boolean = false,
    val lanBrowser: LanBrowserState = LanBrowserState(),
) {
    val hasFolderSelection: Boolean get() = selectedFolderIds.isNotEmpty()
    val hasItemSelection: Boolean get() = selectedItemUris.isNotEmpty()
    val mostRecentHistory: HistoryEntry? get() = history.firstOrNull()
}

sealed interface LibraryUiEvent {
    data class Toast(val message: String) : LibraryUiEvent
    data class RequestConsent(val intentSender: IntentSender, val retryAction: () -> Unit) : LibraryUiEvent
    data class LaunchDirectStream(val url: String, val title: String, val isAudio: Boolean) : LibraryUiEvent
    data class LaunchYouTubeStream(val info: YouTubeVideoInfo, val option: YouTubeStreamOption) : LibraryUiEvent
}

object LibraryPathHelper {
    fun parentPath(path: String): String {
        val norm = path.replace('\\', '/').trim('/')
        if (norm.isEmpty() || !norm.contains('/')) return ""
        return norm.substringBeforeLast('/')
    }

    fun toggleSelection(current: Set<String>, key: String): Set<String> =
        if (key in current) current - key else current + key

    fun toggleSelectAll(current: Set<String>, allKeys: List<String>): Set<String> =
        if (allKeys.isNotEmpty() && current.size == allKeys.size) emptySet() else allKeys.toSet()
}

class LibraryViewModel(
    private val settingsRepo: SettingsRepository,
    private val libraryRepo: MediaLibraryRepository,
    private val playbackRepo: PlaybackDataRepository,
    private val fileOps: FileOperationsManager,
    private val privacyVault: PrivacyVaultManager,
    private val networkRepo: NetworkBrowserRepository,
    private val transformScheduler: MediaTransformScheduler,
) : ViewModel() {

    private val searchActive = MutableStateFlow(false)
    private val searchQuery = MutableStateFlow("")
    private val selectedFolderIds = MutableStateFlow<Set<String>>(emptySet())
    private val selectedItemUris = MutableStateFlow<Set<String>>(emptySet())
    private val activeDialog = MutableStateFlow<ActiveLibraryDialog?>(null)
    private val extractingYouTube = MutableStateFlow(false)
    private val lanBrowser = MutableStateFlow(LanBrowserState())
    private val activeTabOverride = MutableStateFlow<LibraryTab?>(null)
    private val optimisticRemovedUris = MutableStateFlow<Set<String>>(emptySet())

    private val _events = MutableSharedFlow<LibraryUiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<LibraryUiEvent> = _events.asSharedFlow()

    private val coreDataFlow = combine(
        settingsRepo.settingsFlow,
        libraryRepo.snapshot,
        libraryRepo.availableHistory(),
        playbackRepo.observePlaylists(),
        fileOps.observeRecycleBin(),
    ) { settings, snap, hist, pls, trash ->
        CoreBundle(settings, snap, hist, pls, trash)
    }

    private val networkDataFlow = combine(
        playbackRepo.observeNetworkConnections(),
        playbackRepo.observeRecentStreams(),
        lanBrowser,
        extractingYouTube,
    ) { conns, recents, browser, ytBusy ->
        NetworkBundle(conns, recents, browser, ytBusy)
    }

    private val localUiControlFlow = combine(
        searchActive,
        searchQuery,
        selectedFolderIds,
        selectedItemUris,
        activeDialog,
    ) { sAct, sQ, fSel, iSel, dlg ->
        ControlBundle(sAct, sQ, fSel, iSel, dlg)
    }

    val uiState: StateFlow<LibraryUiState> = combine(
        coreDataFlow,
        networkDataFlow,
        localUiControlFlow,
        activeTabOverride,
        optimisticRemovedUris,
    ) { core, net, ctrl, tabOverride, hiddenSet ->
        val effectiveSnap = if (hiddenSet.isEmpty()) core.snapshot else applyOptimisticRemovals(core.snapshot, hiddenSet)
        val effectiveHistory = if (hiddenSet.isEmpty()) core.history else core.history.filter { it.uri !in hiddenSet }
        LibraryUiState(
            settings = core.settings,
            library = effectiveSnap,
            history = effectiveHistory,
            playlists = core.playlists,
            recycleBin = core.trash,
            networkConnections = net.connections,
            recentStreams = net.recentStreams,
            activeTab = tabOverride ?: LibraryTab.fromIndex(core.settings.lastTabIndex),
            searchActive = ctrl.searchActive,
            searchQuery = ctrl.searchQuery,
            selectedFolderIds = ctrl.selectedFolderIds,
            selectedItemUris = ctrl.selectedItemUris,
            activeDialog = ctrl.activeDialog,
            extractingYouTube = net.ytBusy,
            lanBrowser = net.browser,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = LibraryUiState(),
    )

    init {
        viewModelScope.launch {
            playbackRepo.ensureFavouritesPlaylist()
            fileOps.purgeExpiredRecycleBin()
        }
    }

    fun onPermissionGranted() {
        libraryRepo.startObservingAndScan()
    }

    fun refreshLibrary() = libraryRepo.refreshNow()

    fun markItemOpened(item: MediaItemModel) {
        if (!item.isNew) return
        viewModelScope.launch {
            playbackRepo.markItemSeen(
                uri = item.uri,
                title = item.displayTitle,
                folderId = item.folderId.ifBlank { null },
                durationMs = item.durationMs,
                sizeBytes = item.sizeBytes,
                isAudio = item.isAudio,
            )
        }
    }

    // -------------------- Tabs, Search & View/Sort --------------------

    fun selectTab(tab: LibraryTab) {
        activeTabOverride.value = tab
        clearSelections()
        if (searchActive.value) {
            searchActive.value = false
            searchQuery.value = ""
        }
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepo.update { it.copy(lastTabIndex = tab.index) }
        }
    }

    fun toggleSearch() {
        val next = !searchActive.value
        searchActive.value = next
        if (!next) searchQuery.value = ""
    }

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun setViewAllVideos(allVideos: Boolean) {
        clearSelections()
        viewModelScope.launch { settingsRepo.update { it.copy(viewAllVideos = allVideos) } }
    }

    fun setGridView(grid: Boolean) {
        viewModelScope.launch { settingsRepo.update { it.copy(gridView = grid) } }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { settingsRepo.update { it.copy(sortOrder = order) } }
    }

    fun toggleSortAscending() {
        viewModelScope.launch { settingsRepo.update { it.copy(sortAscending = !it.sortAscending) } }
    }

    // -------------------- Multi-Select --------------------

    fun toggleFolderSelection(folderId: String) {
        selectedFolderIds.value = LibraryPathHelper.toggleSelection(selectedFolderIds.value, folderId)
    }

    fun toggleSelectAllFolders(folders: List<FolderModel>) {
        selectedFolderIds.value = LibraryPathHelper.toggleSelectAll(selectedFolderIds.value, folders.map { it.id })
    }

    fun toggleItemSelection(uri: String) {
        selectedItemUris.value = LibraryPathHelper.toggleSelection(selectedItemUris.value, uri)
    }

    fun toggleSelectAllItems(items: List<MediaItemModel>) {
        selectedItemUris.value = LibraryPathHelper.toggleSelectAll(selectedItemUris.value, items.map { it.uri })
    }

    fun clearSelections() {
        selectedFolderIds.value = emptySet()
        selectedItemUris.value = emptySet()
    }

    fun resolveSelectedFolderItems(folders: List<FolderModel>): List<MediaItemModel> =
        folders.filter { it.id in selectedFolderIds.value }.flatMap { it.items }

    fun resolveSelectedItems(pool: List<MediaItemModel>): List<MediaItemModel> =
        pool.filter { it.uri in selectedItemUris.value }

    // -------------------- Dialog Triggers --------------------

    fun dismissDialog() {
        activeDialog.value = null
    }

    fun openVideoActionSheet(item: MediaItemModel) {
        viewModelScope.launch {
            val fav = uiState.value.playlists.firstOrNull { it.isSystemFavourites } != null &&
                runCatching { playbackRepo.checkIsFavourite(item.uri) }.getOrDefault(false)
            activeDialog.value = ActiveLibraryDialog.VideoActions(item, fav)
        }
    }

    fun openPropertiesForItem(item: MediaItemModel) {
        activeDialog.value = ActiveLibraryDialog.Properties(fileOps.propertiesForItem(item))
    }

    fun openPropertiesForFolders(folders: List<FolderModel>) {
        if (folders.isEmpty()) return
        val props = if (folders.size == 1) {
            fileOps.propertiesForFolder(folders.first())
        } else {
            MediaProperties(
                title = "${folders.size} Folders Selected",
                path = folders.joinToString("\n") { it.path.ifBlank { it.name } },
                sizeBytes = folders.sumOf { it.totalSizeBytes },
                durationMs = folders.sumOf { it.totalDurationMs },
                dateModifiedSec = folders.maxOfOrNull { it.latestAddedSec } ?: 0L,
                itemCount = folders.sumOf { it.itemCount },
                isFolder = true,
            )
        }
        activeDialog.value = ActiveLibraryDialog.Properties(props)
    }

    fun openRenameDialog(item: MediaItemModel) {
        activeDialog.value = ActiveLibraryDialog.Rename(item)
    }

    fun openMoveCopyPicker(items: List<MediaItemModel>, move: Boolean) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            val vols = withContext(Dispatchers.IO) { libraryRepo.listStorageVolumes() }
            activeDialog.value = ActiveLibraryDialog.MoveCopy(items, move, vols)
        }
    }

    fun openDeleteDialog(items: List<MediaItemModel>, label: String, isFolder: Boolean = false) {
        if (items.isEmpty()) return
        activeDialog.value = ActiveLibraryDialog.DeleteConfirm(items, label, isFolder)
    }

    fun openAddToPlaylistDialog(items: List<MediaItemModel>) {
        if (items.isEmpty()) return
        activeDialog.value = ActiveLibraryDialog.AddToPlaylist(items)
    }

    fun openQuickCutDialog(item: MediaItemModel) {
        activeDialog.value = ActiveLibraryDialog.QuickCut(item)
    }

    fun openAddNetworkServerDialog(editing: NetworkConnection? = null) {
        activeDialog.value = ActiveLibraryDialog.AddNetworkServer(editing)
    }

    // -------------------- File & Library Actions --------------------

    fun confirmRename(item: MediaItemModel, newBaseName: String) {
        activeDialog.value = null
        viewModelScope.launch {
            handleFileOp(fileOps.renameItem(item, newBaseName)) {
                confirmRename(item, newBaseName)
            }
            clearSelections()
        }
    }

    fun confirmTransfer(items: List<MediaItemModel>, targetDirPath: String, move: Boolean) {
        activeDialog.value = null
        viewModelScope.launch {
            handleFileOp(fileOps.transferItems(items, targetDirPath, move)) {
                confirmTransfer(items, targetDirPath, move)
            }
            clearSelections()
        }
    }

    fun createSubfolder(parentPath: String, name: String): Result<String> =
        fileOps.createSubfolder(parentPath, name).map { it.absolutePath }

    fun confirmMoveToRecycleBin(items: List<MediaItemModel>) {
        activeDialog.value = null
        clearSelections()
        val uris = items.map { it.uri }.toSet()
        optimisticRemovedUris.value = optimisticRemovedUris.value + uris
        val days = uiState.value.settings.recycleBinDays
        viewModelScope.launch {
            val res = fileOps.moveToRecycleBin(items, days)
            if (res !is FileOpResult.Success) {
                // Restore immediately if failed OR awaiting OS consent (prevents ghost-hidden items if user taps DENY)
                optimisticRemovedUris.value = optimisticRemovedUris.value - uris
            }
            handleFileOp(res) { confirmMoveToRecycleBin(items) }
            if (res is FileOpResult.Success) {
                awaitSnapshotRemovalThenClear(uris)
            }
        }
    }

    fun confirmPermanentDelete(items: List<MediaItemModel>) {
        activeDialog.value = null
        clearSelections()
        val uris = items.map { it.uri }.toSet()
        optimisticRemovedUris.value = optimisticRemovedUris.value + uris
        viewModelScope.launch {
            val res = fileOps.permanentlyDeleteItems(items)
            if (res !is FileOpResult.Success) {
                optimisticRemovedUris.value = optimisticRemovedUris.value - uris
            }
            handleFileOp(res) { confirmPermanentDelete(items) }
            if (res is FileOpResult.Success) {
                awaitSnapshotRemovalThenClear(uris)
            }
        }
    }

    private suspend fun awaitSnapshotRemovalThenClear(uris: Set<String>) {
        withTimeoutOrNull(4_000L) {
            libraryRepo.snapshot.first { snap ->
                snap.allVideos.none { it.uri in uris } && snap.allAudio.none { it.uri in uris }
            }
        }
        optimisticRemovedUris.value = optimisticRemovedUris.value - uris
    }

    private fun applyOptimisticRemovals(snap: LibrarySnapshot, removed: Set<String>): LibrarySnapshot {
        fun trimFolders(fs: List<FolderModel>): List<FolderModel> = fs.mapNotNull { f ->
            val kept = f.items.filter { it.uri !in removed }
            if (kept.isEmpty()) null else f.copy(itemCount = kept.size, items = kept)
        }
        return snap.copy(
            videoFolders = trimFolders(snap.videoFolders),
            audioFolders = trimFolders(snap.audioFolders),
            allVideos = snap.allVideos.filter { it.uri !in removed },
            allAudio = snap.allAudio.filter { it.uri !in removed },
        )
    }

    fun restoreTrashItem(trashId: Long) {
        viewModelScope.launch {
            handleFileOp(fileOps.restoreFromRecycleBin(trashId)) {}
        }
    }

    fun deleteTrashItemForever(trashId: Long) {
        viewModelScope.launch {
            fileOps.deleteFromRecycleBin(trashId)
            emitToast("Deleted permanently from Recycle Bin")
        }
    }

    fun emptyRecycleBin() {
        viewModelScope.launch {
            fileOps.emptyRecycleBin()
            emitToast("Recycle Bin emptied")
        }
    }

    fun toggleFavourite(item: MediaItemModel) {
        viewModelScope.launch {
            val added = playbackRepo.toggleFavourite(item.uri)
            emitToast(if (added) "Added to Favourites" else "Removed from Favourites")
            if (activeDialog.value is ActiveLibraryDialog.VideoActions) {
                activeDialog.value = ActiveLibraryDialog.VideoActions(item, added)
            }
        }
    }

    fun addItemsToPlaylist(playlistId: Long, playlistName: String, items: List<MediaItemModel>) {
        activeDialog.value = null
        viewModelScope.launch {
            items.forEach { playbackRepo.addToPlaylist(playlistId, it.uri) }
            emitToast("Added ${items.size} item(s) to $playlistName")
            clearSelections()
        }
    }

    fun createPlaylistAndAdd(name: String, items: List<MediaItemModel>) {
        activeDialog.value = null
        viewModelScope.launch {
            val id = playbackRepo.createPlaylist(name)
            if (id > 0L) {
                items.forEach { playbackRepo.addToPlaylist(id, it.uri) }
                emitToast("Created \"$name\" and added ${items.size} item(s)")
            } else {
                emitToast("Could not create playlist")
            }
            clearSelections()
        }
    }

    fun lockItemsInPrivacyVault(items: List<MediaItemModel>) {
        activeDialog.value = null
        if (items.isEmpty()) return
        viewModelScope.launch {
            privacyVault.lockItems(items)
            emitToast("Locked ${items.size} item(s) in Private Folder")
            clearSelections()
        }
    }

    fun hideFolders(folderIds: Set<String>) {
        if (folderIds.isEmpty()) return
        viewModelScope.launch {
            settingsRepo.update { it.copy(hiddenFolderIds = it.hiddenFolderIds + folderIds) }
            emitToast("Hidden ${folderIds.size} folder(s). Unhide anytime in Settings > List.")
            clearSelections()
        }
    }

    fun removeFromHistory(uri: String) {
        viewModelScope.launch {
            playbackRepo.removeFromHistory(uri)
            emitToast("Removed from history")
        }
    }

    fun convertToAudio(item: MediaItemModel) {
        activeDialog.value = null
        transformScheduler.enqueueExtractAudio(item.uri, item.title)
        emitToast("Extracting audio in background -> Music/DP Player Audio")
    }

    fun startQuickCut(item: MediaItemModel, startMs: Long, endMs: Long) {
        activeDialog.value = null
        transformScheduler.enqueueCut(item.uri, item.title, startMs, endMs)
        emitToast("Trimming video in background -> Movies/My Cropped and Trimmed Videos")
    }

    // -------------------- Network: Direct URL, YouTube & SMB/FTP/WebDAV --------------------

    fun submitNetworkUrl(rawUrl: String) {
        val url = rawUrl.trim()
        if (!networkRepo.isSupportedDirectUrl(url)) {
            emitToast("Enter a valid http://, https://, or rtsp:// link")
            return
        }
        if (networkRepo.isYouTubeUrl(url)) {
            extractYouTubeAndPickQuality(url)
        } else {
            viewModelScope.launch {
                playbackRepo.recordRecentStream(url, url.substringAfterLast('/').ifBlank { url })
                _events.emit(LibraryUiEvent.LaunchDirectStream(url, url.substringAfterLast('/').ifBlank { "Network Stream" }, false))
            }
        }
    }

    private fun extractYouTubeAndPickQuality(url: String) {
        extractingYouTube.value = true
        viewModelScope.launch {
            val res = runCatching { networkRepo.extractYouTube(url) }
            extractingYouTube.value = false
            res.onSuccess { info ->
                val prefOpt = networkRepo.pickYouTubeOption(info, uiState.value.settings.youtubeDefaultQuality)
                val idx = info.options.indexOf(prefOpt).coerceAtLeast(0)
                activeDialog.value = ActiveLibraryDialog.YouTubeQualityPicker(info, idx)
            }.onFailure { err ->
                AppErrorLogger.logError("YouTube", "Extract failed for $url", err)
                val msg = (err as? YouTubeExtractionException)?.userMessage
                    ?: "Could not load YouTube link. Try again."
                emitToast(msg)
            }
        }
    }

    fun confirmYouTubeQuality(info: YouTubeVideoInfo, optionIndex: Int) {
        activeDialog.value = null
        val chosen = info.options.getOrElse(optionIndex) { info.options.first() }
        val newPrefHeight = when {
            chosen.height == 0 -> -1
            optionIndex == 0 -> 0
            else -> chosen.height
        }
        viewModelScope.launch {
            settingsRepo.update { it.copy(youtubeDefaultQuality = newPrefHeight) }
            playbackRepo.recordRecentStream(info.canonicalUrl, info.title)
            _events.emit(LibraryUiEvent.LaunchYouTubeStream(info, chosen))
        }
    }

    fun deleteRecentStream(url: String) {
        viewModelScope.launch { playbackRepo.deleteRecentStream(url) }
    }

    fun saveNetworkConnection(conn: NetworkConnection) {
        activeDialog.value = null
        viewModelScope.launch {
            playbackRepo.saveNetworkConnection(conn)
            emitToast("Saved ${conn.name.ifBlank { conn.host }}")
        }
    }

    fun deleteNetworkConnection(id: Long) {
        viewModelScope.launch {
            playbackRepo.deleteNetworkConnection(id)
            emitToast("Removed connection")
        }
    }

    fun openNetworkConnection(conn: NetworkConnection, relativePath: String = "") {
        lanBrowser.value = LanBrowserState(connection = conn, currentPath = relativePath, loading = true)
        viewModelScope.launch {
            val res = runCatching { networkRepo.listRemoteDirectory(conn, relativePath) }
            res.onSuccess { nodes ->
                lanBrowser.value = LanBrowserState(
                    connection = conn,
                    currentPath = relativePath,
                    nodes = nodes,
                    loading = false,
                )
            }.onFailure { err ->
                AppErrorLogger.logError("LanBrowser", "Failed listing ${conn.protocol}://${conn.host}/$relativePath", err)
                lanBrowser.value = LanBrowserState(
                    connection = conn,
                    currentPath = relativePath,
                    nodes = emptyList(),
                    loading = false,
                    error = err.message ?: "Could not connect to ${conn.host}",
                )
            }
        }
    }

    fun navigateLanUp() {
        val state = lanBrowser.value
        val conn = state.connection ?: return
        if (state.currentPath.isBlank()) {
            lanBrowser.value = LanBrowserState()
        } else {
            openNetworkConnection(conn, LibraryPathHelper.parentPath(state.currentPath))
        }
    }

    fun closeLanBrowser() {
        lanBrowser.value = LanBrowserState()
    }

    fun playRemoteNode(conn: NetworkConnection, node: RemoteMediaNode) {
        if (node.isDirectory) {
            openNetworkConnection(conn, node.path)
            return
        }
        val localProxyUrl = networkRepo.preparePlayableLanUrl(conn, node)
        val isAudio = node.mimeType.startsWith("audio/")
        viewModelScope.launch {
            _events.emit(LibraryUiEvent.LaunchDirectStream(localProxyUrl, node.name, isAudio))
        }
    }

    // -------------------- Internal helpers --------------------

    private suspend fun PlaybackDataRepository.checkIsFavourite(uri: String): Boolean {
        ensureFavouritesPlaylist()
        return observeIsFavourite(uri).firstOrNull() == true
    }

    private fun handleFileOp(result: FileOpResult, retry: () -> Unit) {
        when (result) {
            is FileOpResult.Success -> emitToast(result.message)
            is FileOpResult.Failure -> {
                AppErrorLogger.logError("LibraryFileOp", result.reason)
                emitToast(result.reason)
            }
            is FileOpResult.NeedsUserConsent -> {
                if (result.isDeleteConsent) {
                    // Android OS already deletes the file when user taps ALLOW; only run cleanup (never re-delete!)
                    _events.tryEmit(
                        LibraryUiEvent.RequestConsent(result.intentSender) {
                            viewModelScope.launch {
                                fileOps.finalizeDeletedUris(result.affectedUris)
                                emitToast("Deleted ${result.affectedUris.size} item(s)")
                            }
                        }
                    )
                } else {
                    _events.tryEmit(LibraryUiEvent.RequestConsent(result.intentSender, retry))
                }
            }
        }
    }

    private fun emitToast(msg: String) {
        _events.tryEmit(LibraryUiEvent.Toast(msg))
    }

    private data class CoreBundle(
        val settings: AppSettings,
        val snapshot: LibrarySnapshot,
        val history: List<HistoryEntry>,
        val playlists: List<PlaylistModel>,
        val trash: List<TrashItemModel>,
    )

    private data class NetworkBundle(
        val connections: List<NetworkConnection>,
        val recentStreams: List<Pair<String, String>>,
        val browser: LanBrowserState,
        val ytBusy: Boolean,
    )

    private data class ControlBundle(
        val searchActive: Boolean,
        val searchQuery: String,
        val selectedFolderIds: Set<String>,
        val selectedItemUris: Set<String>,
        val activeDialog: ActiveLibraryDialog?,
    )
}
