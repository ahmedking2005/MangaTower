package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.net.MangaHttpClient
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/**
 * ProComic (procomic.pro) — custom platform with a public JSON API.
 *
 * API contract (the site's own public API; endpoint/field shapes cross-checked
 * against the approved open-source Keiyoushi reference, src/ar/procomic,
 * Apache-2.0 — see BACKEND-REPORT.md "Open-source adoptions"):
 *  - listing: GET /api/public/content?search=&sort=latest_chapter|popular&limit=&page=
 *  - details: GET /api/public/content/<id>
 *  - chapters:GET /api/public/<type>/<contentId>/chapters?limit=&order=desc&page=
 *  - web URLs: /ar/<slug>-<id> and /ar/chapter/<slug>-<number>-<chapterId>
 *
 * TURNSTILE BOUNDARY (by design, never bypassed): deeper pages/filters
 * answer 403 unless the request carries an `x-turnstile-token` minted by
 * solving Cloudflare Turnstile on the site's series page (tokens live
 * ~5 minutes). In the app, the user solves it once in a WebView; the token
 * is then handed to [setTurnstileToken] and cookies persist in the shared
 * jar. Without a token, a 403 surfaces as [ChallengeRequiredException].
 * The listing endpoint also 403s calls made < ~5 s apart, so listing
 * calls are paced here.
 *
 * LIVE RECHECK (2026-12-01, v1.4.2): from the test network even listing
 * page 1 answered 403 {"message":"Turnstile token required"} — the
 * "first page is public" note no longer held there. The behaviour is
 * unchanged either way: content is requested first and verification is
 * demanded only when the API actually refuses. Two loop bugs were fixed:
 * the harvested token is now really sent (it never was), and the WebView
 * verification opens /ar/series where the widget actually lives. When a
 * token expires (~5 min) only the refused call asks for verification
 * again — the source is never blocked pre-emptively.
 *
 * Reader pages: the chapter page's server-rendered payload embeds direct
 * image URLs (app.procomic.pro/chapters/<seriesId>/<chapterId>/p<N>/…);
 * those are extracted in order. If a chapter page carries none (browser-only
 * reader), [ChallengeRequiredException] is thrown.
 */
class ProComicSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    override val needsCaptcha: Boolean get() = true

    /** The Turnstile widget lives on the series page (verified live
     *  2026-12-01 in the site's own JS bundle: sitekey rendered by the
     *  /ar/series page component) — NOT on the homepage. Opening the
     *  homepage for verification was one half of the endless loop: the
     *  widget never rendered, so no token was ever minted. */
    override val verificationUrl: String get() = "$baseUrl/$lang/series"

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val lang = "ar"

    @Volatile private var turnstileToken: String? = null
    @Volatile private var tokenMintedAt: Long = 0

    /** Hand a Turnstile token obtained from the app's WebView flow to the scraper. */
    fun setTurnstileToken(token: String) {
        turnstileToken = token
        tokenMintedAt = System.currentTimeMillis()
    }

    private val tokenIfFresh: String?
        get() = turnstileToken?.takeIf { System.currentTimeMillis() - tokenMintedAt < 4 * 60_000 }

    // Listing pacing: the API rejects calls closer than ~5 s.
    private val listingMutex = Mutex()
    @Volatile private var lastListingAt = 0L
    private suspend fun paceListing() {
        listingMutex.withLock {
            val wait = 5_500 - (System.currentTimeMillis() - lastListingAt)
            if (wait > 0 && lastListingAt != 0L) delay(wait)
            lastListingAt = System.currentTimeMillis()
        }
    }

    @Serializable
    private data class MetaDto(val page: Int = 1, val pages: Int = 1)
    @Serializable
    private data class ContentPageDto(val data: List<ContentDto> = emptyList(), val meta: MetaDto = MetaDto())
    @Serializable
    private data class MetadataDto(
        @Serializable(with = StringOrListSerializer::class) val author: String? = null,
        @Serializable(with = StringOrListSerializer::class) val artist: String? = null,
        val origin: String? = null, val year: String? = null,
        val genres: List<String>? = null, val tags: List<String>? = null,
        val altTitles: List<String>? = null, val originalTitle: String? = null,
        val coverImage: String? = null,
    )
    @Serializable
    private data class ContentDto(
        val id: Int,
        val title: String = "",
        val slug: String = "",
        val type: String = "",
        val description: String? = null,
        val progress: String? = null,
        val thumbnail: String? = null,
        val coverImage: String? = null,
        @SerialName("cdn_path") val cdnPath: String = "app",
        val metadata: MetadataDto? = null,
        val isBlockedSeries: Boolean = false,
    ) {
        val isReadable get() = type != "novel" && !isBlockedSeries
        fun coverUrl(host: String): String? {
            val cover = coverImage ?: metadata?.coverImage ?: thumbnail ?: return null
            return if (cover.startsWith("/")) "https://$cdnPath.$host$cover" else cover
        }
    }

    @Serializable
    private data class ChapterPageDto(val data: List<ChapterDto> = emptyList(), val total: Int = 0)
    @Serializable
    private data class ChapterDto(
        val id: Int,
        @SerialName("chapter_number") val number: String = "",
        val title: String? = null,
        val language: String = "",
        @SerialName("published_at") val publishedAt: String? = null,
        val lockedForever: Boolean = false,
        val lockedByCoins: Boolean = false,
        val lockedByShortlink: Boolean = false,
        val lockedByExclusive: Boolean = false,
    ) {
        val isLocked get() = lockedForever || lockedByCoins || lockedByShortlink || lockedByExclusive
    }

    private val host get() = baseUrl.removePrefix("https://").removePrefix("http://")

    /** The API returns author/artist either as a string or as a list of names. */
    private object StringOrListSerializer : kotlinx.serialization.KSerializer<String?> {
        override val descriptor = kotlinx.serialization.descriptors.PrimitiveSerialDescriptor(
            "StringOrList", kotlinx.serialization.descriptors.PrimitiveKind.STRING,
        )
        override fun serialize(encoder: Encoder, value: String?) {
            if (value == null) encoder.encodeNull() else encoder.encodeString(value)
        }
        override fun deserialize(decoder: Decoder): String? {
            val element = (decoder as? JsonDecoder)?.decodeJsonElement() ?: return null
            return when (element) {
                is JsonPrimitive -> element.contentOrNull
                is JsonArray -> {
                    val joined = element
                        .mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                        .joinToString(", ")
                    if (joined.isBlank()) null else joined
                }
                else -> null
            }
        }
    }

    private fun ContentDto.toManga() = Manga(
        sourceId = this@ProComicSource.id,
        url = "$baseUrl/$lang/$slug-${id}#$type",
        title = title,
        thumbnailUrl = coverUrl(host),
        author = metadata?.author,
        artist = metadata?.artist,
        description = description?.trim()?.ifBlank { null },
        genres = listOfNotNull(type.takeIf { it.isNotBlank() }) + (metadata?.genres ?: emptyList()),
        status = when (progress?.trim()) {
            "مستمر" -> MangaStatus.ONGOING
            "مكتمل" -> MangaStatus.COMPLETED
            "متوقف", "متوقف من الراو" -> MangaStatus.HIATUS
            else -> MangaStatus.UNKNOWN
        },
        alternativeTitles = metadata?.altTitles ?: emptyList(),
    )

    /** GET against the public API with the fresh Turnstile token attached
     *  (v1.4.2) and uniform refusal handling: any 403 / classified bot
     *  challenge becomes [ChallengeRequiredException]. */
    private suspend fun apiGet(url: String, referer: String?): String {
        val tokenHeaders = tokenIfFresh?.let { mapOf("x-turnstile-token" to it) } ?: emptyMap()
        return try {
            http.getString(url, referer = referer, headers = tokenHeaders)
        } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
            throw ChallengeRequiredException(id, "API blocked by a bot challenge (HTTP ${e.statusCode})")
        } catch (e: java.io.IOException) {
            if (e.message?.contains("HTTP 403") == true) {
                throw ChallengeRequiredException(id, "API needs a Turnstile token (HTTP 403)")
            }
            throw e
        }
    }

    private suspend fun listing(query: String, sort: String, page: Int): List<Manga> {
        paceListing()
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "$baseUrl/api/public/content?search=$q&sort=$sort&limit=20&page=$page"
        // v1.4.2 FIX: the harvested token is actually SENT now (via apiGet).
        // Before this build setTurnstileToken() stored the token and
        // nothing ever read it — the other half of the endless verification
        // loop. The header name was confirmed from the site's own bundle.
        val text = apiGet(url, referer = "$baseUrl/$lang/series")
        val data = json.decodeFromString<ContentPageDto>(text)
        return data.data.filter { it.isReadable }.map { it.toManga() }
    }

    override suspend fun search(query: String, page: Int): List<Manga> = listing(query, "latest_chapter", page)

    override suspend fun latestUpdates(page: Int): List<Manga> = listing("", "latest_chapter", page)

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val idPart = mangaUrl.substringAfterLast('-').substringBefore('#')
        val text = apiGet("$baseUrl/api/public/content/$idPart", referer = baseUrl)
        return json.decodeFromString<ContentDto>(text).toManga()
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val contentId = mangaUrl.substringAfterLast('-').substringBefore('#')
        val type = mangaUrl.substringAfter('#', "").ifBlank { "manga" }
        val slug = mangaUrl.removePrefix("$baseUrl/$lang/").substringBeforeLast('-')
        val limit = 100
        val all = mutableListOf<ChapterDto>()
        var page = 1
        while (true) {
            val text = apiGet(
                "$baseUrl/api/public/$type/$contentId/chapters?limit=$limit&order=desc&page=$page",
                referer = baseUrl,
            )
            val data = json.decodeFromString<ChapterPageDto>(text)
            all += data.data
            if (all.size >= data.total || data.data.isEmpty()) break
            page++
            // Runaway guard only (v1.4.3): the normal stop is the API's
            // own total / an empty page above. 200 pages × 100 = 20,000
            // chapters — the old hard stop at page 20 could truncate a
            // series with more than 2,000 chapters.
            if (page > 200) break
        }
        return all.filter { it.language.equals("AR", true) }.map { ch ->
            Chapter(
                url = "$baseUrl/$lang/chapter/$slug-${ch.number}-${ch.id}",
                name = buildString {
                    if (ch.isLocked) append("🔒 ")
                    append("الفصل ").append(ch.number)
                    if (!ch.title.isNullOrBlank() && ch.title != ch.number) append(" - ").append(ch.title)
                },
                number = ch.number.toFloatOrNull(),
                dateUploadMillis = ch.publishedAt?.let { runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull() },
                locked = ch.isLocked,
            )
        }.sortedByDescending { it.number ?: 0f }
    }

    private val pageUrlRegex = Regex("""https://app\.procomic\.pro/chapters/\d+/\d+/p(\d+)/[^"'\s\\]+""")

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val active = onActiveDomain(chapterUrl)
        val html = getHtml(active, referer = baseUrl)
        val found = pageUrlRegex.findAll(html)
            .map { m -> (m.groupValues[1].toIntOrNull() ?: Int.MAX_VALUE) to m.value.replace("\\", "") }
            .distinctBy { it.second }
            .sortedBy { it.first }
            .toList()
        if (found.isEmpty()) {
            throw ChallengeRequiredException(
                id,
                "chapter page embeds no direct page images — ProComic's reader may require a browser (Turnstile) session for this chapter",
            )
        }
        return found.mapIndexed { i, (_, u) -> Page(i, u, mapOf("Referer" to active)) }
    }
}
