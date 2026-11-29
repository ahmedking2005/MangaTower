package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.SourceConfig
import com.ahmed.mangareader.net.MangaHttpClient
import org.jsoup.nodes.Document
import java.io.IOException

/**
 * Base class handling the two realities of these sites:
 *  1. domains rotate / die — on a connection-level failure we advance to the
 *     next configured domain and retry once;
 *  2. anti-bot interstitials — detected centrally and surfaced as
 *     [ChallengeRequiredException] so the app can run its WebView flow.
 */
abstract class AbstractSource(
    protected val config: SourceConfig,
    protected val http: MangaHttpClient,
) : MangaSource {

    override val id: String get() = config.id
    override val name: String get() = config.name
    override val baseUrl: String get() = config.activeBaseUrl
    override val needsCaptcha: Boolean get() = config.needsCaptcha

    /** Swap the active domain of [absoluteUrl] for the currently active one. */
    protected fun onActiveDomain(absoluteUrl: String): String {
        val all = config.domains + config.mirrorDomains
        for (d in all) {
            if (absoluteUrl.startsWith(d)) return baseUrl + absoluteUrl.removePrefix(d)
        }
        return absoluteUrl
    }

    protected suspend fun getHtml(url: String, referer: String? = null): String {
        var lastError: Exception? = null
        // Try the active domain, then (once) the next configured domain.
        repeat(2) { attempt ->
            val target = if (attempt == 0) url else onActiveDomain(url)
            try {
                val html = http.getString(target, referer)
                if (MangaHttpClient.looksLikeChallenge(html)) {
                    throw ChallengeRequiredException(id, "interstitial at $target")
                }
                return html
            } catch (e: ChallengeRequiredException) {
                throw e
            } catch (e: IOException) {
                lastError = e
                advanceDomain()
            }
        }
        throw lastError ?: IOException("request failed for $url")
    }

    protected suspend fun getDoc(url: String, referer: String? = null): Document =
        org.jsoup.Jsoup.parse(getHtml(url, referer), onActiveDomain(url))

    protected suspend fun postFormHtml(url: String, fields: Map<String, String>, referer: String? = null): String {
        val html = http.postForm(onActiveDomain(url), fields, referer)
        if (MangaHttpClient.looksLikeChallenge(html)) {
            throw ChallengeRequiredException(id, "interstitial at $url")
        }
        return html
    }

    private fun advanceDomain() {
        if (config.domains.size > 1) {
            config.activeDomainIndex = (config.activeDomainIndex + 1) % config.domains.size
        }
    }
}
