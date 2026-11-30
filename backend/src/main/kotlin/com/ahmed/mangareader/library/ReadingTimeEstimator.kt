package com.ahmed.mangareader.library

import kotlin.math.roundToLong

/**
 * Estimated total reading time for a work (v1.1, Ahmed's point 4).
 *
 * Pages-aware when real page counts are known (e.g. from downloaded
 * chapters): the average pages-per-chapter of the known sample is projected
 * over the whole work; when every chapter's count is known the exact sum is
 * used. Otherwise it falls back to a chapter-count heuristic
 * ([DEFAULT_PAGES_PER_CHAPTER] pages per chapter).
 */
object ReadingTimeEstimator {
    /** Heuristic pages per chapter when nothing is known (manhwa/manga mix). */
    const val DEFAULT_PAGES_PER_CHAPTER = 20

    /** Average seconds a reader spends on one page. */
    const val DEFAULT_SECONDS_PER_PAGE = 40

    /**
     * Estimated total reading time in whole minutes (0 when there is
     * nothing to read). [knownPageCounts] is a sample of real page counts
     * (any subset of the work's chapters, in any order).
     */
    fun estimateMinutes(
        chapterCount: Int,
        knownPageCounts: Collection<Int> = emptyList(),
        secondsPerPage: Int = DEFAULT_SECONDS_PER_PAGE,
    ): Long {
        if (chapterCount <= 0) return 0
        val known = knownPageCounts.filter { it > 0 }
        val totalPages: Double = when {
            known.isEmpty() -> chapterCount * DEFAULT_PAGES_PER_CHAPTER.toDouble()
            known.size >= chapterCount -> known.take(chapterCount).sum().toDouble()
            else -> (known.sum().toDouble() / known.size) * chapterCount
        }
        val seconds = totalPages * secondsPerPage
        return (seconds / 60.0).roundToLong()
    }

    /** Arabic duration, e.g. «٤٥ دقيقة»، «٣ ساعات و٢٠ دقيقة»، «يومان و٥ ساعات». */
    fun formatArabic(totalMinutes: Long): String {
        if (totalMinutes <= 0) return "أقل من دقيقة"
        if (totalMinutes < 60) return counted(totalMinutes, "دقيقة", "دقيقتان", "دقائق")
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        if (hours < 24) {
            val h = counted(hours, "ساعة", "ساعتان", "ساعات")
            return if (minutes > 0) "$h و${counted(minutes, "دقيقة", "دقيقتان", "دقائق")}" else h
        }
        val days = hours / 24
        val restHours = hours % 24
        val d = counted(days, "يوم", "يومان", "أيام")
        return if (restHours > 0) "$d و${counted(restHours, "ساعة", "ساعتان", "ساعات")}" else d
    }

    /** English duration, e.g. "45 min", "3 h 20 min", "2 d 5 h". */
    fun formatEnglish(totalMinutes: Long): String {
        if (totalMinutes <= 0) return "under a minute"
        if (totalMinutes < 60) return "$totalMinutes min"
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        if (hours < 24) return if (minutes > 0) "$hours h $minutes min" else "$hours h"
        val days = hours / 24
        val restHours = hours % 24
        return if (restHours > 0) "$days d $restHours h" else "$days d"
    }

    /** Arabic counted noun: 1 → singular alone, 2 → dual, 3–10 → n + plural,
     *  11+ → n + singular (standard Arabic counting rules). */
    private fun counted(n: Long, singular: String, dual: String, plural: String): String = when {
        n == 1L -> singular
        n == 2L -> dual
        n in 3..10 -> "$n $plural"
        else -> "$n $singular"
    }
}
