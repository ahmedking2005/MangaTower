package com.ahmed.mangatower.library

import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.search.TitleNormalizer
import com.ahmed.mangatower.settings.OrientationPolicy
import com.ahmed.mangatower.settings.ReadingMode
import kotlinx.serialization.Serializable

/**
 * Per-work reader settings (v1.1): what the reader's "تذكّر الإعدادات لهذه
 * المانجا" toggle persists. A null field means "follow the global setting";
 * a null [LibraryEntry.readerSettings] means the work has no override at all.
 */
@Serializable
data class WorkReaderSettings(
    val readingMode: ReadingMode? = null,
    val orientationPolicy: OrientationPolicy? = null,
    val autoScrollEnabled: Boolean? = null,
    val autoScrollSpeed: Float? = null,
)

/** A bookmarked page inside a chapter (v1.1 reader overlay). */
@Serializable
data class PageBookmark(
    val chapterUrl: String,
    val chapterName: String,
    val pageIndex: Int,
    val createdAtMillis: Long = 0,
)

/**
 * Stable identity of a work, independent of any single source.
 *
 * Entity idea (approved adoption, Kototoro/Reikai-style merging, implemented
 * in our own code): the library stores ONE entry per work; each source is
 * just a projection (binding) of that entry. The [workId] is derived from
 * the normalised title, so the same series found on Azora, Lek and 3asq
 * collapses into a single library entry with several [SourceBinding]s.
 */
@Serializable
data class SourceBinding(
    val sourceId: String,
    val mangaUrl: String,
    val chapterCount: Int? = null,
    /** The binding the user (or the "most chapters" rule) chose to read from. */
    val isPreferred: Boolean = false,
)

@Serializable
data class LibraryEntry(
    val workId: String,
    val title: String,
    val thumbnailUrl: String? = null,
    val bindings: List<SourceBinding> = emptyList(),
    /** User-defined favourite lists (e.g. "أكشن", "رومانسي") — concept adopted
     *  from Kotatsu's favourite categories (idea only). */
    val categoryIds: Set<String> = emptySet(),
    val addedAtMillis: Long = 0,
    val lastReadAtMillis: Long? = null,
    /** Per-work reader override; null = follow global reader settings. */
    val readerSettings: WorkReaderSettings? = null,
    /** Pages the user bookmarked from the reader overlay. */
    val bookmarks: List<PageBookmark> = emptyList(),
    /** Genres captured from the source's details page (for statistics). */
    val genres: List<String> = emptyList(),
    /** Newest chapter count seen by an update check (v1.1 badge/notifications). */
    val latestChapterCount: Int? = null,
    /** Chapter count the last time the user opened this work; the
     *  "new chapters" badge is latestChapterCount − this. */
    val chapterCountBaseline: Int? = null,
    /** Auto-download new chapters for this work when an update check finds
     *  them (research batch; also enabled via a favourite list's toggle). */
    val autoDownloadNew: Boolean = false,
    /** Description captured from the identity copy's details page (v1.3.0),
     *  so the downloaded-work details screen can show it fully offline.
     *  Null when no details page was ever loaded for this work. */
    val description: String? = null,
    /** Publication status captured with the description (v1.3.0). */
    val status: MangaStatus? = null,
    /** Translation language code of the identity copy's source (v1.3.0),
     *  e.g. "ar"; null = unknown. */
    val language: String? = null,
) {
    val preferredBinding: SourceBinding?
        get() = bindings.firstOrNull { it.isPreferred } ?: bindings.firstOrNull()

    companion object {
        fun workIdFor(title: String): String =
            "w:" + TitleNormalizer.matchKey(title).replace(' ', '-')
    }
}

@Serializable
data class FavouriteCategory(
    val id: String,
    val name: String,
    val createdAtMillis: Long = 0,
    /** Auto-download new chapters for every work in this list (research batch). */
    val autoDownloadNew: Boolean = false,
)
