package com.ahmed.mangatower.ui

import com.ahmed.mangatower.data.DownloadRecord
import com.ahmed.mangatower.model.Chapter

/** Opening a work page. [sourceId]/[workUrl] identify the copy to show
 *  first (the preferred copy from search/latest); the deep all-source check
 *  runs on the page itself. */
data class WorkTarget(
    val workId: String,
    val title: String,
    val thumbnailUrl: String?,
    val sourceId: String? = null,
    val workUrl: String? = null,
    /** True only when the work was opened from a specific source's own
     *  browse / in-source search (v1.4.3): that source then becomes the
     *  work's primary source, persisted as its per-work pin. Unified
     *  search and the general tabs leave this false. */
    val fromSourceContext: Boolean = false,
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

/** Opening the dedicated Chapters screen of a work (v1.1, Ahmed's point 5).
 *  [chapters] is the selected copy's chapter list in source order
 *  (newest first), the same list the reader navigates with. */
data class ChaptersTarget(
    val workId: String,
    val workTitle: String,
    val thumbnailUrl: String?,
    val sourceId: String,
    val chapters: List<Chapter>,
)

/** Opening the full-screen cover viewer (v1.3.0) from a work page or the
 *  downloaded-work details screen. [referer] is the source's base URL —
 *  some cover CDNs refuse the original-file fetch without it. */
data class CoverTarget(
    val title: String,
    val imageUrl: String?,
    val referer: String? = null,
)
