package com.ahmed.mangatower.cloud

import com.ahmed.mangatower.library.WorkReadingStats
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SyncMergerTest {

    private fun fav(workKey: String, at: Long, title: String = workKey) = FavSyncEntry(
        workKey = workKey,
        snapshot = FavouriteSnapshotDto(title = title),
        favouritedAtMillis = at,
    )

    private fun favRow(workKey: String, atMillis: Long, title: String = workKey) = FavouriteRow(
        userId = "u1",
        workKey = workKey,
        snapshot = FavouriteSnapshotDto(title = title),
        createdAt = CloudTime.epochToIso(atMillis),
    )

    @Test
    fun `favourites merge is a union by work key`() {
        val merged = SyncMerger.mergeFavourites(
            local = listOf(fav("w:a", 100), fav("w:b", 200)),
            remote = listOf(favRow("w:b", 200), favRow("w:c", 300)),
        )
        assertEquals(setOf("w:a", "w:b", "w:c"), merged.map { it.workKey }.toSet())
    }

    @Test
    fun `favourites conflict keeps the later favourited entry`() {
        val merged = SyncMerger.mergeFavourites(
            local = listOf(fav("w:a", 100, title = "old")),
            remote = listOf(favRow("w:a", 500, title = "new")),
        )
        assertEquals(1, merged.size)
        assertEquals("new", merged.single().snapshot.title)
        assertEquals(500, merged.single().favouritedAtMillis)
    }

    @Test
    fun `progress merge takes the newer mark`() {
        val merged = SyncMerger.mergeProgress(
            local = mapOf("w:a" to ProgressMark("ch-1", 5, 1_000)),
            remote = listOf(
                ProgressRow("u1", "w:a", "ch-2", 0, CloudTime.epochToIso(2_000)),
                ProgressRow("u1", "w:b", "ch-9", 3, CloudTime.epochToIso(500)),
            ),
        )
        assertEquals(ProgressMark("ch-2", 0, 2_000), merged["w:a"])
        assertEquals(ProgressMark("ch-9", 3, 500), merged["w:b"])
    }

    @Test
    fun `progress merge tie on timestamp takes the larger page`() {
        val merged = SyncMerger.mergeProgress(
            local = mapOf("w:a" to ProgressMark("ch-1", 5, 1_000)),
            remote = listOf(ProgressRow("u1", "w:a", "ch-1", 9, CloudTime.epochToIso(1_000))),
        )
        assertEquals(9, merged["w:a"]!!.page)
        // …and the mirror image: a smaller remote page must not rewind.
        val merged2 = SyncMerger.mergeProgress(
            local = mapOf("w:a" to ProgressMark("ch-1", 9, 1_000)),
            remote = listOf(ProgressRow("u1", "w:a", "ch-1", 2, CloudTime.epochToIso(1_000))),
        )
        assertEquals(9, merged2["w:a"]!!.page)
    }

    @Test
    fun `stats merge takes the max of every counter`() {
        val merged = SyncMerger.mergeStats(
            local = mapOf(
                "w:a" to WorkReadingStats("w:a", chaptersFinished = 10, pagesRead = 400, readingSeconds = 3_600, lastReadAtMillis = 100),
            ),
            remote = listOf(
                StatsRow(
                    userId = "u1", workKey = "w:a",
                    snapshot = StatsSnapshotDto(pagesRead = 250, lastReadAtMillis = 900),
                    chaptersRead = 12, totalSeconds = 3_000,
                    updatedAt = CloudTime.epochToIso(900),
                ),
                StatsRow(
                    userId = "u1", workKey = "w:b",
                    snapshot = StatsSnapshotDto(pagesRead = 30, lastReadAtMillis = 50),
                    chaptersRead = 2, totalSeconds = 600,
                    updatedAt = CloudTime.epochToIso(50),
                ),
            ),
        )
        val a = merged["w:a"]!!
        assertEquals(12, a.chaptersFinished)      // remote larger
        assertEquals(400, a.pagesRead)            // local larger
        assertEquals(3_600, a.readingSeconds)     // local larger
        assertEquals(900, a.lastReadAtMillis)     // remote larger
        assertEquals(2, merged["w:b"]!!.chaptersFinished)
    }

    @Test
    fun `pins merge newest event wins`() {
        val result = SyncMerger.mergePins(
            localPins = mapOf("w:a" to PinMark("azora", 1_000)),
            localUnpins = mapOf("w:b" to 3_000),
            remote = listOf(
                WorkSourceRow("u1", "w:a", "lek", CloudTime.epochToIso(2_000)),
                WorkSourceRow("u1", "w:b", "lek", CloudTime.epochToIso(2_000)),
                WorkSourceRow("u1", "w:c", "swat", CloudTime.epochToIso(500)),
            ),
        )
        // w:a — remote pin (2000) is newer than the local pin (1000).
        assertEquals(PinMark("lek", 2_000), result.pins["w:a"])
        // w:b — local unpin (3000) beats the remote row (2000): row deleted.
        assertFalse(result.pins.containsKey("w:b"))
        assertTrue(result.remoteDeletes.contains("w:b"))
        // w:c — untouched remote pin survives.
        assertEquals(PinMark("swat", 500), result.pins["w:c"])
    }

    @Test
    fun `pins merge local unpin older than remote row keeps the row`() {
        val result = SyncMerger.mergePins(
            localPins = emptyMap(),
            localUnpins = mapOf("w:a" to 100),
            remote = listOf(WorkSourceRow("u1", "w:a", "lek", CloudTime.epochToIso(2_000))),
        )
        assertEquals(PinMark("lek", 2_000), result.pins["w:a"])
        assertTrue(result.remoteDeletes.isEmpty())
    }
}
