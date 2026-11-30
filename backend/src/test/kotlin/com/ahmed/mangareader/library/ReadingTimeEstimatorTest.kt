package com.ahmed.mangareader.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ReadingTimeEstimatorTest {

    @Test
    fun `zero chapters means zero minutes`() {
        assertEquals(0, ReadingTimeEstimator.estimateMinutes(0))
        assertEquals(0, ReadingTimeEstimator.estimateMinutes(-3))
    }

    @Test
    fun `heuristic uses default pages per chapter and seconds per page`() {
        // 10 chapters * 20 pages * 40 s = 8000 s = 133.33 min -> 133
        assertEquals(133, ReadingTimeEstimator.estimateMinutes(10))
        // 174 chapters (Ahmed's screenshot work): 174*20*40/60 = 2320 min
        assertEquals(2320, ReadingTimeEstimator.estimateMinutes(174))
    }

    @Test
    fun `exact page counts are summed when every chapter is known`() {
        // 3 chapters of 10 pages each = 30 pages * 40 s = 1200 s = 20 min
        assertEquals(20, ReadingTimeEstimator.estimateMinutes(3, listOf(10, 10, 10)))
    }

    @Test
    fun `a partial sample is projected by its average`() {
        // sample avg = 30 pages; projected over 10 chapters = 300 pages
        // 300 * 40 s = 12000 s = 200 min
        assertEquals(200, ReadingTimeEstimator.estimateMinutes(10, listOf(20, 40)))
    }

    @Test
    fun `non-positive page counts in the sample are ignored`() {
        // only the 30 counts: avg 30 over 2 chapters = 60 pages = 40 min
        assertEquals(40, ReadingTimeEstimator.estimateMinutes(2, listOf(0, -5, 30)))
        // an all-junk sample falls back to the heuristic
        assertEquals(
            ReadingTimeEstimator.estimateMinutes(4),
            ReadingTimeEstimator.estimateMinutes(4, listOf(0, -1)),
        )
    }

    @Test
    fun `custom seconds per page scales the estimate`() {
        // 1 chapter, 20 pages, 60 s/page = 20 min
        assertEquals(20, ReadingTimeEstimator.estimateMinutes(1, secondsPerPage = 60))
    }

    @Test
    fun `arabic formatting follows counting rules`() {
        assertEquals("أقل من دقيقة", ReadingTimeEstimator.formatArabic(0))
        assertEquals("دقيقة", ReadingTimeEstimator.formatArabic(1))
        assertEquals("دقيقتان", ReadingTimeEstimator.formatArabic(2))
        assertEquals("5 دقائق", ReadingTimeEstimator.formatArabic(5))
        assertEquals("45 دقيقة", ReadingTimeEstimator.formatArabic(45))
        assertEquals("ساعة", ReadingTimeEstimator.formatArabic(60))
        assertEquals("ساعة و30 دقيقة", ReadingTimeEstimator.formatArabic(90))
        assertEquals("3 ساعات و20 دقيقة", ReadingTimeEstimator.formatArabic(200))
        assertEquals("يوم", ReadingTimeEstimator.formatArabic(24 * 60))
        assertEquals("يومان و5 ساعات", ReadingTimeEstimator.formatArabic(53 * 60))
        val week = ReadingTimeEstimator.formatArabic(7 * 24 * 60)
        assertTrue(week.startsWith("7 أيام"), week)
    }

    @Test
    fun `english formatting`() {
        assertEquals("under a minute", ReadingTimeEstimator.formatEnglish(0))
        assertEquals("45 min", ReadingTimeEstimator.formatEnglish(45))
        assertEquals("1 h", ReadingTimeEstimator.formatEnglish(60))
        assertEquals("3 h 20 min", ReadingTimeEstimator.formatEnglish(200))
        assertEquals("2 d 5 h", ReadingTimeEstimator.formatEnglish(53 * 60))
    }
}
