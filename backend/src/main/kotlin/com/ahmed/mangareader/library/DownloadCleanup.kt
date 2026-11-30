package com.ahmed.mangareader.library

/** One downloaded chapter, as the cleanup planner sees it. */
data class DownloadedChapterRef(
    val workId: String,
    val chapterUrl: String,
    val downloadedAtMillis: Long,
)

/**
 * Delete-after-read planner (research batch; Mihon's DownloadPendingDeleter
 * idea, our own code). Pure function so the policy is unit-testable:
 *
 * - Only chapters the user has READ are candidates.
 * - Protected chapters (bookmarked pages live in them) are never deleted —
 *   the lesson Tachiyomi learned in issue #2082.
 * - Per work, the newest [keepLastN] downloaded chapters always survive,
 *   read or not, so the freshest reading material stays offline.
 */
object DownloadCleanup {
    fun planDeletions(
        downloads: List<DownloadedChapterRef>,
        readChapterUrls: Set<String>,
        protectedChapterUrls: Set<String>,
        keepLastN: Int,
    ): List<DownloadedChapterRef> {
        if (keepLastN < 0) return emptyList()
        return downloads.groupBy { it.workId }.values.flatMap { workDownloads ->
            val keepers = workDownloads
                .sortedByDescending { it.downloadedAtMillis }
                .take(keepLastN)
                .map { it.chapterUrl }
                .toSet()
            workDownloads.filter { ref ->
                ref.chapterUrl in readChapterUrls &&
                    ref.chapterUrl !in protectedChapterUrls &&
                    ref.chapterUrl !in keepers
            }
        }
    }
}
