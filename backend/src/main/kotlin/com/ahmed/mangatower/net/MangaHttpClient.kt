package com.ahmed.mangatower.net

import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URI
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * In-memory cookie store shared by every source.
 *
 * Later, the Android app feeds it cookies harvested from the WebView captcha
 * flow via [importCookieHeader] / [importCookies] — that is how a source that
 * answered with an anti-bot shield becomes usable with plain OkHttp requests.
 */
class InMemoryCookieJar : CookieJar {
    private val store = ConcurrentHashMap<String, MutableList<Cookie>>()

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val list = store.getOrPut(url.host) { mutableListOf() }
        synchronized(list) {
            cookies.forEach { c ->
                list.removeAll { it.name == c.name && it.path == c.path }
                if (c.expiresAt > System.currentTimeMillis()) list.add(c)
            }
        }
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> {
        val now = System.currentTimeMillis()
        return store.entries
            .filter { (host, _) -> url.host == host || url.host.endsWith(".$host") }
            .flatMap { it.value }
            .filter { it.expiresAt > now && it.matches(url) }
    }

    /** Import a raw `Cookie:` header value (as read from a WebView) for [url]'s host. */
    fun importCookieHeader(url: String, cookieHeader: String) {
        val httpUrl = url.toHttpUrl()
        val cookies = cookieHeader.split(';').mapNotNull { part ->
            val kv = part.trim().split('=', limit = 2)
            if (kv.size == 2) {
                Cookie.Builder().name(kv[0].trim()).value(kv[1].trim())
                    .domain(httpUrl.host).path("/").build()
            } else null
        }
        if (cookies.isNotEmpty()) saveFromResponse(httpUrl, cookies)
    }

    fun importCookies(url: String, cookies: List<Cookie>) = saveFromResponse(url.toHttpUrl(), cookies)

    fun cookiesFor(url: String): List<Cookie> = loadForRequest(url.toHttpUrl())
    fun clear() = store.clear()

    /** Remove every cookie stored for [host] or any of its subdomains
     *  (v1.1 per-source "مسح الكوكيز"). */
    fun clearHost(host: String) {
        val target = host.lowercase()
        store.keys.filter { it == target || it.endsWith(".$target") }
            .forEach { store.remove(it) }
    }

    /** Snapshot/restore so a [PersistentCookieJar] can survive process death. */
    fun exportAll(): Map<String, List<Cookie>> = store.mapValues { it.value.toList() }
    fun importAll(snapshot: Map<String, List<Cookie>>) {
        store.clear()
        snapshot.forEach { (host, cookies) -> store[host] = cookies.toMutableList() }
    }
}

/**
 * Cookie persistence boundary for the captcha flow.
 *
 * Pattern (adopted from Mihon, approved; our own code): the user passes a
 * site's anti-bot challenge once in a WebView; the resulting cookies are
 * handed to the shared jar through this store and persisted, so later plain
 * OkHttp requests from the scrapers are let through without re-challenging.
 */
interface CookieStore {
    fun saveFromWebView(url: String, cookieHeader: String)
    fun cookiesFor(url: String): List<Cookie>
    fun clearAll()
}

@kotlinx.serialization.Serializable
internal data class StoredCookieDto(
    val name: String, val value: String, val domain: String, val path: String,
    val expiresAt: Long, val secure: Boolean, val httpOnly: Boolean, val hostOnly: Boolean,
)

@kotlinx.serialization.Serializable
internal data class StoredCookiesFile(
    val entries: Map<String, List<StoredCookieDto>> = emptyMap(),
)

/**
 * File-backed cookie jar: cookies are serialised to a JSON file on every
 * change and reloaded at startup. On Android the app will place this file
 * in its private storage.
 */
class PersistentCookieJar(private val file: java.io.File) : CookieJar {
    private val delegate = InMemoryCookieJar()
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    init { load() }

    @Synchronized
    private fun load() {
        if (!file.exists()) return
        runCatching {
            val stored = json.decodeFromString(StoredCookiesFile.serializer(), file.readText())
            delegate.importAll(stored.entries.mapValues { (_, list) ->
                list.map { sc ->
                    val b = Cookie.Builder().name(sc.name).value(sc.value).path(sc.path)
                        .expiresAt(sc.expiresAt)
                    if (sc.hostOnly) b.hostOnlyDomain(sc.domain) else b.domain(sc.domain)
                    if (sc.secure) b.secure()
                    if (sc.httpOnly) b.httpOnly()
                    b.build()
                }
            })
        }
    }

    @Synchronized
    private fun persist() {
        val snapshot = StoredCookiesFile(delegate.exportAll().mapValues { (_, cookies) ->
            cookies.map { c ->
                StoredCookieDto(c.name, c.value, c.domain, c.path, c.expiresAt, c.secure, c.httpOnly, c.hostOnly)
            }
        })
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(StoredCookiesFile.serializer(), snapshot))
    }

    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        delegate.saveFromResponse(url, cookies); persist()
    }

    override fun loadForRequest(url: HttpUrl): List<Cookie> = delegate.loadForRequest(url)

    fun asCookieStore(): CookieStore = object : CookieStore {
        override fun saveFromWebView(url: String, cookieHeader: String) {
            delegate.importCookieHeader(url, cookieHeader); persist()
        }
        override fun cookiesFor(url: String): List<Cookie> = delegate.cookiesFor(url)
        override fun clearAll() { delegate.clear(); persist() }
    }

    /** Clear the stored cookies of the given hosts (and their subdomains). */
    fun clearCookiesForHosts(hosts: Collection<String>) {
        hosts.forEach { delegate.clearHost(it) }
        persist()
    }
}

/** Thin OkHttp wrapper used by all sources: UA, timeouts, challenge detection. */
class MangaHttpClient(
    val cookieJar: CookieJar = InMemoryCookieJar(),
    userAgent: String = DEFAULT_UA,
    /** When set, the UA is read from this provider on EVERY request (v1.4.2)
     *  so a freshly captured device UA takes effect immediately — the
     *  [userAgent] constructor value is then only the initial fallback. */
    private val userAgentProvider: (() -> String)? = null,
) {
    private val fixedUserAgent = userAgent

    /** The UA the next request will present. */
    fun effectiveUserAgent(): String = userAgentProvider?.invoke() ?: fixedUserAgent
    val okHttp: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .apply {
            proxyFromEnv()?.let { (proxy, credentials) ->
                proxy(proxy)
                if (credentials != null) {
                    proxyAuthenticator { _, response ->
                        if (response.request.header("Proxy-Authorization") != null) null
                        else response.request.newBuilder()
                            .header("Proxy-Authorization", credentials).build()
                    }
                }
            }
        }
        // Named interceptors (v2.0): the extension runtime validates the
        // host client by interceptor class name — see HostInterceptors.kt.
        // UserAgentInterceptor applies the same UA/Accept-Language headers
        // the previous anonymous lambda did; the other two are pass-through.
        .addInterceptor(UserAgentInterceptor { effectiveUserAgent() })
        .addInterceptor(CloudflareInterceptor())
        .addInterceptor(UncaughtExceptionInterceptor())
        .build()

    /** The raw OkHttpClient, exposed for the extension runtime's
     *  NetworkHelper.clientProvider (v2.0): extension traffic must share
     *  this client so the cookie jar and real-device UA apply to it too. */
    val okHttpClient: OkHttpClient get() = okHttp

    suspend fun getString(
        url: String, referer: String? = null, headers: Map<String, String> = emptyMap(),
    ): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { execute(url, referer, null, headers) }

    suspend fun postForm(
        url: String, fields: Map<String, String>, referer: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val body = FormBody.Builder().apply { fields.forEach { (k, v) -> add(k, v) } }.build()
            execute(url, referer, body, headers)
        }

    suspend fun postJson(
        url: String, jsonBody: String, referer: String? = null,
        headers: Map<String, String> = emptyMap(),
    ): String =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val body = jsonBody.toRequestBody("application/json; charset=utf-8".toMediaType())
            execute(url, referer, body, headers)
        }

    private fun execute(
        url: String, referer: String?, body: okhttp3.RequestBody?,
        headers: Map<String, String> = emptyMap(),
    ): String {
        val builder = Request.Builder().url(url)
        if (body != null) builder.post(body)
        if (referer != null) builder.header("Referer", referer)
        headers.forEach { (k, v) -> builder.header(k, v) }
        okHttp.newCall(builder.build()).execute().use { resp ->
            val text = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                // v1.4.2: a non-2xx answer can BE the anti-bot challenge
                // (Cloudflare answers 403 + "Just a moment…"). Classify it
                // before degrading it to a generic HTTP error, so sources
                // can offer the WebView verification instead of "failed".
                val headerMap = resp.headers.toMultimap().mapValues { (_, v) -> v.firstOrNull().orEmpty() }
                if (ChallengeClassifier.isChallenge(resp.code, headerMap, text)) {
                    throw ChallengeResponseException(url, resp.code)
                }
                throw IOException("HTTP ${resp.code} for $url")
            }
            return text
        }
    }

    suspend fun getDocument(url: String, referer: String? = null): Document =
        Jsoup.parse(getString(url, referer), url)

    /** Lightweight status probe for the source health check (v1.1): returns
     *  the HTTP status code without throwing on error statuses; throws only
     *  on transport failures. */
    suspend fun statusCode(url: String): Int =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            okHttp.newCall(Request.Builder().url(url).build()).execute().use { it.code }
        }

    suspend fun getBytes(
        url: String, referer: String? = null, headers: Map<String, String> = emptyMap(),
    ): ByteArray =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val builder = Request.Builder().url(url)
            if (referer != null) builder.header("Referer", referer)
            headers.forEach { (k, v) -> builder.header(k, v) }
            okHttp.newCall(builder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val headerMap = resp.headers.toMultimap().mapValues { (_, v) -> v.firstOrNull().orEmpty() }
                    val peek = runCatching { resp.peekBody(60_000).string() }.getOrDefault("")
                    if (ChallengeClassifier.isChallenge(resp.code, headerMap, peek)) {
                        throw ChallengeResponseException(url, resp.code)
                    }
                    throw IOException("HTTP ${resp.code} for $url")
                }
                resp.body?.bytes() ?: throw IOException("Empty body for $url")
            }
        }

    companion object {
        const val DEFAULT_UA =
            "Mozilla/5.0 (Linux; Android 14; Infinix X6882) AppleWebKit/537.36 " +
            "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

        /** On desktop/JVM test runs the sandbox routes traffic through an env proxy.
         *  Returns the proxy plus an optional Basic credentials header value. */
        private fun proxyFromEnv(): Pair<Proxy, String?>? {
            val raw = System.getenv("https_proxy") ?: System.getenv("HTTPS_PROXY")
                ?: System.getenv("http_proxy") ?: System.getenv("HTTP_PROXY") ?: return null
            return try {
                val uri = URI(raw)
                val credentials = uri.userInfo?.let {
                    "Basic " + java.util.Base64.getEncoder().encodeToString(it.toByteArray())
                }
                Proxy(Proxy.Type.HTTP, InetSocketAddress(uri.host, uri.port)) to credentials
            } catch (_: Exception) { null }
        }

        /** Markers of known anti-bot interstitial pages. */
        fun looksLikeChallenge(html: String): Boolean {
            val head = html.take(60_000)
            if (head.contains("One moment, please", ignoreCase = true) ||
                head.contains("<title>Just a moment", ignoreCase = true) ||
                head.contains("cf-challenge", ignoreCase = true) ||
                head.contains("Attention Required! | Cloudflare", ignoreCase = true)
            ) return true
            // WebShield-style stub (seen on the MangaLek family, 2026-11-29):
            // a tiny page whose only content is an "Access Denied / enable
            // JavaScript" notice and which links to no actual content. Real
            // listing pages on the same sites carry the same banner text but
            // are >100 KB and full of content links, hence the size+link test.
            if (html.length < 40_000 &&
                head.contains("Access Denied", ignoreCase = true) &&
                head.contains("JavaScript", ignoreCase = true) &&
                !head.contains("/manga/") && !head.contains("/series/")
            ) return true
            return false
        }
    }
}
