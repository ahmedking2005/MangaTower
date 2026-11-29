package com.ahmed.mangareader.ui

import com.ahmed.mangareader.data.DownloadRecord
import com.ahmed.mangareader.model.Chapter

/** Opening a work page. [sourceId]/[workUrl] identify the copy to show
 *  first (the preferred copy from search/latest); the deep all-source check
 *  runs on the page itself. */
data class WorkTarget(
    val workId: String,
    val title: String,
    val thumbnailUrl: String?,
    val sourceId: String? = null,
    val workUrl: String? = null,
)

data class ReaderTarget(
    val workId: String,
    val workTitle: String,
    val sourceId: String,
    val chapter: Chapter,
    /** Full chapter list of the shown copy (prev/next navigation); empty for downloads. */
    val chapters: List<Chapter> = emptyList(),
    val startPage: Int = 0,
    /** Set when reading an offline CBZ download instead of streaming pages. */
    val download: DownloadRecord? = null,
)

data class CaptchaTarget(
    val sourceId: String,
    val url: String,
)
