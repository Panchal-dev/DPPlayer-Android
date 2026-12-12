package org.dpplayer.android.core.data.di

import org.dpplayer.android.core.data.db.DPDatabase
import org.dpplayer.android.core.data.files.FileOperationsManager
import org.dpplayer.android.core.data.media.MediaLibraryRepository
import org.dpplayer.android.core.data.privacy.PrivacyVaultManager
import org.dpplayer.android.core.data.repository.PlaybackDataRepository
import org.dpplayer.android.core.data.settings.SettingsRepository
import org.dpplayer.android.core.data.thumbs.ThumbnailEngine
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreDataModule = module {
    single { DPDatabase.create(androidContext()) }
    single { get<DPDatabase>().historyDao() }
    single { get<DPDatabase>().fileStateDao() }
    single { get<DPDatabase>().bookmarkDao() }
    single { get<DPDatabase>().playlistDao() }
    single { get<DPDatabase>().audioFxDao() }
    single { get<DPDatabase>().trashDao() }
    single { get<DPDatabase>().privateVaultDao() }
    single { get<DPDatabase>().networkDao() }

    single { SettingsRepository(androidContext()) }
    single {
        PlaybackDataRepository(
            historyDao = get(),
            fileStateDao = get(),
            bookmarkDao = get(),
            playlistDao = get(),
            audioFxDao = get(),
            networkDao = get(),
        )
    }
    single {
        MediaLibraryRepository(
            context = androidContext(),
            settingsRepo = get(),
            playbackRepo = get(),
            privateVaultDao = get(),
        )
    }
    single {
        FileOperationsManager(
            context = androidContext(),
            trashDao = get(),
            playbackRepo = get(),
            libraryRepo = get(),
        )
    }
    single {
        PrivacyVaultManager(
            context = androidContext(),
            settingsRepo = get(),
            privateVaultDao = get(),
        )
    }
    single { ThumbnailEngine(androidContext()) }
}
