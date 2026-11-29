package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.MangaStatus
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Dilar (dilar.tube) — a custom platform with a public JSON API at
 * `https://dilar.tube/api` (the same API its own web app calls):
 *  - search:  POST /api/search/quick_search {query, includes:["Manga"], lite, synonyms}
 *  - list:    GET  /api/series?limit=N&page=N
 *  - details: GET  /api/series/<id>?releases=15
 *  - chapters:GET  /api/series/<id>/chapters   (each chapter has a `lock` flag)
 *  - reader:  GET  /api/chapters/<id>?series=<seriesId>
 *
 * READER BARRIER (found 2026-11-29, see BACKEND-REPORT.md): the reader
 * endpoint answers `426 {"code":"DH_REQUIRED","header":"x-dh-pub"}` — it
 * requires an encrypted Diffie-Hellman session that the official web app
 * negotiates, and `/full` answers 401 without an auth token. Search,
 * details and chapter lists are fully public; page extraction is blocked
 * by that session requirement, surfaced as [DilarSessionRequiredException].
 * We do not attempt to defeat the encryption handshake in this layer.
 */
class DilarSessionRequiredException(message: String) : Exception(message)

class DilarSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val api get() = "$baseUrl/api"

    @Serializable
    private data class QuickSearchGroup(val data: List<QuickItem> = emptyList())
    @Serializable
    private data class QuickItem(
        val id: String, val title: String = "", val cover: String? = null,
        val deleted_at: String? = null,
    )

    @Serializable
    private data class SeriesListResponse(val series: List<SeriesDto> = emptyList())

    @Serializable
    private data class SeriesDto(
        val id: String,
        val title: String = "",
        val summary: String? = null,
        val cover: String? = null,
        val total_chapters: Int? = null,
        val chapterCount: Int? = null,
        val story_status: String? = null,
        val translation_status: String? = null,
        val lock: Boolean = false,
        val seriesType: SeriesTypeDto? = null,
        val categories: List<CategoryDto> = emptyList(),
        val synonyms: SynonymsDto? = null,
    )
    @Serializable
    private data class SeriesTypeDto(val id: String = "", val title: String? = null, val name: String? = null)
    @Serializable
    private data class CategoryDto(val id: String = "", val name: String = "")
    @Serializable
    private data class SynonymsDto(val arabic: List<String> = emptyList(), val english: List<String> = emptyList())

    @Serializable
    private data class SeriesChaptersResponse(val chapters: List<ChapterDto> = emptyList())
    @Serializable
    private data class ChapterDto(
        val id: String,
        val chapter: String? = null,
        val title: String? = null,
        val lock: Boolean = false,
        val app_only: Boolean = false,
        val created_at: String? = null,
    )

    private fun SeriesDto.toManga() = Manga(
        sourceId = id,
        url = "$baseUrl/series/$id",
        title = title,
        thumbnailUrl = null, // cover is a bare filename; its CDN path is not public-stable
        description = summary?.ifBlank { null },
        genres = categories.map { it.name }.filter { it.isNotBlank() } +
            listOfNotNull(seriesType?.title?.ifBlank { null }),
        status = when {
            story_status.equals("completed", true) -> MangaStatus.COMPLETED
            translation_status.equals("ongoing", true) || story_status.equals("ongoing", true) -> MangaStatus.ONGOING
            else -> MangaStatus.UNKNOWN
        },
        alternativeTitles = (synonyms?.arabic ?: emptyList()) + (synonyms?.english ?: emptyList()),
        knownChapterCount = chapterCount ?: total_chapters,
    )

    private fun seriesIdOf(url: String): String =
        onActiveDomain(url).removePrefix("$baseUrl/series/").substringBefore('/').substringBefore('#').substringBefore('?')

    override suspend fun search(query: String, page: Int): List<Manga> {
        // quick_search has no paging; page>1 returns the same first page upstream.
        val body = """{"query":${kotlinx.serialization.json.JsonPrimitive(query)},"includes":["Manga"],"lite":true,"synonyms":"matched"}"""
        val text = http.postJson("$api/search/quick_search", body, referer = baseUrl)
        val groups = json.decodeFromString<List<QuickSearchGroup>>(text)
        val items = groups.firstOrNull()?.data ?: emptyList()
        return items.filter { it.deleted_at == null }.map { item ->
            Manga(
                sourceId = id,
                url = "$baseUrl/series/${item.id}",
                title = item.title,
            )
        }
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val text = http.getString("$api/series?limit=20&page=$page", referer = baseUrl)
        return json.decodeFromString<SeriesListResponse>(text).series
            .filterNot { it.lock }
            .map { it.toManga() }
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val seriesId = seriesIdOf(mangaUrl)
        val text = http.getString("$api/series/$seriesId?releases=15", referer = baseUrl)
        return json.decodeFromString<SeriesDto>(text).toManga()
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val seriesId = seriesIdOf(mangaUrl)
        val text = http.getString("$api/series/$seriesId/chapters", referer = baseUrl)
        val data = json.decodeFromString<SeriesChaptersResponse>(text)
        return data.chapters.map { ch ->
            val num = ch.chapter?.toFloatOrNull()
            Chapter(
                url = "$baseUrl/read/$seriesId/${ch.id}",
                name = buildString {
                    if (ch.lock || ch.app_only) append("🔒 ")
                    append("الفصل ").append(ch.chapter ?: "?")
                    if (!ch.title.isNullOrBlank()) append(" - ").append(ch.title)
                },
                number = num,
                dateUploadMillis = ch.created_at?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() },
                locked = ch.lock || ch.app_only,
            )
        }.sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        // chapterUrl = $base/read/<seriesId>/<chapterizationId>
        val parts = chapterUrl.removePrefix("$baseUrl/read/").split('/')
        val seriesId = parts.getOrNull(0) ?: throw IllegalArgumentException("bad Dilar chapter url: $chapterUrl")
        val chapterId = parts.getOrNull(1) ?: throw IllegalArgumentException("bad Dilar chapter url: $chapterUrl")
        val text = try {
            http.getString("$api/chapters/$chapterId?series=$seriesId", referer = baseUrl)
        } catch (e: java.io.IOException) {
            throw DilarSessionRequiredException("Dilar reader request failed: ${e.message}")
        }
        if (text.contains("DH_REQUIRED")) {
            throw DilarSessionRequiredException(
                "Dilar requires an encrypted session (DH_REQUIRED, header x-dh-pub) for reader pages; " +
                "search/details/chapters work, page extraction is blocked by the site's session protocol."
            )
        }
        if (text.contains("authorization denied", ignoreCase = true)) {
            throw DilarSessionRequiredException("Dilar reader requires an auth token (401).")
        }
        // If the session barrier is ever lifted, pages are expected as a JSON
        // list of image paths; parse defensively.
        val urls = Regex("""https?://[^"'\s]+\.(?:jpg|jpeg|png|webp|avif)""").findAll(text)
            .map { it.value }.distinct().toList()
        if (urls.isEmpty()) {
            throw DilarSessionRequiredException("Dilar reader returned no page images (session-gated response).")
        }
        return urls.mapIndexed { i, u -> Page(i, u, mapOf("Referer" to baseUrl)) }
    }
}
