@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.tracks

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.TrackSelectionParameters
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import org.dpplayer.android.core.model.AppSettings
import org.dpplayer.android.core.model.TrackInfo
import java.util.Locale

/**
 * Automatic track scoring, human-friendly codec/channel formatting, and manual selection helpers.
 */
object TrackSelectorHelper {

    fun buildDefaultParameters(
        base: TrackSelectionParameters,
        settings: AppSettings,
    ): TrackSelectionParameters {
        val audioLang = settings.defaultAudioLanguage.ifBlank { "en" }
        val subLang = settings.subtitleDefaultLanguage.ifBlank { "en" }
        return base.buildUpon()
            .setPreferredAudioLanguages(audioLang, "en")
            .setPreferredTextLanguages(subLang, "en")
            .setSelectUndeterminedTextLanguage(true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !settings.autoShowSubtitles)
            .build()
    }

    fun extractTracks(tracks: Tracks, trackType: Int): List<TrackInfo> {
        val out = ArrayList<TrackInfo>()
        var ordinal = 1
        tracks.groups.forEachIndexed { groupIdx, group ->
            if (group.type != trackType) return@forEachIndexed
            for (i in 0 until group.length) {
                if (!group.isTrackSupported(i)) continue
                val fmt = group.getTrackFormat(i)
                val isAudio = trackType == C.TRACK_TYPE_AUDIO
                val fallback = if (isAudio) "Audio track #$ordinal" else "Subtitle #$ordinal"
                out += TrackInfo(
                    key = stableKey(fmt),
                    groupIndex = groupIdx,
                    trackIndex = i,
                    displayName = formatTrackName(fmt, fallback),
                    language = fmt.language?.takeIf { it != "und" && it.isNotBlank() },
                    codec = friendlyCodec(fmt.sampleMimeType, fmt.codecs),
                    isSelected = group.isTrackSelected(i),
                    isDefault = (fmt.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0,
                    isForced = (fmt.selectionFlags and C.SELECTION_FLAG_FORCED) != 0,
                    isAudio = isAudio,
                )
                ordinal++
            }
        }
        return out
    }

    fun selectTrack(player: ExoPlayer, trackType: Int, track: TrackInfo?) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(trackType)
        if (track == null) {
            builder.setTrackTypeDisabled(trackType, true)
        } else {
            val group = player.currentTracks.groups.getOrNull(track.groupIndex)
            if (group != null && group.type == trackType && track.trackIndex in 0 until group.length) {
                builder
                    .setTrackTypeDisabled(trackType, false)
                    .setOverrideForType(TrackSelectionOverride(group.mediaTrackGroup, track.trackIndex))
            }
        }
        player.trackSelectionParameters = builder.build()
    }

    fun setTrackAuto(player: ExoPlayer, trackType: Int, enabled: Boolean = true) {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(trackType)
            .setTrackTypeDisabled(trackType, !enabled)
            .build()
    }

    fun stableKey(f: Format): String =
        f.id ?: "${f.language}|${f.label}|${f.sampleMimeType}|${f.channelCount}"

    fun formatTrackName(f: Format, fallback: String): String {
        val lang = f.language
            ?.takeIf { it != "und" && it.isNotBlank() }
            ?.let { Locale.forLanguageTag(it).getDisplayLanguage(Locale.ENGLISH) }
        val codec = friendlyCodec(f.sampleMimeType, f.codecs)
        val ch = friendlyChannels(f.channelCount)
        val flags = buildList {
            if ((f.selectionFlags and C.SELECTION_FLAG_DEFAULT) != 0) add("default")
            if ((f.selectionFlags and C.SELECTION_FLAG_FORCED) != 0) add("forced")
        }.joinToString(", ").ifEmpty { null }

        return listOfNotNull(
            f.label?.takeIf { it.isNotBlank() },
            lang?.takeIf { it.isNotBlank() },
            codec,
            ch,
            flags?.let { "($it)" },
        ).distinct().joinToString(" · ").ifEmpty { fallback }
    }

    fun friendlyCodec(sampleMimeType: String?, codecs: String?): String? {
        val effective = if (sampleMimeType == "application/x-media3-cues") codecs else sampleMimeType
        return when (effective) {
            "audio/ac3" -> "AC3"
            "audio/eac3", "audio/eac3-joc" -> "E-AC3"
            "audio/vnd.dts", "audio/vnd.dts.hd" -> "DTS"
            "audio/true-hd" -> "TrueHD"
            "audio/mp4a-latm" -> "AAC"
            "audio/mpeg" -> "MP3"
            "audio/opus" -> "Opus"
            "audio/vorbis" -> "Vorbis"
            "audio/flac" -> "FLAC"
            "audio/alac" -> "ALAC"
            "audio/raw" -> "PCM"
            MimeTypes.APPLICATION_SUBRIP -> "SRT"
            MimeTypes.TEXT_VTT -> "VTT"
            MimeTypes.APPLICATION_PGS -> "PGS"
            MimeTypes.TEXT_SSA, "text/x-ass" -> "ASS"
            MimeTypes.APPLICATION_TTML -> "TTML"
            MimeTypes.APPLICATION_TX3G -> "TX3G"
            else -> effective?.substringAfter('/')?.removePrefix("x-")?.uppercase(Locale.US)
        }
    }

    fun friendlyChannels(channelCount: Int): String? = when (channelCount) {
        in Int.MIN_VALUE..0 -> null
        1 -> "mono"
        2 -> "stereo"
        6 -> "5.1"
        8 -> "7.1"
        else -> "${channelCount}ch"
    }

    fun subtitleMimeForFilename(fileName: String): String {
        val n = fileName.lowercase(Locale.US)
        return when {
            n.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            n.endsWith(".ass") || n.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            n.endsWith(".ttml") || n.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            else -> MimeTypes.APPLICATION_SUBRIP
        }
    }
}
