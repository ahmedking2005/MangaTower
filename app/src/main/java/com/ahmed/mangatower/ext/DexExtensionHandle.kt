package com.ahmed.mangatower.ext

import com.ahmed.mangatower.ext.ExtensionRuntimeHandle
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.source.ChallengeRequiredException
import eu.kanade.tachiyomi.network.HttpException
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.model.FilterList
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import eu.kanade.tachiyomi.source.online.HttpSource
import kotlinx.coroutines.CancellationException

/**
 * [ExtensionRuntimeHandle] over one dynamically loaded extension [Source].
 *
 * Converts extension models (SManga/SChapter/ext Page) to our model types.
 * URLs coming OUT are left as the extension produced them — the backend
 * [com.ahmed.mangatower.ext.ExtensionSourceBridge] absolutizes them against
 * the source's home URL and re-stamps the source id. URLs going IN
 * (details/chapters/pages) are de-absolutized first, because extension
 * sources mint relative urls and expect them back in that form.
 *
 * Error mapping: an extension [HttpException] with a challenge-class status
 * (401/403/429/503) becomes our [ChallengeRequiredException] carrying the
 * BRIDGE id (`ext-<numeric id>`), which the bridge passes through untouched
 * so every existing captcha catch site works. Other failures propagate and
 * the bridge wraps them.
 */
class DexExtensionHandle(
    private val source: Source,
    private val homeUrl: String,
    private val bridgeId: String,
) : ExtensionRuntimeHandle {

    override suspend fun popular(page: Int): List<Manga> =
        call { source.getPopularManga(page).mangas.map { it.toManga() } }

    override suspend fun latest(page: Int): List<Manga> =
        call {
            if (source.supportsLatest) source.getLatestUpdates(page).mangas.map { it.toManga() }
            else source.getPopularManga(page).mangas.map { it.toManga() }
        }

    override suspend fun search(query: String, page: Int): List<Manga> =
        call { source.getSearchManga(page, query, FilterList()).mangas.map { it.toManga() } }

    override suspend fun details(mangaUrl: String): Manga = call {
        val update = source.getMangaUpdate(smanga(mangaUrl), emptyList(), fetchDetails = true, fetchChapters = false)
        update.manga.toManga()
    }

    override suspend fun chapters(mangaUrl: String): List<Chapter> = call {
        val update = source.getMangaUpdate(smanga(mangaUrl), emptyList(), fetchDetails = false, fetchChapters = true)
        update.chapters.map { it.toChapter() }
    }

    override suspend fun pages(chapterUrl: String): List<Page> = call {
        val chapter = SChapter.create().apply { url = relative(chapterUrl) }
        source.getPageList(chapter).map { page ->
            Page(
                index = page.index,
                imageUrl = page.imageUrl
                    ?: (source as? HttpSource)?.getImageUrl(page)
                    ?: page.url,
                headers = mapOf("Referer" to homeUrl),
            )
        }
    }

    private fun smanga(mangaUrl: String): SManga = SManga.create().apply { url = relative(mangaUrl) }

    /** Absolute (bridge-produced) url → the relative form extension sources mint. */
    private fun relative(url: String): String {
        val base = homeUrl.trimEnd('/')
        return if (url.startsWith(base)) url.removePrefix(base).ifEmpty { url } else url
    }

    private fun SManga.toManga(): Manga = Manga(
        // Placeholder id: the bridge re-stamps every Manga with its own id.
        sourceId = bridgeId,
        url = url,
        title = title,
        thumbnailUrl = thumbnail_url,
        author = author,
        artist = artist,
        description = description,
        genres = genre?.split(',')?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList(),
        status = when (status) {
            SManga.ONGOING -> MangaStatus.ONGOING
            SManga.COMPLETED, SManga.PUBLISHING_FINISHED -> MangaStatus.COMPLETED
            SManga.ON_HIATUS -> MangaStatus.HIATUS
            SManga.CANCELLED -> MangaStatus.CANCELLED
            else -> MangaStatus.UNKNOWN
        },
        knownChapterCount = null,
    )

    private fun SChapter.toChapter(): Chapter = Chapter(
        url = url,
        name = name,
        number = if (chapter_number >= 0f) chapter_number else null,
        dateUploadMillis = if (date_upload > 0L) date_upload else null,
        locked = false,
    )

    private suspend fun <T> call(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HttpException) {
            if (e.code in CHALLENGE_CODES) {
                throw ChallengeRequiredException(bridgeId, "HTTP ${e.code}")
            }
            throw e
        }
    }

    companion object {
        private val CHALLENGE_CODES = setOf(401, 403, 429, 503)
    }
}
