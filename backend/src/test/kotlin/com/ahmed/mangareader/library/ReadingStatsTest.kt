package com.ahmed.mangareader.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ReadingStatsTest {

    @Test
    fun `recordReading accumulates and clamps negative deltas`() {
        val store = InMemoryLibraryStore()
        store.recordReading("w:a", pagesDelta = 10, chaptersFinishedDelta = 1, secondsDelta = 300)
        store.recordReading("w:a", pagesDelta = 5, chaptersFinishedDelta = 0, secondsDelta = 120)
        store.recordReading("w:a", pagesDelta = -3, chaptersFinishedDelta = -1, secondsDelta = -50)
        val stats = store.readingStats("w:a")!!
        assertEquals(15, stats.pagesRead)
        assertEquals(1, stats.chaptersFinished)
        assertEquals(420, stats.readingSeconds)
    }

    @Test
    fun `stats survive a snapshot round trip and old snapshots still load`() {
        val store = InMemoryLibraryStore()
        store.recordReading("w:a", 12, 2, 600)
        val restored = InMemoryLibraryStore()
        restored.restore(store.snapshot())
        assertEquals(12, restored.readingStats("w:a")?.pagesRead)

        // A v1.0.0-shaped snapshot (no readingStats field) decodes via default.
        val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val old = """{"works":[],"chapters":{},"progress":[],"categories":[]}"""
        val snap = json.decodeFromString(InMemoryLibraryStore.Snapshot.serializer(), old)
        assertEquals(emptyList<WorkReadingStats>(), snap.readingStats)
    }

    @Test
    fun `clearReadingStats empties everything`() {
        val store = InMemoryLibraryStore()
        store.recordReading("w:a", 1, 1, 1)
        store.clearReadingStats()
        assertNull(store.readingStats("w:a"))
        assertEquals(0, store.allReadingStats().size)
    }

    @Test
    fun `aggregator sums totals and classifies works`() {
        val stats = listOf(
            WorkReadingStats("w:a", chaptersFinished = 30, pagesRead = 600, readingSeconds = 3600),
            WorkReadingStats("w:b", chaptersFinished = 10, pagesRead = 150, readingSeconds = 900),
        )
        val works = listOf(
            LibraryEntry("w:a", "A", genres = listOf("أكشن", "خيال")),
            LibraryEntry("w:b", "B", genres = listOf("أكشن")),
            LibraryEntry("w:c", "C", genres = listOf("رومانسي")),
        )
        val progress = listOf(
            WorkProgress("w:a", fractionRead = 1f),
            WorkProgress("w:b", fractionRead = 0.5f),
            WorkProgress("w:c", fractionRead = 0f),
        )
        val summary = ReadingStatsAggregator.summarize(stats, works, progress)
        assertEquals(40, summary.chaptersRead)
        assertEquals(750, summary.pagesRead)
        assertEquals(4500, summary.readingSeconds)
        assertEquals(1, summary.worksCompleted)
        assertEquals(1, summary.worksInProgress)
        // أكشن appears in both actively-read works; رومانسي's work was never read.
        assertEquals("أكشن", summary.topGenre)
    }

    @Test
    fun `aggregator falls back to library genres when nothing read`() {
        val works = listOf(
            LibraryEntry("w:a", "A", genres = listOf("خيال")),
            LibraryEntry("w:b", "B", genres = listOf("خيال", "أكشن")),
        )
        val summary = ReadingStatsAggregator.summarize(emptyList(), works, emptyList())
        assertEquals("خيال", summary.topGenre)
        assertEquals(0, summary.chaptersRead)
    }

    @Test
    fun `aggregator with no data returns zeros and no genre`() {
        val summary = ReadingStatsAggregator.summarize(emptyList(), emptyList(), emptyList())
        assertEquals(0, summary.pagesRead)
        assertNull(summary.topGenre)
    }
}
