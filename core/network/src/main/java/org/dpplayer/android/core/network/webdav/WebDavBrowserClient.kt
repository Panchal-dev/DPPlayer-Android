package org.dpplayer.android.core.network.webdav

import android.util.Xml
import org.dpplayer.android.core.model.NetworkConnection
import org.dpplayer.android.core.model.RemoteMediaNode
import org.dpplayer.android.core.network.util.MediaFileFilter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.xmlpull.v1.XmlPullParser
import java.io.OutputStream
import java.io.StringReader
import java.net.URLDecoder

/**
 * WebDAV HTTP/HTTPS client powered by OkHttp PROPFIND + Android XmlPullParser (zero extra XML deps).
 * Supports Basic Authentication and Range-based media streaming.
 */
class WebDavBrowserClient(private val httpClient: OkHttpClient) {

    suspend fun listDirectory(
        conn: NetworkConnection,
        relativeDir: String = "",
    ): List<RemoteMediaNode> = withContext(Dispatchers.IO) {
        val targetUrl = buildUrl(conn, relativeDir).let { if (it.endsWith("/")) it else "$it/" }
        val propfindXml = "<?xml version=\"1.0\" encoding=\"utf-8\"?>" +
            "<d:propfind xmlns:d=\"DAV:\">" +
            "<d:prop><d:displayname/><d:getcontentlength/><d:resourcetype/></d:prop>" +
            "</d:propfind>"

        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .method("PROPFIND", propfindXml.toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
        applyAuth(reqBuilder, conn)

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 207) {
                throw IllegalStateException("WebDAV error HTTP ${resp.code}: ${resp.message}")
            }
            val xmlBody = resp.body?.string().orEmpty()
            parsePropfind(xmlBody, conn, relativeDir)
        }
    }

    fun getFileSize(conn: NetworkConnection, relativePath: String): Long {
        val url = buildUrl(conn, relativePath)
        val reqBuilder = Request.Builder().url(url).head()
        applyAuth(reqBuilder, conn)
        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            return resp.header("Content-Length")?.toLongOrNull() ?: 0L
        }
    }

    fun streamRange(
        conn: NetworkConnection,
        relativePath: String,
        startOffset: Long,
        endInclusive: Long,
        output: OutputStream,
    ) {
        val url = buildUrl(conn, relativePath)
        val reqBuilder = Request.Builder().url(url).get()
        if (endInclusive >= startOffset) {
            reqBuilder.header("Range", "bytes=$startOffset-$endInclusive")
        }
        applyAuth(reqBuilder, conn)

        httpClient.newCall(reqBuilder.build()).execute().use { resp ->
            val body = resp.body ?: return
            body.byteStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        }
    }

    fun buildUrl(conn: NetworkConnection, relativePath: String): String {
        val scheme = if (conn.useTls || conn.port == 443) "https" else "http"
        val hostClean = conn.host.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
        val portSuffix = if ((scheme == "http" && conn.port == 80) || (scheme == "https" && conn.port == 443) || conn.port <= 0) {
            ""
        } else {
            ":${conn.port}"
        }
        val path = listOf(conn.shareOrPath.trim('/'), relativePath.trim('/'))
            .filter { it.isNotEmpty() }
            .joinToString("/")
        return if (path.isEmpty()) "$scheme://$hostClean$portSuffix/" else "$scheme://$hostClean$portSuffix/$path"
    }

    private fun applyAuth(builder: Request.Builder, conn: NetworkConnection) {
        if (conn.username.isNotBlank()) {
            builder.header("Authorization", Credentials.basic(conn.username, conn.password))
        }
    }

    private fun parsePropfind(
        xml: String,
        conn: NetworkConnection,
        currentRelDir: String,
    ): List<RemoteMediaNode> {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, true)
        parser.setInput(StringReader(xml))

        val nodes = ArrayList<RemoteMediaNode>()
        var inResponse = false
        var href = ""
        var displayName = ""
        var contentLength = 0L
        var isCollection = false
        var currentTag = ""

        val basePrefix = listOf(conn.shareOrPath.trim('/'), currentRelDir.trim('/'))
            .filter { it.isNotEmpty() }
            .joinToString("/")

        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> {
                    val tag = parser.name.lowercase()
                    currentTag = tag
                    if (tag == "response") {
                        inResponse = true
                        href = ""
                        displayName = ""
                        contentLength = 0L
                        isCollection = false
                    } else if (inResponse && tag == "collection") {
                        isCollection = true
                    }
                }
                XmlPullParser.TEXT -> {
                    if (inResponse) {
                        val txt = parser.text.orEmpty().trim()
                        when (currentTag) {
                            "href" -> if (txt.isNotEmpty()) href = txt
                            "displayname" -> if (txt.isNotEmpty()) displayName = txt
                            "getcontentlength" -> contentLength = txt.toLongOrNull() ?: contentLength
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase()
                    if (tag == "response" && inResponse) {
                        inResponse = false
                        val decodedPath = runCatching { URLDecoder.decode(href, "UTF-8") }.getOrDefault(href)
                        val trimmed = decodedPath.substringAfter("://").let {
                            if (decodedPath.contains("://")) it.substringAfter('/', "") else decodedPath
                        }.trim('/')

                        // Skip the queried directory itself
                        if (trimmed != basePrefix && trimmed.isNotEmpty()) {
                            val name = displayName.ifBlank { trimmed.substringAfterLast('/') }
                            val relChild = if (currentRelDir.trim('/').isEmpty()) name else "${currentRelDir.trim('/')}/$name"
                            if (isCollection || MediaFileFilter.isPlayableMedia(name)) {
                                nodes += RemoteMediaNode(
                                    name = name,
                                    path = relChild,
                                    streamUrl = buildUrl(conn, relChild),
                                    isDirectory = isCollection,
                                    sizeBytes = if (isCollection) 0L else contentLength,
                                    mimeType = if (isCollection) "" else MediaFileFilter.guessMimeType(name),
                                )
                            }
                        }
                    }
                    currentTag = ""
                }
            }
            event = parser.next()
        }
        return nodes.sortedWith(compareByDescending<RemoteMediaNode> { it.isDirectory }.thenBy(String.CASE_INSENSITIVE_ORDER) { it.name })
    }
}
