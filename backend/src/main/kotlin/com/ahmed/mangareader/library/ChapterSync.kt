package com.ahmed.mangareader.library

import com.ahmed.mangareader.model.Chapter
import kotlinx.serialization.Serializable

/** A chapter as stored locally, with the user's reading progress attached. */
@Serializable
data class StoredChapter(
    val url: String,
    val name: String,
    val number: Float? = null,
    val read: Boolean = false,
    /** 0..1 fraction of the chapter's pages read. */
    val lastPageFraction: Float = 0f,
    val lastReadAtMillis: Long? = null,
)

data class SyncResult(
    val chapters: List<StoredChapter>,
    /** Chapters the source no longer lists (deleted). Kept as read-history
     *  tombstones so progress percentages don't silently jump. */
    val orphanedReadChapters: List<StoredChapter>,
    val newChapters: List<StoredChapter>,
)

/**
 * Chapter-list sync tolerant of source-side deletions and renumbering.
 *
 * Idea adopted from Mihon's chapter-sync approach (approved; our own
 * implementation): matching is done by chapter NUMBER first and by URL
 * second, so when a source renumbers chapters or swaps URLs, the reader's
 * progress follows the chapter instead of being lost; chapters that vanish
 * from the source are kept as orphans rather than breaking the history.
 */
object ChapterSync {
    fun sync(stored: List<StoredChapter>, fresh: List<Chapter>): SyncResult {
        val storedByNumber = stored.filter { it.number != null }
            .groupBy { it.number!! }
        val storedByUrl = stored.associateBy { it.url }
        val usedStored = mutableSetOf<StoredChapter>()
        val merged = mutableListOf<StoredChapter>()
        val newOnes = mutableListOf<StoredChapter>()

        for (f in fresh) {
            val matchByNumber = f.number?.let { n ->
                storedByNumber[n]?.firstOrNull { it !in usedStored }
            }
            val match = matchByNumber ?: storedByUrl[f.url]?.takeIf { it !in usedStored }
            if (match != null) {
                usedStored += match
                merged += StoredChapter(
                    url = f.url,
                    name = f.name,
                    number = f.number,
                    read = match.read,
                    lastPageFraction = match.lastPageFraction,
                    lastReadAtMillis = match.lastReadAtMillis,
                )
            } else {
                val freshStored = StoredChapter(url = f.url, name = f.name, number = f.number)
                merged += freshStored
                newOnes += freshStored
            }
        }
        val orphaned = stored.filter { it !in usedStored && (it.read || it.lastPageFraction > 0f) }
        return SyncResult(
            chapters = merged.sortedByDescending { it.number ?: Float.MIN_VALUE },
            orphanedReadChapters = orphaned,
            newChapters = newOnes,
        )
    }

    /** Reading progress of a work: read chapters / total chapters (0..1). */
    fun progressOf(chapters: List<StoredChapter>): Float {
        if (chapters.isEmpty()) return 0f
        val score = chapters.sumOf { c ->
            when {
                c.read -> 1.0
                else -> c.lastPageFraction.toDouble().coerceIn(0.0, 0.99)
            }
        }
        return (score / chapters.size).toFloat()
    }
}
