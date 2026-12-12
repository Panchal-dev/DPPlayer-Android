package org.dpplayer.android.feature.library

import org.junit.Assert.assertEquals
import org.junit.Test
import org.dpplayer.android.core.model.HistoryEntry
import org.dpplayer.android.core.model.MediaItemModel
import org.dpplayer.android.feature.library.screens.resumeQueue

class LibraryLogicUnitTest {
    @Test fun resumePicksTheCorrectVideoAfterFolderSorting() {
        val last = HistoryEntry("file:///last.mp4", "Last", positionMs = 34000L)
        val folder = listOf(MediaItemModel(uri = "file:///first.mp4", title = "First"),
            MediaItemModel(uri = last.uri, title = last.title))
        val (queue, index) = resumeQueue(last, folder)
        assertEquals(1, index)
        assertEquals(last.uri, queue[index].uri)
    }

    @Test fun resumeNeverFallsBackToAnUnrelatedFirstVideo() {
        val last = HistoryEntry("file:///last.mp4", "Last")
        val (queue, index) = resumeQueue(last, listOf(MediaItemModel(uri = "file:///other", title = "Other")))
        assertEquals(last.uri, queue[index].uri)
    }


    @Test
    fun lanBreadcrumbParentPathHandlesNestedUnixAndWindowsPaths() {
        assertEquals("", LibraryPathHelper.parentPath(""))
        assertEquals("", LibraryPathHelper.parentPath("Movies"))
        assertEquals("Movies", LibraryPathHelper.parentPath("Movies/Hindi"))
        assertEquals("Movies/Hindi", LibraryPathHelper.parentPath("Movies\\Hindi\\2026"))
    }

    @Test
    fun multiSelectToggleAndSelectAllWorkDeterministically() {
        val all = listOf("a", "b", "c")
        val s1 = LibraryPathHelper.toggleSelection(emptySet(), "b")
        assertEquals(setOf("b"), s1)
        val s2 = LibraryPathHelper.toggleSelectAll(s1, all)
        assertEquals(setOf("a", "b", "c"), s2)
        val s3 = LibraryPathHelper.toggleSelectAll(s2, all)
        assertEquals(emptySet<String>(), s3)
    }
}
