package com.ahmed.mangareader.model

/**
 * Plain data model for the whole data layer.
 * These map 1:1 onto future Room entities (url is the natural primary key
 * together with sourceId).
 */
enum class MangaStatus { UNKNOWN, ONGOING, COMPLETED, HIATUS, CANCELLED }

data class Manga(
    val sourceId: String,
    /** Absolute URL of the manga's page on the source site. Unique per source. */
    val url: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: MangaStatus = MangaStatus.UNKNOWN,
    val alternativeTitles: List<String> = emptyList(),
    /** Chapter count if the source exposes it without a separate chapter-list fetch. */
    val knownChapterCount: Int? = null,
)

data class Chapter(
    /** Absolute URL of the chapter reader page (may carry a #id fragment for API sources). */
    val url: String,
    val name: String,
    val number: Float? = null,
    val dateUploadMillis: Long? = null,
    /** True when the chapter is coin/points/time locked on the source. Never bypassed. */
    val locked: Boolean = false,
)

data class Page(
    val index: Int,
    val imageUrl: String,
    /** Extra headers the image CDN needs (usually just Referer). */
    val headers: Map<String, String> = emptyMap(),
)
