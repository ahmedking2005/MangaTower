package com.ahmed.mangatower.ext

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.source.ChallengeRequiredException
import com.ahmed.mangatower.source.SourceSiteDownException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

class ExtensionSourceBridgeTest {

    private val meta = ExtensionSourceMeta(
        id = "2482399499047903203",
        name = "Azora",
        language = "ar",
        homeUrl = "https://azorafly.com",
    )

    /** Fake runtime: returns RELATIVE urls and a foreign sourceId, like a raw extension would. */
    private class FakeHandle(
        var failure: Throwable? = null,
    ) : ExtensionRuntimeHandle {
        var lastQuery: String? = null
        var lastPage: Int = -1

        private fun manga(url: String, title: String) = Manga(
            sourceId = "raw-extension-id",
            url = url,
            title = title,
            thumbnailUrl = "/covers/x.jpg",
        )

        private fun maybeFail() {
            failure?.let { throw it }
        }

        override suspend fun popular(page: Int): List<Manga> {
            maybeFail(); return listOf(manga("/series/popular", "Popular"))
        }

        override suspend fun latest(page: Int): List<Manga> {
            maybeFail(); lastPage = page; return listOf(manga("/series/latest", "Latest"))
        }

        override suspend fun search(query: String, page: Int): List<Manga> {
            maybeFail(); lastQuery = query; lastPage = page
            return listOf(manga("series/found", "Found"))
        }

        override suspend fun details(mangaUrl: String): Manga {
            maybeFail(); return manga("/series/found", "Found").copy(description = "desc")
        }

        override suspend fun chapters(mangaUrl: String): List<Chapter> {
            maybeFail(); return listOf(Chapter(url = "/series/found/1", name = "Ch 1", number = 1f))
        }

        override suspend fun pages(chapterUrl: String): List<Page> {
            maybeFail(); return listOf(Page(0, "/img/1.jpg"), Page(1, "https://cdn.example.test/2.jpg"))
        }
    }

    @Test
    fun `id is namespaced with ext- prefix and identity comes from index metadata`() {
        val bridge = ExtensionSourceBridge(FakeHandle(), meta)
        assertEquals("ext-2482399499047903203", bridge.id)
        assertEquals("Azora", bridge.name)
        assertEquals("https://azorafly.com", bridge.baseUrl)
        assertEquals(false, bridge.needsCaptcha)
    }

    @Test
    fun `search maps results to absolute urls stamped with the bridge source id`() = runTest {
        val handle = FakeHandle()
        val bridge = ExtensionSourceBridge(handle, meta)
        val results = bridge.search("naruto", 2)
        assertEquals("naruto", handle.lastQuery)
        assertEquals(2, handle.lastPage)
        val m = results.single()
        assertEquals(bridge.id, m.sourceId)
        assertEquals("https://azorafly.com/series/found", m.url)
        assertEquals("https://azorafly.com/covers/x.jpg", m.thumbnailUrl)
    }

    @Test
    fun `latest and popular map through the handle`() = runTest {
        val bridge = ExtensionSourceBridge(FakeHandle(), meta)
        assertEquals("https://azorafly.com/series/latest", bridge.latestUpdates(1).single().url)
        assertEquals("https://azorafly.com/series/popular", bridge.popular(1).single().url)
        assertEquals(bridge.id, bridge.latestUpdates(1).single().sourceId)
    }

    @Test
    fun `details chapters and pages pass through with urls absolutized`() = runTest {
        val bridge = ExtensionSourceBridge(FakeHandle(), meta)
        val details = bridge.mangaDetails("https://azorafly.com/series/found")
        assertEquals("desc", details.description)
        assertEquals(bridge.id, details.sourceId)

        val chapter = bridge.chapterList(details.url).single()
        assertEquals("https://azorafly.com/series/found/1", chapter.url)

        val pages = bridge.pageList(chapter.url)
        assertEquals("https://azorafly.com/img/1.jpg", pages[0].imageUrl)
        assertEquals("https://cdn.example.test/2.jpg", pages[1].imageUrl) // absolute stays untouched
    }

    @Test
    fun `challenge exception propagates unwrapped`() = runTest {
        val challenge = ChallengeRequiredException("ext-2482399499047903203", "wall")
        val bridge = ExtensionSourceBridge(FakeHandle(failure = challenge), meta)
        val thrown = assertThrows<ChallengeRequiredException> { bridge.pageList("https://azorafly.com/x") }
        assertSame(challenge, thrown)
    }

    @Test
    fun `site down exception propagates unwrapped`() = runTest {
        val down = SourceSiteDownException("ext-2482399499047903203", "dns")
        val bridge = ExtensionSourceBridge(FakeHandle(failure = down), meta)
        val thrown = assertThrows<SourceSiteDownException> { bridge.search("x") }
        assertSame(down, thrown)
    }

    @Test
    fun `other runtime failures are wrapped in ExtensionRuntimeException with cause`() = runTest {
        val boom = IllegalStateException("dex exploded")
        val bridge = ExtensionSourceBridge(FakeHandle(failure = boom), meta)
        val thrown = assertThrows<ExtensionRuntimeException> { bridge.latestUpdates(1) }
        assertSame(boom, thrown.cause)
        assertEquals(bridge.id, thrown.sourceId)
        assertTrue(thrown.message!!.contains("dex exploded"))
    }

    @Test
    fun `needsCaptcha is configurable`() {
        val bridge = ExtensionSourceBridge(FakeHandle(), meta, needsCaptcha = true)
        assertTrue(bridge.needsCaptcha)
    }
}
