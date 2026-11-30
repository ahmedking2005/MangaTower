package com.ahmed.mangareader.library

/** Aggregated reading statistics for the إحصائيات القراءة screen (v1.1). */
data class ReadingStatsSummary(
    val chaptersRead: Int,
    val pagesRead: Int,
    val readingSeconds: Long,
    val worksInProgress: Int,
    val worksCompleted: Int,
    /** Most frequent genre among the works the user actually reads. */
    val topGenre: String?,
)

object ReadingStatsAggregator {
    fun summarize(
        stats: List<WorkReadingStats>,
        works: List<LibraryEntry>,
        progress: Collection<WorkProgress>,
    ): ReadingStatsSummary {
        val inProgress = progress.count { it.fractionRead > 0f && it.fractionRead < 0.999f }
        val completed = progress.count { it.fractionRead >= 0.999f }

        // Top genre: count genres of works with real reading activity;
        // fall back to the whole library when nothing has been read yet.
        val activeIds = stats.filter { it.pagesRead > 0 || it.chaptersFinished > 0 }
            .map { it.workId }.toSet()
        val genrePool = works.filter { it.workId in activeIds }.ifEmpty { works }
        val counts = LinkedHashMap<String, Int>()
        genrePool.forEach { work ->
            work.genres.forEach { genre ->
                val key = genre.trim()
                if (key.isNotEmpty()) counts[key] = (counts[key] ?: 0) + 1
            }
        }
        val topGenre = counts.maxByOrNull { it.value }?.key

        return ReadingStatsSummary(
            chaptersRead = stats.sumOf { it.chaptersFinished },
            pagesRead = stats.sumOf { it.pagesRead },
            readingSeconds = stats.sumOf { it.readingSeconds },
            worksInProgress = inProgress,
            worksCompleted = completed,
            topGenre = topGenre,
        )
    }
}
