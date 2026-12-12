package org.dpplayer.android.feature.settings.di

import org.dpplayer.android.feature.settings.PrivacyVaultViewModel
import org.dpplayer.android.feature.settings.SettingsViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val featureSettingsModule = module {
    viewModel {
        SettingsViewModel(
            settingsRepo = get(),
            playbackRepo = get(),
            libraryRepo = get(),
            fileOps = get(),
            thumbEngine = get(),
        )
    }
    viewModel {
        PrivacyVaultViewModel(
            vaultManager = get(),
            settingsRepo = get(),
        )
    }
}
