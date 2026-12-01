package com.ahmed.mangatower.source

import com.ahmed.mangatower.model.MangaStatus
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the MangaTime (mangatime.org tRPC API) parsing against trimmed
 * samples of the REAL responses captured live on 2026-12-01.
 */
class MangaTimeParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val base = "https://mangatime.org"

    private fun payloadOf(innerJson: String): kotlinx.serialization.json.JsonElement =
        parseTrpcPayload(json, """{"result":{"data":{"json":$innerJson}}}""")

    private val cardJson = """
        {"id":"697df7820c5d340ac154519f","title":"Blue Lock","nameAr":"بلو لوك","nameEn":"Blue Lock",
         "slug":"blue-lock","coverUrl":"/uploads/series/cover.webp","type":"manga","status":"ongoing",
         "author":"Muneyuki Kaneshiro","artist":"Yusuke Nomura","chapterCount":379,
         "latestChapter":{"number":370,"releasedAt":"2026-11-21T11:16:15.340Z"}}
    """.trimIndent()

    @Test
    fun `envelope unwrap rejects foreign shapes`() {
        assertThrows(java.io.IOException::class.java) { parseTrpcPayload(json, """{"nope":1}""") }
    }

    @Test
    fun `latest items map to works with absolute covers`() {
        val works = parseMangaTimeLatest(json, payloadOf("""{"items":[$cardJson],"page":1,"total":500,"hasMore":true}"""), "mangatime", base)
        assertEquals(1, works.size)
        val m = works.single()
        assertEquals("Blue Lock", m.title)
        assertEquals("https://mangatime.org/series/blue-lock", m.url)
        assertEquals("https://mangatime.org/uploads/series/cover.webp", m.thumbnailUrl)
        assertEquals(MangaStatus.ONGOING, m.status)
        assertEquals(379, m.knownChapterCount)
        assertEquals(listOf("بلو لوك"), m.alternativeTitles)
    }

    @Test
    fun `search unwraps series and drops blocked results`() {
        val works = parseMangaTimeSearch(
            json,
            payloadOf("""{"results":[{"series":$cardJson,"isBlocked":false},{"series":$cardJson,"isBlocked":true}],"totalCount":2}"""),
            "mangatime", base,
        )
        assertEquals(1, works.size)
    }

    @Test
    fun `details include description genres and alt titles`() {
        val details = """
            {"id":"697df7820c5d340ac154519f","title":"Blue Lock","nameAr":"بلو لوك","nameEn":"Blue Lock",
             "slug":"blue-lock","coverUrl":"/uploads/series/cover.webp","description":"قصة بلو لوك",
             "author":"Muneyuki Kaneshiro","artist":"Yusuke Nomura","status":"ongoing","type":"manga","year":2018,
             "webChapterCount":370,"genres":[{"id":"g1","name":"رياضة"}],"tags":["كرة القدم"],
             "alternativeTitles":[{"title":"القفل الأزرق","language":"ar"}]}
        """.trimIndent()
        val m = parseMangaTimeDetails(json, payloadOf(details), "mangatime", base)
        assertEquals("قصة بلو لوك", m.description)
        assertEquals(listOf("رياضة", "كرة القدم"), m.genres)
        assertTrue(m.alternativeTitles.contains("القفل الأزرق"))
        assertEquals(370, m.knownChapterCount)
    }

    @Test
    fun `chapters map reader urls and lock flags`() {
        val chaptersJson = """
            {"chapters":[
              {"id":"c1","number":370,"title":"Chapter 370","isPremium":false,"isBlocked":false,"isUnlocked":true,"publishedAt":"2026-11-21T11:16:15.340Z"},
              {"id":"c2","number":12.5,"title":"Chapter 12.5","isPremium":true,"isBlocked":false,"isUnlocked":false,"publishedAt":null}],
             "hasMore":false,"nextCursor":null}
        """.trimIndent()
        val chapters = parseMangaTimeChapters(json, payloadOf(chaptersJson), base, "blue-lock")
        assertEquals(2, chapters.size)
        assertEquals("https://mangatime.org/manga/blue-lock/chapter/370", chapters[0].url)
        assertEquals(370f, chapters[0].number)
        assertEquals(false, chapters[0].locked)
        assertEquals("https://mangatime.org/manga/blue-lock/chapter/12.5", chapters[1].url)
        assertEquals(true, chapters[1].locked)
        assertTrue(chapters[1].name.startsWith("🔒"))
    }

    @Test
    fun `pages map in order and premium empties are locked`() {
        val pages = parseMangaTimePages(
            json,
            payloadOf("""{"pages":["https://mangatime.org/uploads/chapters/c1/001.webp","https://mangatime.org/uploads/chapters/c1/002.webp"],"isPremium":false,"isUnlocked":true}"""),
            base, "https://mangatime.org/manga/blue-lock/chapter/370",
        )
        assertEquals(2, pages.size)
        assertTrue(pages[0].imageUrl.endsWith("001.webp"))
        assertThrows(ChapterLockedException::class.java) {
            parseMangaTimePages(
                json,
                payloadOf("""{"pages":[],"isPremium":true,"isUnlocked":false}"""),
                base, "https://mangatime.org/manga/blue-lock/chapter/1",
            )
        }
    }

    @Test
    fun `url part extraction`() {
        assertEquals("blue-lock", mangaTimeSlugOf("https://mangatime.org/series/blue-lock"))
        assertNull(mangaTimeSlugOf("https://mangatime.org/"))
        assertEquals("blue-lock" to "370", mangaTimeChapterParts("https://mangatime.org/manga/blue-lock/chapter/370"))
        assertEquals("370", mangaTimeNumberLabel(370.0))
        assertEquals("12.5", mangaTimeNumberLabel(12.5))
    }
}
