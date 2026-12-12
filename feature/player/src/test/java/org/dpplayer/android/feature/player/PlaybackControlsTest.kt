package org.dpplayer.android.feature.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackControlsTest {
    @Test fun videoStartsWithControlsAndSystemBarsHidden() {
        val initial = PlayerUiState()
        assertFalse(initial.controlsVisible)
        assertFalse(initial.systemBarsVisible)
        val visible = initial.copy(controlsVisible = true)
        assertTrue(visible.systemBarsVisible)
        assertFalse(visible.copy(locked = true).systemBarsVisible)
        assertFalse(visible.copy(inPip = true).systemBarsVisible)
        assertFalse(visible.copy(longPressSpeedActive = true).systemBarsVisible)
    }

    @Test fun defaultAndLegacyControlTimeoutsStayWithinThreeToFiveSeconds() {
        assertEquals(3000L, PlayerViewModel.controlTimeoutMillis(PlayerUiState().settings.controlsTimeoutSec))
        assertEquals(3000L, PlayerViewModel.controlTimeoutMillis(1))
        assertEquals(4000L, PlayerViewModel.controlTimeoutMillis(4))
        assertEquals(5000L, PlayerViewModel.controlTimeoutMillis(15))
    }
}
