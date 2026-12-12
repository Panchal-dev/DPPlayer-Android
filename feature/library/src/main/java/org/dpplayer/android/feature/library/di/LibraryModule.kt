package org.dpplayer.android.feature.library.di

import org.dpplayer.android.feature.library.LibraryViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureLibraryModule = module {
    viewModel {
        LibraryViewModel(
            settingsRepo = get(),
            libraryRepo = get(),
            playbackRepo = get(),
            fileOps = get(),
            privacyVault = get(),
            networkRepo = get(),
            transformScheduler = get(),
        )
    }
}
