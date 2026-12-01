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
import kotlinx.serialization.json.contentOrNull
import java.io.IOException

/**
 * Swat Manga — the team MOVED (found 2026-12-01, v1.4.2): every old domain
 * is dead (swatmanga.me parked, swatscans.com unreachable, swatmanga.co
 * "website has been stopped", goldragon.me parked). Their Telegram channel
 * (t.me/mangaswat) now posts chapter links at **meshmanga.com** — title
 * "Swat Manga", links to the team's official app/accounts.
 *
 * meshmanga.com is a Next.js shell; the data comes from the team's public
 * Django REST API at `https://appswat.com/v2/api/v2/` (the same API their
 * own app uses). Everything below was proven live on 2026-12-01:
 *  - list:    GET /series/?page=N            (default order = recently updated)
 *  - search:  GET /series/?search=<q>&page=N
 *  - details: GET /series/<id>/
 *  - chapters:GET /series/<id>/chapters/?page=N   (paginated via `next`)
 *  - pages:   GET /chapters/<chapterId>/     → images[{image, order}]
 * Work URLs keep the public web shape `$baseUrl/series/<id>` (the same
 * links the team posts), and the numeric id drives the API calls.
 */
class SwatSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private var lastCallAtMillis = 0L

    private suspend fun apiGet(path: String): String {
        // ~1 request/second pacing on the API (Keiyoushi rateLimit(1)
        // parity — the team's API throttles aggressive clients).
        val wait = 1_000L - (System.currentTimeMillis() - lastCallAtMillis)
        if (lastCallAtMillis != 0L && wait > 0) kotlinx.coroutines.delay(wait)
        lastCallAtMillis = System.currentTimeMillis()
        try {
            return http.getString(API_BASE + path, referer = baseUrl)
        } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
            throw ChallengeRequiredException(id, "Swat API blocked by a bot challenge (HTTP ${e.statusCode})")
        } catch (e: IOException) {
            if (NetworkErrors.isTransportFailure(e)) {
                throw SourceSiteDownException(id, "Swat API unreachable (${e.javaClass.simpleName})")
            }
            throw e
        }
    }

    override suspend fun latestUpdates(page: Int): List<Manga> =
        // Keiyoushi parity (SOURCES-AUDIT 2026-12-01): the releases feed is
        // the site's real "latest updates" stream (ordered by chapter
        // release time), not the general series catalogue.
        parseSwatReleases(json, apiGet("/series/releases/?page=$page"), id, baseUrl)

    override suspend fun search(query: String, page: Int): List<Manga> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        return parseSwatSeriesList(json, apiGet("/series/?search=$q&page=$page"), id, baseUrl)
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val seriesId = swatSeriesIdOf(mangaUrl)
            ?: throw IOException("bad Swat series url: $mangaUrl")
        return parseSwatSeriesDetails(json, apiGet("/series/$seriesId/"), id, baseUrl)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val seriesId = swatSeriesIdOf(mangaUrl)
            ?: throw IOException("bad Swat series url: $mangaUrl")
        val all = mutableListOf<Chapter>()
        var page = 1
        while (page <= MAX_CHAPTER_PAGES) {
            val text = apiGet("/series/$seriesId/chapters/?page=$page")
            val (chapters, hasNext) = parseSwatChapterPage(json, text, baseUrl, seriesId)
            all += chapters
            if (!hasNext || chapters.isEmpty()) break
            page++
        }
        return all.sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val chapterId = chapterUrl.trimEnd('/').substringAfterLast('/')
            .takeIf { it.all { c -> c.isDigit() } }
            ?: throw IOException("bad Swat chapter url: $chapterUrl")
        return parseSwatChapterPages(json, apiGet("/chapters/$chapterId/"), baseUrl)
    }

    companion object {
        const val API_BASE = "https://appswat.com/v2/api/v2"
        /** Runaway guard only (v1.4.3): the walk normally stops on the
         *  API's hasNext=false or an empty page — 500 pages is far beyond
         *  any real series, so this never truncates a chapter list. */
        const val MAX_CHAPTER_PAGES = 500
    }
}

// ---------------------------------------------------------------------------
// DTOs + pure parsing (internal so unit tests can pin the live shapes)
// ---------------------------------------------------------------------------

@Serializable
internal data class SwatPosterDto(val medium: String? = null, val thumbnail: String? = null)

@Serializable
internal data class SwatNamedDto(val id: Int = 0, val name: String = "")

@Serializable
internal data class SwatSeriesDto(
    val id: Int,
    val title: String = "",
    val slug: String = "",
    val story: String? = null,
    val alternative: String? = null,
    // Live drift found 2026-12-01 (v1.4.2): author/artist arrive either as
    // a plain string OR as an object {"id":…,"name":…} depending on the
    // series — decoding String-only killed the details call.
    @Serializable(with = SwatPersonSerializer::class) val author: String? = null,
    @Serializable(with = SwatPersonSerializer::class) val artist: String? = null,
    val poster: SwatPosterDto? = null,
    val status: SwatNamedDto? = null,
    val type: SwatNamedDto? = null,
    val genres: List<SwatNamedDto> = emptyList(),
)

/** A person field that arrives as "name" or {"id":…,"name":"…"}. */
internal object SwatPersonSerializer : kotlinx.serialization.KSerializer<String?> {
    override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
        "SwatPerson", kotlinx.serialization.descriptors.PrimitiveKind.STRING,
    )
    override fun serialize(encoder: kotlinx.serialization.encoding.Encoder, value: String?) {
        if (value == null) encoder.encodeNull() else encoder.encodeString(value)
    }
    override fun deserialize(decoder: kotlinx.serialization.encoding.Decoder): String? {
        val element = (decoder as? kotlinx.serialization.json.JsonDecoder)?.decodeJsonElement()
            ?: return null
        return when (element) {
            is kotlinx.serialization.json.JsonPrimitive -> element.contentOrNull
            is kotlinx.serialization.json.JsonObject ->
                (element["name"] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
            else -> null
        }
    }
}

@Serializable
internal data class SwatSeriesListDto(
    val count: Int = 0,
    val next: String? = null,
    val results: List<SwatSeriesDto> = emptyList(),
)

@Serializable
internal data class SwatReleaseDto(
    val serie_id: Long = 0,
    val title: String = "",
    val slug: String = "",
    val poster: SwatPosterDto? = null,
)

@Serializable
internal data class SwatReleaseListDto(
    val count: Int = 0,
    val next: String? = null,
    val results: List<SwatReleaseDto> = emptyList(),
)

@Serializable
internal data class SwatChapterDto(
    val id: Int,
    val title: String = "",
    val chapter: String = "",
    val created_at: String? = null,
)

@Serializable
internal data class SwatChapterListDto(
    val count: Int = 0,
    val next: String? = null,
    val results: List<SwatChapterDto> = emptyList(),
)

@Serializable
internal data class SwatPageImageDto(val image: String = "", val order: Int = 0)

@Serializable
internal data class SwatChapterDetailDto(val images: List<SwatPageImageDto> = emptyList())

/** The numeric series id inside a `$baseUrl/series/<id>` work URL. */
internal fun swatSeriesIdOf(url: String): String? =
    url.substringAfter("/series/", "").substringBefore('/').substringBefore('?')
        .takeIf { it.isNotEmpty() && it.all { c -> c.isDigit() } }

internal fun swatStatusOf(statusName: String?): MangaStatus = when {
    statusName == null -> MangaStatus.UNKNOWN
    statusName.contains("مستمر") || statusName.contains("ongoing", true) -> MangaStatus.ONGOING
    statusName.contains("مكتمل") || statusName.contains("completed", true) -> MangaStatus.COMPLETED
    statusName.contains("متوقف") || statusName.contains("hiatus", true) -> MangaStatus.HIATUS
    else -> MangaStatus.UNKNOWN
}

private fun SwatSeriesDto.toManga(sourceId: String, baseUrl: String, withDetails: Boolean) = Manga(
    sourceId = sourceId,
    url = "$baseUrl/series/$id",
    title = title,
    thumbnailUrl = poster?.medium ?: poster?.thumbnail,
    author = author?.ifBlank { null },
    artist = artist?.ifBlank { null },
    description = if (withDetails) story?.trim()?.ifBlank { null } else null,
    genres = genres.map { it.name }.filter { it.isNotBlank() } +
        listOfNotNull(type?.name?.ifBlank { null }),
    status = swatStatusOf(status?.name),
    alternativeTitles = if (withDetails) {
        alternative?.split('|')?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()
    } else emptyList(),
)

internal fun parseSwatSeriesList(json: Json, text: String, sourceId: String, baseUrl: String): List<Manga> =
    json.decodeFromString<SwatSeriesListDto>(text).results.map { it.toManga(sourceId, baseUrl, withDetails = false) }

/** Parse a `GET /series/releases/` response (the latest-updates feed). */
internal fun parseSwatReleases(json: Json, text: String, sourceId: String, baseUrl: String): List<Manga> =
    json.decodeFromString<SwatReleaseListDto>(text).results
        .filter { it.serie_id > 0 && it.title.isNotBlank() }
        .map { r ->
            Manga(
                sourceId = sourceId,
                url = "$baseUrl/series/${r.serie_id}",
                title = r.title.trim(),
                thumbnailUrl = r.poster?.medium ?: r.poster?.thumbnail,
            )
        }

internal fun parseSwatSeriesDetails(json: Json, text: String, sourceId: String, baseUrl: String): Manga =
    json.decodeFromString<SwatSeriesDto>(text).toManga(sourceId, baseUrl, withDetails = true)

/** Returns the page's chapters plus whether another page exists (`next`). */
internal fun parseSwatChapterPage(
    json: Json, text: String, baseUrl: String, seriesId: String,
): Pair<List<Chapter>, Boolean> {
    val dto = json.decodeFromString<SwatChapterListDto>(text)
    val chapters = dto.results.map { ch ->
        Chapter(
            url = "$baseUrl/series/$seriesId/chapters/${ch.id}",
            name = ch.title.ifBlank { "الفصل ${ch.chapter}" },
            number = ch.chapter.toFloatOrNull(),
            dateUploadMillis = ch.created_at?.let {
                runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
            },
        )
    }
    return chapters to (dto.next != null)
}

internal fun parseSwatChapterPages(json: Json, text: String, baseUrl: String): List<Page> =
    json.decodeFromString<SwatChapterDetailDto>(text).images
        .filter { it.image.isNotBlank() }
        .sortedBy { it.order }
        .mapIndexed { i, img -> Page(i, img.image, mapOf("Referer" to baseUrl)) }
