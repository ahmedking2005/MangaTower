package com.ahmed.mangatower.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v1.3.0: summary math behind the Home download cards and the offline
 *  downloaded-work details screen. */
class DownloadedWorkSummaryTest {

    private fun chapter(n: Int, read: Boolean = false, fraction: Float = 0f, lastRead: Long? = null) =
        StoredChapter(
            url = "https://s/ch$n",
            name = "Chapter $n",
            number = n.toFloat(),
            read = read,
            lastPageFraction = fraction,
            lastReadAtMillis = lastRead,
        )

    @Test
    fun `aggregates downloads with dedupe and totals`() {
        val chapters = (1..10).map { chapter(it, read = it <= 4) }
        val downloads = listOf(
            DownloadedChapterStat("https://s/ch1", 1_000, 20),
            DownloadedChapterStat("https://s/ch2", 2_000, 22),
            DownloadedChapterStat("https://s/ch2", 2_000, 22), // duplicate row
            DownloadedChapterStat("https://s/ch9", 4_000, 18),
        )
        val s = DownloadedWorkSummaryCalculator.compute(chapters, downloads, progress = null)
        assertEquals(3, s.downloadedCount)
        assertEquals(7_000, s.totalSizeBytes)
        assertEquals(10, s.totalChapters)
        assertEquals(4, s.readChapters)
        assertTrue(s.estimatedMinutes > 0)
    }

    @Test
    fun `continues the in-progress chapter at the saved page`() {
        val progress = WorkProgress(
            workId = "w:x",
            lastChapterUrl = "https://s/ch5",
            lastChapterNumber = 5f,
            lastPageIndex = 7,
            fractionRead = 0.44f,
            lastReadAtMillis = 900L,
        )
        val clean = (1..10).map {
            when (it) {
                5 -> chapter(5, read = false, fraction = 0.4f, lastRead = 900L)
                else -> chapter(it, read = it < 5, lastRead = if (it == 4) 500L else null)
            }
        }
        val s = DownloadedWorkSummaryCalculator.compute(clean, emptyList(), progress)
        assertEquals("https://s/ch5", s.continueChapter?.url)
        assertEquals(7, s.continueStartPage)
        assertTrue(s.hasProgress)
        assertEquals("https://s/ch5", s.nextUnreadChapter?.url)
        assertEquals("https://s/ch5", s.lastReadChapter?.url)
        assertEquals(0.44f, s.progressFraction, 0.001f)
        assertEquals(4, s.readChapters)
    }

    @Test
    fun `finished progress chapter moves on to the next unread`() {
        val chapters = (1..6).map { chapter(it, read = it <= 3, lastRead = if (it == 3) 100L else null) }
        val progress = WorkProgress(
            workId = "w:x",
            lastChapterUrl = "https://s/ch3",
            lastChapterNumber = 3f,
            lastPageIndex = 19,
            fractionRead = 0.5f,
            lastReadAtMillis = 100L,
        )
        val s = DownloadedWorkSummaryCalculator.compute(chapters, emptyList(), progress)
        assertEquals("https://s/ch4", s.continueChapter?.url)
        assertEquals(0, s.continueStartPage)
        assertEquals("https://s/ch4", s.nextUnreadChapter?.url)
        assertEquals("https://s/ch3", s.lastReadChapter?.url)
    }

    @Test
    fun `all read reopens the progress chapter and has no next unread`() {
        val chapters = (1..3).map { chapter(it, read = true, lastRead = it * 100L) }
        val progress = WorkProgress(
            workId = "w:x",
            lastChapterUrl = "https://s/ch3",
            lastChapterNumber = 3f,
            lastPageIndex = 12,
            fractionRead = 1f,
            lastReadAtMillis = 300L,
        )
        val s = DownloadedWorkSummaryCalculator.compute(chapters, emptyList(), progress)
        assertNull(s.nextUnreadChapter)
        assertEquals("https://s/ch3", s.continueChapter?.url)
        assertEquals(12, s.continueStartPage)
        assertEquals(1f, s.progressFraction, 0.001f)
    }

    @Test
    fun `no progress starts at the lowest-numbered unread chapter`() {
        // Stored order is newest-first (ChapterSync output); the calculator
        // must still pick chapter 1, not the first list element.
        val chapters = listOf(chapter(3), chapter(2), chapter(1))
        val s = DownloadedWorkSummaryCalculator.compute(chapters, emptyList(), progress = null)
        assertFalse(s.hasProgress)
        assertEquals("https://s/ch1", s.continueChapter?.url)
        assertEquals(0, s.continueStartPage)
        assertEquals("https://s/ch1", s.nextUnreadChapter?.url)
        assertNull(s.lastReadChapter)
    }

    @Test
    fun `no stored chapters falls back to known total and downloads`() {
        val downloads = listOf(
            DownloadedChapterStat("https://s/a", 500, 20),
            DownloadedChapterStat("https://s/b", 700, 20),
        )
        val s = DownloadedWorkSummaryCalculator.compute(
            emptyList(), downloads, progress = null, knownTotalChapters = 35,
        )
        assertEquals(35, s.totalChapters)
        assertEquals(2, s.downloadedCount)
        assertEquals(1_200, s.totalSizeBytes)
        assertNull(s.continueChapter)
        assertEquals(0f, s.progressFraction, 0.001f)

        val s2 = DownloadedWorkSummaryCalculator.compute(emptyList(), downloads, progress = null)
        assertEquals(2, s2.totalChapters)
    }

    @Test
    fun `progress fraction is used even without stored chapters`() {
        val progress = WorkProgress(
            workId = "w:x",
            lastChapterUrl = "https://s/gone",
            lastChapterNumber = 9f,
            fractionRead = 0.3f,
            lastReadAtMillis = 42L,
        )
        val s = DownloadedWorkSummaryCalculator.compute(emptyList(), emptyList(), progress)
        assertEquals(0.3f, s.progressFraction, 0.001f)
        assertTrue(s.hasProgress)
        assertNull(s.continueChapter)
    }
}
