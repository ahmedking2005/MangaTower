package com.ahmed.mangatower.net

import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Thrown by [MangaHttpClient] when a non-2xx response is classified as an
 * anti-bot challenge (v1.4.2). Sources convert it into their own
 * `ChallengeRequiredException` so the app can open the WebView flow.
 * It extends [IOException] so transport-level catch blocks keep compiling;
 * challenge-aware code must catch it BEFORE plain [IOException].
 */
class ChallengeResponseException(val url: String, val statusCode: Int) :
    IOException("anti-bot challenge (HTTP $statusCode) for $url")

/**
 * Pure classifier: is this HTTP response an anti-bot interstitial rather
 * than a real answer from the site? (v1.4.2)
 *
 * Why this exists: Cloudflare's managed challenge answers **403** (with
 * `Cf-Mitigated: challenge` and a "Just a moment…" body), so the old flow —
 * which only inspected successful bodies for challenge markers — never saw
 * it: the 403 became a generic `IOException("HTTP 403")` and the UI showed
 * "could not load this source" instead of offering verification (Team X,
 * 2026-12-01). Header names in [headers] are matched case-insensitively.
 */
object ChallengeClassifier {

    private val CHALLENGE_STATUSES = setOf(401, 403, 429, 503)

    private val BODY_MARKERS = listOf(
        "<title>Just a moment",
        "challenge-platform",
        "cf-challenge",
        "__cf_chl",
        "Attention Required! | Cloudflare",
        "One moment, please",
    )

    fun isChallenge(statusCode: Int, headers: Map<String, String>, body: String): Boolean {
        val lower = headers.entries.associate { (k, v) -> k.lowercase() to v }
        // Cloudflare states it outright: the request was mitigated as a
        // challenge. Definitive at any status.
        if (lower["cf-mitigated"]?.contains("challenge", ignoreCase = true) == true) return true
        if (statusCode !in CHALLENGE_STATUSES) return false
        val head = body.take(60_000)
        if (BODY_MARKERS.any { head.contains(it, ignoreCase = true) }) return true
        // A 403 served by Cloudflare whose body talks about Cloudflare is a
        // block/challenge page, not an API answer (real API errors are JSON
        // and carry no such body).
        if (statusCode == 403 &&
            lower["server"]?.contains("cloudflare", ignoreCase = true) == true &&
            head.contains("cloudflare", ignoreCase = true)
        ) return true
        return false
    }
}

/** Transport-failure classification (v1.4.2): the request never got an
 *  HTTP answer at all (DNS, connect, timeout, TLS) — the site/network is
 *  unreachable, as opposed to the site answering with an HTTP error. */
object NetworkErrors {
    fun isTransportFailure(e: Throwable): Boolean = when (e) {
        is ChallengeResponseException -> false
        is UnknownHostException, is ConnectException,
        is SocketTimeoutException, is SSLException -> true
        is IOException -> !(e.message?.startsWith("HTTP ") ?: false)
        else -> false
    }
}
