package com.ahmed.mangareader.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class WorkUpdatesTest {

    @Test
    fun `first check initialises the baseline silently`() {
        val entry = LibraryEntry("w:a", "A")
        val checked = WorkUpdates.onCheckResult(entry, 120)
        assertEquals(120, checked.latestChapterCount)
        assertEquals(0, WorkUpdates.newChaptersBadge(checked))
    }

    @Test
    fun `growth after the baseline becomes the badge`() {
        var entry = LibraryEntry("w:a", "A")
        entry = WorkUpdates.onWorkOpened(entry, 100)
        entry = WorkUpdates.onCheckResult(entry, 107)
        assertEquals(7, WorkUpdates.newChaptersBadge(entry))
    }

    @Test
    fun `opening the work clears the badge`() {
        var entry = LibraryEntry("w:a", "A", latestChapterCount = 130, chapterCountBaseline = 100)
        assertEquals(30, WorkUpdates.newChaptersBadge(entry))
        entry = WorkUpdates.onWorkOpened(entry, 130)
        assertEquals(0, WorkUpdates.newChaptersBadge(entry))
    }

    @Test
    fun `shrinking counts never produce a negative badge`() {
        val entry = LibraryEntry("w:a", "A", latestChapterCount = 90, chapterCountBaseline = 100)
        assertEquals(0, WorkUpdates.newChaptersBadge(entry))
        // A later smaller check result must not rewind the recorded latest.
        val checked = WorkUpdates.onCheckResult(entry, 80)
        assertEquals(90, checked.latestChapterCount)
    }
}
