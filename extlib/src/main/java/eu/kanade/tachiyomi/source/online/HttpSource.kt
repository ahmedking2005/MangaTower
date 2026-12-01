package eu.kanade.tachiyomi.source.online

import eu.kanade.tachiyomi.host.ExtensionHostServices
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.model.Page
import eu.kanade.tachiyomi.source.model.SChapter
import eu.kanade.tachiyomi.source.model.SManga
import okhttp3.Headers
import okhttp3.OkHttpClient
import okhttp3.Request
import java.net.URI
import java.security.MessageDigest

/**
 * A simple implementation for sources from a website (extensions-lib 1.6).
 *
 * Real host implementation: [network] resolves to the NetworkHelper the
 * host app installed via [ExtensionHostServices], whose client is the
 * host's own OkHttpClient — so extension traffic shares the host's
 * cookie jar and user agent.
 */
abstract class HttpSource : CatalogueSource {

    /** Network service installed by the host. */
    protected val network: NetworkHelper
        get() = ExtensionHostServices.networkHelper()

    /** Base url of the website without the trailing slash, e.g. https://example.com. */
    abstract val baseUrl: String

    /** The website's home URL. Defaults to [baseUrl]. */
    open fun getHomeUrl(): String = baseUrl

    /**
     * Version id used to generate the source id. Increase it when the site
     * changes so completely that existing urls become incompatible.
     */
    open val versionId: Int = 1

    /**
     * Id of the source, generated from the first 8 bytes (64 bits, sign bit
     * cleared) of the MD5 of "name/language/versionId".
     */
    override val id: Long
        get() = generateId(name, lang, versionId)

    /** Headers used for requests, built once from [headersBuilder]. */
    val headers: Headers by lazy { headersBuilder().build() }

    /** Default network client for doing requests. */
    open val client: OkHttpClient
        get() = network.client

    /** Headers builder for requests. Override for custom headers. */
    protected open fun headersBuilder(): Headers.Builder = Headers.Builder()

    override fun toString(): String = name

    /**
     * Returns the image url for the provided [page]. Only called when
     * [Page.imageUrl] is null: performs [imageRequest] and returns the
     * final (post-redirect) request URL.
     */
    open suspend fun getImageUrl(page: Page): String {
        val response = client.newCall(imageRequest(page)).awaitSuccess()
        return response.use { it.request.url.toString() }
    }

    /** Returns the request used to resolve the image url of [page]. */
    protected open fun imageRequest(page: Page): Request = GET(page.imageUrl ?: page.url, headers)

    /** Assigns the url of the chapter without the scheme and domain. */
    fun SChapter.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    /** Assigns the url of the manga without the scheme and domain. */
    fun SManga.setUrlWithoutDomain(url: String) {
        this.url = getUrlWithoutDomain(url)
    }

    /** Returns the url of the given string without the scheme and domain. */
    private fun getUrlWithoutDomain(orig: String): String {
        return try {
            val uri = URI(orig)
            var out = uri.path ?: ""
            if (uri.query != null) out += "?" + uri.query
            if (uri.fragment != null) out += "#" + uri.fragment
            out
        } catch (e: Exception) {
            orig
        }
    }

    /** Returns the full url of the given manga. */
    abstract fun getMangaUrl(manga: SManga): String

    /** Returns the full url of the given chapter. */
    abstract fun getChapterUrl(chapter: SChapter): String

    companion object {
        internal fun generateId(name: String, lang: String, versionId: Int): Long {
            val key = "${name.lowercase()}/$lang/$versionId"
            val bytes = MessageDigest.getInstance("MD5").digest(key.toByteArray(Charsets.UTF_8))
            var id = 0L
            for (i in 0 until 8) {
                id = id or ((bytes[i].toLong() and 0xFF) shl (8 * (7 - i)))
            }
            return id and Long.MAX_VALUE
        }
    }
}
