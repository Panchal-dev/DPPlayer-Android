package org.dpplayer.android.core.network.youtube

import android.util.Log
import org.dpplayer.android.core.model.YouTubeStreamOption
import org.dpplayer.android.core.model.YouTubeVideoInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.concurrent.ConcurrentHashMap

class YouTubeExtractionException(
    val userMessage: String,
    cause: Throwable? = null,
) : Exception(userMessage, cause)

/**
 * Isolated YouTube stream extractor powered by NewPipeExtractor v0.26.5.
 * Supports youtube.com/watch, youtu.be, shorts, live, and music.youtube.com links.
 * Produces adaptive video+audio pairs (up to 4K/1080p60), progressive fallbacks, HLS live, and Audio-Only.
 */
class YouTubeExtractor(private val httpClient: OkHttpClient) {

    private val cache = ConcurrentHashMap<String, YouTubeVideoInfo>()

    @Volatile
    private var initialized = false

    private inner class OkHttpNewPipeDownloader : Downloader() {
        override fun execute(request: Request): Response {
            val body = request.dataToSend()
            val reqBuilder = okhttp3.Request.Builder()
                .url(request.url())
                .method(
                    request.httpMethod(),
                    when {
                        body != null -> body.toRequestBody()
                        request.httpMethod() == "POST" -> ByteArray(0).toRequestBody()
                        else -> null
                    },
                )
                .header("User-Agent", DEFAULT_USER_AGENT)

            for ((headerName, values) in request.headers()) {
                reqBuilder.removeHeader(headerName)
                values.forEach { reqBuilder.addHeader(headerName, it) }
            }

            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (resp.code == 429) {
                    throw ReCaptchaException("YouTube requested captcha verification (HTTP 429)", request.url())
                }
                return Response(
                    resp.code,
                    resp.message,
                    resp.headers.toMultimap(),
                    resp.body?.string().orEmpty(),
                    resp.request.url.toString(),
                )
            }
        }
    }

    private fun ensureInitialized() {
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    NewPipe.init(OkHttpNewPipeDownloader(), Localization("en", "IN"))
                    initialized = true
                }
            }
        }
    }

    suspend fun extract(rawUrl: String, forceRefresh: Boolean = false): YouTubeVideoInfo = withContext(Dispatchers.IO) {
        val canonical = normalizeUrl(rawUrl)
        val now = System.currentTimeMillis()
        if (!forceRefresh) {
            cache[canonical]?.takeIf { now - it.extractedAtMs < CACHE_TTL_MS }?.let { return@withContext it }
        }

        ensureInitialized()

        val streamInfo = try {
            StreamInfo.getInfo(canonical)
        } catch (t: Throwable) {
            Log.w(TAG, "YouTube extraction failed for $canonical: $t")
            throw YouTubeExtractionException(mapFriendlyError(t), t)
        }

        val options = buildStreamOptions(streamInfo)
        if (options.isEmpty()) {
            throw YouTubeExtractionException("No playable video or audio stream was found for this link.")
        }

        val info = YouTubeVideoInfo(
            canonicalUrl = canonical,
            title = streamInfo.name?.ifBlank { "YouTube Video" } ?: "YouTube Video",
            author = streamInfo.uploaderName.orEmpty(),
            durationSec = streamInfo.duration.coerceAtLeast(0L),
            thumbnailUrl = streamInfo.thumbnails.maxByOrNull { it.width }?.url,
            isLive = streamInfo.streamType == StreamType.LIVE_STREAM ||
                streamInfo.streamType == StreamType.AUDIO_LIVE_STREAM,
            options = options,
            extractedAtMs = now,
        )
        cache[canonical] = info
        info
    }

    private fun buildStreamOptions(si: StreamInfo): List<YouTubeStreamOption> {
        val out = ArrayList<YouTubeStreamOption>()
        val isLive = si.streamType == StreamType.LIVE_STREAM || si.streamType == StreamType.AUDIO_LIVE_STREAM
        if (isLive && !si.hlsUrl.isNullOrBlank()) {
            out += YouTubeStreamOption(
                label = "Live (Auto Quality)",
                height = 1,
                hlsUrl = si.hlsUrl,
                note = "HLS Live",
            )
            return out
        }

        val audioStreams = si.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank() }
            .filter { it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL }

        val bestM4a = audioStreams.filter { it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
        val bestAudio = bestM4a ?: audioStreams.maxByOrNull { it.averageBitrate }

        val progressive = si.videoStreams.filter {
            !it.isVideoOnly() && it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank()
        }
        val videoOnly = si.videoOnlyStreams.filter {
            it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && !it.content.isNullOrBlank()
        }

        val byHeight = LinkedHashMap<Int, YouTubeStreamOption>()

        fun parseHeight(v: VideoStream): Int =
            if (v.height > 0) v.height
            else Regex("\\d+").find(v.getResolution().orEmpty())?.value?.toIntOrNull() ?: 0

        fun qualityRank(v: VideoStream): Int {
            val mp4Bonus = if (v.format == MediaFormat.MPEG_4) 1000 else 0
            val avcBonus = if (v.codec.orEmpty().startsWith("avc")) 150 else 0
            return mp4Bonus + avcBonus + (v.bitrate / 100_000) + (v.fps / 10)
        }

        if (bestAudio != null) {
            videoOnly.groupBy { parseHeight(it) }.forEach { (h, group) ->
                if (h <= 0) return@forEach
                val chosen = group.maxByOrNull { qualityRank(it) } ?: return@forEach
                val fpsTag = if (chosen.fps > 30) "${chosen.fps}" else ""
                byHeight[h] = YouTubeStreamOption(
                    label = "${h}p$fpsTag",
                    height = h,
                    fps = chosen.fps.coerceAtLeast(30),
                    videoUrl = chosen.content,
                    audioUrl = bestAudio.content,
                    note = "${chosen.format?.name ?: "MP4"} + ${bestAudio.format?.name ?: "M4A"}",
                )
            }
        }

        progressive.forEach { v ->
            val h = parseHeight(v)
            if (h > 0 && !byHeight.containsKey(h)) {
                byHeight[h] = YouTubeStreamOption(
                    label = "${h}p",
                    height = h,
                    fps = v.fps.coerceAtLeast(30),
                    videoUrl = v.content,
                    note = "Single stream ${v.format?.name ?: ""}".trim(),
                )
            }
        }

        out += byHeight.values.sortedByDescending { it.height }

        if (bestAudio != null) {
            out += YouTubeStreamOption(
                label = "Audio only (${bestAudio.averageBitrate} kbps)",
                height = 0,
                audioUrl = bestAudio.content,
                note = "${bestAudio.format?.name ?: "Audio"} ${bestAudio.averageBitrate} kbps",
            )
        }
        return out
    }

    fun pickPreferredOption(info: YouTubeVideoInfo, preferredHeight: Int): YouTubeStreamOption {
        if (preferredHeight < 0) {
            return info.options.firstOrNull { it.height == 0 } ?: info.options.first()
        }
        val videoOptions = info.options.filter { it.height > 0 }.ifEmpty { return info.options.first() }
        if (preferredHeight == 0) return videoOptions.first()
        return videoOptions.firstOrNull { it.height <= preferredHeight } ?: videoOptions.last()
    }

    fun userAgentFor(streamUrl: String?): String = try {
        ensureInitialized()
        when {
            streamUrl == null -> DEFAULT_USER_AGENT
            streamUrl.contains("c=IOS") -> YoutubeParsingHelper.getIosUserAgent(null)
            streamUrl.contains("c=ANDROID") -> YoutubeParsingHelper.getAndroidUserAgent(null)
            streamUrl.contains("c=VISIONOS") -> YoutubeParsingHelper.getVisionOsUserAgent(null)
            else -> DEFAULT_USER_AGENT
        }
    } catch (_: Throwable) {
        DEFAULT_USER_AGENT
    }

    private fun mapFriendlyError(t: Throwable): String {
        val m = t.toString()
        return when {
            m.contains("SignInConfirmNotBot") || m.contains("not a bot") ->
                "YouTube asked this network to verify it is not a bot. Try switching to mobile data or retry later."
            m.contains("AgeRestricted") ->
                "This video is age-restricted and requires signing in."
            m.contains("PrivateContent") ->
                "This YouTube video is private."
            m.contains("GeographicRestriction") ->
                "This video is not available in your region."
            m.contains("Paid") || m.contains("YoutubeMusicPremium") ->
                "This video requires a paid YouTube membership."
            m.contains("ContentNotAvailable") || m.contains("NotSupported") ->
                "This YouTube video is unavailable."
            m.contains("UnknownHost") || m.contains("SocketTimeout") || m.contains("ConnectException") ->
                "Could not reach YouTube. Check your internet connection."
            else ->
                "Could not read YouTube link (${t.javaClass.simpleName}). YouTube changes frequently; an extractor update may be needed."
        }
    }

    companion object {
        private const val TAG = "DPPlayer"
        private const val CACHE_TTL_MS = 25L * 60_000L
        const val DEFAULT_USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; rv:128.0) Gecko/20100101 Firefox/128.0"
        private val VIDEO_ID_REGEX = Regex("(?:youtu\\.be/|/shorts/|/live/|/embed/|[?&]v=)([A-Za-z0-9_-]{11})")

        fun isYouTubeUrl(raw: String): Boolean {
            val u = raw.trim().lowercase()
            if (!u.startsWith("http://") && !u.startsWith("https://")) return false
            val host = u.substringAfter("://")
                .substringBefore('/')
                .substringBefore('?')
                .removePrefix("www.")
                .removePrefix("m.")
            return host == "youtube.com" ||
                host == "youtu.be" ||
                host == "music.youtube.com" ||
                host == "youtube-nocookie.com" ||
                host.endsWith(".youtube.com")
        }

        fun normalizeUrl(raw: String): String {
            val u = raw.trim()
            val id = VIDEO_ID_REGEX.find(u)?.groupValues?.getOrNull(1)
            return if (id != null) "https://www.youtube.com/watch?v=$id" else u
        }

        fun isDirectStreamUrl(raw: String): Boolean {
            val u = raw.trim().lowercase()
            return u.startsWith("http://") || u.startsWith("https://") || u.startsWith("rtsp://")
        }
    }
}
