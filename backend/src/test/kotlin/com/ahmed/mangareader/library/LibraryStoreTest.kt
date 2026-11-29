package com.ahmed.mangareader.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class LibraryStoreTest {
    private fun entry(id: String, title: String, addedAt: Long) = LibraryEntry(
        workId = id, title = title,
        bindings = listOf(SourceBinding("azora", "https://a.example/$id", 10, true)),
        addedAtMillis = addedAt,
    )

    @Test
    fun `favourites default view is newest added first`() {
        val store = InMemoryLibraryStore()
        store.upsertWork(entry("w:old", "Old", 100))
        store.upsertWork(entry("w:new", "New", 300))
        store.upsertWork(entry("w:mid", "Mid", 200))
        assertEquals(listOf("w:new", "w:mid", "w:old"), store.favouritesNewestFirst().map { it.workId })
    }

    @Test
    fun `custom lists can be created renamed assigned and deleted`() {
        val store = InMemoryLibraryStore()
        store.upsertWork(entry("w:1", "One", 1))
        store.upsertWork(entry("w:2", "Two", 2))
        val action = store.createCategory("أكشن")
        val romance = store.createCategory("رومانسي")
        store.setWorkCategories("w:1", setOf(action.id))
        store.setWorkCategories("w:2", setOf(action.id, romance.id))
        assertEquals(2, store.worksInCategory(action.id).size)
        assertEquals(1, store.worksInCategory(romance.id).size)
        store.renameCategory(action.id, "أكشن ومغامرات")
        assertEquals("أكشن ومغامرات", store.categories().first { it.id == action.id }.name)
        store.deleteCategory(action.id)
        assertTrue(store.work("w:1")!!.categoryIds.isEmpty())
        assertEquals(setOf(romance.id), store.work("w:2")!!.categoryIds)
    }

    @Test
    fun `history is most recently read first and progress is stored per work`() {
        val store = InMemoryLibraryStore()
        store.upsertWork(entry("w:1", "One", 1))
        store.upsertWork(entry("w:2", "Two", 2))
        store.recordProgress(WorkProgress("w:1", lastChapterNumber = 5f, fractionRead = 0.5f, lastReadAtMillis = 100))
        store.recordProgress(WorkProgress("w:2", lastChapterNumber = 2f, fractionRead = 0.2f, lastReadAtMillis = 300))
        store.recordProgress(WorkProgress("w:1", lastChapterNumber = 6f, fractionRead = 0.6f, lastReadAtMillis = 200))
        assertEquals(listOf("w:2", "w:1"), store.history().map { it.workId })
        assertEquals(0.6f, store.progress("w:1")!!.fractionRead)
        assertEquals(6f, store.progress("w:1")!!.lastChapterNumber)
    }

    @Test
    fun `file store persists and reloads`(@TempDir dir: File) {
        val file = File(dir, "library.json")
        val s1 = FileLibraryStore(file)
        s1.upsertWork(entry("w:1", "One", 1))
        val cat = s1.createCategory("أكشن")
        s1.setWorkCategories("w:1", setOf(cat.id))
        s1.recordProgress(WorkProgress("w:1", fractionRead = 0.25f, lastReadAtMillis = 9))
        s1.flush()
        val s2 = FileLibraryStore(file)
        assertEquals("One", s2.work("w:1")!!.title)
        assertEquals(setOf(cat.id), s2.work("w:1")!!.categoryIds)
        assertEquals(0.25f, s2.progress("w:1")!!.fractionRead)
    }
}
