package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.net.MangaHttpClient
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
        seriesSlugOf(active) ?: return emptyList()
        val seriesUrl = active.trimEnd('/')
        // v1.4.3: the series page renders chapter CARDS (div.chapter-card)
        // and PAGINATES them (ul.pagination → ?page=N) — the old parser
        // read only the first page's anchors, truncating long series
        // (Demonic Emperor: 41 shown of ~961). Keiyoushi's Team X walks
        // every page the same way; we mirror that, merging cards (which
        // carry number/date/locked state — locked cards have no real
        // anchor) with the legacy anchor scan, deduped by URL.
        var merged = mergeTeamXChapters(
            parseTeamXChapterCards(doc, seriesUrl),
            parseTeamXChapterAnchors(doc, seriesUrl),
        )
        val lastPage = teamXChapterListLastPage(doc)
        var page = 2
        while (page <= lastPage && page <= MAX_CHAPTER_LIST_PAGE) {
            val pageDoc = runCatching { getDoc("$seriesUrl?page=$page") }.getOrNull() ?: break
            val before = merged.size
            merged = mergeTeamXChapters(
                merged,
                parseTeamXChapterCards(pageDoc, seriesUrl),
                parseTeamXChapterAnchors(pageDoc, seriesUrl),
            )
            // Exhaustion stop: a page that adds nothing new ends the walk
            // even if the site's pagination over-reports its page count.
            if (merged.size == before) break
            page++
        }
        return merged
    }

    private companion object {
        /** Runaway guard only — the walk normally ends at the site's own
         *  last page or on exhaustion. 1,000 pages is far beyond any real
         *  series (961 chapters ≈ 40 pages), so this never truncates. */
        const val MAX_CHAPTER_LIST_PAGE = 1000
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

/**
 * Team X chapter cards (v1.4.3): `div.chapter-card` elements carrying
 * `data-number` / `data-date` (unix seconds) attributes, the title in
 * `div.chapter-info div.chapter-title`, and a `span.locked` badge on
 * donation-locked cards. Unlocked cards link straight to the chapter;
 * locked cards carry only a buy-modal anchor (`href="#"`), so their URL
 * is synthesised from the chapter number — the reader still opens the
 * chapter page, which itself reports the lock. Markup modelled on the
 * real series page saved in research/olympus_series.html and on
 * Keiyoushi's TeamX extension. Pure — unit-tested.
 */
internal fun parseTeamXChapterCards(doc: Document, seriesUrl: String): List<Chapter> {
    val base = seriesUrl.trimEnd('/')
    val prefix = "$base/"
    return doc.select("div.chapter-card").mapNotNull { card ->
        val anchor = card.selectFirst("a.chapter-link, a[href]")
        val href = anchor?.attr("abs:href").orEmpty()
        val tail = href.removePrefix(prefix).substringBefore('?').substringBefore('#').trim('/')
        val hrefNumber = tail.takeIf { it.isNotEmpty() && !it.contains('/') }?.toFloatOrNull()
        val numberRaw = card.attr("data-number").trim()
        val number = numberRaw.toFloatOrNull()
            ?: card.selectFirst(".chapter-number")?.text()?.let { txt ->
                Regex("""\d+(?:\.\d+)?""").find(txt)?.value?.toFloatOrNull()
            }
            ?: hrefNumber
            ?: return@mapNotNull null
        val modalLocked = anchor?.attr("data-bs-toggle") == "modal"
        val badgeLocked = card.selectFirst("span.locked") != null
        val hrefUsable = hrefNumber != null && !modalLocked
        val url = if (hrefUsable) "$prefix$tail" else "$base/${teamXNumberToken(numberRaw, number)}"
        val title = card.selectFirst("div.chapter-info div.chapter-title, .chapter-title")
            ?.text()?.trim().orEmpty()
        Chapter(
            url = url,
            name = teamXChapterName(number, title),
            number = number,
            dateUploadMillis = card.attr("data-date").trim().toLongOrNull()?.let { it * 1000L },
            locked = badgeLocked || modalLocked,
        )
    }
}

/** Legacy Team X markup: bare anchors to /series/<slug>/<number>. Pure. */
internal fun parseTeamXChapterAnchors(doc: Document, seriesUrl: String): List<Chapter> {
    val prefix = seriesUrl.trimEnd('/') + "/"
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
    return chapters.values.toList()
}

/**
 * How many pages a Team X chapter list spans, from the pagination the
 * site renders under the grid (`ul.pagination a.page-link` numeric
 * labels; `data-page` attributes accepted too). 1 when not paginated.
 * Pure — unit-tested.
 */
internal fun teamXChapterListLastPage(doc: Document): Int =
    doc.select("ul.pagination a.page-link, .pagination a[data-page]")
        .mapNotNull { a -> a.attr("data-page").toIntOrNull() ?: a.text().trim().toIntOrNull() }
        .maxOrNull() ?: 1

/** Merge chapter lists: first occurrence per URL wins; stable sort, newest first. Pure. */
internal fun mergeTeamXChapters(vararg lists: List<Chapter>): List<Chapter> {
    val byUrl = LinkedHashMap<String, Chapter>()
    for (list in lists) for (chapter in list) byUrl.putIfAbsent(chapter.url, chapter)
    return byUrl.values.sortedByDescending { it.number ?: 0f }
}

/** URL token for a chapter number: "7" for 7.0, the raw text otherwise. */
internal fun teamXNumberToken(raw: String, number: Float): String {
    val trimmed = raw.trim()
    if (trimmed.isNotEmpty() && trimmed.toFloatOrNull() == number) {
        return if (number % 1f == 0f) number.toInt().toString() else trimmed
    }
    return if (number % 1f == 0f) number.toInt().toString() else number.toString()
}

/**
 * Chapter display name, Keiyoushi's Team X rule: «الفصل N», plus
 * " - <title>" when the card's title is a real subtitle — not when it
 * merely restates the number ("7", "الفصل 7", "Chapter 7", …).
 */
internal fun teamXChapterName(number: Float, title: String): String {
    val numToken = if (number % 1f == 0f) number.toInt().toString() else number.toString()
    val base = "الفصل $numToken"
    val t = title.trim()
    if (t.isEmpty()) return base
    val numberVariants = setOf(
        numToken, "الفصل $numToken", "الفصل: $numToken",
        "Chapter $numToken", "Ch. $numToken", "#$numToken",
    )
    return if (t in numberVariants || t == base) base else "$base - $t"
}
