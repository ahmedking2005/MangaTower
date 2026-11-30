package com.ahmed.mangatower.library

import com.ahmed.mangatower.settings.ReadingMode
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v1.1 fields on LibraryEntry must not break v1.0.0 library files. */
class LibraryEntryCompatTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `v1_0 entry json without the new fields still decodes`() {
        val old = """
            {"workId":"w:solo-leveling","title":"Solo Leveling","thumbnailUrl":null,
             "bindings":[],"categoryIds":[],"addedAtMillis":123,"lastReadAtMillis":456}
        """.trimIndent()
        val entry = json.decodeFromString(LibraryEntry.serializer(), old)
        assertEquals("w:solo-leveling", entry.workId)
        assertNull(entry.readerSettings)
        assertTrue(entry.bookmarks.isEmpty())
    }

    @Test
    fun `details fields round trip and old json decodes with nulls`() {
        // v1.3.0: description/status/language captured from the details page.
        val entry = LibraryEntry(
            workId = "w:y",
            title = "Y",
            description = "A hunter rises.",
            status = com.ahmed.mangatower.model.MangaStatus.ONGOING,
            language = "ar",
        )
        val decoded = json.decodeFromString(
            LibraryEntry.serializer(),
            json.encodeToString(LibraryEntry.serializer(), entry),
        )
        assertEquals(entry, decoded)
        assertEquals("A hunter rises.", decoded.description)
        assertEquals(com.ahmed.mangatower.model.MangaStatus.ONGOING, decoded.status)
        assertEquals("ar", decoded.language)

        // A v1.2-era entry (genres present, no v1.3.0 fields) still decodes.
        val old = """
            {"workId":"w:z","title":"Z","thumbnailUrl":null,"bindings":[],
             "categoryIds":[],"addedAtMillis":1,"lastReadAtMillis":null,
             "genres":["أكشن"]}
        """.trimIndent()
        val oldEntry = json.decodeFromString(LibraryEntry.serializer(), old)
        assertNull(oldEntry.description)
        assertNull(oldEntry.status)
        assertNull(oldEntry.language)
        assertEquals(listOf("أكشن"), oldEntry.genres)
    }

    @Test
    fun `reader settings and bookmarks round trip`() {
        val entry = LibraryEntry(
            workId = "w:x",
            title = "X",
            readerSettings = WorkReaderSettings(
                readingMode = ReadingMode.WEBTOON,
                autoScrollEnabled = true,
                autoScrollSpeed = 1.5f,
            ),
            bookmarks = listOf(PageBookmark("https://s/ch1", "الفصل 1", 7, 999L)),
        )
        val decoded = json.decodeFromString(
            LibraryEntry.serializer(),
            json.encodeToString(LibraryEntry.serializer(), entry),
        )
        assertEquals(entry, decoded)
        assertEquals(ReadingMode.WEBTOON, decoded.readerSettings?.readingMode)
        assertEquals(7, decoded.bookmarks.single().pageIndex)
    }
}
