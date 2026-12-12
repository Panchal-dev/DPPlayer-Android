package org.dpplayer.android.feature.playlists

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import org.dpplayer.android.core.data.media.MediaLibraryRepository
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.core.model.PlaylistModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class PlaylistsUiState(
    val playlists: List<PlaylistModel> = emptyList(),
    val openPlaylist: PlaylistModel? = null,
    val openPlaylistItems: List<MediaItemModel> = emptyList(),
)

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistsViewModel(
    private val playbackRepo: PlaybackDataRepository,
    private val libraryRepo: MediaLibraryRepository,
) : ViewModel() {

    private val openPlaylistId = MutableStateFlow<Long?>(null)

    private val openPlaylistUris = openPlaylistId.flatMapLatest { id ->
        if (id == null) flowOf(emptyList()) else playbackRepo.observePlaylistUris(id)
    }

    val uiState: StateFlow<PlaylistsUiState> = combine(
        playbackRepo.observePlaylists(),
        openPlaylistId,
        openPlaylistUris,
        libraryRepo.snapshot,
    ) { playlists, openId, uris, snap ->
        val activePl = playlists.firstOrNull { it.id == openId }
        val resolved = uris.map { u ->
            snap.findItem(u) ?: MediaItemModel(
                uri = u,
                title = Uri.parse(u).lastPathSegment ?: u,
                displayTitle = Uri.parse(u).lastPathSegment ?: u,
            )
        }
        PlaylistsUiState(
            playlists = playlists,
            openPlaylist = activePl,
            openPlaylistItems = resolved,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PlaylistsUiState(),
    )

    init {
        viewModelScope.launch { playbackRepo.ensureFavouritesPlaylist() }
    }

    fun openFavourites() {
        viewModelScope.launch {
            val id = playbackRepo.ensureFavouritesPlaylist()
            openPlaylistId.value = id
        }
    }

    fun openPlaylist(playlistId: Long) {
        openPlaylistId.value = playlistId
    }

    fun closePlaylist() {
        openPlaylistId.value = null
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch { playbackRepo.createPlaylist(name) }
    }

    fun renamePlaylist(id: Long, newName: String) {
        viewModelScope.launch { playbackRepo.renamePlaylist(id, newName) }
    }

    fun deletePlaylist(id: Long) {
        viewModelScope.launch {
            if (openPlaylistId.value == id) openPlaylistId.value = null
            playbackRepo.deletePlaylist(id)
        }
    }

    fun removeFromOpenPlaylist(uri: String) {
        val id = openPlaylistId.value ?: return
        viewModelScope.launch { playbackRepo.removeFromPlaylist(id, uri) }
    }
}
