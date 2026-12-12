package org.dpplayer.android.core.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoPreferencesTest {
    @Test fun legacySettingsStartWithOriginalControlsAndPauseOnLock() {
        val s = Json.decodeFromString<AppSettings>("{}")
        assertTrue(s.pauseOnScreenOff)
        assertTrue(s.controlLayout.isEmpty())
        assertEquals(ZoomMode.FIT, s.defaultZoom)
        assertEquals(OrientationMode.AUTO, s.orientation)
    }

    @Test fun legacyLevelsAreIgnoredButCustomZoomSurvives() {
        val json = Json { ignoreUnknownKeys = true }
        val saved = json.decodeFromString<VideoPreferences>(
            """{"zoom":"CUSTOM","scale":1.5,"brightness":0.7,"volume":0.0}"""
        )
        assertEquals(VideoPreferences(zoom = ZoomMode.CUSTOM, scale = 1.5f), saved)
    }

    @Test fun customZoomRoundTrip() {
        val p = VideoPreferences(ZoomMode.CUSTOM, 1.7f, .1f, -.2f, mirror = true)
        assertEquals(p, Json.decodeFromString<VideoPreferences>(Json.encodeToString(p)))
    }

    @Test fun layoutIsBoundedAndPersists() {
        val p = ControlPlacement(-1f, 3f, 9f, 0f, false).bounded()
        assertEquals(ControlPlacement(0f, 1f, 1.8f, .15f, false), p)
        val s = AppSettings(controlLayout = mapOf(PlayerControl.PLAY.name to p), pauseOnScreenOff = false)
        assertEquals(s, Json.decodeFromString<AppSettings>(Json.encodeToString(s)))
    }
}
