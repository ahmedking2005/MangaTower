package com.ahmed.mangareader.library

import com.ahmed.mangareader.search.TitleNormalizer
import kotlinx.serialization.Serializable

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
)
