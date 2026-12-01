package com.ahmed.mangatower.source

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the MangaDar (MangaVerse theme) parsing helpers. The site itself is
 * behind a Cloudflare managed challenge and could not be fetched from the
 * build network, so these samples encode the EXPECTED shapes documented
 * by the SOURCES-AUDIT (Keiyoushi's MangaDar): mangaverse_search JSON and
 * chapters embedded as JSON in the series page. Device verdict pending.
 */
class MangaDarParserTest {

    private val base = "https://mangadar.com"

    @Test
    fun `mangaverse search json results are mapped`() {
        val body = """
            {"success":true,"data":{"results":[
              {"title":"Solo Leveling","url":"https://mangadar.com/manga/solo-leveling/","image":"https://mangadar.com/wp-content/uploads/sl.jpg"},
              {"title":"No url here"},
              {"name":"Second","link":"/manga/second/","thumb":"/img/s.jpg"}
            ]}}
        """.trimIndent()
        val list = parseMangaverseSearchResponse(body, "mangadar", base)
        assertEquals(2, list.size)
        assertEquals("Solo Leveling", list[0].title)
        assertEquals("https://mangadar.com/manga/solo-leveling/", list[0].url)
        assertEquals("https://mangadar.com/manga/second/", list[1].url)
        assertEquals("https://mangadar.com/img/s.jpg", list[1].thumbnailUrl)
    }

    @Test
    fun `mangaverse search html fallback reads series anchors`() {
        val body = """
            <html><body>
              <a href="https://mangadar.com/manga/alpha/" title="Alpha">Alpha</a>
              <a href="/manga/beta/"><img alt="Beta" src="/img/b.jpg"></a>
              <a href="/manga/">All manga</a>
            </body></html>
        """.trimIndent()
        val list = parseMangaverseSearchResponse(body, "mangadar", base)
        assertEquals(listOf("Alpha", "Beta"), list.map { it.title })
    }

    @Test
    fun `embedded chapters json is read from the series page`() {
        val html = """
            <html><head><script>
              window.__DATA__ = {"manga":{"chapters":[
                {"number":2,"title":"Chapter 2","url":"https://mangadar.com/manga/alpha/chapter-2/"},
                {"number":1,"title":"Chapter 1","slug":"chapter-1"}
              ]}};
            </script></head><body></body></html>
        """.trimIndent()
        val chapters = parseMangaverseEmbeddedChapters(html, base, "https://mangadar.com/manga/alpha/")
        assertEquals(2, chapters.size)
        assertEquals(2f, chapters[0].number)
        assertEquals("https://mangadar.com/manga/alpha/chapter-2/", chapters[0].url)
        assertEquals("https://mangadar.com/manga/alpha/chapter-1/", chapters[1].url)
    }

    @Test
    fun `no embedded chapters yields empty so madara fallback runs`() {
        val chapters = parseMangaverseEmbeddedChapters("<html><body><p>none</p></body></html>", base, "$base/manga/alpha/")
        assertTrue(chapters.isEmpty())
    }

    @Test
    fun `madara chapter list pagination is read from the pagination div`() {
        // Trimmed REAL pagination from 3asq's ajax/chapters response
        // (700 chapters, 50 per page = 14 pages), captured live 2026-12-01.
        val doc = Jsoup.parse(
            """<div class="pagination"><span class="page current page-1">1</span>
               <span class="page page-2"><a href="/?t=2" data-page="2">2</a></span>
               <span class="page page-3"><a href="/?t=3" data-page="3">3</a></span>
               <span class="page space">...</span>
               <span class="page page-14"><a href="/?t=14" data-page="14">14</a></span></div>""",
        )
        assertEquals(14, com.ahmed.mangatower.engine.madaraChapterListPages(doc))
        assertEquals(1, com.ahmed.mangatower.engine.madaraChapterListPages(Jsoup.parse("<p>no pages</p>")))
    }
}
