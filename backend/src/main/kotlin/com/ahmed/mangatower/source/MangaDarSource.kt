package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.engine.MadaraSource
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.net.MangaHttpClient
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.jsoup.Jsoup

/**
 * MangaDar (mangadar.com) — WordPress wp-manga with the **MangaVerse**
 * theme, NOT raw Madara (SOURCES-AUDIT 2026-12-01, from Keiyoushi's
 * MangaDar extension):
 *  - listings: `/manga/page/<n>/` (the Madara archive paths also resolve)
 *  - series:   `/manga/<slug>/`
 *  - search:   POST `wp-admin/admin-ajax.php` with
 *              `action=mangaverse_search` (the theme's own search action)
 *  - chapters: JSON embedded in the series page (with the Madara chapter
 *              markup/ajax paths kept as fallbacks)
 *  - pages:    wp-manga reader markup (Madara pageList)
 *
 * The whole site sits behind a Cloudflare managed challenge, so NOTHING
 * here could be exercised live from the build network — every call flows
 * through the shared cookie jar, so after the user passes the in-app
 * WebView verification once, these requests reuse the harvested cookies
 * (bound to the device's real UA, v1.4.2). The parsers below are written
 * defensively (loose JSON walking + HTML fallbacks) precisely because
 * their exact upstream shapes are unverified; the final verdict is the
 * user's device after verification.
 */
class MangaDarSource(config: SourceConfig, http: MangaHttpClient) : MadaraSource(config, http) {

    override suspend fun search(query: String, page: Int): List<Manga> {
        if (page <= 1) {
            val viaAjax = runCatching {
                val text = postFormHtml(
                    "$baseUrl/wp-admin/admin-ajax.php",
                    mapOf(
                        "action" to "mangaverse_search",
                        // The theme's JS field names are unverified from
                        // here; sending the common aliases is harmless.
                        "search" to query,
                        "keyword" to query,
                        "query" to query,
                    ),
                    baseUrl,
                )
                parseMangaverseSearchResponse(text, id, baseUrl)
            }.getOrDefault(emptyList())
            if (viaAjax.isNotEmpty()) return viaAjax
        }
        return super.search(query, page)
    }

    override suspend fun chapterList(mangaUrl: String): List<Chapter> {
        val active = onActiveDomain(mangaUrl)
        val embedded = runCatching {
            parseMangaverseEmbeddedChapters(getHtml(active), baseUrl, active)
        }.getOrDefault(emptyList())
        if (embedded.isNotEmpty()) return embedded
        return super.chapterList(mangaUrl)
    }
}

// ---------------------------------------------------------------------------
// Pure parsing helpers (internal so unit tests can pin the expected shapes)
// ---------------------------------------------------------------------------

private val MangaverseJson = Json { ignoreUnknownKeys = true; isLenient = true }

/**
 * The mangaverse_search answer: expected to be JSON carrying result
 * objects with a title + a series URL (+ optionally a cover). Walked
 * loosely — any object with a `/manga/`-ish URL and a title counts. If
 * the answer is HTML instead, fall back to anchor extraction.
 */
internal fun parseMangaverseSearchResponse(text: String, sourceId: String, baseUrl: String): List<Manga> {
    val trimmed = text.trim()
    if (trimmed.startsWith("{") || trimmed.startsWith("[")) {
        val root = runCatching { MangaverseJson.parseToJsonElement(trimmed) }.getOrNull()
        if (root != null) {
            val found = LinkedHashMap<String, Manga>()
            fun strOf(obj: JsonObject, vararg keys: String): String? =
                keys.firstNotNullOfOrNull { k -> (obj[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
            fun walk(el: JsonElement, depth: Int) {
                if (depth > 8) return
                when (el) {
                    is JsonObject -> {
                        val url = strOf(el, "url", "link", "permalink", "href")
                        val title = strOf(el, "title", "name", "post_title")
                        if (url != null && title != null && url.contains("/manga/")) {
                            val abs = absolutizeMangaverseUrl(url, baseUrl)
                            found.putIfAbsent(abs, Manga(
                                sourceId = sourceId,
                                url = abs,
                                title = title.trim(),
                                thumbnailUrl = strOf(el, "image", "img", "thumb", "thumbnail", "cover")
                                    ?.let { absolutizeMangaverseUrl(it, baseUrl) },
                            ))
                        }
                        el.values.forEach { walk(it, depth + 1) }
                    }
                    is JsonArray -> el.forEach { walk(it, depth + 1) }
                    else -> Unit
                }
            }
            walk(root, 0)
            if (found.isNotEmpty()) return found.values.toList()
        }
    }
    // HTML fallback: series anchors.
    val doc = Jsoup.parse(trimmed, baseUrl)
    return doc.select("a[href*=/manga/]").mapNotNull { a ->
        val href = a.attr("abs:href").ifBlank { return@mapNotNull null }
        if (href.trimEnd('/').endsWith("/manga")) return@mapNotNull null
        val title = a.attr("title").ifBlank { a.text() }.trim()
            .ifBlank { a.selectFirst("img")?.attr("alt")?.trim() }
            ?: return@mapNotNull null
        if (title.isBlank()) return@mapNotNull null
        Manga(
            sourceId = sourceId,
            url = href,
            title = title,
            thumbnailUrl = a.selectFirst("img")?.let { img ->
                listOf("data-src", "data-lazy-src", "src").firstNotNullOfOrNull { attr ->
                    img.attr("abs:$attr").takeIf { it.isNotBlank() }
                }
            },
        )
    }.distinctBy { it.url }
}

/**
 * Chapters embedded as JSON in the series page (MangaVerse renders the
 * chapter list from a JSON blob). Scans <script> bodies for a "chapters"
 * array whose items carry a number + (url|link|slug); returns empty when
 * nothing plausible is found so the caller falls back to Madara paths.
 */
internal fun parseMangaverseEmbeddedChapters(html: String, baseUrl: String, mangaUrl: String): List<Chapter> {
    val doc = Jsoup.parse(html, baseUrl)
    for (script in doc.select("script")) {
        val body = script.data().takeIf { it.isNotBlank() } ?: script.html()
        if (!body.contains("chapter", ignoreCase = true)) continue
        val array = extractChaptersArray(body) ?: continue
        val chapters = array.mapNotNull { el ->
            val obj = el as? JsonObject ?: return@mapNotNull null
            fun strOf(vararg keys: String): String? =
                keys.firstNotNullOfOrNull { k -> (obj[k] as? JsonPrimitive)?.contentOrNull?.takeIf { it.isNotBlank() } }
            val numberText = strOf("number", "chapter", "num", "chapter_number", "index")
            val number = numberText?.let { Regex("""\d+(?:\.\d+)?""").find(it)?.value?.toFloatOrNull() }
                ?: strOf("title", "name")?.let { Regex("""\d+(?:\.\d+)?""").findAll(it).lastOrNull()?.value?.toFloatOrNull() }
            val link = strOf("url", "link", "href", "permalink")
            val slug = strOf("slug")
            val url = when {
                link != null -> absolutizeMangaverseUrl(link, baseUrl)
                slug != null -> mangaUrl.trimEnd('/') + "/" + slug.trim('/') + "/"
                number != null -> mangaUrl.trimEnd('/') + "/chapter-" + formatMangaverseNumber(number) + "/"
                else -> return@mapNotNull null
            }
            val name = strOf("title", "name") ?: number?.let { "Chapter ${formatMangaverseNumber(it)}" }
                ?: return@mapNotNull null
            Chapter(url = url, name = name, number = number)
        }
        if (chapters.isNotEmpty()) return chapters.distinctBy { it.url }
    }
    return emptyList()
}

/** Find and parse the JSON array assigned to a "chapters"-like key. */
private fun extractChaptersArray(scriptBody: String): JsonArray? {
    val keyRegex = Regex(""""chapters?"\s*:\s*\[""")
    val match = keyRegex.find(scriptBody) ?: return null
    val start = scriptBody.indexOf('[', match.range.first)
    if (start < 0) return null
    var depth = 0
    var inString = false
    var escaped = false
    for (i in start until scriptBody.length) {
        val c = scriptBody[i]
        if (inString) {
            if (escaped) escaped = false
            else if (c == '\\') escaped = true
            else if (c == '"') inString = false
            continue
        }
        when (c) {
            '"' -> inString = true
            '[' -> depth++
            ']' -> {
                depth--
                if (depth == 0) {
                    val slice = scriptBody.substring(start, i + 1)
                    return runCatching { MangaverseJson.parseToJsonElement(slice) as? JsonArray }.getOrNull()
                }
            }
        }
    }
    return null
}

private fun absolutizeMangaverseUrl(url: String, baseUrl: String): String = when {
    url.startsWith("http://") || url.startsWith("https://") -> url
    url.startsWith("//") -> "https:$url"
    url.startsWith("/") -> baseUrl.trimEnd('/') + url
    else -> baseUrl.trimEnd('/') + "/" + url
}

private fun formatMangaverseNumber(n: Float): String =
    if (n == n.toInt().toFloat()) n.toInt().toString() else n.toString()
