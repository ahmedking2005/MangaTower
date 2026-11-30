package com.ahmed.mangareader.library

import com.ahmed.mangareader.settings.ReadingMode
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
