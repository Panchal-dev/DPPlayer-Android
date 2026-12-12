@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.engine

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink

/**
 * Shifts the audio-driven playback clock by [offsetMsProvider] so audio can be nudged
 * earlier or later relative to video (-5.00s to +5.00s) in real time without restarting playback.
 */
class OffsetAudioSink(
    delegate: AudioSink,
    private val offsetMsProvider: () -> Long,
) : ForwardingAudioSink(delegate) {

    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        val posUs = super.getCurrentPositionUs(sourceEnded)
        if (posUs == AudioSink.CURRENT_POSITION_NOT_SET) return posUs
        val shifted = posUs + offsetMsProvider() * 1000L
        return if (shifted < 0L) 0L else shifted
    }
}
