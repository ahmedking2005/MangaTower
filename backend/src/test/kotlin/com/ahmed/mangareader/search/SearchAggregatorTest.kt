package com.ahmed.mangareader.search

import com.ahmed.mangareader.model.Manga
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.source.MangaSource
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

private class FakeSource(
    override val id: String,
    private val results: List<Manga>,
    private val delayMs: Long = 0,
    private val fail: Boolean = false,
) : MangaSource {
    override val name get() = id
    override val baseUrl get() = "https://$id.example"
    override suspend fun search(query: String, page: Int): List<Manga> {
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        if (fail) throw RuntimeException("boom-$id")
        return results
    }
    override suspend fun latestUpdates(page: Int) = results
    override suspend fun mangaDetails(mangaUrl: String) = results.first { it.url == mangaUrl }
    override suspend fun chapterList(mangaUrl: String): List<Chapter> = emptyList()
    override suspend fun pageList(chapterUrl: String): List<Page> = emptyList()
}

private fun manga(source: String, title: String, chapters: Int?) = Manga(
    sourceId = source, url = "https://$source.example/manga/${title.hashCode()}",
    title = title, knownChapterCount = chapters,
)

class SearchAggregatorTest {

    @Test
    fun `same work on two sources is deduped and the copy with more chapters wins`() = runTest {
        val fast = FakeSource("fast", listOf(manga("fast", "Solo Leveling", 120)))
        val slow = FakeSource("slow", listOf(manga("slow", "Solo Leveling", 200)), delayMs = 50)
        val agg = SearchAggregator(listOf(fast, slow)) { _, m -> m.knownChapterCount }

        val works = agg.searchAll("solo")
        assertEquals(1, works.size)
        assertEquals(2, works[0].copies.size)
        assertEquals("slow", works[0].preferred.manga.sourceId)
        assertEquals(200, works[0].preferred.chapterCount)
    }

    @Test
    fun `first responder snapshot is emitted before slow sources finish`() = runTest {
        val fast = FakeSource("fast", listOf(manga("fast", "Berserk", 300)))
        val slow = FakeSource("slow", listOf(manga("slow", "Berserk", 301)), delayMs = 200)
        val agg = SearchAggregator(listOf(fast, slow)) { _, m -> m.knownChapterCount }

        val events = agg.search("berserk").toList()
        val firstSnapshot = events.filterIsInstance<SearchEvent.Snapshot>().first()
        assertEquals(setOf("slow"), firstSnapshot.pendingSources)
        assertEquals(1, firstSnapshot.works.size)
        assertTrue(events.last() is SearchEvent.Complete)
    }

    @Test
    fun `arabic and decorated title variants dedupe together`() = runTest {
        val a = FakeSource("a", listOf(manga("a", "Solo Leveling!", 10)))
        val b = FakeSource("b", listOf(manga("b", "solo leveling", 12)))
        val agg = SearchAggregator(listOf(a, b)) { _, m -> m.knownChapterCount }
        val works = agg.searchAll("x")
        assertEquals(1, works.size)
        assertEquals(12, works[0].preferred.chapterCount)
    }

    @Test
    fun `different works stay separate and a failing source does not kill the search`() = runTest {
        val ok = FakeSource("ok", listOf(manga("ok", "One Piece", 1100), manga("ok", "Kingdom", 800)))
        val bad = FakeSource("bad", emptyList(), fail = true)
        val agg = SearchAggregator(listOf(ok, bad)) { _, m -> m.knownChapterCount }
        val events = agg.search("x").toList()
        assertTrue(events.any { it is SearchEvent.SourceFailed && it.sourceId == "bad" })
        val works = events.filterIsInstance<SearchEvent.Snapshot>().last().works
        assertEquals(2, works.size)
    }

    @Test
    fun `tie in chapter count keeps the earlier responder as preferred`() = runTest {
        val first = FakeSource("first", listOf(manga("first", "Naruto", 700)))
        val second = FakeSource("second", listOf(manga("second", "Naruto", 700)), delayMs = 30)
        val agg = SearchAggregator(listOf(first, second)) { _, m -> m.knownChapterCount }
        val works = agg.searchAll("n")
        assertEquals("first", works[0].preferred.manga.sourceId)
    }
}

class TitleNormalizerTest {
    @Test
    fun `arabic letter variants fold together`() {
        assertEquals(
            TitleNormalizer.matchKey("الأبطال الأقوياء"),
            TitleNormalizer.matchKey("الابطال الاقوياء"),
        )
    }

    @Test
    fun `punctuation and case are ignored`() {
        assertTrue(TitleNormalizer.isSameWork("Solo Leveling!", "solo leveling"))
    }

    @Test
    fun `unrelated titles are not the same work`() {
        assertTrue(!TitleNormalizer.isSameWork("One Piece", "One Punch Man"))
    }

    @Test
    fun `sequels and spinoffs are not the same work`() {
        assertTrue(!TitleNormalizer.isSameWork("Solo Leveling", "Solo Leveling: Ragnarok"))
        assertTrue(!TitleNormalizer.isSameWork("Solo Leveling", "Solo Leveling Arise"))
    }

    @Test
    fun `season suffixes of the same work still match`() {
        assertTrue(TitleNormalizer.isSameWork("Solo Leveling Season 2", "Solo Leveling"))
    }
}
