package org.dpplayer.android.core.network.subtitles

import android.content.Context
import android.net.Uri
import org.dpplayer.android.core.model.OnlineSubtitleHit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.net.URLEncoder
import java.util.Locale
import java.util.zip.GZIPInputStream

/**
 * Lightweight in-player Online Subtitles client (OpenSubtitles REST API).
 * Cleans messy release filenames automatically, searches by language, and downloads/gunzips .srt to cache.
 */
class OnlineSubtitleClient(
    private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun search(rawQuery: String, languageCode: String = "eng"): List<OnlineSubtitleHit> =
        withContext(Dispatchers.IO) {
            val cleaned = cleanQueryTitle(rawQuery)
            if (cleaned.isBlank()) return@withContext emptyList()
            val encoded = URLEncoder.encode(cleaned, "UTF-8").replace("+", "%20")
            val langPart = if (languageCode.isBlank() || languageCode == "all") "" else "/sublanguageid-$languageCode"
            val url = "https://rest.opensubtitles.org/search/query-$encoded$langPart"

            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "TemporaryUserAgent")
                .header("X-User-Agent", "TemporaryUserAgent")
                .header("Accept", "application/json")
                .build()

            httpClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IllegalStateException("Subtitle search returned HTTP ${resp.code}")
                }
                val body = resp.body?.string().orEmpty()
                val arr = runCatching { json.parseToJsonElement(body) as? JsonArray }.getOrNull()
                    ?: return@withContext emptyList()

                val out = ArrayList<OnlineSubtitleHit>()
                for (el in arr) {
                    val obj = el as? JsonObject ?: continue
                    val dl = obj["SubDownloadLink"]?.jsonPrimitive?.contentOrNull.orEmpty()
                    if (dl.isBlank()) continue
                    val fileName = obj["SubFileName"]?.jsonPrimitive?.contentOrNull
                        ?: obj["MovieReleaseName"]?.jsonPrimitive?.contentOrNull
                        ?: "subtitle.srt"
                    val langName = obj["LanguageName"]?.jsonPrimitive?.contentOrNull ?: "English"
                    val langId = obj["SubLanguageID"]?.jsonPrimitive?.contentOrNull ?: languageCode
                    val fmt = obj["SubFormat"]?.jsonPrimitive?.contentOrNull ?: "srt"
                    val dlCount = obj["SubDownloadsCnt"]?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                        ?: obj["SubDownloadsCnt"]?.jsonPrimitive?.intOrNull
                        ?: 0
                    val id = obj["IDSubtitleFile"]?.jsonPrimitive?.contentOrNull ?: dl.hashCode().toString()
                    out += OnlineSubtitleHit(
                        id = id,
                        fileName = fileName,
                        languageName = langName,
                        languageCode = langId,
                        format = fmt,
                        downloadCount = dlCount,
                        downloadUrl = dl,
                    )
                }
                out.sortedByDescending { it.downloadCount }.take(25)
            }
        }

    suspend fun downloadToCache(hit: OnlineSubtitleHit): Uri = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "dp_online_subs").apply { mkdirs() }
        val safeName = hit.fileName.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(80)
        val ext = hit.format.lowercase(Locale.US).ifBlank { "srt" }
        val finalName = if (safeName.lowercase(Locale.US).endsWith(".$ext")) safeName else "$safeName.$ext"
        val outFile = File(dir, "${hit.id}_$finalName")

        val req = Request.Builder()
            .url(hit.downloadUrl)
            .header("User-Agent", "TemporaryUserAgent")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IllegalStateException("Download failed (HTTP ${resp.code})")
            val rawBytes = resp.body?.bytes() ?: throw IllegalStateException("Empty subtitle response")
            val isGzip = hit.downloadUrl.endsWith(".gz", ignoreCase = true) ||
                (rawBytes.size >= 2 && rawBytes[0] == 0x1f.toByte() && rawBytes[1] == 0x8b.toByte())

            FileOutputStream(outFile).use { out ->
                if (isGzip) {
                    GZIPInputStream(rawBytes.inputStream()).use { gz -> gz.copyTo(out) }
                } else {
                    out.write(rawBytes)
                }
            }
        }
        Uri.fromFile(outFile)
    }

    companion object {
        private val TAG_NOISE = Regex(
            "(?i)\\b(2160p|1080p|720p|480p|360p|4k|uhd|hdr10?|bluray|brrip|web-?dl|webrip|hdrip|dvdrip|x264|x265|h\\.?264|h\\.?265|hevc|av1|10bit|aac|ac3|eac3|dts|ddp5\\.?1|dual\\s*audio|hindi|dubbed|esub|msub|yify|rarbg|psa)\\b"
        )
        private val BRACKETS = Regex("\\[[^\\]]*]|\\([^)]*\\)")

        /** Strips brackets, file extensions, resolution/codec tags so OpenSubtitles finds exact movie/show hits. */
        fun cleanQueryTitle(raw: String): String {
            var s = raw.trim()
            if (s.contains('.')) {
                val ext = s.substringAfterLast('.').lowercase(Locale.US)
                if (ext in setOf("mp4", "mkv", "avi", "mov", "webm", "m4v", "ts", "flv", "3gp")) {
                    s = s.substringBeforeLast('.')
                }
            }
            s = BRACKETS.replace(s, " ")
            s = s.replace('.', ' ').replace('_', ' ').replace('-', ' ')
            s = TAG_NOISE.replace(s, " ")
            return s.replace(Regex("\\s+"), " ").trim()
        }
    }
}
