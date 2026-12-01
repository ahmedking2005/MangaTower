package com.ahmed.mangatower.source

import com.ahmed.mangatower.model.MangaStatus
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the Swat (meshmanga.com / appswat API) parsing against trimmed
 * samples of the REAL responses captured live on 2026-12-01.
 */
class SwatParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val base = "https://meshmanga.com"

    private val listSample = """
        {"count":1724,"next":"https://appswat.com/v2/api/v2/series/?page=2","previous":null,
         "results":[{"id":176384,"title":"Murim Login","slug":"murim-login",
           "type":{"id":131,"name":"مانهوا كوري"},"type_id":131,
           "status":{"id":79,"name":"مستمر"},"status_id":79,
           "genres":[{"id":32,"name":"أكشن","series_count":1241}],
           "poster":{"medium":"https://appswat.com/v2/media/m.webp","thumbnail":"https://appswat.com/v2/media/t.webp"}}]}
    """.trimIndent()

    private val detailsSample = """
        {"id":176384,"title":"Murim Login","slug":"murim-login",
         "alternative":"로그인 무림 | تسجيل دخول الموريم","story":"قصة الموريم",
         "author":"Zero Big","artist":null,
         "poster":{"medium":"https://appswat.com/v2/media/m.webp","thumbnail":"https://appswat.com/v2/media/t.webp"},
         "status":{"id":79,"name":"مستمر"},"type":{"id":131,"name":"مانهوا كوري"},
         "genres":[{"id":37,"name":"فنون قتالية"}]}
    """.trimIndent()

    private val chaptersSample = """
        {"count":262,"next":"https://appswat.com/v2/api/v2/series/176384/chapters/?page=2","previous":null,
         "results":[{"id":1769084,"title":"الفصل 255 من Murim Login","slug":"255-murim-login","chapter":"255",
           "serie":176384,"created_at":"2026-11-27T13:58:14.986774Z"}]}
    """.trimIndent()

    private val pagesSample = """
        {"id":1769084,"images":[
          {"image":"https://appswat.com/v2/media/series/murim_login/chapters/0255/0002.webp","order":2},
          {"image":"https://appswat.com/v2/media/series/murim_login/chapters/0255/0001.webp","order":1}]}
    """.trimIndent()

    @Test
    fun `series list maps cards with web urls`() {
        val list = parseSwatSeriesList(json, listSample, "swat", base)
        assertEquals(1, list.size)
        val m = list.single()
        assertEquals("Murim Login", m.title)
        assertEquals("https://meshmanga.com/series/176384", m.url)
        assertEquals("https://appswat.com/v2/media/m.webp", m.thumbnailUrl)
        assertEquals(MangaStatus.ONGOING, m.status)
        assertTrue(m.genres.contains("أكشن"))
        assertTrue(m.genres.contains("مانهوا كوري"))
    }

    @Test
    fun `details map story and alternative titles`() {
        val m = parseSwatSeriesDetails(json, detailsSample, "swat", base)
        assertEquals("قصة الموريم", m.description)
        assertEquals(listOf("로그인 무림", "تسجيل دخول الموريم"), m.alternativeTitles)
        assertEquals("Zero Big", m.author)
    }

    @Test
    fun `chapter page maps chapters and next flag`() {
        val (chapters, hasNext) = parseSwatChapterPage(json, chaptersSample, base, "176384")
        assertTrue(hasNext)
        assertEquals(1, chapters.size)
        assertEquals("https://meshmanga.com/series/176384/chapters/1769084", chapters.single().url)
        assertEquals(255f, chapters.single().number)
        assertTrue((chapters.single().dateUploadMillis ?: 0) > 0)
    }

    @Test
    fun `chapter pages are sorted by order`() {
        val pages = parseSwatChapterPages(json, pagesSample, base)
        assertEquals(2, pages.size)
        assertTrue(pages[0].imageUrl.endsWith("0001.webp"))
        assertTrue(pages[1].imageUrl.endsWith("0002.webp"))
        assertEquals(base, pages[0].headers["Referer"])
    }

    @Test
    fun `series id extraction`() {
        assertEquals("176384", swatSeriesIdOf("https://meshmanga.com/series/176384"))
        assertEquals("176384", swatSeriesIdOf("https://meshmanga.com/series/176384/"))
        assertNull(swatSeriesIdOf("https://meshmanga.com/series/murim-login"))
        assertNull(swatSeriesIdOf("https://meshmanga.com/"))
    }

    @Test
    fun `status mapping`() {
        assertEquals(MangaStatus.ONGOING, swatStatusOf("مستمر"))
        assertEquals(MangaStatus.COMPLETED, swatStatusOf("مكتمل"))
        assertEquals(MangaStatus.HIATUS, swatStatusOf("متوقف"))
        assertEquals(MangaStatus.UNKNOWN, swatStatusOf(null))
        assertEquals(MangaStatus.UNKNOWN, swatStatusOf("جديد"))
    }
}

class SwatReleasesParserTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val base = "https://meshmanga.com"

    // Trimmed REAL sample of GET /series/releases/ captured live 2026-12-01.
    private val releasesSample = """
        {"count":200,"next":"https://appswat.com/v2/api/v2/series/releases/?page=2","previous":null,
         "results":[{"serie_id":994100,"title":"Return of the Legendary Spear Knight",
           "latest_chapter_updated_at":"2026-11-30T22:51:29.482160Z",
           "slug":"return-of-the-legendary-spear-knight",
           "type":{"id":131,"name":"مانهوا كوري"},"status":{"id":79,"name":"مستمر"},
           "genres":[{"id":34,"name":"شونين"}],
           "poster":{"medium":"https://appswat.com/v2/media/m.webp","thumbnail":"https://appswat.com/v2/media/t.webp"}}]}
    """.trimIndent()

    @Test
    fun `releases feed maps serie_id to the public series url`() {
        val list = parseSwatReleases(json, releasesSample, "swat", base)
        assertEquals(1, list.size)
        assertEquals("https://meshmanga.com/series/994100", list[0].url)
        assertEquals("Return of the Legendary Spear Knight", list[0].title)
        assertEquals("https://appswat.com/v2/media/m.webp", list[0].thumbnailUrl)
    }
}

class SwatPersonShapeTest {

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }
    private val base = "https://meshmanga.com"

    @Test
    fun `details accept author as object with name`() {
        // REAL drift captured live 2026-12-01: "author":{"id":17600,"name":"Jo Huang"}.
        val body = """
            {"id":42,"title":"T","slug":"t","author":{"id":17600,"name":"Jo Huang"},
             "artist":"Some Artist","poster":null,"status":{"id":79,"name":"مستمر"},
             "type":{"id":131,"name":"مانهوا كوري"},"genres":[]}
        """.trimIndent()
        val m = parseSwatSeriesDetails(json, body, "swat", base)
        assertEquals("Jo Huang", m.author)
        assertEquals("Some Artist", m.artist)
    }
}
