package com.ahmed.mangareader.source

import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.Page

/** The site answered with an anti-bot challenge (e.g. WebShield "One moment, please…"
 *  or a captcha). The app is expected to open the site in a WebView, let the user
 *  pass the check, then hand the resulting cookies to the shared CookieJar. */
class ChallengeRequiredException(val sourceId: String, message: String) :
    Exception("[$sourceId] anti-bot challenge required: $message")

/** The chapter exists but is coin/points/time locked. We never try to bypass locks. */
class ChapterLockedException(message: String) : Exception(message)

interface MangaSource {
    val id: String
    val name: String

    /** Current base URL (no trailing slash). May change at runtime when the
     *  registry applies a remote config / domain rotation. */
    val baseUrl: String

    /** True when the source is known to sit behind an anti-bot shield and may
     *  need a WebView verification before plain HTTP requests succeed. */
    val needsCaptcha: Boolean get() = false

    suspend fun search(query: String, page: Int = 1): List<Manga>
    suspend fun latestUpdates(page: Int = 1): List<Manga>
    suspend fun mangaDetails(mangaUrl: String): Manga
    suspend fun chapterList(mangaUrl: String): List<Chapter>
    suspend fun pageList(chapterUrl: String): List<Page>
}
