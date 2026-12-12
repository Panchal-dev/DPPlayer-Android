package org.dpplayer.android.core.media

import org.dpplayer.android.core.media.chapters.ChapterExtractor
import org.dpplayer.android.core.media.engine.DecoderModeMapper
import org.dpplayer.android.core.media.engine.OffsetSubtitleParserFactory
import org.dpplayer.android.core.media.engine.StereoModeProcessor
import org.dpplayer.android.core.media.tracks.TrackSelectorHelper
import org.dpplayer.android.core.model.DecoderModeOption
import org.dpplayer.android.core.model.StereoMode
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.DecoderMode
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaCoreUnitTest {

    @Test
    fun decoderModeMapperMapsAllOptionsAccurately() {
        assertEquals(DecoderMode.HARDWARE, DecoderModeMapper.toNextlib(DecoderModeOption.HW))
        assertEquals(DecoderMode.AUTO, DecoderModeMapper.toNextlib(DecoderModeOption.HW_PLUS))
        assertEquals(DecoderMode.FFMPEG, DecoderModeMapper.toNextlib(DecoderModeOption.SW))
        assertEquals("HW", DecoderModeMapper.badgeLabel(DecoderMode.HARDWARE))
        assertEquals("HW+", DecoderModeMapper.badgeLabel(DecoderMode.AUTO))
        assertEquals("SW", DecoderModeMapper.badgeLabel(DecoderMode.FFMPEG))
    }

    @Test
    fun stereoModeProcessorMixesChannelsCorrectly() {
        assertEquals(100 to 200, StereoModeProcessor.mixInt16(100, 200, StereoMode.STEREO))
        assertEquals(150 to 150, StereoModeProcessor.mixInt16(100, 200, StereoMode.MONO))
        assertEquals(200 to 100, StereoModeProcessor.mixInt16(100, 200, StereoMode.REVERSE))
        assertEquals(100 to 100, StereoModeProcessor.mixInt16(100, 200, StereoMode.LEFT_ONLY))
        assertEquals(200 to 200, StereoModeProcessor.mixInt16(100, 200, StereoMode.RIGHT_ONLY))
    }

    @Test
    fun trackSelectorFriendlyCodecAndChannelNamesWork() {
        assertEquals("E-AC3", TrackSelectorHelper.friendlyCodec("audio/eac3", null))
        assertEquals("DTS", TrackSelectorHelper.friendlyCodec("audio/vnd.dts", null))
        assertEquals("TrueHD", TrackSelectorHelper.friendlyCodec("audio/true-hd", null))
        assertEquals("5.1", TrackSelectorHelper.friendlyChannels(6))
        assertEquals("stereo", TrackSelectorHelper.friendlyChannels(2))
    }

    @Test
    fun subtitleTimingOffsetAndSpeedMathWorkAccurately() {
        val (s1, d1) = OffsetSubtitleParserFactory.adjustTimingUs(10_000_000L, 2_000_000L, 500L, 100f)
        assertEquals(10_500_000L, s1)
        assertEquals(2_000_000L, d1)
        val (s2, d2) = OffsetSubtitleParserFactory.adjustTimingUs(10_000_000L, 2_000_000L, 0L, 200f)
        assertEquals(5_000_000L, s2)
        assertEquals(1_000_000L, d2)
    }

    @Test
    fun mp4NeroChplChapterParserExtractsChaptersAccurately() {
        val payload = byteArrayOf(
            1, 0, 0, 0, 0, 0, 0, 0,
            1,
            0, 0, 0, 0, 0x05, 0xF5.toByte(), 0xE1.toByte(), 0x00,
            5, 'I'.code.toByte(), 'n'.code.toByte(), 't'.code.toByte(), 'r'.code.toByte(), 'o'.code.toByte(),
        )
        val chapters = ChapterExtractor.parseMp4ChplPayload(payload)
        assertEquals(1, chapters.size)
        assertEquals("Intro", chapters[0].title)
        assertEquals(10_000L, chapters[0].startMs)
    }
}
