package com.ahmed.mangareader.source

import com.ahmed.mangareader.config.CustomSourceDef
import com.ahmed.mangareader.engine.MadaraProbe
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException

class SourceManagementTest {

    // ------------------------------------------------------------ health

    private fun fakeSource(id: String = "s1") = object : MangaSource {
        override val id = id
        override val name = "Fake"
        override val baseUrl = "https://example.test"
        override suspend fun search(query: String, page: Int) = emptyList<com.ahmed.mangareader.model.Manga>()
        override suspend fun latestUpdates(page: Int) = emptyList<com.ahmed.mangareader.model.Manga>()
        override suspend fun mangaDetails(mangaUrl: String) = throw UnsupportedOperationException()
        override suspend fun chapterList(mangaUrl: String) = emptyList<com.ahmed.mangareader.model.Chapter>()
        override suspend fun pageList(chapterUrl: String) = emptyList<com.ahmed.mangareader.model.Page>()
    }

    @Test
    fun `health classification follows the documented mapping`() {
        assertEquals(SourceHealth.OK, SourceHealthChecker.classify(200))
        assertEquals(SourceHealth.OK, SourceHealthChecker.classify(301))
        assertEquals(SourceHealth.CHALLENGE, SourceHealthChecker.classify(403))
        assertEquals(SourceHealth.CHALLENGE, SourceHealthChecker.classify(429))
        assertEquals(SourceHealth.CHALLENGE, SourceHealthChecker.classify(503))
        assertEquals(SourceHealth.UNREACHABLE, SourceHealthChecker.classify(404))
        assertEquals(SourceHealth.UNREACHABLE, SourceHealthChecker.classify(500))
    }

    @Test
    fun `health check reports code latency and transport failure`() = runTest {
        var tick = 1000L
        val ok = SourceHealthChecker(fetchStatus = { 200 }, nowMillis = { tick += 40; tick })
        val okResult = ok.check(fakeSource())
        assertEquals(SourceHealth.OK, okResult.health)
        assertEquals(200, okResult.httpCode)
        assertTrue(okResult.latencyMillis >= 0)

        val down = SourceHealthChecker(fetchStatus = { throw IOException("no route") }, nowMillis = { 5L })
        val downResult = down.check(fakeSource())
        assertEquals(SourceHealth.UNREACHABLE, downResult.health)
        assertNull(downResult.httpCode)
    }

    // ------------------------------------------------------------ probe

    private val madaraHtml = """
        <html><head><title>مانجا ستار | MangaStar</title>
        <meta property="og:site_name" content="MangaStar"></head>
        <body><div class="c-blog-post"><div class="wp-manga">x</div></div>
        <script src="/wp-content/themes/madara/js.js"></script></body></html>
    """.trimIndent()

    private val plainHtml = """
        <html><head><title>Random Blog</title></head>
        <body><p>hello world, a cooking blog</p></body></html>
    """.trimIndent()

    @Test
    fun `probe accepts a madara site and reads its name`() = runTest {
        val probe = MadaraProbe(fetch = { madaraHtml })
        val result = probe.probe("https://mangastar.example")
        assertTrue(result.compatible)
        assertEquals("MangaStar", result.siteName)
    }

    @Test
    fun `probe rejects a non-manga site and reports network failures`() = runTest {
        val probe = MadaraProbe(fetch = { plainHtml })
        val rejected = probe.probe("https://blog.example")
        assertFalse(rejected.compatible)
        assertEquals("incompatible", rejected.failureReason)

        val failing = MadaraProbe(fetch = { throw IOException("timeout") })
        val netResult = failing.probe("https://down.example")
        assertFalse(netResult.compatible)
        assertEquals("network", netResult.failureReason)
    }

    // ------------------------------------------------------------ aggregator priority

    @Test
    fun `source order breaks chapter-count ties but never beats more chapters`() {
        val tied = com.ahmed.mangareader.search.SearchAggregator.Merger(listOf("b-src", "a-src"))
        tied.addAll(
            listOf(
                com.ahmed.mangareader.search.WorkCopy(
                    com.ahmed.mangareader.model.Manga("a-src", "https://a/1", "Solo"), 100,
                ),
                com.ahmed.mangareader.search.WorkCopy(
                    com.ahmed.mangareader.model.Manga("b-src", "https://b/1", "Solo"), 100,
                ),
            ),
        )
        assertEquals("b-src", tied.works().single().preferred.manga.sourceId)

        val moreChapters = com.ahmed.mangareader.search.SearchAggregator.Merger(listOf("b-src", "a-src"))
        moreChapters.addAll(
            listOf(
                com.ahmed.mangareader.search.WorkCopy(
                    com.ahmed.mangareader.model.Manga("a-src", "https://a/1", "Solo"), 150,
                ),
                com.ahmed.mangareader.search.WorkCopy(
                    com.ahmed.mangareader.model.Manga("b-src", "https://b/1", "Solo"), 100,
                ),
            ),
        )
        assertEquals("a-src", moreChapters.works().single().preferred.manga.sourceId)
    }

    // ------------------------------------------------------------ custom defs

    @Test
    fun `custom source ids and url normalisation`() {
        assertEquals("custom-manga-star-com", CustomSourceDef.idFor("https://www.manga-star.com/series/x"))
        assertEquals("https://example.com", CustomSourceDef.normalizeBaseUrl("example.com/some/path"))
        assertEquals("http://example.com:8080", CustomSourceDef.normalizeBaseUrl("http://example.com:8080/x"))
        assertNull(CustomSourceDef.normalizeBaseUrl("   "))
        val config = CustomSourceDef("custom-x.com", "X", "https://x.com/").toConfig()
        assertEquals(listOf("https://x.com"), config.domains)
        assertEquals("madara", config.engine)
    }
}
