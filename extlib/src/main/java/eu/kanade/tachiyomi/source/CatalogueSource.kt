package eu.kanade.tachiyomi.source

import eu.kanade.tachiyomi.source.model.SManga

interface CatalogueSource : Source {

    /** An ISO 639-1 compliant language code (two letters in lower case). */
    val lang: String

    /** Whether the source provides custom related-manga handling. */
    val supportsRelatedMangas: Boolean get() = false

    /** Whether the app should not derive related mangas by search. */
    val disableRelatedMangasBySearch: Boolean get() = false

    /** Whether related titles should be hidden entirely. */
    val disableRelatedMangas: Boolean get() = false

    /**
     * Fetch related mangas for a manga from the source/site.
     *
     * @throws UnsupportedOperationException if the source doesn't support it.
     */
    suspend fun fetchRelatedMangaList(manga: SManga): List<SManga> =
        throw UnsupportedOperationException("Unsupported!")
}
