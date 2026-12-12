@file:androidx.annotation.OptIn(markerClass = [UnstableApi::class])

package org.dpplayer.android.core.media.engine

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.util.Consumer
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.text.CuesWithTiming
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleParser

/**
 * Wraps Media3's [DefaultSubtitleParserFactory] to apply live subtitle synchronization offset
 * (ms) and subtitle speed scaling (%) directly to every parsed [CuesWithTiming] cue.
 */
class OffsetSubtitleParserFactory(
    private val delegate: SubtitleParser.Factory = DefaultSubtitleParserFactory(),
    private val offsetMsProvider: () -> Long,
    private val speedPctProvider: () -> Float,
) : SubtitleParser.Factory {

    override fun supportsFormat(format: Format): Boolean = delegate.supportsFormat(format)

    override fun getCueReplacementBehavior(format: Format): Int = delegate.getCueReplacementBehavior(format)

    override fun create(format: Format): SubtitleParser {
        val inner = delegate.create(format)
        return object : SubtitleParser {
            override fun parse(
                data: ByteArray,
                offset: Int,
                length: Int,
                outputOptions: SubtitleParser.OutputOptions,
                output: Consumer<CuesWithTiming>,
            ) {
                inner.parse(data, offset, length, outputOptions) { cwt ->
                    val offsetMs = offsetMsProvider()
                    val speedPct = speedPctProvider().coerceIn(50f, 200f)
                    if (offsetMs == 0L && speedPct == 100f) {
                        output.accept(cwt)
                    } else {
                        val (newStartUs, newDurUs) = adjustTimingUs(
                            startTimeUs = cwt.startTimeUs,
                            durationUs = cwt.durationUs,
                            offsetMs = offsetMs,
                            speedPct = speedPct,
                        )
                        output.accept(CuesWithTiming(cwt.cues, newStartUs, newDurUs))
                    }
                }
            }

            override fun getCueReplacementBehavior(): Int = inner.cueReplacementBehavior

            override fun reset() = inner.reset()
        }
    }

    companion object {
        fun adjustTimingUs(
            startTimeUs: Long,
            durationUs: Long,
            offsetMs: Long,
            speedPct: Float,
        ): Pair<Long, Long> {
            val ratio = (speedPct.coerceIn(50f, 200f) / 100f).toDouble()
            val offsetUs = offsetMs * 1000L
            val shiftedStart = if (startTimeUs == C.TIME_UNSET) {
                C.TIME_UNSET
            } else {
                ((startTimeUs / ratio).toLong() + offsetUs).coerceAtLeast(0L)
            }
            val shiftedDur = if (durationUs == C.TIME_UNSET) {
                C.TIME_UNSET
            } else {
                (durationUs / ratio).toLong().coerceAtLeast(100_000L)
            }
            return shiftedStart to shiftedDur
        }
    }
}
