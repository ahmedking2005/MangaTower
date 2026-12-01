package com.ahmed.mangatower.source

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.Page

/** The site answered with an anti-bot challenge (e.g. WebShield "One moment, please…"
 *  or a captcha). The app is expected to open the site in a WebView, let the user
 *  pass the check, then hand the resulting cookies to the shared CookieJar. */
class ChallengeRequiredException(val sourceId: String, message: String) :
    Exception("[$sourceId] anti-bot challenge required: $message")

/** The chapter exists but is coin/points/time locked. We never try to bypass locks. */
class ChapterLockedException(message: String) : Exception(message)

/** Every configured domain of the source failed at transport level (DNS /
 *  connect / timeout / TLS — no HTTP answer at all). The site itself is
 *  down or unreachable from this network; the UI states that honestly
 *  instead of showing a misleading empty page (v1.4.2). */
class SourceSiteDownException(val sourceId: String, message: String) :
    Exception("[$sourceId] source unreachable: $message")

interface MangaSource {
    val id: String
    val name: String

    /** Current base URL (no trailing slash). May change at runtime when the
     *  registry applies a remote config / domain rotation. */
    val baseUrl: String

    /** True when the source is known to sit behind an anti-bot shield and may
     *  need a WebView verification before plain HTTP requests succeed. */
    val needsCaptcha: Boolean get() = false

    /** The page the WebView verification should open (v1.4.2). Defaults to
     *  the site's root; sources whose challenge widget lives on a specific
     *  page (ProComic's Turnstile lives on the series page) override it —
     *  opening the wrong page means the widget never renders and the
     *  harvest comes back empty. */
    val verificationUrl: String get() = baseUrl

    suspend fun search(query: String, page: Int = 1): List<Manga>
    suspend fun latestUpdates(page: Int = 1): List<Manga>
    suspend fun mangaDetails(mangaUrl: String): Manga
    suspend fun chapterList(mangaUrl: String): List<Chapter>
    suspend fun pageList(chapterUrl: String): List<Page>
}
