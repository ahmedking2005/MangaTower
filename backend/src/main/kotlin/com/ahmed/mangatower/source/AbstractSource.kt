package com.ahmed.mangatower.source

import com.ahmed.mangatower.config.SourceConfig
import com.ahmed.mangatower.net.MangaHttpClient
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
            } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
                // v1.4.2: the HTTP layer classified a non-2xx answer as an
                // anti-bot challenge (e.g. Cloudflare 403 "Just a moment").
                throw ChallengeRequiredException(id, "interstitial at $target (HTTP ${e.statusCode})")
            } catch (e: IOException) {
                lastError = e
                advanceDomain()
            }
        }
        // v1.4.2: every attempt failed without an HTTP answer — the site
        // itself is unreachable; say so honestly instead of a generic error.
        val last = lastError
        if (last != null && com.ahmed.mangatower.net.NetworkErrors.isTransportFailure(last)) {
            throw SourceSiteDownException(id, "all domains unreachable (${last.javaClass.simpleName})")
        }
        throw last ?: IOException("request failed for $url")
    }

    protected suspend fun getDoc(url: String, referer: String? = null): Document =
        org.jsoup.Jsoup.parse(getHtml(url, referer), onActiveDomain(url))

    protected suspend fun postFormHtml(url: String, fields: Map<String, String>, referer: String? = null): String {
        val html = try {
            http.postForm(onActiveDomain(url), fields, referer)
        } catch (e: com.ahmed.mangatower.net.ChallengeResponseException) {
            throw ChallengeRequiredException(id, "interstitial at $url (HTTP ${e.statusCode})")
        }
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
