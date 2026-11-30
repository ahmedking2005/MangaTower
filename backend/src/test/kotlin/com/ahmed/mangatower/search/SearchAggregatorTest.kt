package com.ahmed.mangatower.search

import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.source.MangaSource
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** An [Error] (not an [Exception]) — parser stack overflows, OOM and linkage
 *  errors surface as Errors, and the aggregator must contain those too. */
private class FakeError(message: String) : Error(message)

private class FakeSource(
    override val id: String,
    private val results: List<Manga>,
    private val delayMs: Long = 0,
    private val fail: Boolean = false,
    private val throwable: Throwable? = null,
) : MangaSource {
    override val name get() = id
    override val baseUrl get() = "https://$id.example"
    override suspend fun search(query: String, page: Int): List<Manga> {
        if (delayMs > 0) kotlinx.coroutines.delay(delayMs)
        if (throwable != null) throw throwable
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

    // ---- v1.2.2 containment regression tests: nothing a source does may
    // escape the flow (on device, an escape crashes the app from the search
    // overlay's LaunchedEffect collector). ----

    @Test
    fun `a source throwing an Error degrades to SourceFailed and the search completes`() = runTest {
        val ok = FakeSource("ok", listOf(manga("ok", "One Piece", 1100)))
        val erratic = FakeSource("erratic", emptyList(), throwable = FakeError("err-boom"))
        val agg = SearchAggregator(listOf(ok, erratic)) { _, m -> m.knownChapterCount }
        val events = agg.search("x").toList()
        assertTrue(events.any { it is SearchEvent.SourceFailed && it.sourceId == "erratic" })
        assertTrue(events.last() is SearchEvent.Complete)
        val works = events.filterIsInstance<SearchEvent.Snapshot>().last().works
        assertEquals(1, works.size)
        assertEquals("One Piece", works[0].title)
    }

    @Test
    fun `when every source throws an Error the flow still completes`() = runTest {
        val a = FakeSource("a", emptyList(), throwable = FakeError("err-a"))
        val b = FakeSource("b", emptyList(), throwable = StackOverflowError("err-b"))
        val agg = SearchAggregator(listOf(a, b)) { _, m -> m.knownChapterCount }
        val events = agg.search("x").toList()
        assertEquals(
            setOf("a", "b"),
            events.filterIsInstance<SearchEvent.SourceFailed>().map { it.sourceId }.toSet(),
        )
        assertTrue(events.last() is SearchEvent.Complete)
        assertTrue(events.filterIsInstance<SearchEvent.Snapshot>().last().works.isEmpty())
    }

    @Test
    fun `a resolver throwing an Exception degrades that copy to an unknown count only`() = runTest {
        // knownChapterCount == null forces the resolver path for this copy.
        val src = FakeSource("s", listOf(manga("s", "Kingdom", null)))
        val agg = SearchAggregator(listOf(src)) { _, _ -> throw RuntimeException("resolver-boom") }
        val events = agg.search("x").toList()
        assertTrue(events.none { it is SearchEvent.SourceFailed })
        assertTrue(events.last() is SearchEvent.Complete)
        val works = events.filterIsInstance<SearchEvent.Snapshot>().last().works
        assertEquals(1, works.size)
        assertEquals(null, works[0].copies.single().chapterCount)
    }

    @Test
    fun `a resolver throwing an Error degrades that copy to an unknown count only`() = runTest {
        val src = FakeSource("s", listOf(manga("s", "Kingdom", null)))
        val agg = SearchAggregator(listOf(src)) { _, _ -> throw FakeError("resolver-err") }
        val events = agg.search("x").toList()
        assertTrue(events.none { it is SearchEvent.SourceFailed })
        assertTrue(events.last() is SearchEvent.Complete)
        val works = events.filterIsInstance<SearchEvent.Snapshot>().last().works
        assertEquals(1, works.size)
        assertEquals(null, works[0].copies.single().chapterCount)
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
