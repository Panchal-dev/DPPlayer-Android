package org.dpplayer.android.feature.player

import org.dpplayer.android.feature.player.components.GestureZoneMath
import org.dpplayer.android.feature.player.controllers.PipController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerCoreUnitTest {

    @Test
    fun edgeGuardProtectsAllFourScreenBorders() {
        assertTrue(GestureZoneMath.isEdgeTouch(10f, 500f, 1080f, 2400f, 48f, 48f, 48f, 48f))
        assertTrue(GestureZoneMath.isEdgeTouch(1050f, 500f, 1080f, 2400f, 48f, 48f, 48f, 48f))
        assertTrue(GestureZoneMath.isEdgeTouch(500f, 20f, 1080f, 2400f, 48f, 48f, 48f, 48f))
        assertTrue(GestureZoneMath.isEdgeTouch(500f, 2380f, 1080f, 2400f, 48f, 48f, 48f, 48f))
        assertFalse(GestureZoneMath.isEdgeTouch(500f, 1000f, 1080f, 2400f, 48f, 48f, 48f, 48f))
    }

    @Test
    fun doubleTapZonesSplitLeftCenterRightAccurately() {
        assertEquals(-1, GestureZoneMath.tapZone(200f, 1000f))
        assertEquals(0, GestureZoneMath.tapZone(500f, 1000f))
        assertEquals(1, GestureZoneMath.tapZone(800f, 1000f))
    }

    @Test
    fun pipAspectRatioClampsIntoAndroidSafeRange() {
        assertEquals(16 to 9, PipController.clampAspectRatio(0, 0))
        assertEquals(1920 to 1080, PipController.clampAspectRatio(1920, 1080))
        assertEquals(239 to 100, PipController.clampAspectRatio(3000, 1000))
        assertEquals(418 to 1000, PipController.clampAspectRatio(300, 1000))
    }

    @Test
    fun longPressSpeedDragRespectsStepsAndEndpoints() {
        assertEquals(2.0f, PlayerViewModel.computeDraggedLongPressSpeed(2.0f, 0f, 1000f), 0.001f)
        assertEquals(3.0f, PlayerViewModel.computeDraggedLongPressSpeed(2.0f, 250f, 1000f), 0.001f)
        assertEquals(3.5f, PlayerViewModel.computeDraggedLongPressSpeed(2.0f, 380f, 1000f), 0.001f)
        assertEquals(0.25f, PlayerViewModel.computeDraggedLongPressSpeed(2.0f, -600f, 1000f), 0.001f)
        assertEquals(4.0f, PlayerViewModel.computeDraggedLongPressSpeed(2.0f, 900f, 1000f), 0.001f)
    }
}
