package com.ahmed.mangareader.library

/**
 * "New chapters" bookkeeping (v1.1): the periodic update check records the
 * freshest chapter count it sees; the badge on a work card is how far that
 * count has grown beyond the count at the user's last visit to the work.
 * Opening the work clears the badge by moving the baseline up.
 */
object WorkUpdates {
    fun newChaptersBadge(entry: LibraryEntry): Int {
        val latest = entry.latestChapterCount ?: return 0
        val baseline = entry.chapterCountBaseline ?: return 0
        return (latest - baseline).coerceAtLeast(0)
    }

    /** Apply an update-check result. A work that was never opened gets its
     *  baseline initialised silently (no badge for counts the user has
     *  never had a chance to see grow). */
    fun onCheckResult(entry: LibraryEntry, freshChapterCount: Int): LibraryEntry =
        entry.copy(
            latestChapterCount = maxOf(freshChapterCount, entry.latestChapterCount ?: 0),
            chapterCountBaseline = entry.chapterCountBaseline ?: freshChapterCount,
        )

    /** The user opened the work: everything currently published is "seen". */
    fun onWorkOpened(entry: LibraryEntry, currentChapterCount: Int): LibraryEntry =
        entry.copy(
            latestChapterCount = currentChapterCount,
            chapterCountBaseline = currentChapterCount,
        )
}
