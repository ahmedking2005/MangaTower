package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.MangaStatus
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import org.jsoup.nodes.Document

/**
 * Team X — currently at olympustaff.com (their old teamxmanga.com is dead).
 *
 * Structure observed on the live site (Laravel-style, server-rendered):
 *  - search form: GET `$base/search?<param>=<q>` (param name read from the form)
 *  - series page: `$base/series/<slug>` with og: meta tags for title/cover
 *  - chapters:    `$base/series/<slug>/<number>` links (class "chapter-link",
 *                 donation-locked ones carry a "locked" marker)
 *  - reader page: page images are `<img id="image-…">` served from
 *                 `cdn.olympustaff.com/uploads/…`
 */
class TeamXSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http) {

    @Volatile private var searchParam: String? = null

    private suspend fun discoverSearchParam(): String {
        searchParam?.let { return it }
        val found = runCatching {
            val doc = getDoc(baseUrl)
            doc.select("form[action*=search]").firstOrNull()
                ?.select("input[name]")?.firstOrNull { !it.attr("type").equals("hidden", true) }
                ?.attr("name")?.ifBlank { null }
        }.getOrNull() ?: "search"
        searchParam = found
        return found
    }

    override suspend fun search(query: String, page: Int): List<Manga> {
        val param = discoverSearchParam()
        val q = java.net.URLEncoder.encode(query, "UTF-8")
        val url = "$baseUrl/search?$param=$q" + if (page > 1) "&page=$page" else ""
        return parseSeriesCards(getDoc(url))
    }

    override suspend fun latestUpdates(page: Int): List<Manga> {
        val url = if (page <= 1) baseUrl else "$baseUrl/series?page=$page"
        return parseSeriesCards(getDoc(url))
    }

    /** Series cards = anchors pointing at /series/<slug> that carry a cover or a title. */
    private fun parseSeriesCards(doc: Document): List<Manga> {
        val byUrl = LinkedHashMap<String, Manga>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href")
            val slug = seriesSlugOf(href) ?: continue
            val url = "$baseUrl/series/$slug"
            val img = a.selectFirst("img")
            // Real series cards carry a cover; bare anchors are nav/footer links.
            // (Slider <img> alt texts on this site are uploader junk like "dark"
            // or "zen" — never use alt as a title.)
            val candidateTitle = a.attr("title").ifBlank { a.text().trim() }
            val existing = byUrl[url]
            if (existing == null) {
                if (img == null && candidateTitle.isBlank()) continue
                byUrl[url] = Manga(
                    sourceId = id,
                    url = url,
                    title = candidateTitle.ifBlank { slug },
                    thumbnailUrl = img?.let { im ->
                        listOf("data-src", "src").firstNotNullOfOrNull { attr ->
                            im.attr(attr).ifBlank { null }?.let { if (it.startsWith("http")) it else null }
                        }
                    },
                )
            } else {
                var updated = existing
                if (existing.title == slug && candidateTitle.isNotBlank()) {
                    // A later text anchor (entry-title) names the work properly.
                    updated = updated.copy(title = candidateTitle)
                }
                if (existing.thumbnailUrl == null && img != null) {
                    val thumb = listOf("data-src", "src").firstNotNullOfOrNull { attr ->
                        img.attr(attr).ifBlank { null }?.let { if (it.startsWith("http")) it else null }
                    }
                    if (thumb != null) updated = updated.copy(thumbnailUrl = thumb)
                }
                if (updated !== existing) byUrl[url] = updated
            }
        }
        return byUrl.values.toList()
    }

    private fun seriesSlugOf(href: String): String? {
        val prefix = "$baseUrl/series/"
        if (!href.startsWith(prefix)) return null
        val rest = href.removePrefix(prefix).substringBefore('?').substringBefore('#').trim('/')
        if (rest.isEmpty() || rest.contains('/')) return null
        return rest
    }

    override suspend fun mangaDetails(mangaUrl: String): Manga {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()
            ?: doc.title().substringBefore("|").trim()
        val cover = doc.selectFirst("meta[property=og:image]")?.attr("content")
        val description = doc.selectFirst("meta[name=description]")?.attr("content")?.trim()
        val genres = doc.select("a[href*=?genre=], a[href*=series?genre]").map { it.text().trim() }.distinct()
        val statusText = doc.body()?.wholeText().orEmpty()
        val status = when {
            statusText.contains("مكتمل") -> MangaStatus.COMPLETED
            statusText.contains("مستمر") -> MangaStatus.ONGOING
            else -> MangaStatus.UNKNOWN
        }
        return Manga(id, active, title, cover, description = description, genres = genres, status = status)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val active = onActiveDomain(mangaUrl)
        val doc = getDoc(active)
        val slug = seriesSlugOf(active) ?: return emptyList()
        val prefix = "$baseUrl/series/$slug/"
        val chapters = LinkedHashMap<String, Chapter>()
        for (a in doc.select("a[href]")) {
            val href = a.attr("abs:href")
            if (!href.startsWith(prefix)) continue
            val tail = href.removePrefix(prefix).substringBefore('?').substringBefore('#').trim('/')
            if (tail.isEmpty() || tail.contains('/')) continue
            val number = tail.toFloatOrNull() ?: continue
            val locked = a.hasClass("locked") || a.parent()?.hasClass("locked") == true ||
                a.selectFirst("[class*=lock], i.fa-lock") != null ||
                a.text().contains("🔒")
            val url = "$prefix$tail"
            val cleanName = a.text().trim()
                .replace(Regex("""\s+\d+\s+(years?|months?|weeks?|days?|hours?|minutes?|seconds?)\s+ago.*$""", RegexOption.IGNORE_CASE), "")
                .replace(Regex("""\s+قبل\s+.*$"""), "")
                .trim()
            chapters[url] = Chapter(
                url = url,
                name = cleanName.ifBlank { "الفصل $tail" },
                number = number,
                locked = locked,
            )
        }
        return chapters.values.sortedByDescending { it.number ?: 0f }
    }

    override suspend fun pageList(chapterUrl: String): List<Page> {
        val active = onActiveDomain(chapterUrl)
        val doc = getDoc(active, referer = baseUrl)
        if (doc.body()?.wholeText()?.contains("هذا الفصل مقفل") == true ||
            doc.selectFirst("form[action*=donate], a[href*=donate]") != null && doc.select("img[id^=image-]").isEmpty()
        ) {
            throw ChapterLockedException("Team X chapter is donation-locked: $active")
        }
        val imgs = doc.select("img[id^=image-], img[src*=cdn.olympustaff.com/uploads/], img[data-src*=cdn.olympustaff.com/uploads/]")
        val seen = LinkedHashSet<String>()
        val pages = mutableListOf<Page>()
        for (img in imgs) {
            val src = listOf("src", "data-src").firstNotNullOfOrNull { attr ->
                img.attr(attr).ifBlank { null }
            } ?: continue
            if (!seen.add(src)) continue
            pages += Page(pages.size, src, mapOf("Referer" to active))
        }
        return pages
    }
}
