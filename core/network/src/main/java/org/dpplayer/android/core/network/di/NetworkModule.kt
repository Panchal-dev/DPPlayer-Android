package org.dpplayer.android.core.network.di

import org.dpplayer.android.core.network.NetworkBrowserRepository
import org.dpplayer.android.core.network.ftp.FtpBrowserClient
import org.dpplayer.android.core.network.proxy.LanStreamProxy
import org.dpplayer.android.core.network.smb.SmbBrowserClient
import org.dpplayer.android.core.network.webdav.WebDavBrowserClient
import org.dpplayer.android.core.network.subtitles.OnlineSubtitleClient
import org.dpplayer.android.core.network.youtube.YouTubeExtractor
import org.koin.android.ext.koin.androidContext
import okhttp3.OkHttpClient
import org.koin.dsl.module
import java.util.concurrent.TimeUnit

val coreNetworkModule = module {
    single {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .followRedirects(true)
            .build()
    }
    single { YouTubeExtractor(get()) }
    single { SmbBrowserClient() }
    single { FtpBrowserClient() }
    single { WebDavBrowserClient(get()) }
    single { LanStreamProxy(get(), get(), get()) }
    single { OnlineSubtitleClient(androidContext(), get()) }
    single {
        NetworkBrowserRepository(
            youTube = get(),
            smbClient = get(),
            ftpClient = get(),
            webDavClient = get(),
            streamProxy = get(),
            subtitleClient = get(),
        )
    }
}
