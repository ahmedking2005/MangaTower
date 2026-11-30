package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.MangaStatus
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import org.jsoup.nodes.Document

/**
 * ARES Manga (fl-ares.com, also aresmanga.com) — a custom Next.js platform
 * whose pages are server-rendered, so plain HTML parsing works:
 *  - series:  `$base/manga/<slug>` (cards are `a.mc-item`)
 *  - chapter: `$base/manga/<slug>/chapter/<number>`
 *  - images:  served from `media.fl-ares.com`
 *
 * The site runs a points/"lightning" (⚡) system: chapters that cost points
 * are flagged [Chapter.locked] when a price/lock marker sits next to their
 * link, and are never fetched. Only freely readable chapters are scraped.
 */
class AresSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    override suspend fun search(query: String, page: Int): List<Manga> {
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val candidates = listOf(
            "$baseUrl/catalog?search=$q",
            "$baseUrl/catalog?q=$q",
            "$baseUrl/search?q=$q",
        )
        for (url in candidates) {
            val found = runCatching { parseCards(getDoc(url)) }.getOrDefault(emptyList())
            if (found.isNotEmpty()) return found
        }
        return emptyList()
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val url = if (page <= 1) baseUrl else "$baseUrl/catalog?sort=by_date&order=desc&page=$page"
        val fromHome = parseCards(getDoc(url))
        if (fromHome.isNotEmpty()) return fromHome
        return parseCards(getDoc("$baseUrl/catalog?sort=by_date&order=desc"))
    }

    private fun parseCards(doc: Document): List<Manga> {
        val byUrl = LinkedHashMap<String, Manga>()
        for (a in doc.select("a.mc-item, a[href*=/manga/]")) {
            val href = a.attr("abs:href")
            val slug = mangaSlugOf(href) ?: continue
            val url = "$baseUrl/manga/$slug"
            if (byUrl.containsKey(url)) continue
            val img = a.selectFirst("img")
            val title = a.attr("title").ifBlank { img?.attr("alt").orEmpty() }
                .ifBlank { a.text().trim().lines().firstOrNull()?.trim().orEmpty() }
            if (title.isBlank() && img == null) continue
            byUrl[url] = Manga(
                sourceId = id, url = url, title = title.ifBlank { slug },
                thumbnailUrl = img?.let { im ->
                    listOf("data-src", "src").firstNotNullOfOrNull { attr -> im.attr(attr).ifBlank { null } }
                },
            )
        }
        return byUrl.values.toList()
    }

    private fun mangaSlugOf(href: String): String? {
        val prefix = "$baseUrl/manga/"
        if (!href.startsWith(prefix)) return null
        val rest = href.removePrefix(prefix).substringBefore('?').substringBefore('#').trim('/')
        if (rest.isEmpty() || rest.contains('/')) return null
        return rest
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?.substringBefore("|")?.trim()
            ?: doc.title().substringBefore("|").trim()
        val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        val description = doc.selectFirst("meta[property=og:description]")?.attr("content")?.trim()
            ?: doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
        val bodyText = doc.body()?.wholeText().orEmpty()
        val status = when {
            bodyText.contains("مكتمل") -> MangaStatus.COMPLETED
            bodyText.contains("مستمر") -> MangaStatus.ONGOING
            else -> MangaStatus.UNKNOWN
        }
        // Best-effort genres (v1.1): genre/category links on the work page.
        val genres = doc.select(
            "div.genres-content a, a[href*=/genre/], a[href*=/genres/], a[href*=/category/], a[href*=?genre=]",
        ).map { it.text().trim() }.filter { it.isNotBlank() }.distinct()
        return Manga(id, active, title, cover, description = description, genres = genres, status = status)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val slug = mangaSlugOf(active) ?: return emptyList()
        val prefix = "$baseUrl/manga/$slug/chapter/"
        val chapters = LinkedHashMap<String, Chapter>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href")
            if (!href.startsWith(prefix)) continue
            val tail = href.removePrefix(prefix).substringBefore('?').substringBefore('#').trim('/')
            if (tail.isEmpty() || tail.contains('/')) continue
            val number = tail.toFloatOrNull() ?: continue
            val context = (a.parent()?.wholeText() ?: "") + " " + a.wholeText()
            val locked = a.hasClass("locked") || a.parent()?.hasClass("locked") == true ||
                context.contains("⚡") || context.contains("🔒") ||
                Regex("""\b\d+\s*(نقطة|نقاط|برق)""").containsMatchIn(context)
            val url = "$prefix$tail"
            val rawName = a.text().trim()
            // Some rows are just a "read" button (قراءة) — name those from the URL.
            val displayName = if (rawName.isBlank() || (rawName.none { it.isDigit() } &&
                    !rawName.contains("فصل") && !rawName.contains("Chapter", ignoreCase = true))
            ) "Chapter $tail" else rawName
            chapters[url] = Chapter(
                url = url,
                name = displayName,
                number = number,
                locked = locked,
            )
        }
        return chapters.values.sortedByDescending { it.number ?: 0f }
    }

    private val mediaUrlRegex = Regex("""https://media\.fl-ares\.com/media/chapters/[^"'\s\\]+?\.(?:webp|jpg|jpeg|png|avif)""")

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val active = onActiveDomain(chapterUrl)
        val html = getHtml(active, referer = baseUrl)
        // The reader's <img> tags are lazy shells (no src); the real page URLs
        // are embedded in the page payload in reading order.
        val fromPayload = mediaUrlRegex.findAll(html.replace("\\/", "/"))
            .map { it.value }.distinct().toList()
        if (fromPayload.isNotEmpty()) {
            return fromPayload.mapIndexed { i, u -> Page(i, u, mapOf("Referer" to active)) }
        }
        val doc = org.jsoup.Jsoup.parse(html, active)
        val imgs = doc.select("img[src*=media.fl-ares.com], img[data-src*=media.fl-ares.com]")
        val seen = LinkedHashSet<String>()
        val pages = mutableListOf<Page>()
        for (img in imgs) {
            val src = listOf("data-src", "src").firstNotNullOfOrNull { attr -> img.attr(attr).ifBlank { null } } ?: continue
            if (!seen.add(src)) continue
            pages += Page(pages.size, src, mapOf("Referer" to active))
        }
        return pages
    }
}
