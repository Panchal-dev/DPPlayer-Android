package org.dpplayer.android.feature.settings

import org.dpplayer.android.core.model.PlayerAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsLogicUnitTest {

    @Test
    fun searchIndexFindsFilmstripAndLongPressSettings() {
        val filmHits = SettingsSearchIndex.search("filmstrip")
        assertTrue(filmHits.any { it.sectionId == SettingsSearchIndex.SEC_GESTURES })

        val trashHits = SettingsSearchIndex.search("recycle bin")
        assertTrue(trashHits.any { it.sectionId == SettingsSearchIndex.SEC_LIST })

        val empty = SettingsSearchIndex.search("   ")
        assertTrue(empty.isEmpty())
    }

    @Test
    fun shortcutReorderingMovesItemsCleanlyWithinBounds() {
        val start = PlayerAction.DEFAULT_ORDER_KEYS
        val movedUp = ShortcutOrderHelper.moveUp(start, start[1])
        assertEquals(start[1], movedUp[0])
        assertEquals(start[0], movedUp[1])

        val movedBack = ShortcutOrderHelper.moveDown(movedUp, movedUp[0])
        assertEquals(start[0], movedBack[0])
    }
}
