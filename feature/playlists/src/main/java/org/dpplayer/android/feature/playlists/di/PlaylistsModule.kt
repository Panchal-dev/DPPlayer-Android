package org.dpplayer.android.feature.playlists.di

import org.dpplayer.android.feature.playlists.PlaylistsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featurePlaylistsModule = module {
    viewModel {
        PlaylistsViewModel(
            playbackRepo = get(),
            libraryRepo = get(),
        )
    }
}
