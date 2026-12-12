package org.dpplayer.android.core.media.di

import org.dpplayer.android.core.media.PlaybackBridge
import org.dpplayer.android.core.media.scrub.SeekThumbnailExtractor
import org.dpplayer.android.core.media.workers.MediaTransformScheduler
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

val coreMediaModule = module {
    single { PlaybackBridge() }
    single { SeekThumbnailExtractor(androidContext()) }
    single { MediaTransformScheduler(androidContext()) }
}
