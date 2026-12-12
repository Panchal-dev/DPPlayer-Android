package org.dpplayer.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class ModelUnitTest {
    @Test
    fun longPressSupportsQuarterSpeedAndHalfSteps() {
        assertEquals("0.25x", MediaFormatters.formatSpeedStep(.25f))
        assertEquals(0.5f, LongPressSpeedSteps.snap(.5f), .001f)
        assertEquals(0.25f, LongPressSpeedSteps.snap(0.1f), 0.001f)
        assertEquals(0.25f, LongPressSpeedSteps.snap(0.25f), 0.001f)
        assertEquals(1.0f, LongPressSpeedSteps.snap(0.8f), 0.001f)
        assertEquals(2.0f, LongPressSpeedSteps.snap(2.12f), 0.001f)
        assertEquals(3.5f, LongPressSpeedSteps.snap(3.4f), 0.001f)
        assertEquals(4.0f, LongPressSpeedSteps.snap(5.2f), 0.001f)
    }

    @Test
    fun formattersMatchMxDisplayStyle() {
        assertEquals("00:23", MediaFormatters.formatTime(23_000L))
        assertEquals("2:20:02", MediaFormatters.formatTime(8_402_000L))
        assertEquals("-01:21", MediaFormatters.formatRemaining(100_000L, 181_000L))
        assertEquals("1X", MediaFormatters.formatSpeedChip(1.0f))
        assertEquals("1.5X", MediaFormatters.formatSpeedChip(1.5f))
        assertEquals("2X", MediaFormatters.formatSpeedChip(2.0f))
    }
}
