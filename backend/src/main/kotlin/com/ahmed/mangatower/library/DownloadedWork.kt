package com.ahmed.mangatower.library

/**
 * One downloaded chapter's contribution to a downloaded-work summary
 * (v1.3.0). The app layer maps its DownloadRecord onto this so the summary
 * logic stays pure and unit-testable.
 */
data class DownloadedChapterStat(
    val chapterUrl: String,
    val sizeBytes: Long,
    val pageCount: Int,
)

/**
 * Everything the Home downloads cards and the offline downloaded-work
 * details screen render (v1.3.0): how much is on the device, overall
 * progress, and which chapter the primary "أكمل/بدء القراءة" button opens.
 */
data class DownloadedWorkSummary(
    /** Distinct downloaded chapters. */
    val downloadedCount: Int,
    /** Sum of the downloaded chapters' file sizes. */
    val totalSizeBytes: Long,
    /** Total chapters of the work as far as local data knows. */
    val totalChapters: Int,
    val readChapters: Int,
    /** 0..1 overall reading progress. */
    val progressFraction: Float,
    /** The chapter the primary button opens; null when nothing is known. */
    val continueChapter: StoredChapter?,
    /** Page to resume at inside [continueChapter] (0 unless resuming the
     *  exact chapter the saved progress points at). */
    val continueStartPage: Int,
    /** True when saved reading progress exists for this work. */
    val hasProgress: Boolean,
    /** Most recently read chapter, if any. */
    val lastReadChapter: StoredChapter?,
    /** Lowest-numbered chapter not fully read, if any. */
    val nextUnreadChapter: StoredChapter?,
    /** Estimated total reading time of the work, whole minutes. */
    val estimatedMinutes: Long,
)

object DownloadedWorkSummaryCalculator {

    /**
     * @param chapters the work's locally stored chapters (read markers
     * attached). The app layer merges in synthesized entries for downloaded
     * chapters the store does not know yet, so downloads are never lost.
     * @param downloads one stat per downloaded chapter.
     * @param progress the stored [WorkProgress], if the work was ever read.
     * @param knownTotalChapters a chapter total known without a stored list
     * (latest update-check count / preferred binding count), if any.
     */
    fun compute(
        chapters: List<StoredChapter>,
        downloads: List<DownloadedChapterStat>,
        progress: WorkProgress?,
        knownTotalChapters: Int? = null,
    ): DownloadedWorkSummary {
        val distinctDownloads = downloads.distinctBy { it.chapterUrl }
        val totalChapters = when {
            chapters.isNotEmpty() -> chapters.size
            knownTotalChapters != null && knownTotalChapters > 0 -> knownTotalChapters
            else -> distinctDownloads.size
        }
        val readChapters = chapters.count { it.read }
        val fraction = when {
            progress != null -> progress.fractionRead.coerceIn(0f, 1f)
            chapters.isNotEmpty() -> ChapterSync.progressOf(chapters)
            else -> 0f
        }

        // Reading order: ascending chapter number; the sort is stable, so
        // unnumbered chapters keep their stored relative order at the end.
        val ascending = chapters.sortedBy { it.number ?: Float.MAX_VALUE }
        val nextUnread = ascending.firstOrNull { !it.read }
        val progressChapter = progress?.lastChapterUrl?.let { url ->
            chapters.firstOrNull { it.url == url }
        }
        val hasProgress = progress != null && progress.lastChapterUrl != null

        val continueChapter: StoredChapter?
        val continueStartPage: Int
        when {
            progressChapter != null && !progressChapter.read -> {
                continueChapter = progressChapter
                continueStartPage = progress?.lastPageIndex ?: 0
            }
            progressChapter != null -> {
                // The progress chapter is finished: move on to the next
                // unread one, or re-open the finished chapter when the
                // whole work is read.
                continueChapter = nextUnread ?: progressChapter
                continueStartPage =
                    if (continueChapter.url == progressChapter.url) progress?.lastPageIndex ?: 0 else 0
            }
            else -> {
                continueChapter = nextUnread ?: ascending.firstOrNull()
                continueStartPage = 0
            }
        }

        val lastRead = chapters
            .filter { it.lastReadAtMillis != null }
            .maxByOrNull { it.lastReadAtMillis!! }
            ?: progressChapter

        val minutes = ReadingTimeEstimator.estimateMinutes(
            chapterCount = totalChapters,
            knownPageCounts = distinctDownloads.map { it.pageCount },
        )

        return DownloadedWorkSummary(
            downloadedCount = distinctDownloads.size,
            totalSizeBytes = distinctDownloads.sumOf { it.sizeBytes },
            totalChapters = totalChapters,
            readChapters = readChapters,
            progressFraction = fraction,
            continueChapter = continueChapter,
            continueStartPage = continueStartPage,
            hasProgress = hasProgress,
            lastReadChapter = lastRead,
            nextUnreadChapter = nextUnread,
            estimatedMinutes = minutes,
        )
    }
}
