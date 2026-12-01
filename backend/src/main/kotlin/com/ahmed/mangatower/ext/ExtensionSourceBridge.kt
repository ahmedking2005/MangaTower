package com.ahmed.mangatower.ext

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.source.ChallengeRequiredException
import com.ahmed.mangatower.source.ChapterLockedException
import com.ahmed.mangatower.source.MangaSource
import com.ahmed.mangatower.source.SourceSiteDownException
import kotlinx.coroutines.CancellationException

/**
 * The runtime side of an extension source, in extension terms. The Android
 * runtime (a later stage) implements this over the dynamically loaded
 * extension code; tests implement it with a fake. All methods return OUR
 * model types — the runtime is responsible for converting extension models
 * to [Manga]/[Chapter]/[Page]. URLs may be relative (resolved against the
 * source's home URL by the bridge) or absolute, exactly like the built-in
 * sources produce absolute URLs from their parsers.
 *
 * Implementations signal an anti-bot wall by throwing
 * [ChallengeRequiredException] (with the bridge's `ext-`-namespaced id) and
 * a fully unreachable site by throwing [SourceSiteDownException]; the
 * bridge passes both through untouched.
 */
interface ExtensionRuntimeHandle {
    suspend fun popular(page: Int): List<Manga>
    suspend fun latest(page: Int): List<Manga>
    suspend fun search(query: String, page: Int): List<Manga>
    suspend fun details(mangaUrl: String): Manga
    suspend fun chapters(mangaUrl: String): List<Chapter>
    suspend fun pages(chapterUrl: String): List<Page>
}

/** A runtime failure that is neither a challenge nor a site-down signal. */
class ExtensionRuntimeException(val sourceId: String, message: String, cause: Throwable? = null) :
    Exception("[$sourceId] extension runtime error: $message", cause)

/**
 * Adapts an [ExtensionRuntimeHandle] to our [MangaSource] contract.
 *
 * Identity: [id] is `"ext-" + <the extension source's numeric id from the
 * index>` — the `ext-` namespace can never collide with a built-in id, a
 * `custom-` id, or the `"local"` sentinel, so stored pins/bindings/downloads
 * keyed by this id can only ever re-bind to this extension source.
 *
 * URL handling mirrors the built-ins (e.g. AzoraSource): consumers always
 * see ABSOLUTE urls. The runtime may return relative urls; the bridge
 * resolves them against [baseUrl] and re-stamps every [Manga] with this
 * source's id (the invariant `Manga.sourceId == producing source's id`).
 */
class ExtensionSourceBridge(
    private val handle: ExtensionRuntimeHandle,
    private val sourceMeta: ExtensionSourceMeta,
    override val needsCaptcha: Boolean = false,
) : MangaSource {

    override val id: String = "ext-" + sourceMeta.id
    override val name: String = sourceMeta.name
    override val baseUrl: String = sourceMeta.homeUrl.trimEnd('/')

    /** Popular catalogue of the extension source (not part of [MangaSource]; used by browse UI later). */
    suspend fun popular(page: Int = 1): List<Manga> =
        guard { handle.popular(page) }.map { normalize(it) }

    override suspend fun search(query: String, page: Int): List<Manga> =
        guard { handle.search(query, page) }.map { normalize(it) }

    override suspend fun latestUpdates(page: Int): List<Manga> =
        guard { handle.latest(page) }.map { normalize(it) }

    override suspend fun mangaDetails(mangaUrl: String): Manga =
        normalize(guard { handle.details(mangaUrl) })

    override suspend fun chapterList(mangaUrl: String): List<Chapter> =
        guard { handle.chapters(mangaUrl) }.map { it.copy(url = absolutize(it.url)) }

    override suspend fun pageList(chapterUrl: String): List<Page> =
        guard { handle.pages(chapterUrl) }.map { it.copy(imageUrl = absolutize(it.imageUrl)) }

    private fun normalize(manga: Manga): Manga = manga.copy(
        sourceId = id,
        url = absolutize(manga.url),
        thumbnailUrl = manga.thumbnailUrl?.let { absolutize(it) },
    )

    /** Relative → absolute against [baseUrl]; already-absolute urls pass through unchanged. */
    internal fun absolutize(url: String): String = when {
        url.startsWith("http://") || url.startsWith("https://") -> url
        url.startsWith("/") -> baseUrl + url
        else -> "$baseUrl/$url"
    }

    /**
     * Pass-through policy: [ChallengeRequiredException],
     * [SourceSiteDownException], [ChapterLockedException] and
     * [CancellationException] propagate untouched (every existing catch site
     * keys off them); any other failure is wrapped in
     * [ExtensionRuntimeException] with the original as cause.
     */
    private suspend fun <T> guard(block: suspend () -> T): T {
        try {
            return block()
        } catch (e: ChallengeRequiredException) {
            throw e
        } catch (e: SourceSiteDownException) {
            throw e
        } catch (e: ChapterLockedException) {
            throw e
        } catch (e: CancellationException) {
            throw e
        } catch (e: ExtensionRuntimeException) {
            throw e
        } catch (e: Exception) {
            throw ExtensionRuntimeException(id, e.message ?: e.javaClass.simpleName, e)
        }
    }
}
