package com.ahmed.mangatower.source

import org.jsoup.Jsoup
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Fix 2 (v1.4.3): Team X chapter lists are paginated server-side and the
 * old parser read only page 1 (Demonic Emperor: 41 of ~961 chapters).
 * These fixtures model the REAL card markup captured in
 * research/olympus_series.html (div.chapter-card with data-number /
 * data-date, span.status-badge.locked + buy-modal anchor on locked
 * cards, ul.pagination a.page-link) — the same structure Keiyoushi's
 * TeamX extension parses. Live proof against olympustaff.com is
 * impossible from the build network (Cloudflare managed challenge),
 * so the fixture + the reference extension's approach carry the proof.
 */
class TeamXParserTest {

    private val seriesUrl = "https://olympustaff.com/series/demonic-emperor"

    private fun card(number: Int, dateSec: Long, title: String, locked: Boolean): String {
        val anchor = if (locked) {
            """<a href="#" class="chapter-link" data-bs-toggle="modal" data-bs-whatever="130661" data-bs-target="#buyModel">"""
        } else {
            """<a href="$seriesUrl/$number" class="chapter-link">"""
        }
        val badge = if (locked) {
            """<span class="status-badge locked"><i class="fas fa-lock"></i></span>"""
        } else {
            """<span class="status-badge unlocked"><i class="fas fa-eye"></i></span>"""
        }
        return """
            <div class="chapter-card" data-date="$dateSec" data-views="84" data-number="$number">
              $anchor
                <div class="chapter-image-container">
                  <img src="https://cdn.olympustaff.com/images/chapter/x.png" alt="الفصل $number" class="chapter-image">
                  <div class="chapter-status">$badge</div>
                </div>
              </a>
              <div class="chapter-info">
                <div class="chapter-number">الفصل $number</div>
                <div class="chapter-title">$title</div>
              </div>
            </div>
        """.trimIndent()
    }

    private val page1 = """
        <html><body>
          <div class="enhanced-chapters-grid" id="chaptersContainer">
            ${card(961, 1764000000, "البداية الجديدة", locked = true)}
            ${card(960, 1763900000, "الفصل 960", locked = false)}
            ${card(959, 1763800000, "معركة القمة", locked = false)}
          </div>
          <ul class="pagination">
            <li><a class="page-link" href="?page=1">1</a></li>
            <li><a class="page-link" href="?page=2">2</a></li>
            <li><a class="page-link" href="?page=3">3</a></li>
            <li><a class="page-link" href="?page=2">التالي</a></li>
          </ul>
        </body></html>
    """.trimIndent()

    private val page2 = """
        <html><body>
          <div class="enhanced-chapters-grid" id="chaptersContainer">
            ${card(959, 1763800000, "معركة القمة", locked = false)}
            ${card(958, 1763700000, "", locked = false)}
            ${card(957, 1763600000, "Chapter 957", locked = false)}
          </div>
        </body></html>
    """.trimIndent()

    private val page3 = """
        <html><body>
          <div class="enhanced-chapters-grid" id="chaptersContainer">
            ${card(956, 1763500000, "الخاتمة", locked = false)}
          </div>
        </body></html>
    """.trimIndent()

    private fun doc(html: String) = Jsoup.parse(html, seriesUrl)

    @Test
    fun `cards parse number date lock state and url`() {
        val chapters = parseTeamXChapterCards(doc(page1), seriesUrl)
        assertEquals(3, chapters.size)

        val locked = chapters.first { it.number == 961f }
        assertTrue(locked.locked)
        // Locked cards have no real anchor: the URL is synthesised from the number.
        assertEquals("$seriesUrl/961", locked.url)
        assertEquals(1764000000_000L, locked.dateUploadMillis)
        assertEquals("الفصل 961 - البداية الجديدة", locked.name)

        val plain = chapters.first { it.number == 960f }
        assertFalse(plain.locked)
        assertEquals("$seriesUrl/960", plain.url)
        // A title that merely restates the number adds no suffix.
        assertEquals("الفصل 960", plain.name)

        val subtitled = chapters.first { it.number == 959f }
        assertEquals("الفصل 959 - معركة القمة", subtitled.name)
        assertEquals(1763800000_000L, subtitled.dateUploadMillis)
    }

    @Test
    fun `last page comes from the pagination links`() {
        assertEquals(3, teamXChapterListLastPage(doc(page1)))
        assertEquals(1, teamXChapterListLastPage(doc(page3)))
        assertEquals(1, teamXChapterListLastPage(Jsoup.parse("<p>no pages</p>", seriesUrl)))
    }

    @Test
    fun `merging all pages dedupes by url and sorts newest first`() {
        val merged = mergeTeamXChapters(
            parseTeamXChapterCards(doc(page1), seriesUrl),
            parseTeamXChapterCards(doc(page2), seriesUrl),
            parseTeamXChapterCards(doc(page3), seriesUrl),
        )
        // 3 + 2 new (959 duplicated across pages) + 1 = 6 unique chapters.
        assertEquals(listOf(961f, 960f, 959f, 958f, 957f, 956f), merged.map { it.number })
        assertEquals(merged.size, merged.map { it.url }.distinct().size)
        // English restated titles are also recognised as number variants.
        assertEquals("الفصل 957", merged.first { it.number == 957f }.name)
        // Blank titles fall back to the plain chapter name.
        assertEquals("الفصل 958", merged.first { it.number == 958f }.name)
    }

    @Test
    fun `legacy bare anchors still parse with relative-time suffixes stripped`() {
        val legacy = """
            <html><body>
              <a href="$seriesUrl/12" class="chapter-link">الفصل 12 قبل 3 أيام</a>
              <a href="$seriesUrl/11">Chapter 11</a>
              <a href="$seriesUrl/bookmark">not a chapter</a>
            </body></html>
        """.trimIndent()
        val chapters = parseTeamXChapterAnchors(doc(legacy), seriesUrl)
        assertEquals(2, chapters.size)
        assertEquals("الفصل 12", chapters.first { it.number == 12f }.name)
        assertEquals("$seriesUrl/11", chapters.first { it.number == 11f }.url)
    }

    @Test
    fun `chapter name builder skips number restatements in both languages`() {
        assertEquals("الفصل 7", teamXChapterName(7f, "7"))
        assertEquals("الفصل 7", teamXChapterName(7f, "الفصل 7"))
        assertEquals("الفصل 7", teamXChapterName(7f, "Chapter 7"))
        assertEquals("الفصل 7", teamXChapterName(7f, ""))
        assertEquals("الفصل 7 - الانفجار", teamXChapterName(7f, "الانفجار"))
        assertEquals("الفصل 7.5 - خاص", teamXChapterName(7.5f, "خاص"))
    }
}
