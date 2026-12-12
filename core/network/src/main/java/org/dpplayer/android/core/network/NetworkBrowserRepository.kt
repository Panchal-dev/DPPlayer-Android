package org.dpplayer.android.core.network

import android.net.Uri
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.OnlineSubtitleHit
import org.dpplayer.android.core.network.subtitles.OnlineSubtitleClient
import org.dpplayer.android.core.model.NetworkProtocol
import org.dpplayer.android.core.model.RemoteMediaNode
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import org.dpplayer.android.core.network.ftp.FtpBrowserClient
import org.dpplayer.android.core.network.proxy.LanStreamProxy
import org.dpplayer.android.core.network.smb.SmbBrowserClient
import org.dpplayer.android.core.network.webdav.WebDavBrowserClient
import org.dpplayer.android.core.network.youtube.YouTubeExtractor

/**
 * Single clean facade for all network media features:
 *  - YouTube extraction & quality resolution
 *  - SMB2/3, FTP/FTPS, and WebDAV LAN browsing
 *  - Local Range proxy playback URI creation for LAN files
 */
class NetworkBrowserRepository(
    val youTube: YouTubeExtractor,
    private val smbClient: SmbBrowserClient,
    private val ftpClient: FtpBrowserClient,
    private val webDavClient: WebDavBrowserClient,
    private val streamProxy: LanStreamProxy,
    private val subtitleClient: OnlineSubtitleClient,
) {
    fun isYouTubeUrl(url: String): Boolean = YouTubeExtractor.isYouTubeUrl(url)

    fun isSupportedDirectUrl(url: String): Boolean = YouTubeExtractor.isDirectStreamUrl(url)

    suspend fun extractYouTube(url: String, forceRefresh: Boolean = false): YouTubeVideoInfo =
        youTube.extract(url, forceRefresh)

    fun pickYouTubeOption(info: YouTubeVideoInfo, preferredHeight: Int): YouTubeStreamOption =
        youTube.pickPreferredOption(info, preferredHeight)

    fun userAgentForYouTube(url: String?): String = youTube.userAgentFor(url)

    suspend fun listRemoteDirectory(
        connection: NetworkConnection,
        relativeDir: String = "",
    ): List<RemoteMediaNode> = when (connection.protocol) {
        NetworkProtocol.SMB -> smbClient.listDirectory(connection, relativeDir)
        NetworkProtocol.FTP -> ftpClient.listDirectory(connection, relativeDir)
        NetworkProtocol.WEBDAV -> webDavClient.listDirectory(connection, relativeDir)
    }

    /** Tests connectivity to a newly added SMB / FTP / WebDAV server. */
    suspend fun testConnection(connection: NetworkConnection): Result<Int> = runCatching {
        listRemoteDirectory(connection, "").size
    }

    suspend fun searchOnlineSubtitles(query: String, languageCode: String = "eng"): List<OnlineSubtitleHit> =
        subtitleClient.search(query, languageCode)

    suspend fun downloadOnlineSubtitle(hit: OnlineSubtitleHit): Uri =
        subtitleClient.downloadToCache(hit)

    /** Creates a seekable local HTTP loopback stream URL for any LAN file. */
    fun preparePlayableLanUrl(connection: NetworkConnection, node: RemoteMediaNode): String =
        streamProxy.registerStream(
            connection = connection,
            remotePath = node.path,
            fileName = node.name,
            knownSizeBytes = node.sizeBytes,
        )
}
