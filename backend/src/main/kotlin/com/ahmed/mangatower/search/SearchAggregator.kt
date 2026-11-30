package com.ahmed.mangatower.search

import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.source.MangaSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One copy of a work on one source, with its (possibly known) chapter count. */
data class WorkCopy(
    val manga: Manga,
    val chapterCount: Int?,
)

/**
 * The same work found on several sources, merged.
 * [preferred] is the copy the app should open by default: the one with the
 * most chapters (ties broken by whichever source answered first).
 */
data class UnifiedWork(
    /** Stable, source-independent identity of the work (see LibraryEntry.workIdFor). */
    val workId: String,
    val title: String,
    val copies: List<WorkCopy>,
    val preferred: WorkCopy,
    /** Sources that have already reported this work (for "still searching" UI). */
    val reportedBy: Set<String>,
)

/** Incremental search events: the UI renders [Snapshot] as soon as the first
 *  source answers, then keeps updating as background sources report in. */
sealed interface SearchEvent {
    data class Snapshot(val works: List<UnifiedWork>, val pendingSources: Set<String>) : SearchEvent
    data class SourceFailed(val sourceId: String, val error: String) : SearchEvent
    data object Complete : SearchEvent
}

/**
 * Unified search across all enabled sources, implementing Ahmed's rules:
 *  1. all sources are queried in parallel;
 *  2. the first responder's results are emitted immediately, the rest keep
 *     searching in the background and merge in as they arrive;
 *  3. the same work on multiple sources is shown once (normalised-title dedup);
 *  4. when another source has the same work with MORE chapters, that copy
 *     becomes the preferred one.
 *
 * Chapter counts come from [Manga.knownChapterCount] when the source exposes
 * them in search results; otherwise a copy's count is resolved lazily through
 * [resolveChapterCount] (details/chapter-list fetch) — the aggregator accepts
 * an injected resolver so the policy is unit-testable without network.
 *
 * Containment contract (v1.2.2): this flow never throws because of a source.
 * Any [Throwable] a source (or the chapter-count resolver) produces — not
 * just [Exception] but also [Error]s such as parser stack overflows or OOM —
 * is converted into a [SearchEvent.SourceFailed] for that source (or an
 * unknown chapter count for that one item) and the search continues with the
 * remaining sources. The only escape is [CancellationException], rethrown as
 * cancellation per the project-wide rule.
 */
class SearchAggregator(
    private val sources: List<MangaSource>,
    /**
     * User's source order from Settings → إدارة المصادر (v1.1). Ahmed's
     * most-chapters rule still decides the preferred copy; this order only
     * breaks chapter-count TIES (a copy from an earlier-listed source wins)
     * and, because sources are launched in list order, sets which source is
     * most likely to be the first responder shown.
     */
    private val sourcePriority: List<String> = emptyList(),
    private val resolveChapterCount: suspend (MangaSource, Manga) -> Int? = { src, manga ->
        manga.knownChapterCount ?: runCatching { src.chapterList(manga.url).size }.getOrNull()
    },
) {
    fun search(query: String): Flow<SearchEvent> = channelFlow {
        if (sources.isEmpty()) { send(SearchEvent.Complete); return@channelFlow }
        val merger = Merger(sourcePriority)
        val pending = sources.map { it.id }.toMutableSet()
        val mutex = Mutex()
        sources.forEach { src ->
            launch {
                // Containment contract (v1.2.2): a source must NEVER be able
                // to kill the search — or the app collecting it. Any failure
                // of this source (Exception OR Error: parser stack overflows,
                // OOM on a huge page, linkage errors…) degrades to a
                // SourceFailed event plus a snapshot of whatever the other
                // sources produced. Only CancellationException escapes, and
                // only as cancellation (the v1.2.1 project-wide rule).
                try {
                    val results = src.search(query)
                    val enriched = coroutineScope {
                        results.map { m ->
                            async {
                                // One bad item degrades to an unknown count;
                                // it must not take the source's whole batch
                                // (or the search) down with it.
                                val count = try {
                                    if (m.knownChapterCount != null) m.knownChapterCount
                                    else resolveChapterCount(src, m)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Throwable) {
                                    null
                                }
                                WorkCopy(m, count)
                            }
                        }.awaitAll()
                    }
                    val snapshot = mutex.withLock {
                        merger.addAll(enriched)
                        merger.works() to (pending - src.id)
                    }
                    send(SearchEvent.Snapshot(snapshot.first, snapshot.second))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // The collector may already be gone (overlay closed while
                    // this failure was in flight): a failed send here must
                    // not become a second, uncaught failure.
                    try {
                        send(SearchEvent.SourceFailed(src.id, e.message ?: e.javaClass.simpleName))
                        val snapshot = mutex.withLock { merger.works() to (pending - src.id) }
                        send(SearchEvent.Snapshot(snapshot.first, snapshot.second))
                    } catch (ce: CancellationException) {
                        throw ce
                    } catch (sendFailure: Throwable) {
                        // Nowhere left to report to — swallow; the finally
                        // below still unblocks the completion loop.
                    }
                } finally {
                    // Guaranteed bookkeeping: whatever happened above, this
                    // source is no longer pending, so the completion loop
                    // below always terminates.
                    runCatching { mutex.withLock { pending.remove(src.id) } }
                }
            }
        }
        // channelFlow completes when all launched children finish.
        kotlinx.coroutines.currentCoroutineContext().let { }
        // Wait for children: channelFlow's scope ends when block returns, so join via a latch:
        // (children are launched in this scope; returning early would cancel them on some
        //  dispatcher setups — instead we simply let invokeOnClose semantics handle it by
        //  keeping the block alive until pending is empty.)
        while (true) {
            val done = mutex.withLock { pending.isEmpty() }
            if (done) break
            kotlinx.coroutines.delay(25)
        }
        send(SearchEvent.Complete)
    }

    /** Blocking convenience for tests/CLI: collect the final merged works. */
    suspend fun searchAll(query: String): List<UnifiedWork> {
        var last: List<UnifiedWork> = emptyList()
        search(query).collect { if (it is SearchEvent.Snapshot) last = it.works }
        return last
    }

    /** Merging state, kept separate so the policy is directly unit-testable. */
    class Merger(private val sourcePriority: List<String> = emptyList()) {
        private val groups = mutableListOf<MutableList<WorkCopy>>()
        private val arrivalOrder = mutableListOf<WorkCopy>()

        private fun priorityRank(sourceId: String): Int {
            val idx = sourcePriority.indexOf(sourceId)
            return if (idx >= 0) idx else Int.MAX_VALUE / 2
        }

        fun addAll(copies: List<WorkCopy>) {
            for (copy in copies) {
                arrivalOrder += copy
                val group = groups.firstOrNull { g ->
                    g.any { TitleNormalizer.isSameWork(it.manga.title, copy.manga.title) }
                }
                if (group == null) groups += mutableListOf(copy) else if (group.none { it.manga.url == copy.manga.url }) group += copy
            }
        }

        fun works(): List<UnifiedWork> = groups.map { group ->
            val preferred = group.maxWithOrNull(
                compareBy<WorkCopy> { it.chapterCount ?: -1 }
                    // User's source order breaks chapter-count ties (v1.1)…
                    .thenBy { -priorityRank(it.manga.sourceId) }
                    // …then earlier arrival wins what is still tied.
                    .thenBy { -arrivalOrder.indexOf(it) }
            )!!
            UnifiedWork(
                workId = com.ahmed.mangatower.library.LibraryEntry.workIdFor(preferred.manga.title),
                title = preferred.manga.title,
                copies = group.toList(),
                preferred = preferred,
                reportedBy = group.map { it.manga.sourceId }.toSet(),
            )
        }
    }
}
