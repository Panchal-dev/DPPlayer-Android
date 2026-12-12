package org.dpplayer.android.feature.player.di

import org.dpplayer.android.feature.player.PlayerViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featurePlayerModule = module {
    viewModel {
        PlayerViewModel(
            bridge = get(),
            settingsRepo = get(),
            playbackRepo = get(),
            seekExtractor = get(),
            transformScheduler = get(),
            networkRepo = get(),
        )
    }
}
