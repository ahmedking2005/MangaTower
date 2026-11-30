package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import org.jsoup.nodes.Document

/**
 * Swat Manga (swatmanga.me / swatscans.com) — a custom, non-Madara site.
 *
 * STATUS (2026-11-29, see SCRAPER-REPORT.md): at build time swatmanga.me was
 * parked (an ad-network "Redirecting…" page via parklogic) and swatscans.com
 * dropped TLS handshakes from the test network, so this parser could not be
 * proven against live HTML. It is written defensively against the site's
 * known shape (server-rendered Arabic CMS):
 *  - the search form is discovered from the homepage (action + input name),
 *  - listings are anchors that wrap a cover image and point at a manga page,
 *  - details come from the page's og: meta tags,
 *  - chapters are anchors under the manga URL whose text carries a number,
 *  - reader pages expose their page images as plain <img> tags.
 * The moment the site is reachable again, run the live proof to lock the
 * selectors down.
 */
class SwatSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    @Volatile private var searchTarget: Pair<String, String>? = null // (action, param)

    private suspend fun discoverSearch(): Pair<String, String> {
        searchTarget?.let { return it }
        val found = runCatching {
            val doc = getDoc(baseUrl)
            val form = doc.select("form").firstOrNull { f ->
                f.attr("action").contains("search", true) || f.select("input[name]").any {
                    it.attr("name").contains("search", true) || it.attr("name") in setOf("s", "q", "keyword")
                }
            } ?: doc.select("form").firstOrNull()
            val action = form?.attr("abs:action")?.ifBlank { baseUrl } ?: baseUrl
            val param = form?.select("input[name]")?.firstOrNull {
                !it.attr("type").equals("hidden", true)
            }?.attr("name")?.ifBlank { null } ?: "s"
            onActiveDomain(action) to param
        }.getOrDefault("$baseUrl/?s=" to "s")
        searchTarget = found
        return found
    }

    override suspend fun search(query: String, page: Int): List<Manga> {
        val (action, param) = discoverSearch()
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val sep = if (action.contains('?')) "&" else "?"
        val url = "$action$sep$param=$q" + if (page > 1) "&page=$page" else ""
        return parseCards(getDoc(url))
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val url = if (page <= 1) baseUrl else "$baseUrl/page/$page/"
        return parseCards(getDoc(url))
    }

    /** A "card" = anchor with a cover image whose href is not a chapter link. */
    private fun parseCards(doc: Document): List<Manga> {
        val byUrl = LinkedHashMap<String, Manga>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href")
            if (!href.startsWith(baseUrl)) continue
            val img = a.selectFirst("img") ?: continue
            val path = href.removePrefix(baseUrl).trim('/')
            if (path.isEmpty() || path.contains("chapter") || path.count { it == '/' } > 1) continue
            val title = a.attr("title").ifBlank { img.attr("alt") }.ifBlank { a.text().trim() }
            if (title.isBlank()) continue
            val url = onActiveDomain(href)
            byUrl.putIfAbsent(url, Manga(
                sourceId = id, url = url, title = title,
                thumbnailUrl = listOf("data-src", "src").firstNotNullOfOrNull { attr ->
                    img.attr(attr).ifBlank { null }
                },
            ))
        }
        return byUrl.values.toList()
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: doc.title().substringBefore("|").substringBefore("-").trim()
        val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        val description = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
        // Best-effort genres (v1.1): genre/category links on the work page.
        val genres = doc.select(
            "div.genres-content a, a[href*=/genre/], a[href*=/genres/], a[href*=/category/], a[href*=?genre=]",
        ).map { it.text().trim() }.filter { it.isNotBlank() }.distinct()
        return Manga(id, active, title, cover, description = description, genres = genres)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val chapters = LinkedHashMap<String, Chapter>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href")
            if (!href.startsWith(active.trimEnd('/'))) continue
            val name = a.text().trim()
            val num = Regex("""(\d+(?:\.\d+)?)""").findAll(name).lastOrNull()?.groupValues?.get(1)?.toFloatOrNull()
                ?: Regex("""(\d+(?:\.\d+)?)/?$""").find(href)?.groupValues?.get(1)?.toFloatOrNull()
                ?: continue
            if (name.isBlank() && num == null) continue
            val url = onActiveDomain(href)
            chapters.putIfAbsent(url, Chapter(
                url = url,
                name = name.ifBlank { "Ch.$num" },
                number = num,
                locked = a.hasClass("locked") || a.selectFirst("[class*=lock]") != null,
            ))
        }
        return chapters.values.sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val active = onActiveDomain(chapterUrl)
        val doc = getDoc(active, referer = baseUrl)
        val imgs = doc.select("div.reading-content img, div.page-break img, .chapter-images img, img[src*=uploads], img[data-src*=uploads]")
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
