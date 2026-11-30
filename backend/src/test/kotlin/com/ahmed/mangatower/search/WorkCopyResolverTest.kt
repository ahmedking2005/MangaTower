package com.ahmed.mangatower.search

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Manga
import com.ahmed.mangatower.model.MangaStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Regression tests for the v1.2.0 cross-work contamination bug: the work
 * page's deep check adopted ARES's "World's Greatest Senior Disciple"
 * (168 chapters) as a copy of an Azora work with 50 chapters and let it
 * replace the page's identity. These tests pin the strict gate.
 */
class WorkCopyResolverTest {

    private fun manga(
        source: String,
        title: String,
        author: String? = null,
        cover: String? = null,
        alt: List<String> = emptyList(),
        description: String? = null,
        genres: List<String> = emptyList(),
        status: MangaStatus = MangaStatus.UNKNOWN,
    ) = Manga(
        sourceId = source,
        url = "https://$source.example/manga/${title.hashCode()}",
        title = title,
        author = author,
        thumbnailUrl = cover,
        description = description,
        genres = genres,
        status = status,
        alternativeTitles = alt,
    )

    private fun chapters(count: Int, firstName: String = "Chapter 1"): List<Chapter> =
        (1..count).map { i ->
            Chapter(
                url = "https://x.example/ch/$i",
                name = if (i == 1) firstName else "Chapter $i",
                number = i.toFloat(),
            )
        }

    private fun candidate(
        source: String,
        title: String,
        count: Int,
        firstChapter: String = "Chapter 1",
        author: String? = null,
        cover: String? = null,
        alt: List<String> = emptyList(),
        description: String? = null,
        genres: List<String> = emptyList(),
        status: MangaStatus = MangaStatus.UNKNOWN,
    ) = CopyCandidate(
        manga(source, title, author, cover, alt, description, genres, status),
        count,
        chapters(count, firstChapter),
    )

    @Test
    fun `foreign work with more chapters is rejected completely - the reported incident`() {
        val base = candidate(
            "azora", "My Husband Is My Ultimate Bias, but I Think He Wants a Divorce", 50,
        )
        val foreign = candidate("ares", "World's Greatest Senior Disciple", 168)

        val resolved = WorkCopyResolver.resolve(base, listOf(foreign))

        assertEquals(1, resolved.verifiedCopies.size)
        assertSame(base, resolved.chaptersCopy)
        assertEquals(50, resolved.chaptersCopy.chapterCount)
        assertEquals("azora", resolved.chaptersCopy.manga.sourceId)
    }

    @Test
    fun `prefix-only title is not the same work even with author and first chapter matching`() {
        val base = candidate("lekmanga", "Solo Leveling", 179, author = "Chugong")
        val spinoff = candidate(
            "azora", "Solo Leveling: Ragnarok", 204,
            firstChapter = "Chapter 1", author = "Chugong",
        )

        val resolved = WorkCopyResolver.resolve(base, listOf(spinoff))

        assertEquals(1, resolved.verifiedCopies.size)
        assertSame(base, resolved.chaptersCopy)
    }

    @Test
    fun `same title without any second signal is rejected`() {
        val base = candidate(
            "azora", "Some Work", 30,
            firstChapter = "Chapter 1: The Start",
            author = "Author A",
            cover = "https://cdn-a.example/covers/aaaaaa-cover.jpg",
        )
        val unverifiable = candidate(
            "swat", "Some Work", 45,
            firstChapter = "Chapter 1: A Different Beginning",
            author = "Different Person",
            cover = "https://cdn-b.example/img/zzzzzz-other.png",
        )

        assertFalse(
            WorkIdentityVerifier.isVerifiedSameWork(
                base.manga, base.chapters, unverifiable.manga, unverifiable.chapters,
            ),
        )
        val resolved = WorkCopyResolver.resolve(base, listOf(unverifiable))
        assertEquals(1, resolved.verifiedCopies.size)
        assertSame(base, resolved.chaptersCopy)
    }

    @Test
    fun `verified copy upgrades chapters while identity stays the base copy's`() {
        val base = candidate(
            "azora", "The Unfilial Heir Who Tries to Kill Me Tempts Me", 40,
            firstChapter = "Chapter 1: Rebirth",
            description = "BASE-DESCRIPTION",
            genres = listOf("Romance", "Drama"),
            status = MangaStatus.ONGOING,
            cover = "https://cdn-a.example/covers/unfilial-heir.jpg",
        )
        val richer = candidate(
            "lekmanga", "the unfilial heir who tries to kill me tempts me!", 62,
            firstChapter = "Chapter 1 - Rebirth",
            description = "OTHER-DESCRIPTION",
            genres = listOf("Action"),
            status = MangaStatus.COMPLETED,
            cover = "https://cdn-b.example/images/different-file.png",
        )

        val resolved = WorkCopyResolver.resolve(base, listOf(richer))

        assertEquals(2, resolved.verifiedCopies.size)
        assertSame(richer, resolved.chaptersCopy)
        assertEquals(62, resolved.chaptersCopy.chapterCount)
        // Identity is the base's, untouched by the upgrade.
        assertSame(base, resolved.base)
        assertEquals("The Unfilial Heir Who Tries to Kill Me Tempts Me", resolved.base.manga.title)
        assertEquals("BASE-DESCRIPTION", resolved.base.manga.description)
        assertEquals(listOf("Romance", "Drama"), resolved.base.manga.genres)
        assertEquals(MangaStatus.ONGOING, resolved.base.manga.status)
        assertEquals("https://cdn-a.example/covers/unfilial-heir.jpg", resolved.base.manga.thumbnailUrl)
    }

    @Test
    fun `alternative title plus author signal verifies`() {
        val base = candidate(
            "azora", "Main Title", 20,
            firstChapter = "Chapter 1: Start",
            author = "Jane Doe",
            alt = listOf("Alt Name"),
        )
        val viaAlt = candidate(
            "teamx", "Alt Name", 25,
            firstChapter = "Prologue",
            author = "jane doe",
        )

        val resolved = WorkCopyResolver.resolve(base, listOf(viaAlt))

        assertEquals(2, resolved.verifiedCopies.size)
        assertSame(viaAlt, resolved.chaptersCopy)
    }

    @Test
    fun `cover file signal verifies when title matches`() {
        val base = candidate(
            "azora", "Cover Work", 10,
            firstChapter = "Chapter 1: Alpha",
            cover = "https://cdn-a.example/covers/grand-blue-cover.jpg",
        )
        val mirror = candidate(
            "swat", "Cover Work", 12,
            firstChapter = "Chapter 1: Omega",
            cover = "https://mirror.example/media/grand-blue-cover.jpg",
        )

        val resolved = WorkCopyResolver.resolve(base, listOf(mirror))

        assertEquals(2, resolved.verifiedCopies.size)
        assertSame(mirror, resolved.chaptersCopy)
    }

    @Test
    fun `resolver output contains no mixed state`() {
        val base = candidate(
            "azora", "Mixed Pool Work", 50,
            firstChapter = "Chapter 1: Origin",
            description = "BASE-DESCRIPTION",
            genres = listOf("Fantasy"),
            status = MangaStatus.ONGOING,
            cover = "https://cdn-a.example/covers/mixed-pool.jpg",
        )
        val foreign = candidate("ares", "World's Greatest Senior Disciple", 168)
        val unverifiable = candidate(
            "swat", "Mixed Pool Work", 90,
            firstChapter = "Chapter 1: Something Else Entirely",
            author = "Nobody",
            cover = "https://cdn-c.example/x/qqqqqq-none.png",
        )
        val verified = candidate(
            "lekmanga", "Mixed Pool Work", 75,
            firstChapter = "Chapter 1: Origin",
        )

        val resolved = WorkCopyResolver.resolve(base, listOf(foreign, unverifiable, verified))

        assertEquals(2, resolved.verifiedCopies.size)
        assertTrue(resolved.verifiedCopies.all {
            WorkIdentityVerifier.isVerifiedSameWork(base.manga, base.chapters, it.manga, it.chapters)
        })
        assertTrue(resolved.chaptersCopy in resolved.verifiedCopies)
        assertSame(verified, resolved.chaptersCopy)
        // Identity fields are exactly the base's — nothing leaked across.
        assertEquals(base.manga.title, resolved.base.manga.title)
        assertEquals(base.manga.thumbnailUrl, resolved.base.manga.thumbnailUrl)
        assertEquals(base.manga.description, resolved.base.manga.description)
        assertEquals(base.manga.genres, resolved.base.manga.genres)
        assertEquals(base.manga.status, resolved.base.manga.status)
    }

    @Test
    fun `pinned verified copy wins chapters even with fewer chapters`() {
        val base = candidate("azora", "Pinned Work", 50, firstChapter = "Chapter 1: Origin")
        val bigger = candidate("lekmanga", "Pinned Work", 80, firstChapter = "Chapter 1: Origin")
        val pinned = candidate("teamx", "Pinned Work", 30, firstChapter = "Chapter 1: Origin")

        val resolved = WorkCopyResolver.resolve(base, listOf(bigger, pinned), pinnedSourceId = "teamx")

        assertSame(pinned, resolved.chaptersCopy)
    }

    @Test
    fun `pinned unverified copy is ignored`() {
        val base = candidate("azora", "Pinned Work", 50)
        val foreign = candidate("ares", "Totally Other Series", 168)

        val resolved = WorkCopyResolver.resolve(base, listOf(foreign), pinnedSourceId = "ares")

        assertSame(base, resolved.chaptersCopy)
        assertEquals(1, resolved.verifiedCopies.size)
    }
}
