package com.ahmed.mangatower.net

import java.io.File

/**
 * Which User-Agent the scrapers should present (v1.4.2).
 *
 * Root cause of the endless verification loop fixed here: Cloudflare binds
 * a `cf_clearance` cookie to the exact User-Agent that solved the challenge.
 * The WebView solves it with the DEVICE's real WebView UA, but the scrapers
 * used to replay the cookie with a fabricated constant UA — Cloudflare
 * rejected the cookie on every request and demanded a new challenge
 * forever. The fix: capture the device's real UA, persist it, present it
 * everywhere (OkHttp + Coil share one client), and refresh it at every
 * successful verification harvest.
 */
object UserAgentPolicy {

    /** A plausible WebView UA: long enough to be real, Mozilla-prefixed,
     *  WebKit-based. Anything else (empty, truncated, a bot string) is
     *  rejected so a bad capture can never poison every request. */
    fun isPlausible(ua: String?): Boolean {
        if (ua == null) return false
        val v = ua.trim()
        return v.length in 40..512 &&
            v.startsWith("Mozilla/5.0") &&
            v.contains("AppleWebKit") &&
            v.contains("Safari")
    }

    /** Fresh capture wins, then the persisted value, then the constant. */
    fun choose(captured: String?, stored: String?): String = when {
        isPlausible(captured) -> captured!!.trim()
        isPlausible(stored) -> stored!!.trim()
        else -> MangaHttpClient.DEFAULT_UA
    }
}

/**
 * File-backed holder of the device's real WebView User-Agent. The app
 * updates it at startup (`WebSettings.getDefaultUserAgent`) and after every
 * successful verification harvest (the WebView's own UA string).
 */
class UserAgentStore(private val file: File) {

    @Volatile
    private var current: String = UserAgentPolicy.choose(
        captured = null,
        stored = runCatching { if (file.exists()) file.readText() else null }.getOrNull(),
    )

    fun current(): String = current

    /** Adopt [ua] if it is a plausible WebView UA. Returns true when the
     *  effective UA changed. Implausible values are ignored. */
    fun update(ua: String?): Boolean {
        if (!UserAgentPolicy.isPlausible(ua)) return false
        val v = ua!!.trim()
        if (v == current) return false
        current = v
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(v)
        }
        return true
    }
}
