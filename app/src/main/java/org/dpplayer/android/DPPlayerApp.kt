package org.dpplayer.android

import android.app.Application
import android.content.ComponentCallbacks2
import org.dpplayer.android.core.data.di.coreDataModule
import org.dpplayer.android.core.data.logging.AppErrorLogger
import org.dpplayer.android.core.data.thumbs.ThumbnailEngine
import org.dpplayer.android.core.media.di.coreMediaModule
import org.dpplayer.android.core.media.scrub.SeekThumbnailExtractor
import org.dpplayer.android.core.network.di.coreNetworkModule
import org.dpplayer.android.feature.library.di.featureLibraryModule
import org.dpplayer.android.feature.player.di.featurePlayerModule
import org.dpplayer.android.feature.playlists.di.featurePlaylistsModule
import org.dpplayer.android.feature.settings.di.featureSettingsModule
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.GlobalContext
import org.koin.core.context.startKoin

class DPPlayerApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppErrorLogger.init(this)
        startKoin {
            androidContext(this@DPPlayerApp)
            modules(
                coreDataModule,
                coreNetworkModule,
                coreMediaModule,
                featureLibraryModule,
                featurePlayerModule,
                featureSettingsModule,
                featurePlaylistsModule,
            )
        }
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN || level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            val aggressive = level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
            runCatching {
                val koin = GlobalContext.getOrNull() ?: return
                koin.get<ThumbnailEngine>().trimMemory(aggressive = aggressive)
                if (aggressive) {
                    koin.get<SeekThumbnailExtractor>().trimMemory()
                }
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        runCatching {
            val koin = GlobalContext.getOrNull() ?: return
            koin.get<ThumbnailEngine>().trimMemory(aggressive = true)
            koin.get<SeekThumbnailExtractor>().trimMemory()
        }
    }
}
