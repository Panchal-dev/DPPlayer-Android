@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.engine

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import org.dpplayer.android.core.model.StereoMode
import java.nio.ByteBuffer

/**
 * Real-time 2-channel PCM audio processor supporting Stereo, Mono, Reverse Stereo, Left Only, and Right Only.
 * Works on both 16-bit integer PCM and 32-bit float PCM pipelines.
 */
class StereoModeProcessor : BaseAudioProcessor() {

    @Volatile
    var mode: StereoMode = StereoMode.STEREO

    private var encoding: Int = C.ENCODING_INVALID

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        encoding = inputAudioFormat.encoding
        val supported = inputAudioFormat.channelCount == 2 &&
            (encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_FLOAT)
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val size = inputBuffer.remaining()
        if (size == 0) return
        val out = replaceOutputBuffer(size)
        val currentMode = mode
        if (currentMode == StereoMode.STEREO) {
            out.put(inputBuffer)
            out.flip()
            return
        }

        if (encoding == C.ENCODING_PCM_16BIT) {
            while (inputBuffer.remaining() >= 4) {
                val l = inputBuffer.short.toInt()
                val r = inputBuffer.short.toInt()
                val (a, b) = mixInt16(l, r, currentMode)
                out.putShort(a.toShort())
                out.putShort(b.toShort())
            }
        } else {
            while (inputBuffer.remaining() >= 8) {
                val l = inputBuffer.float
                val r = inputBuffer.float
                val (a, b) = mixFloat(l, r, currentMode)
                out.putFloat(a)
                out.putFloat(b)
            }
        }
        while (inputBuffer.hasRemaining()) out.put(inputBuffer.get())
        out.flip()
    }

    companion object {
        fun mixInt16(left: Int, right: Int, mode: StereoMode): Pair<Int, Int> = when (mode) {
            StereoMode.STEREO -> left to right
            StereoMode.MONO -> ((left + right) / 2).let { it to it }
            StereoMode.REVERSE -> right to left
            StereoMode.LEFT_ONLY -> left to left
            StereoMode.RIGHT_ONLY -> right to right
        }

        fun mixFloat(left: Float, right: Float, mode: StereoMode): Pair<Float, Float> = when (mode) {
            StereoMode.STEREO -> left to right
            StereoMode.MONO -> ((left + right) * 0.5f).let { it to it }
            StereoMode.REVERSE -> right to left
            StereoMode.LEFT_ONLY -> left to left
            StereoMode.RIGHT_ONLY -> right to right
        }
    }
}
