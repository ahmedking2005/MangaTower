package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.net.MangaHttpClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull

/**
 * Dilar (dilar.tube) — a custom platform with a public JSON API at
 * `https://dilar.tube/api` (the same API its own web app calls):
 *  - search:  POST /api/search/quick_search {query, includes:["Manga"], lite, synonyms}
 *  - list:    GET  /api/series?limit=N&page=N
 *  - details: GET  /api/series/<id>?releases=15
 *  - chapters:GET  /api/series/<id>/chapters   (each chapter has a `lock` flag)
 *  - reader:  GET  /api/chapters/<id>?series=<seriesId>
 *
 * READER (updated 2026-12-01, v1.4.2): the reader API endpoint answers
 * `426 {"code":"DH_REQUIRED","header":"x-dh-pub"}` — an encrypted
 * Diffie-Hellman session whose keys keep rotating. Keiyoushi's Dilar
 * extension abandoned that API entirely (2026-11-30: "Decryption keeps
 * rotating, so let the reader render and read back the image URLs it
 * sets") and so do we: [pageList] throws [DilarSessionRequiredException]
 * carrying the site's own web-reader URL (`/reader/<series>/<chapter>`
 * + `?release=<id>`), and the app renders it in a WebView and reads back
 * the page image URLs for the normal reader/download pipeline.
 */
class DilarSessionRequiredException(message: String, val renderUrl: String? = null) : Exception(message)

class DilarSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val api get() = "$baseUrl/api"

    /**
     * v1.4.2: every public-API call gets ONE automatic retry on transient
     * failures. The user's device showed "could not load this source" while
     * the same endpoints answered fine from the test network — a single
     * transient drop (handover, TLS reset) used to be fatal for the whole
     * screen. A classified bot challenge is converted, never retried blind.
     */
    private suspend fun <T> apiCall(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
            throw ChallengeRequiredException(id, "Dilar API blocked by a bot challenge (HTTP ${e.statusCode})")
        } catch (e: java.io.IOException) {
            kotlinx.coroutines.delay(RETRY_DELAY_MS)
            try {
                return block()
            } catch (e2: com.ahmed.mangatower.net.ChallengeResponseException) {
                throw ChallengeRequiredException(id, "Dilar API blocked by a bot challenge (HTTP ${e2.statusCode})")
            } catch (e2: java.io.IOException) {
                if (com.ahmed.mangatower.net.NetworkErrors.isTransportFailure(e2)) {
                    throw SourceSiteDownException(id, "Dilar unreachable after retry (${e2.javaClass.simpleName})")
                }
                throw e2
            }
        }
    }

    private companion object {
        const val RETRY_DELAY_MS = 700L
    }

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
    private data class SynonymsDto(
        // Live drift found 2026-12-01 (v1.4.2): for some series the API
        // returns a plain STRING here instead of a list — decoding it as
        // List<String> killed the whole listing. Accept both shapes.
        @Serializable(with = StringOrListAsListSerializer::class) val arabic: List<String> = emptyList(),
        @Serializable(with = StringOrListAsListSerializer::class) val english: List<String> = emptyList(),
    )

    /** A synonyms field that arrives either as "one string" or ["list"]. */
    private object StringOrListAsListSerializer : kotlinx.serialization.KSerializer<List<String>> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "StringOrListAsList", kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )
        override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: List<String>) {
            encoder.encodeString(value.joinToString(", "))
        }
        override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): List<String> {
            val element = (decoder as? kotlinx.serialization.json.JsonDecoder)?.decodeJsonElement()
                ?: return emptyList()
            return when (element) {
                is kotlinx.serialization.json.JsonPrimitive ->
                    element.contentOrNull?.takeIf { it.isNotBlank() }?.let { listOf(it) } ?: emptyList()
                is kotlinx.serialization.json.JsonArray ->
                    element.mapNotNull { (it as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull }
                else -> emptyList()
            }
        }
    }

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
        val releases: List<ReleaseRefDto> = emptyList(),
    )

    @Serializable
    private data class ReleaseRefDto(val id: String = "")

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
        val text = apiCall { http.postJson("$api/search/quick_search", body, referer = baseUrl) }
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
        val text = apiCall { http.getString("$api/series?limit=20&page=$page", referer = baseUrl) }
        return json.decodeFromString<SeriesListResponse>(text).series
            .filterNot { it.lock }
            .map { it.toManga() }
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val seriesId = seriesIdOf(mangaUrl)
        val text = apiCall { http.getString("$api/series/$seriesId?releases=15", referer = baseUrl) }
        return json.decodeFromString<SeriesDto>(text).toManga()
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val seriesId = seriesIdOf(mangaUrl)
        val text = apiCall { http.getString("$api/series/$seriesId/chapters", referer = baseUrl) }
        val data = json.decodeFromString<SeriesChaptersResponse>(text)
        return data.chapters.map { ch ->
            val num = ch.chapter?.toFloatOrNull()
            // The release id rides along in the chapter URL: the web
            // reader (used for page extraction, see pageList) wants it as
            // ?release=<id> — Keiyoushi's Dilar reader URL shape.
            val releaseId = ch.releases.firstOrNull()?.id?.takeIf { it.isNotBlank() }
            Chapter(
                url = "$baseUrl/read/$seriesId/${ch.id}" + (releaseId?.let { "?release=$it" } ?: ""),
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
        // chapterUrl = $base/read/<seriesId>/<chapterizationId>[?release=<id>]
        val clean = chapterUrl.substringBefore('?')
        val releaseId = chapterUrl.substringAfter("?release=", "").substringBefore('&').takeIf { it.isNotBlank() }
        val parts = clean.removePrefix("$baseUrl/read/").split('/')
        val seriesId = parts.getOrNull(0) ?: throw IllegalArgumentException("bad Dilar chapter url: $chapterUrl")
        val chapterId = parts.getOrNull(1) ?: throw IllegalArgumentException("bad Dilar chapter url: $chapterUrl")
        // The reader API demands an encrypted DH session (426 DH_REQUIRED)
        // whose keys keep rotating — Keiyoushi abandoned it (2026-11-30)
        // and so do we: the exception carries the site's own web-reader
        // URL, and the app renders THAT in a WebView and reads back the
        // image URLs it sets (see RenderedReader in the app module).
        val renderUrl = "$baseUrl/reader/$seriesId/$chapterId" + (releaseId?.let { "?release=$it" } ?: "")
        val text = try {
            http.getString("$api/chapters/$chapterId?series=$seriesId", referer = baseUrl)
        } catch (e: java.io.IOException) {
            throw DilarSessionRequiredException("Dilar reader request failed: ${e.message}", renderUrl)
        }
        if (text.contains("DH_REQUIRED")) {
            throw DilarSessionRequiredException(
                "Dilar reader pages come from the rendered web reader (the API requires a rotating encrypted session).",
                renderUrl,
            )
        }
        if (text.contains("authorization denied", ignoreCase = true)) {
            throw DilarSessionRequiredException("Dilar reader requires an auth token (401).", renderUrl)
        }
        // If the session barrier is ever lifted, pages are expected as a JSON
        // list of image paths; parse defensively.
        val urls = Regex("""https?://[^"'\s]+\.(?:jpg|jpeg|png|webp|avif)""").findAll(text)
            .map { it.value }.distinct().toList()
        if (urls.isEmpty()) {
            throw DilarSessionRequiredException("Dilar reader returned no page images (session-gated response).", renderUrl)
        }
        return urls.mapIndexed { i, u -> Page(i, u, mapOf("Referer" to baseUrl)) }
    }
}
