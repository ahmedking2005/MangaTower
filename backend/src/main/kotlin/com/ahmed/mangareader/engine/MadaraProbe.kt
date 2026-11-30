package com.ahmed.mangareader.engine

import org.jsoup.Jsoup

/** Outcome of probing a user-pasted site for wp-manga/Madara compatibility. */
data class ProbeResult(
    val compatible: Boolean,
    val siteName: String?,
    /** Why it failed: "network" (could not fetch) or "incompatible". */
    val failureReason: String?,
)

/**
 * Compatibility probe for "إضافة موقع" (v1.1): fetches the site's homepage
 * and looks for the fingerprints of the generic WordPress wp-manga (Madara)
 * engine — the only engine a user-added site can run on, since
 * [MadaraSource] drives it. The fetch is injected for unit tests.
 */
class MadaraProbe(
    private val fetch: suspend (String) -> String,
) {
    suspend fun probe(baseUrl: String): ProbeResult {
        val html = try {
            fetch(baseUrl)
        } catch (e: Exception) {
            return ProbeResult(false, null, "network")
        }
        return evaluate(html)
    }

    fun evaluate(html: String): ProbeResult {
        val lower = html.lowercase()
        val strongMarkers = listOf(
            "wp-manga", "madara", "c-blog-post", "manga-search-field",
            "wp_manga", "chapter-type-manga",
        )
        val hasStrong = strongMarkers.any { it in lower }
        val hasWordPress = "wp-content" in lower || "wp-includes" in lower
        val compatible = hasStrong || (hasWordPress && "manga" in lower)
        if (!compatible) return ProbeResult(false, null, "incompatible")
        return ProbeResult(true, siteNameOf(html), null)
    }

    private fun siteNameOf(html: String): String? {
        val doc = runCatching { Jsoup.parse(html) }.getOrNull() ?: return null
        val name = doc.selectFirst("meta[property=og:site_name]")?.attr("content")?.trim()
            ?: doc.title().trim()
                .substringBefore("|").substringBefore("–").substringBefore("-").trim()
        return name.ifBlank { null }
    }
}
