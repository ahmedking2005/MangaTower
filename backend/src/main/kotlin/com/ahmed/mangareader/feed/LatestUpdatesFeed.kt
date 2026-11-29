package com.ahmed.mangareader.feed

import com.ahmed.mangareader.search.SearchAggregator
import com.ahmed.mangareader.search.UnifiedWork
import com.ahmed.mangareader.search.WorkCopy
import com.ahmed.mangareader.source.MangaSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

sealed interface FeedEvent {
    data class Snapshot(val works: List<UnifiedWork>, val pendingSources: Set<String>) : FeedEvent
    data class SourceFailed(val sourceId: String, val error: String) : FeedEvent
    data object Complete : FeedEvent
}

/**
 * The "Latest updates" feed, per Ahmed's spec:
 *  - every source contributes its own latest-updates page;
 *  - the same work appearing on several sources is shown ONCE (entity dedup);
 *  - the first source to answer defines the initial display; later sources
 *    only merge duplicates in — no deep cross-source chapter comparison here
 *    (that happens only when a work page is opened, to keep the feed cheap).
 */
class LatestUpdatesFeed(private val sources: List<MangaSource>) {

    fun latest(page: Int = 1): Flow<FeedEvent> = channelFlow {
        if (sources.isEmpty()) { send(FeedEvent.Complete); return@channelFlow }
        val merger = SearchAggregator.Merger()
        val pending = sources.map { it.id }.toMutableSet()
        val mutex = Mutex()
        sources.forEach { src ->
            launch {
                try {
                    val results = src.latestUpdates(page)
                    val snapshot = mutex.withLock {
                        merger.addAll(results.map { WorkCopy(it, it.knownChapterCount) })
                        merger.works() to (pending - src.id)
                    }
                    send(FeedEvent.Snapshot(snapshot.first, snapshot.second))
                    mutex.withLock { pending.remove(src.id) }
                } catch (e: Exception) {
                    send(FeedEvent.SourceFailed(src.id, e.message ?: e.javaClass.simpleName))
                    mutex.withLock { pending.remove(src.id) }
                }
            }
        }
        while (true) {
            val done = mutex.withLock { pending.isEmpty() }
            if (done) break
            kotlinx.coroutines.delay(25)
        }
        send(FeedEvent.Complete)
    }

    /** One-shot merged latest list (first page from every source). */
    suspend fun latestMerged(page: Int = 1): List<UnifiedWork> = coroutineScope {
        val merger = SearchAggregator.Merger()
        sources.map { src ->
            async { runCatching { src.latestUpdates(page) }.getOrDefault(emptyList()) }
        }.awaitAll().flatten().forEach { merger.addAll(listOf(WorkCopy(it, it.knownChapterCount))) }
        merger.works()
    }
}
