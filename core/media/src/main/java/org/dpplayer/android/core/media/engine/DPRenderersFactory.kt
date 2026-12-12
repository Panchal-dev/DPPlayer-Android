@file:Suppress("DEPRECATION")
@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.engine

import android.content.Context
import android.os.Handler
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.audio.AudioRendererEventListener
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.video.VideoRendererEventListener
import org.dpplayer.android.core.model.DecoderModeOption
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory

/**
 * Custom Media3 + nextlib FFmpeg RenderersFactory:
 *  - Audio: FFmpeg decoder prioritized first when [swAudioFirst] is enabled so AC3, E-AC3, DTS,
 *    TrueHD, FLAC, ALAC, Opus, and Vorbis play smoothly on every Android phone.
 *  - Video: Hardware MediaCodec first, with automatic FFmpeg fallback for HEVC 10-bit, AV1 (dav1d), MPEG-2.
 *  - AudioSink: Wraps [StereoModeProcessor] and [OffsetAudioSink] for live Stereo mode & A/V sync.
 */
class DPRenderersFactory(
    context: Context,
    private val swAudioFirst: Boolean,
    private val stereoProcessor: StereoModeProcessor,
    private val audioOffsetMs: () -> Long,
) : NextRenderersFactory(context) {

    override fun buildAudioRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        audioSink: AudioSink,
        eventHandler: Handler,
        eventListener: AudioRendererEventListener,
        out: ArrayList<Renderer>,
    ) {
        val mode = if (swAudioFirst) EXTENSION_RENDERER_MODE_PREFER else EXTENSION_RENDERER_MODE_ON
        super.buildAudioRenderers(
            context,
            mode,
            mediaCodecSelector,
            enableDecoderFallback,
            audioSink,
            eventHandler,
            eventListener,
            out,
        )
    }

    override fun buildVideoRenderers(
        context: Context,
        extensionRendererMode: Int,
        mediaCodecSelector: MediaCodecSelector,
        enableDecoderFallback: Boolean,
        eventHandler: Handler,
        eventListener: VideoRendererEventListener,
        allowedVideoJoiningTimeMs: Long,
        out: ArrayList<Renderer>,
    ) {
        super.buildVideoRenderers(
            context,
            EXTENSION_RENDERER_MODE_ON,
            mediaCodecSelector,
            enableDecoderFallback,
            eventHandler,
            eventListener,
            allowedVideoJoiningTimeMs,
            out,
        )
    }

    override fun buildAudioSink(
        context: Context,
        enableFloatOutput: Boolean,
        enableAudioTrackPlaybackParams: Boolean,
    ): AudioSink {
        val base = DefaultAudioSink.Builder(context)
            .setEnableFloatOutput(enableFloatOutput)
            .setEnableAudioTrackPlaybackParams(enableAudioTrackPlaybackParams)
            .setAudioProcessorChain(DefaultAudioSink.DefaultAudioProcessorChain(stereoProcessor))
            .build()
        return OffsetAudioSink(base, audioOffsetMs)
    }
}

object DecoderModeMapper {
    fun toNextlib(option: DecoderModeOption): DecoderMode = when (option) {
        DecoderModeOption.HW -> DecoderMode.HARDWARE
        DecoderModeOption.HW_PLUS -> DecoderMode.AUTO
        DecoderModeOption.SW -> DecoderMode.FFMPEG
    }

    fun badgeLabel(mode: DecoderMode?): String = when (mode) {
        DecoderMode.HARDWARE -> "HW"
        DecoderMode.SOFTWARE -> "HW+"
        DecoderMode.FFMPEG -> "SW"
        DecoderMode.AUTO, null -> "HW+"
    }
}
