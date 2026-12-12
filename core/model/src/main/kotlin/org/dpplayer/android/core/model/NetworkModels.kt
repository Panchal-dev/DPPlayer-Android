package org.dpplayer.android.core.model

import kotlinx.serialization.Serializable

@Serializable
enum class NetworkProtocol(val label: String, val defaultPort: Int) {
    SMB("SMB (Windows / NAS)", 445),
    FTP("FTP / FTPS", 21),
    WEBDAV("WebDAV (HTTP/HTTPS)", 443),
}

@Serializable
data class NetworkConnection(
    val id: Long = 0L,
    val name: String,
    val protocol: NetworkProtocol,
    val host: String,
    val port: Int = protocol.defaultPort,
    val shareOrPath: String = "",
    val username: String = "",
    val password: String = "",
    val useTls: Boolean = false,
)

@Serializable
data class RemoteMediaNode(
    val name: String,
    val path: String,
    val streamUrl: String,
    val isDirectory: Boolean,
    val sizeBytes: Long = 0L,
    val lastModifiedMs: Long = 0L,
    val mimeType: String = "",
)

@Serializable
data class YouTubeStreamOption(
    val label: String,
    val height: Int, // 0 = audio only, 1 = live HLS
    val fps: Int = 30,
    val videoUrl: String? = null,
    val audioUrl: String? = null,
    val hlsUrl: String? = null,
    val note: String = "",
)

@Serializable
data class OnlineSubtitleHit(
    val id: String,
    val fileName: String,
    val languageName: String,
    val languageCode: String,
    val format: String = "srt",
    val downloadCount: Int = 0,
    val downloadUrl: String,
)

@Serializable
data class YouTubeVideoInfo(
    val canonicalUrl: String,
    val title: String,
    val author: String = "",
    val durationSec: Long = 0L,
    val thumbnailUrl: String? = null,
    val isLive: Boolean = false,
    val options: List<YouTubeStreamOption>,
    val extractedAtMs: Long = 0L,
)
