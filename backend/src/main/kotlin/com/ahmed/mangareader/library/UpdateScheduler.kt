package com.ahmed.mangareader.library

import com.ahmed.mangareader.model.MangaStatus
import kotlin.math.abs

/**
 * Library-update scheduling with staggered intervals.
 *
 * Concept adopted from Mihon's smart update scheduling (approved; our own
 * implementation): instead of polling every favourite on one uniform timer
 * (which bursts traffic and drains battery), each work gets its own next
 * check time — ongoing series are checked more often than completed ones,
 * and a deterministic per-work jitter spreads checks across the window so
 * sources are never hit by a synchronised burst.
 */
object UpdateScheduler {
    const val HOUR = 3_600_000L
    const val DAY = 24 * HOUR

    /** Base interval by series status. */
    fun baseIntervalMillis(status: MangaStatus): Long = when (status) {
        MangaStatus.ONGOING -> 12 * HOUR
        MangaStatus.HIATUS -> 3 * DAY
        MangaStatus.COMPLETED, MangaStatus.CANCELLED -> 7 * DAY
        MangaStatus.UNKNOWN -> DAY
    }

    /** Deterministic jitter in [0, windowMillis) derived from the work id. */
    fun jitterMillis(workId: String, windowMillis: Long): Long {
        if (windowMillis <= 0) return 0
        return abs(workId.hashCode().toLong()) % windowMillis
    }

    /** When [workId] should next be checked, given its last check time. */
    fun nextCheckMillis(workId: String, status: MangaStatus, lastCheckedMillis: Long): Long {
        val base = baseIntervalMillis(status)
        return lastCheckedMillis + base + jitterMillis(workId, base / 2)
    }

    /** Works due for a check at [nowMillis], most overdue first. */
    fun dueWorks(
        works: List<Triple<String, MangaStatus, Long>>, // (workId, status, lastChecked)
        nowMillis: Long,
    ): List<String> = works
        .map { (id, status, last) -> id to nextCheckMillis(id, status, last) }
        .filter { (_, next) -> next <= nowMillis }
        .sortedBy { it.second }
        .map { it.first }
}
