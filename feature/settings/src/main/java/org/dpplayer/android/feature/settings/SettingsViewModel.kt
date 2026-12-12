package org.dpplayer.android.feature.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.dpplayer.android.core.data.files.FileOperationsManager
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.media.MediaLibraryRepository
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.data.thumbs.ThumbnailEngine
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.LongPressSpeedSteps
import org.dpplayer.android.core.model.PlayerAction
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val searchQuery: String = "",
    val searchHits: List<SettingsSearchEntry> = emptyList(),
    val recycleBinCount: Int = 0,
    val playlistsCount: Int = 0,
    val errorLogSizeBytes: Long = 0L,
)

sealed interface SettingsEvent {
    data class Toast(val message: String) : SettingsEvent
    data class ReadyToExportBackup(val json: String) : SettingsEvent
    data class ReadyToExportErrorLogs(val report: String) : SettingsEvent
}

class SettingsViewModel(
    private val settingsRepo: SettingsRepository,
    private val playbackRepo: PlaybackDataRepository,
    private val libraryRepo: MediaLibraryRepository,
    private val fileOps: FileOperationsManager,
    private val thumbEngine: ThumbnailEngine,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val logRefreshTick = MutableStateFlow(0)
    private val _events = MutableSharedFlow<SettingsEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<SettingsEvent> = _events.asSharedFlow()

    val uiState: StateFlow<SettingsUiState> = combine(
        settingsRepo.settingsFlow,
        searchQuery,
        fileOps.observeRecycleBin(),
        playbackRepo.observePlaylists(),
        logRefreshTick,
    ) { settings, q, trash, playlists, _ ->
        SettingsUiState(
            settings = settings,
            searchQuery = q,
            searchHits = SettingsSearchIndex.search(q),
            recycleBinCount = trash.size,
            playlistsCount = playlists.size,
            errorLogSizeBytes = AppErrorLogger.getLogSizeBytes(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(),
    )

    fun updateSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings) {
        viewModelScope.launch { settingsRepo.update(transform) }
    }

    fun resetLongPressSpeed() {
        updateSettings { it.copy(rememberedLongPressSpeed = LongPressSpeedSteps.DEFAULT) }
        emitToast("Long-press speed reset to 2.0x")
    }

    fun unhideAllFolders() {
        viewModelScope.launch {
            settingsRepo.update { it.copy(hiddenFolderIds = emptySet()) }
            libraryRepo.refreshNow()
            emitToast("All hidden folders are visible again")
        }
    }

    fun toggleShortcut(action: PlayerAction, enabled: Boolean) {
        updateSettings { s ->
            val next = if (enabled) s.visibleShortcuts + action.key else s.visibleShortcuts - action.key
            s.copy(visibleShortcuts = next)
        }
    }

    fun moveShortcutUp(action: PlayerAction) {
        updateSettings { s ->
            s.copy(shortcutOrder = ShortcutOrderHelper.moveUp(s.shortcutOrder, action.key))
        }
    }

    fun moveShortcutDown(action: PlayerAction) {
        updateSettings { s ->
            s.copy(shortcutOrder = ShortcutOrderHelper.moveDown(s.shortcutOrder, action.key))
        }
    }

    fun resetShortcutDefaults() {
        updateSettings {
            it.copy(
                visibleShortcuts = PlayerAction.DEFAULT_VISIBLE_KEYS,
                shortcutOrder = PlayerAction.DEFAULT_ORDER_KEYS,
            )
        }
        emitToast("Player shortcuts reset to DP Player defaults")
    }

    fun clearWatchHistory() {
        viewModelScope.launch {
            playbackRepo.clearAllHistory()
            emitToast("Watch history and resume positions cleared")
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            thumbEngine.clearCache()
            emitToast("Thumbnail cache cleared")
        }
    }

    fun requestBackupExport() {
        viewModelScope.launch {
            val json = settingsRepo.exportBackupJson()
            _events.emit(SettingsEvent.ReadyToExportBackup(json))
        }
    }

    fun importBackupJson(rawJson: String) {
        viewModelScope.launch {
            val res = settingsRepo.importBackupJson(rawJson)
            if (res.isSuccess) emitToast("Settings restored successfully")
            else emitToast("Invalid DP Player settings backup file")
        }
    }

    fun requestExportErrorLogs(context: android.content.Context) {
        viewModelScope.launch {
            val report = AppErrorLogger.buildExportReport(context)
            _events.emit(SettingsEvent.ReadyToExportErrorLogs(report))
        }
    }

    fun clearErrorLogs() {
        AppErrorLogger.clearLogs()
        logRefreshTick.value++
        emitToast("Error & crash logs cleared")
    }

    fun resetAllSettings() {
        viewModelScope.launch {
            settingsRepo.resetAll()
            emitToast("All settings reset to defaults")
        }
    }

    private fun emitToast(msg: String) {
        _events.tryEmit(SettingsEvent.Toast(msg))
    }
}
