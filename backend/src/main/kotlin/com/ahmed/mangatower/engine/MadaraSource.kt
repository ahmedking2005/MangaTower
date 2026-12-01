package com.ahmed.mangatower.engine

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.net.MangaHttpClient
import com.ahmed.mangatower.source.AbstractSource
import com.ahmed.mangatower.source.ChallengeRequiredException
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element

/**
 * Per-site deviations from the stock wp-manga (Madara) markup.
 * Defaults below were taken from the sites' own live HTML.
 */
data class MadaraConfig(
    /** Path segment that prefixes manga pages: "$base/<mangaPath>/<slug>/". */
    val mangaPath: String = "manga",
    /** Path of the archive/listing page used for latest updates, when it
     *  differs from [mangaPath] (Hizo Manga: series live under /content/<id>
     *  but the archive lives at /series/). Null = same as [mangaPath]. */
    val listingPath: String? = null,
    /** The theme lazy-loads chapters through wp-admin/admin-ajax.php
     *  (action=manga_get_chapters), which returns the WHOLE chapter list in
     *  one response — used FIRST, before any pagination (v1.4.3). */
    val chaptersViaAdminAjax: Boolean = false,
    val itemSelector: String = "div.page-item-detail",
    val titleSelector: String = "div.post-title a, h3.h5 a, div.post-title h3 a",
    val coverSelector: String = "img",
    val chapterLinkSelector: String = "li.wp-manga-chapter > a",
)

/**
 * Generic engine for WordPress sites running the wp-manga (Madara) plugin.
 *
 * URL shapes (observed on the live sites):
 *  - search:  `$base/?s=<q>&post_type=wp-manga` (paged via `$base/page/<n>/?s=…`)
 *  - browse:  `$base/<mangaPath>/?m_orderby=latest|views` (paged via `…/page/<n>/…`)
 *  - manga:   `$base/<mangaPath>/<slug>/`
 *  - chapter: `$base/<mangaPath>/<slug>/<chapter-slug>/`
 *  - chapter images live in `div.page-break img` / `div.reading-content img`.
 */
open class MadaraSource(
    config: SourceConfig,
    http: MangaHttpClient,
    protected val madara: MadaraConfig = MadaraConfig(),
) : AbstractSource(config, http) {

    // ------------------------------------------------------------- listings
    override suspend fun search(query: String, page: Int): List<Manga> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val url = if (page <= 1) "$baseUrl/?s=$q&post_type=wp-manga"
                  else "$baseUrl/page/$page/?s=$q&post_type=wp-manga"
        return parseListing(getDoc(url))
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val path = madara.listingPath ?: madara.mangaPath
        val url = if (page <= 1) "$baseUrl/$path/?m_orderby=latest"
                  else "$baseUrl/$path/page/$page/?m_orderby=latest"
        return parseListing(getDoc(url))
    }

    protected open fun parseListing(doc: Document): List<Manga> {
        // Stock Madara cards, then the c-tabs search layout some themes use.
        val items = doc.select(madara.itemSelector).ifEmpty {
            doc.select("div.c-tabs-item__content, div.c-tabs-item, div.tab-item")
        }
        val parsed = items.mapNotNull { item ->
            val link = item.selectFirst(madara.titleSelector)
                ?: item.selectFirst("div.tab-thumb a, div.item-thumb a, a[href]")
                ?: return@mapNotNull null
            val href = link.attr("abs:href").ifBlank { return@mapNotNull null }
            // Series links only: /<mangaPath>/<slug>/ with nothing after the slug
            // (chapter links have an extra segment and must not become "works").
            val segments = href.substringAfter("://").substringAfter('/').trim('/').split('/')
            if (segments.size != 2 || segments[0] != madara.mangaPath) return@mapNotNull null
            val img = item.selectFirst(madara.coverSelector)
            val title = link.text().trim().ifBlank { link.attr("title").trim() }
                .ifBlank { img?.attr("alt")?.trim().orEmpty() }
            if (title.isBlank()) return@mapNotNull null
            Manga(
                sourceId = id,
                url = onActiveDomain(href),
                title = title,
                thumbnailUrl = img?.let { imageUrlOf(it) },
            )
        }.distinctBy { it.url }
        if (parsed.isEmpty()) {
            // An empty parse on a page that carries none of the theme's listing
            // structure is almost always an anti-bot stub that slipped past the
            // marker check — surface it as a challenge instead of "no results".
            val looksLikeListing = doc.select("div.page-item-detail, div.c-tabs-item, div.tab-item, .search-wrap, .nothing-found, .no-results").isNotEmpty() ||
                doc.body()?.wholeText()?.contains("Nothing Found", ignoreCase = true) == true ||
                doc.body()?.wholeText()?.contains("لا توجد نتائج") == true
            if (!looksLikeListing) {
                throw ChallengeRequiredException(id, "empty listing parse — likely an anti-bot stub page")
            }
        }
        return parsed
    }

    // ------------------------------------------------------------- details
    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val doc = getDoc(onActiveDomain(mangaUrl))
        return parseDetails(doc, onActiveDomain(mangaUrl))
    }

    protected open fun parseDetails(doc: Document, url: String): Manga {
        val title = doc.selectFirst("div.post-title h1")?.text()?.trim()
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: ""
        val cover = doc.selectFirst("div.summary_image img")?.let { imageUrlOf(it) }
            ?: doc.selectFirst("meta[property=og:image]")?.attr("content")
        val description = doc.selectFirst("div.description-summary div.summary__content, div.manga-summary, div.post-content div.post-content_item .summary-content")
            ?.wholeText()?.trim()?.ifBlank { null }
            ?: doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
        val genres = doc.select("div.genres-content a").map { it.text().trim() }.filter { it.isNotBlank() }
        val author = metaRowValue(doc, "المؤلف", "Author")
        val artist = metaRowValue(doc, "الرسام", "Artist")
        val statusText = metaRowValue(doc, "الحالة", "Status")?.lowercase().orEmpty()
        val status = when {
            statusText.contains("ongoing") || statusText.contains("مستمر") -> MangaStatus.ONGOING
            statusText.contains("completed") || statusText.contains("مكتمل") -> MangaStatus.COMPLETED
            statusText.contains("hiatus") || statusText.contains("متوقف") -> MangaStatus.HIATUS
            statusText.contains("canceled") || statusText.contains("cancelled") || statusText.contains("ملغي") -> MangaStatus.CANCELLED
            else -> MangaStatus.UNKNOWN
        }
        return Manga(
            sourceId = id, url = url, title = title, thumbnailUrl = cover,
            author = author, artist = artist, description = description,
            genres = genres, status = status,
        )
    }

    private fun metaRowValue(doc: Document, vararg labels: String): String? {
        for (item in doc.select("div.post-content div.post-content_item")) {
            val heading = item.selectFirst("h5, .summary-heading")?.text()?.trim() ?: continue
            if (labels.any { heading.contains(it, ignoreCase = true) }) {
                val v = item.selectFirst("div.summary-content, .summary-content")?.text()?.trim()
                if (!v.isNullOrBlank()) return v
            }
        }
        return null
    }

    // ------------------------------------------------------------- chapters
    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        // v1.4.3 (the Tachiyomi/Mihon pattern for huge chapter lists):
        // where the theme offers a BULK one-shot fetch — wp-manga's
        // admin-ajax action=manga_get_chapters returns the entire list in
        // a single response — use it INSTEAD of walking pages. Only when
        // it yields nothing do we fall back to inline + pagination below.
        var bulkTried = false
        if (madara.chaptersViaAdminAjax) {
            bulkTried = true
            val bulk = runCatching { fetchChaptersBulk(doc, active) }.getOrDefault(emptyList())
            if (bulk.isNotEmpty()) return bulk
        }
        var chapters = parseChapters(doc)
        var chapterDoc = doc
        if (chapters.isEmpty()) {
            // Newer wp-manga builds lazy-load the chapter list from <mangaUrl>ajax/chapters/
            runCatching {
                val ajaxDoc = org.jsoup.Jsoup.parse(postFormHtml("${active.trimEnd('/')}/ajax/chapters/", emptyMap(), active), active)
                val ajaxChapters = parseChapters(ajaxDoc)
                if (ajaxChapters.isNotEmpty()) {
                    chapters = ajaxChapters
                    chapterDoc = ajaxDoc
                }
            }
        }
        if (chapters.isNotEmpty()) {
            // Madara paginates LONG chapter lists (3asq: 50 chapters per
            // page, 700 chapters = 14 pages): the list document ends with
            // div.pagination a[data-page], and the remaining pages come
            // from the same ajax endpoint as POST ajax/chapters/?t=<page>.
            // Fetch them all (Keiyoushi's 2026-10-24 3asq fix) instead of
            // silently truncating the list at the first page. The walk
            // stops on EXHAUSTION — a page that adds no new chapter —
            // not on an arbitrary page cap.
            val totalPages = madaraChapterListPages(chapterDoc)
            if (totalPages > 1) {
                val merged = LinkedHashMap<String, Chapter>()
                chapters.forEach { merged[it.url] = it }
                var p = 2
                while (p <= totalPages && p <= MAX_CHAPTER_LIST_PAGES) {
                    val before = merged.size
                    runCatching {
                        val pageDoc = org.jsoup.Jsoup.parse(
                            postFormHtml("${active.trimEnd('/')}/ajax/chapters/?t=$p", emptyMap(), active), active,
                        )
                        parseChapters(pageDoc).forEach { merged.putIfAbsent(it.url, it) }
                    }
                    if (merged.size == before) break
                    p++
                }
                chapters = merged.values.toList()
            }
        }
        if (chapters.isEmpty() && madara.chaptersViaAdminAjax && !bulkTried) {
            chapters = runCatching { fetchChaptersBulk(doc, active) }.getOrDefault(emptyList())
        }
        return chapters
    }

    /** wp-manga's bulk chapter endpoint: one admin-ajax POST returns the
     *  series' ENTIRE chapter list. Empty when the theme doesn't offer it. */
    private suspend fun fetchChaptersBulk(doc: Document, active: String): List<Chapter> {
        val postId = doc.selectFirst("[data-id]")?.attr("data-id")
            ?: Regex("""manga_id["']?\s*[:=]\s*["']?(\d+)""").find(doc.html())?.groupValues?.get(1)
            ?: return emptyList()
        val html = postFormHtml(
            "$baseUrl/wp-admin/admin-ajax.php",
            mapOf("action" to "manga_get_chapters", "manga" to postId),
            active,
        )
        return parseChapters(org.jsoup.Jsoup.parse(html, baseUrl))
    }

    protected open fun parseChapters(doc: Document): List<Chapter> {
        return doc.select(madara.chapterLinkSelector).mapNotNull { a ->
            val href = a.attr("abs:href").ifBlank { return@mapNotNull null }
            val name = a.text().trim().ifBlank { return@mapNotNull null }
            val li = a.parent()
            val locked = li?.let {
                it.hasClass("locked") || it.selectFirst("i.fa-lock, .fa-lock, [class*=lock]") != null
            } ?: false
            Chapter(
                url = onActiveDomain(href),
                name = name,
                number = extractChapterNumber(name) ?: extractChapterNumber(href),
                dateUploadMillis = li?.selectFirst("span.chapter-release-date i, span.chapter-release-date")
                    ?.text()?.trim()?.let { parseRelativeOrAbsoluteDate(it) },
                locked = locked,
            )
        }.distinctBy { it.url }
    }

    // ------------------------------------------------------------- pages
    override suspend fun pageList(chapterUrl: String): List<Page> {
        val active = onActiveDomain(chapterUrl)
        val doc = getDoc(active, referer = baseUrl)
        val imgs = doc.select("div.page-break img, div.reading-content img, img.wp-manga-chapter-img")
        val seen = LinkedHashSet<String>()
        val pages = mutableListOf<Page>()
        for (img in imgs) {
            val src = imageUrlOf(img) ?: continue
            if (!seen.add(src)) continue
            pages += Page(pages.size, src, mapOf("Referer" to active))
        }
        return pages
    }

    // ------------------------------------------------------------- helpers
    protected fun imageUrlOf(img: Element): String? {
        for (attr in listOf("data-src", "data-lazy-src", "src", "data-cfsrc")) {
            val v = img.attr(attr).trim()
            if (v.isNotBlank() && !v.endsWith("loading.gif") && !v.contains("placeholder")) {
                return img.attr("abs:$attr").ifBlank { v }
            }
        }
        return null
    }

    protected fun extractChapterNumber(text: String): Float? {
        val m = Regex("""(\d+(?:\.\d+)?)""").findAll(text).lastOrNull() ?: return null
        return m.groupValues[1].toFloatOrNull()
    }

    /** Madara shows either "x hours ago"-style relative dates (often Arabic) or absolute dates. */
    protected open fun parseRelativeOrAbsoluteDate(text: String): Long? {
        val now = System.currentTimeMillis()
        val num = Regex("""\d+""").find(text)?.value?.toLongOrNull()
        if (num != null) {
            val unitMillis = when {
                text.contains("second") || text.contains("ثاني") -> 1_000L
                text.contains("minute") || text.contains("دقيق") -> 60_000L
                text.contains("hour") || text.contains("ساع") -> 3_600_000L
                text.contains("day") || text.contains("يوم") || text.contains("أيام") -> 86_400_000L
                text.contains("week") || text.contains("أسبوع") || text.contains("اسبوع") -> 604_800_000L
                text.contains("month") || text.contains("شهر") -> 2_592_000_000L
                text.contains("year") || text.contains("سن") -> 31_536_000_000L
                else -> null
            }
            if (unitMillis != null) return now - num * unitMillis
        }
        for (pattern in listOf("MMMM d, yyyy", "yyyy-MM-dd", "dd-MM-yyyy", "MM/dd/yyyy")) {
            try {
                val fmt = java.text.SimpleDateFormat(pattern, java.util.Locale.ENGLISH)
                return fmt.parse(text)?.time
            } catch (_: Exception) { /* try next */ }
        }
        return null
    }

    private companion object {
        /** Runaway guard for chapter-list pagination — NOT a content cap:
         *  the walk stops on exhaustion (a page adding no new chapter)
         *  long before this. 500 pages × ~50 chapters ≈ 25,000 chapters,
         *  far beyond any real series (3asq's longest walk: 14 pages). */
        const val MAX_CHAPTER_LIST_PAGES = 500
    }
}

/**
 * How many pages a Madara chapter list spans, read from the pagination the
 * theme renders at the end of the list (`div.pagination a[data-page]`).
 * 1 when the list is not paginated. Pure — unit-tested.
 */
internal fun madaraChapterListPages(doc: org.jsoup.nodes.Document): Int =
    doc.select("div.pagination a[data-page]")
        .mapNotNull { it.attr("data-page").toIntOrNull() }
        .maxOrNull() ?: 1
