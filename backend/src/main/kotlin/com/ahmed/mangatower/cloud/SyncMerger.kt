package com.ahmed.mangatower.cloud

import com.ahmed.mangatower.library.WorkReadingStats

/** One favourite as the sync layer sees it (local store or merged). */
data class FavSyncEntry(
    val workKey: String,
    val snapshot: FavouriteSnapshotDto,
    val favouritedAtMillis: Long,
)

/** A reading-position mark: the furthest-known place in a work. */
data class ProgressMark(
    val chapterKey: String,
    val page: Int,
    val updatedAtMillis: Long,
)

/** A per-work pinned source with the moment it was pinned. */
data class PinMark(
    val sourceId: String,
    val updatedAtMillis: Long,
)

data class PinMergeResult(
    /** Winning pins after the merge (workId → pin). */
    val pins: Map<String, PinMark>,
    /** Works whose cloud row must be deleted (a newer local unpin won). */
    val remoteDeletes: Set<String>,
)

/**
 * Pure merge rules for the local-first sync engine (v1.4.0). Everything
 * here is deterministic and side-effect free so the whole policy is
 * unit-testable without a network or a database:
 *
 *  - Favourites: UNION by work key — a favourite on either side survives;
 *    on conflict the later favouritedAt wins (and lends its snapshot).
 *  - Progress: per work, the mark with the newer updated_at wins; on a
 *    timestamp tie the LARGER page wins (furthest read position).
 *  - Statistics: per work, every counter takes the MAX of both sides —
 *    reading time and chapters finished can only ever grow.
 *  - Pinned sources: per work, the newest event wins among the local pin,
 *    the local unpin tombstone and the cloud row.
 */
object SyncMerger {

    fun mergeFavourites(
        local: Collection<FavSyncEntry>,
        remote: List<FavouriteRow>,
    ): List<FavSyncEntry> {
        val merged = LinkedHashMap<String, FavSyncEntry>()
        local.forEach { merged[it.workKey] = it }
        remote.forEach { row ->
            val remoteEntry = FavSyncEntry(
                workKey = row.workKey,
                snapshot = row.snapshot,
                favouritedAtMillis = CloudTime.isoToEpoch(row.createdAt),
            )
            val existing = merged[row.workKey]
            if (existing == null || remoteEntry.favouritedAtMillis > existing.favouritedAtMillis) {
                merged[row.workKey] = remoteEntry
            }
        }
        return merged.values.toList()
    }

    fun mergeProgress(
        local: Map<String, ProgressMark>,
        remote: List<ProgressRow>,
    ): Map<String, ProgressMark> {
        val merged = LinkedHashMap(local)
        remote.forEach { row ->
            val remoteMark = ProgressMark(
                chapterKey = row.chapterKey,
                page = row.page,
                updatedAtMillis = CloudTime.isoToEpoch(row.updatedAt),
            )
            val existing = merged[row.workKey]
            merged[row.workKey] = when {
                existing == null -> remoteMark
                remoteMark.updatedAtMillis > existing.updatedAtMillis -> remoteMark
                remoteMark.updatedAtMillis == existing.updatedAtMillis &&
                    remoteMark.page > existing.page -> remoteMark
                else -> existing
            }
        }
        return merged
    }

    fun mergeStats(
        local: Map<String, WorkReadingStats>,
        remote: List<StatsRow>,
    ): Map<String, WorkReadingStats> {
        val merged = LinkedHashMap(local)
        remote.forEach { row ->
            val remoteStats = WorkReadingStats(
                workId = row.workKey,
                chaptersFinished = row.chaptersRead,
                pagesRead = row.snapshot.pagesRead,
                readingSeconds = row.totalSeconds,
                lastReadAtMillis = maxOf(
                    row.snapshot.lastReadAtMillis,
                    CloudTime.isoToEpoch(row.updatedAt),
                ),
            )
            val existing = merged[row.workKey]
            merged[row.workKey] = if (existing == null) {
                remoteStats
            } else {
                WorkReadingStats(
                    workId = row.workKey,
                    chaptersFinished = maxOf(existing.chaptersFinished, remoteStats.chaptersFinished),
                    pagesRead = maxOf(existing.pagesRead, remoteStats.pagesRead),
                    readingSeconds = maxOf(existing.readingSeconds, remoteStats.readingSeconds),
                    lastReadAtMillis = maxOf(existing.lastReadAtMillis, remoteStats.lastReadAtMillis),
                )
            }
        }
        return merged
    }

    fun mergePins(
        localPins: Map<String, PinMark>,
        localUnpins: Map<String, Long>,
        remote: List<WorkSourceRow>,
    ): PinMergeResult {
        val remoteByWork = remote.associateBy { it.workKey }
        val works = localPins.keys + localUnpins.keys + remoteByWork.keys
        val pins = LinkedHashMap<String, PinMark>()
        val deletes = LinkedHashSet<String>()
        for (workId in works) {
            // Each candidate event: (timestamp, isPin, sourceId?)
            val events = mutableListOf<Triple<Long, Boolean, String?>>()
            localPins[workId]?.let { events += Triple(it.updatedAtMillis, true, it.sourceId) }
            localUnpins[workId]?.let { events += Triple(it, false, null) }
            remoteByWork[workId]?.let {
                events += Triple(CloudTime.isoToEpoch(it.updatedAt), true, it.sourceId)
            }
            // Newest event wins; on an exact tie a pin beats an unpin
            // (the pin carries data, the tombstone can be re-created).
            val winner = events.maxWithOrNull(
                compareBy<Triple<Long, Boolean, String?>> { it.first }
                    .thenBy { if (it.second) 1 else 0 },
            ) ?: continue
            if (winner.second) {
                pins[workId] = PinMark(winner.third!!, winner.first)
            } else if (remoteByWork.containsKey(workId)) {
                deletes += workId
            }
        }
        return PinMergeResult(pins = pins, remoteDeletes = deletes)
    }
}
