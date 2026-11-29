package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.MangaStatus
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import org.jsoup.Jsoup

/**
 * Azora (azorafly.com).
 *
 * The site's own front-end is a JS app backed by a JSON API at
 * `https://api.<domain>` — the same public API the website itself calls.
 * Endpoint shapes (`/api/query`, `/api/post`, `/api/chapters`, `/api/chapter`)
 * and the chapter lock flags follow that API's responses as observed live.
 *
 * NOTE (transparency): the route choice "use the site's JSON API instead of
 * scraping its HTML" was cross-checked against the open-source Keiyoushi
 * extensions reference (src/ar/azora + its Iken multisrc), as named in the
 * project brief. This implementation is original code written against the
 * API's live responses.
 *
 * Locked chapters (coins / time-lock / short-link) are flagged via
 * [Chapter.locked] and [pageList] refuses them with [ChapterLockedException].
 * We never attempt to bypass a lock.
 */
class AzoraSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val apiBase: String get() = baseUrl.replace("https://", "https://api.").trimEnd('/')

    // ------------------------------------------------------------- DTOs
    @Serializable
    private data class GenreDto(val id: Int = 0, val name: String = "")

    @Serializable
    private data class ChapterDto(
        val id: Long,
        val slug: String = "",
        val number: JsonPrimitive? = null,
        val title: String? = null,
        val createdAt: String? = null,
        val isLocked: Boolean? = null,
        val isTimeLocked: Boolean? = null,
        val isAccessible: Boolean? = null,
        val price: Int? = null,
        val chapterPurchased: Boolean? = null,
        val isPurchased: Boolean? = null,
    ) {
        val isLockedComputed: Boolean
            get() = isLocked == true || isTimeLocked == true || isAccessible == false ||
                ((price ?: 0) > 0 && chapterPurchased != true && isPurchased != true)
        val numberFloat: Float? get() = number?.content?.toFloatOrNull()
    }

    @Serializable
    private data class PostDto(
        val id: Long,
        val slug: String,
        val postTitle: String = "",
        val postContent: String? = null,
        val featuredImage: String? = null,
        val alternativeTitles: String? = null,
        val author: String? = null,
        val artist: String? = null,
        val seriesType: String? = null,
        val seriesStatus: String? = null,
        val isNovel: Boolean = false,
        val genres: List<GenreDto> = emptyList(),
        val chapters: List<ChapterDto> = emptyList(),
    ) {
        val isNovelComputed get() = isNovel || seriesType.equals("novel", ignoreCase = true)
    }

    @Serializable
    private data class QueryResponse(val posts: List<PostDto> = emptyList(), val totalCount: Int = 0)

    @Serializable
    private data class PostResponse(val post: PostDto, val totalChapterCount: Int? = null)

    @Serializable
    private data class ChaptersResponse(val post: ChapterListPost)

    @Serializable
    private data class ChapterListPost(val chapters: List<ChapterDto> = emptyList())

    @Serializable
    private data class PageImageDto(val url: String, val order: Int? = null)

    @Serializable
    private data class ChapterPagesDto(
        val images: List<PageImageDto> = emptyList(),
        val isPermanentlyLocked: Boolean = false,
        val isLockedByCoins: Boolean = false,
        val isShortLinkLocked: Boolean = false,
    )

    @Serializable
    private data class ChapterResponse(val chapter: ChapterPagesDto)

    // ------------------------------------------------------------- helpers
    private suspend fun apiGet(path: String): String {
        val text = http.getString("$apiBase$path", referer = baseUrl)
        if (MangaHttpClient.looksLikeChallenge(text)) {
            throw ChallengeRequiredException(id, "API returned an interstitial")
        }
        return text
    }

    private fun PostDto.toManga(chapterCount: Int? = null) = Manga(
        sourceId = this@AzoraSource.id,
        url = "$baseUrl/series/$slug#$id",
        title = postTitle,
        thumbnailUrl = featuredImage,
        author = author?.ifBlank { null },
        artist = artist?.ifBlank { null },
        description = postContent?.let { Jsoup.parse(it.replace("\n", "<br>")).wholeText().trim() }?.ifBlank { null },
        genres = genres.map { it.name }.filter { it.isNotBlank() },
        status = when (seriesStatus?.uppercase()) {
            "ONGOING", "COMING_SOON", "MASS_RELEASED" -> MangaStatus.ONGOING
            "COMPLETED" -> MangaStatus.COMPLETED
            "CANCELLED", "DROPPED" -> MangaStatus.CANCELLED
            else -> MangaStatus.UNKNOWN
        },
        alternativeTitles = alternativeTitles?.split(',', ';', '\n')?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList(),
        knownChapterCount = chapterCount ?: chapters.maxOfOrNull { (it.numberFloat ?: 0f).toInt() }
            ?.takeIf { chapters.isNotEmpty() },
    )

    private fun slugAndId(mangaUrl: String): Pair<String, Long?> {
        val clean = onActiveDomain(mangaUrl)
        val slug = clean.removePrefix("$baseUrl/series/").substringBefore('/').substringBefore('#')
        val idPart = clean.substringAfter('#', "").toLongOrNull()
        return slug to idPart
    }

    private fun ChapterDto.toChapter(seriesSlug: String) = Chapter(
        url = "$baseUrl/series/$seriesSlug/$slug#$id",
        name = buildString {
            if (isLockedComputed) append("🔒 ")
            append("الفصل ").append(number?.content ?: "?")
            if (!title.isNullOrBlank()) append(" - ").append(title)
        },
        number = numberFloat,
        dateUploadMillis = createdAt?.let {
            runCatching { java.time.Instant.parse(it).toEpochMilli() }.getOrNull()
        },
        locked = isLockedComputed,
    )

    // ------------------------------------------------------------- API
    override suspend fun search(query: String, page: Int): List<Manga> =
        queryApi(query, "totalViews", page)

    override suspend fun latestUpdates(page: Int): List<Manga> =
        queryApi("", "lastChapterAddedAt", page)

    private suspend fun queryApi(term: String, orderBy: String, page: Int): List<Manga> {
        val q = java.net.URLEncoder.encode(term.trim(), "UTF-8")
        val text = apiGet("/api/query?perPage=18&page=$page&searchTerm=$q&orderBy=$orderBy")
        val data = json.decodeFromString<QueryResponse>(text)
        return data.posts.filterNot { it.isNovelComputed }.map { it.toManga() }
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val (slug, _) = slugAndId(mangaUrl)
        val text = apiGet("/api/post?postSlug=${java.net.URLEncoder.encode(slug, "UTF-8")}")
        val data = json.decodeFromString<PostResponse>(text)
        if (data.post.isNovelComputed) throw IllegalArgumentException("Novels are not supported by this reader")
        return data.post.toManga(chapterCount = data.totalChapterCount)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val (slug, idPart) = slugAndId(mangaUrl)
        // /api/post embeds the chapter list; /api/chapters is the fallback the
        // site itself uses when the embedded list is shorter than the total.
        val text = apiGet("/api/post?postSlug=${java.net.URLEncoder.encode(slug, "UTF-8")}")
        val data = json.decodeFromString<PostResponse>(text)
        var chapters = data.post.chapters
        val total = data.totalChapterCount
        val postId = idPart ?: data.post.id
        if (total != null && total > chapters.size) {
            runCatching {
                val alt = json.decodeFromString<ChaptersResponse>(apiGet("/api/chapters?postId=$postId"))
                if (alt.post.chapters.size > chapters.size) chapters = alt.post.chapters
            }
        }
        return chapters.map { it.toChapter(slug) }
            .sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val chapterId = chapterUrl.substringAfter('#', "").toLongOrNull()
            ?: throw IllegalArgumentException("Chapter URL carries no id: $chapterUrl (re-fetch the chapter list)")
        val text = apiGet("/api/chapter?chapterId=$chapterId")
        val data = json.decodeFromString<ChapterResponse>(text)
        val ch = data.chapter
        when {
            ch.isLockedByCoins -> throw ChapterLockedException("Azora chapter $chapterId is coin-locked")
            ch.isPermanentlyLocked -> throw ChapterLockedException("Azora chapter $chapterId is permanently locked")
            ch.isShortLinkLocked -> throw ChapterLockedException("Azora chapter $chapterId is short-link locked")
        }
        return ch.images.sortedBy { it.order ?: Int.MAX_VALUE }
            .mapIndexed { i, img -> Page(i, img.url.replace(" ", "%20"), mapOf("Referer" to baseUrl)) }
    }
}
