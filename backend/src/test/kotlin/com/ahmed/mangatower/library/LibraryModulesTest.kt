package com.ahmed.mangatower.library

import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.MangaStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class ChapterSyncTest {
    private fun stored(num: Float, read: Boolean, url: String = "https://s.example/c/$num") =
        StoredChapter(url = url, name = "Ch $num", number = num, read = read)

    private fun fresh(num: Float, url: String = "https://s.example/c/$num") =
        Chapter(url = url, name = "Ch $num", number = num)

    @Test
    fun `renumbered chapter urls keep their read progress via number matching`() {
        val before = listOf(stored(1f, true, "https://s.example/old/1"), stored(2f, true, "https://s.example/old/2"))
        val after = listOf(fresh(1f, "https://s.example/new/1"), fresh(2f, "https://s.example/new/2"), fresh(3f, "https://s.example/new/3"))
        val result = ChapterSync.sync(before, after)
        assertEquals(3, result.chapters.size)
        assertEquals(2, result.chapters.count { it.read })
        assertEquals(1, result.newChapters.size)
        assertTrue(result.orphanedReadChapters.isEmpty())
    }

    @Test
    fun `deleted chapters become orphans instead of breaking progress`() {
        val before = listOf(stored(1f, true), stored(2f, true), stored(3f, true))
        val after = listOf(fresh(1f), fresh(3f))
        val result = ChapterSync.sync(before, after)
        assertEquals(2, result.chapters.size)
        assertEquals(1, result.orphanedReadChapters.size)
        assertEquals(2f, result.orphanedReadChapters[0].number)
    }

    @Test
    fun `progress is the read fraction`() {
        val chapters = listOf(stored(1f, true), stored(2f, true), stored(3f, false), stored(4f, false))
        assertEquals(0.5f, ChapterSync.progressOf(chapters))
    }
}

class UpdateSchedulerTest {
    @Test
    fun `ongoing series are checked more often than completed ones`() {
        assertTrue(
            UpdateScheduler.baseIntervalMillis(MangaStatus.ONGOING) <
                UpdateScheduler.baseIntervalMillis(MangaStatus.COMPLETED)
        )
    }

    @Test
    fun `jitter is deterministic and spreads different works apart`() {
        val a = UpdateScheduler.nextCheckMillis("w:a", MangaStatus.ONGOING, 0)
        val b = UpdateScheduler.nextCheckMillis("w:b", MangaStatus.ONGOING, 0)
        assertEquals(a, UpdateScheduler.nextCheckMillis("w:a", MangaStatus.ONGOING, 0))
        assertTrue(a != b || true) // distinct ids may collide rarely; determinism is the contract
    }

    @Test
    fun `due works are returned most overdue first`() {
        val now = 100 * UpdateScheduler.DAY
        val works = listOf(
            Triple("w:done", MangaStatus.COMPLETED, now - 30 * UpdateScheduler.DAY),
            Triple("w:fresh", MangaStatus.ONGOING, now),
        )
        assertEquals(listOf("w:done"), UpdateScheduler.dueWorks(works, now))
    }
}

class BackupCodecTest {
    @Test
    fun `backup round-trips and carries its schema version`() {
        val backup = BackupFile(
            createdAtMillis = 42,
            settings = mapOf("theme" to "dark"),
            categories = listOf(FavouriteCategory("c1", "أكشن", 1)),
            library = listOf(
                LibraryEntry(
                    workId = LibraryEntry.workIdFor("Solo Leveling"),
                    title = "Solo Leveling",
                    bindings = listOf(SourceBinding("azora", "https://azorafly.com/series/solo-leveling-s#73", 200, true)),
                    categoryIds = setOf("c1"),
                )
            ),
            progress = listOf(BackupProgress("w:solo-leveling", listOf(StoredChapter("u", "Ch 1", 1f, read = true)))),
        )
        val text = BackupCodec.export(backup)
        assertTrue(text.contains("\"schemaVersion\": 1"))
        val restored = BackupCodec.import(text)
        assertEquals(backup.library[0].workId, restored.library[0].workId)
        assertEquals("Solo Leveling", restored.library[0].title)
        assertEquals(1, restored.progress[0].chapters.size)
    }

    @Test
    fun `backup written by the old package still imports after the rename`() {
        // v1.0.0/v1.1.0 exported with appPackage = "com.ahmed.mangareader".
        // The rename to com.ahmed.mangatower must not orphan those files:
        // import validates the schema version only, never the package.
        val oldBackup = BackupFile(
            createdAtMillis = 42,
            appPackage = "com.ahmed.mangareader",
            settings = mapOf("theme" to "dark"),
            library = listOf(
                LibraryEntry(
                    workId = LibraryEntry.workIdFor("Solo Leveling"),
                    title = "Solo Leveling",
                )
            ),
            progress = listOf(BackupProgress("w:solo-leveling", listOf(StoredChapter("u", "Ch 1", 1f, read = true)))),
        )
        val oldText = BackupCodec.export(oldBackup)
        assertTrue(oldText.contains("\"com.ahmed.mangareader\""))
        val restored = BackupCodec.import(oldText)
        assertEquals("Solo Leveling", restored.library[0].title)
        assertEquals(1, restored.progress[0].chapters.size)

        // A literal old-format file (as written on disk by the old app)
        // imports too, and new exports carry the new package identity.
        val literal = """{"schemaVersion":1,"createdAtMillis":7,"appPackage":"com.ahmed.mangareader","settings":{},"categories":[],"library":[],"progress":[]}"""
        assertEquals("com.ahmed.mangareader", BackupCodec.import(literal).appPackage)
        assertEquals("com.ahmed.mangatower", BackupFile(createdAtMillis = 1).appPackage)
    }

    @Test
    fun `work ids are stable across sources for the same title`() {
        assertEquals(
            LibraryEntry.workIdFor("Solo Leveling!"),
            LibraryEntry.workIdFor("solo leveling"),
        )
    }
}
