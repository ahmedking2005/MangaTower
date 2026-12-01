package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.net.MangaHttpClient
import com.ahmed.mangatower.net.NetworkErrors
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.jsonObject
import java.io.IOException

/**
 * Manga Time (mangatime.org) — added 2026-12-01 (v1.4.2) at Ahmed's
 * request. A custom Arabic platform: the site is a React SPA whose data
 * comes from a public **tRPC** API at `$baseUrl/api/trpc/<procedure>`
 * (superjson envelope: request `?input={"json":{…}}`, response
 * `{result:{data:{json:…}}}`). Everything below was proven live:
 *  - latest:  homepage.getPopularUpdates {page} → {items, page, total, hasMore}
 *  - search:  content.search {query} → {results:[{series, isBlocked}], totalCount}
 *             (the input key is `query`; `q` is silently ignored upstream)
 *  - details: content.getSeriesBySlug {slug}
 *  - chapters:content.getChapters {seriesId, limit} — cursor fields exist
 *             but the cursor is always null upstream; a large `limit`
 *             (1000) returns the whole list in one call (proven: 379).
 *  - pages:   content.getChapterPagesWeb {seriesSlug, chapterNumber}
 *             → {pages: [absolute image URLs], isPremium, isUnlocked, …}
 * Premium/blocked chapters are flagged locked and never bypassed.
 * Work URLs use the site's canonical `$baseUrl/series/<slug>` shape;
 * chapter URLs use its reader shape `$baseUrl/manga/<slug>/chapter/<n>`.
 */
class MangaTimeSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** One tRPC query: returns the unwrapped `result.data.json` payload. */
    private suspend fun trpc(procedure: String, input: JsonObject): JsonElement {
        val inputJson = buildJsonObject { put("json", input) }.toString()
        val encoded = java.net.URLEncoder.encode(inputJson, "UTF-8")
        val text = try {
            http.getString("$baseUrl/api/trpc/$procedure?input=$encoded", referer = baseUrl)
        } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
            throw ChallengeRequiredException(id, "MangaTime API blocked by a bot challenge (HTTP ${e.statusCode})")
        } catch (e: IOException) {
            if (NetworkErrors.isTransportFailure(e)) {
                throw SourceSiteDownException(id, "MangaTime API unreachable (${e.javaClass.simpleName})")
            }
            throw e
        }
        return parseTrpcPayload(json, text)
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val payload = trpc("homepage.getPopularUpdates", buildJsonObject {
            put("page", JsonPrimitive(page))
        })
        return parseMangaTimeLatest(json, payload, id, baseUrl)
    }

    override suspend fun search(query: String, page: Int): List<Manga> {
        // Upstream search is a single ranked result set (totalCount <= the
        // matches); there is no usable page/cursor input, so page 1 carries
        // everything and deeper pages are empty.
        if (page > 1) return emptyList()
        val payload = trpc("content.search", buildJsonObject {
            put("query", JsonPrimitive(query))
        })
        return parseMangaTimeSearch(json, payload, id, baseUrl)
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val slug = mangaTimeSlugOf(mangaUrl)
            ?: throw IOException("bad MangaTime series url: $mangaUrl")
        val payload = trpc("content.getSeriesBySlug", buildJsonObject {
            put("slug", JsonPrimitive(slug))
        })
        return parseMangaTimeDetails(json, payload, id, baseUrl)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        // The chapters procedure needs the series id, which the details
        // payload carries; resolve slug -> id first.
        val slug = mangaTimeSlugOf(mangaUrl)
            ?: throw IOException("bad MangaTime series url: $mangaUrl")
        val detailsPayload = trpc("content.getSeriesBySlug", buildJsonObject {
            put("slug", JsonPrimitive(slug))
        })
        val seriesId = json.decodeFromJsonElement<MangaTimeSeriesDto>(detailsPayload).id
        val payload = trpc("content.getChapters", buildJsonObject {
            put("seriesId", JsonPrimitive(seriesId))
            put("limit", JsonPrimitive(CHAPTER_LIMIT))
        })
        return parseMangaTimeChapters(json, payload, baseUrl, slug)
            .sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val (slug, numberRaw) = mangaTimeChapterParts(chapterUrl)
            ?: throw IOException("bad MangaTime chapter url: $chapterUrl")
        val number = numberRaw.toDoubleOrNull()
            ?: throw IOException("bad MangaTime chapter number: $chapterUrl")
        val payload = trpc("content.getChapterPagesWeb", buildJsonObject {
            put("seriesSlug", JsonPrimitive(slug))
            put("chapterNumber", JsonPrimitive(number))
        })
        return parseMangaTimePages(json, payload, baseUrl, chapterUrl)
    }

    companion object {
        const val CHAPTER_LIMIT = 1000
    }
}

// ---------------------------------------------------------------------------
// DTOs + pure parsing (internal so unit tests can pin the live shapes)
// ---------------------------------------------------------------------------

@Serializable
internal data class MangaTimeSeriesDto(
    val id: String,
    val title: String = "",
    val nameAr: String? = null,
    val nameEn: String? = null,
    val slug: String = "",
    val coverUrl: String? = null,
    val description: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val status: String? = null,
    val type: String? = null,
    val year: Int? = null,
    val chapterCount: Int? = null,
    val webChapterCount: Int? = null,
    val genres: List<MangaTimeGenreDto> = emptyList(),
    val tags: List<String> = emptyList(),
    val alternativeTitles: List<MangaTimeAltTitleDto> = emptyList(),
)

@Serializable
internal data class MangaTimeGenreDto(val name: String = "")

@Serializable
internal data class MangaTimeAltTitleDto(val title: String = "")

@Serializable
internal data class MangaTimeLatestDto(val items: List<MangaTimeSeriesDto> = emptyList())

@Serializable
internal data class MangaTimeSearchResultDto(
    val series: MangaTimeSeriesDto? = null,
    val isBlocked: Boolean = false,
)

@Serializable
internal data class MangaTimeSearchDto(val results: List<MangaTimeSearchResultDto> = emptyList())

@Serializable
internal data class MangaTimeChapterDto(
    val id: String,
    val number: Double = 0.0,
    val title: String? = null,
    val isPremium: Boolean = false,
    val isBlocked: Boolean = false,
    val isUnlocked: Boolean = true,
    val publishedAt: String? = null,
)

@Serializable
internal data class MangaTimeChaptersDto(val chapters: List<MangaTimeChapterDto> = emptyList())

@Serializable
internal data class MangaTimePagesDto(
    val pages: List<String> = emptyList(),
    val isPremium: Boolean = false,
    val isBlocked: Boolean = false,
    val isUnlocked: Boolean = true,
)

/** Unwrap the tRPC superjson envelope `{result:{data:{json:…}}}`. */
internal fun parseTrpcPayload(json: Json, text: String): JsonElement {
    val root = json.parseToJsonElement(text).jsonObject
    return root["result"]?.jsonObject?.get("data")?.jsonObject?.get("json")
        ?: throw IOException("unexpected tRPC envelope")
}

/** The slug inside a `$baseUrl/series/<slug>` work URL. */
internal fun mangaTimeSlugOf(url: String): String? =
    url.substringAfter("/series/", "").substringBefore('/').substringBefore('?').substringBefore('#')
        .takeIf { it.isNotBlank() }

/** (slug, number) inside a `$baseUrl/manga/<slug>/chapter/<number>` URL. */
internal fun mangaTimeChapterParts(url: String): Pair<String, String>? {
    val slug = url.substringAfter("/manga/", "").substringBefore('/')
        .takeIf { it.isNotBlank() } ?: return null
    val number = url.substringAfter("/chapter/", "").substringBefore('/').substringBefore('?')
        .takeIf { it.isNotBlank() } ?: return null
    return slug to number
}

internal fun mangaTimeStatusOf(status: String?): MangaStatus = when (status?.lowercase()) {
    "ongoing", "publishing" -> MangaStatus.ONGOING
    "completed", "finished" -> MangaStatus.COMPLETED
    "hiatus", "paused", "on_hold" -> MangaStatus.HIATUS
    else -> MangaStatus.UNKNOWN
}

/** Format a chapter number the way the site's URLs carry it (370, not 370.0). */
internal fun mangaTimeNumberLabel(number: Double): String =
    if (number % 1.0 == 0.0) number.toLong().toString() else number.toString()

private fun MangaTimeSeriesDto.toManga(sourceId: String, baseUrl: String, withDetails: Boolean) = Manga(
    sourceId = sourceId,
    url = "$baseUrl/series/$slug",
    title = title.ifBlank { nameEn ?: nameAr ?: slug },
    thumbnailUrl = coverUrl?.let { if (it.startsWith("http")) it else "$baseUrl$it" },
    author = author?.ifBlank { null },
    artist = artist?.ifBlank { null },
    description = if (withDetails) description?.trim()?.ifBlank { null } else null,
    genres = genres.map { it.name }.filter { it.isNotBlank() } +
        (if (withDetails) tags else emptyList()),
    status = mangaTimeStatusOf(status),
    alternativeTitles = buildList {
        nameAr?.takeIf { it.isNotBlank() && it != title }?.let { add(it) }
        nameEn?.takeIf { it.isNotBlank() && it != title }?.let { add(it) }
        if (withDetails) addAll(alternativeTitles.map { it.title }.filter { it.isNotBlank() && it != title })
    }.distinct(),
    knownChapterCount = webChapterCount ?: chapterCount,
)

internal fun parseMangaTimeLatest(json: Json, payload: JsonElement, sourceId: String, baseUrl: String): List<Manga> =
    json.decodeFromJsonElement<MangaTimeLatestDto>(payload).items.map { it.toManga(sourceId, baseUrl, withDetails = false) }

internal fun parseMangaTimeSearch(json: Json, payload: JsonElement, sourceId: String, baseUrl: String): List<Manga> =
    json.decodeFromJsonElement<MangaTimeSearchDto>(payload).results
        .filter { !it.isBlocked }
        .mapNotNull { it.series?.toManga(sourceId, baseUrl, withDetails = false) }

internal fun parseMangaTimeDetails(json: Json, payload: JsonElement, sourceId: String, baseUrl: String): Manga =
    json.decodeFromJsonElement<MangaTimeSeriesDto>(payload).toManga(sourceId, baseUrl, withDetails = true)

internal fun parseMangaTimeChapters(
    json: Json, payload: JsonElement, baseUrl: String, slug: String,
): List<Chapter> =
    json.decodeFromJsonElement<MangaTimeChaptersDto>(payload).chapters.map { ch ->
        val locked = ch.isPremium || ch.isBlocked || !ch.isUnlocked
        Chapter(
            url = "$baseUrl/manga/$slug/chapter/${mangaTimeNumberLabel(ch.number)}",
            name = buildString {
                if (locked) append("🔒 ")
                append(ch.title?.takeIf { it.isNotBlank() } ?: "الفصل ${mangaTimeNumberLabel(ch.number)}")
            },
            number = ch.number.toFloat(),
            dateUploadMillis = ch.publishedAt?.let {
                runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
            },
            locked = locked,
        )
    }

internal fun parseMangaTimePages(
    json: Json, payload: JsonElement, baseUrl: String, chapterUrl: String,
): List<Page> {
    val dto = json.decodeFromJsonElement<MangaTimePagesDto>(payload)
    if (dto.pages.isEmpty()) {
        if (dto.isPremium || dto.isBlocked || !dto.isUnlocked) {
            throw ChapterLockedException("MangaTime chapter is premium/blocked: $chapterUrl")
        }
        throw IOException("MangaTime returned no pages for $chapterUrl")
    }
    return dto.pages.mapIndexed { i, url ->
        Page(i, if (url.startsWith("http")) url else "$baseUrl$url", mapOf("Referer" to baseUrl))
    }
}
