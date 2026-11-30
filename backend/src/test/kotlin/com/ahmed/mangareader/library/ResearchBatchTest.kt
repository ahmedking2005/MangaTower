package com.ahmed.mangareader.library

import com.ahmed.mangareader.update.UpdateChecker
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Research-batch backend policies: delete-after-read planning, webtoon
 *  detection, and the GitHub update checker. */
class ResearchBatchTest {

    private fun ref(work: String, url: String, at: Long) =
        DownloadedChapterRef(workId = work, chapterUrl = url, downloadedAtMillis = at)

    @Test
    fun `cleanup deletes read chapters beyond the newest N`() {
        val downloads = (1..8).map { ref("w1", "ch$it", at = it * 1000L) }
        val read = (1..8).map { "ch$it" }.toSet()
        val plan = DownloadCleanup.planDeletions(downloads, read, emptySet(), keepLastN = 3)
        // Newest 3 downloads (ch6..ch8) survive; ch1..ch5 are deleted.
        assertEquals(setOf("ch1", "ch2", "ch3", "ch4", "ch5"), plan.map { it.chapterUrl }.toSet())
    }

    @Test
    fun `cleanup never deletes unread or bookmark-protected chapters`() {
        val downloads = listOf(ref("w1", "a", 1), ref("w1", "b", 2), ref("w1", "c", 3))
        val plan = DownloadCleanup.planDeletions(
            downloads,
            readChapterUrls = setOf("a", "b"),       // c is unread
            protectedChapterUrls = setOf("a"),        // a holds a bookmarked page
            keepLastN = 0,
        )
        assertEquals(listOf("b"), plan.map { it.chapterUrl })
    }

    @Test
    fun `cleanup is per-work`() {
        val downloads = listOf(ref("w1", "a", 1), ref("w2", "x", 1), ref("w2", "y", 2))
        val plan = DownloadCleanup.planDeletions(
            downloads, setOf("a", "x", "y"), emptySet(), keepLastN = 1,
        )
        // w1's only download is its newest → kept. w2 keeps y, deletes x.
        assertEquals(listOf("x"), plan.map { it.chapterUrl })
    }

    @Test
    fun `webtoon needs enough tall samples`() {
        assertTrue(WebtoonDetector.isWebtoon(listOf(3.1f, 2.8f, 4.0f, 1.4f, 2.5f)))
        assertFalse(WebtoonDetector.isWebtoon(listOf(1.4f, 1.5f, 1.3f, 1.45f)))
        assertFalse(WebtoonDetector.isWebtoon(listOf(3.0f, 3.0f))) // too few samples
        assertFalse(WebtoonDetector.isWebtoon(emptyList()))
    }

    @Test
    fun `update checker parses a github release and compares versions`() {
        val payload = """
            {
              "tag_name": "v1.2.0",
              "html_url": "https://github.com/ahmedking2005/MangaReader/releases/tag/v1.2.0",
              "body": "notes",
              "assets": [
                {"name": "notes.txt", "browser_download_url": "https://x/notes.txt"},
                {"name": "MangaReader-v1.2.0.apk", "browser_download_url": "https://x/app.apk"}
              ]
            }
        """.trimIndent()
        val info = UpdateChecker.parseLatestRelease(payload)
        assertNotNull(info)
        info!!
        assertEquals("1.2.0", info.version)
        assertEquals("https://x/app.apk", info.downloadUrl)
        assertTrue(UpdateChecker.isNewer(info.version, "1.1.0"))
        assertFalse(UpdateChecker.isNewer("1.1.0", "1.1.0"))
        assertFalse(UpdateChecker.isNewer("1.0.9", "1.1.0"))
        assertTrue(UpdateChecker.isNewer("1.10.0", "1.9.9"))
        assertNull(UpdateChecker.parseLatestRelease("""{"tag_name":"v9","assets":[]}"""))
        assertNull(UpdateChecker.parseLatestRelease("not json"))
    }
}
