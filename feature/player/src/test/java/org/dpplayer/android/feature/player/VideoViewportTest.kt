package org.dpplayer.android.feature.player

import org.junit.Assert.assertEquals
import org.junit.Test

class VideoViewportTest {
    @Test fun wideVideoCannotSlipDownIntoBottomControls() {
        val v = VideoViewport(2400f, 800f, 2400f, 1080f)
        assertEquals(0f, v.pan(0f, 900f, v.fitHeight, v.height, 1.2f), .0001f)
        assertEquals(260f, v.pan(0f, 900f, v.fitHeight, v.height, 2f) * v.height, .001f)
        assertEquals(-260f, v.pan(0f, -900f, v.fitHeight, v.height, 2f) * v.height, .001f)
    }

    @Test fun tallVideoStaysCenteredWhenZoomingBackOut() {
        val v = VideoViewport(900f, 2400f, 1080f, 2400f)
        assertEquals(1.2f, v.cropScale, .001f)
        assertEquals(0f, v.pan(.7f, 10f, v.fitWidth, v.width, 1.1f), .001f)
        assertEquals(0f, v.pan(.9f, 0f, v.fitHeight, v.height, .5f), .001f)
    }
}
