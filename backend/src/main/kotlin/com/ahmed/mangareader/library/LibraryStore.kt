package com.ahmed.mangareader.library

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/** Per-work reading progress, surfaced on every list in the app (per spec). */
@Serializable
data class WorkProgress(
    val workId: String,
    val lastChapterUrl: String? = null,
    val lastChapterNumber: Float? = null,
    val lastPageIndex: Int = 0,
    /** 0..1 fraction of the work's chapters read. */
    val fractionRead: Float = 0f,
    val lastReadAtMillis: Long = 0,
)

/**
 * The library data layer: works, their chapters, progress, favourites with
 * user-named lists, and reading history.
 *
 * Storage-agnostic by design: this in-memory + JSON-file implementation is
 * what the JVM tests run against; the Android app can swap in a Room-backed
 * implementation of the same interface without touching callers.
 */
interface LibraryStore {
    // Works
    fun upsertWork(entry: LibraryEntry)
    fun work(workId: String): LibraryEntry?
    fun allWorks(): List<LibraryEntry>
    fun removeWork(workId: String)

    // Chapters & progress
    fun setChapters(workId: String, chapters: List<StoredChapter>)
    fun chapters(workId: String): List<StoredChapter>
    fun recordProgress(progress: WorkProgress)
    fun progress(workId: String): WorkProgress?

    /** Reading history: most recently read first. */
    fun history(): List<WorkProgress>

    // Favourites & custom lists
    fun createCategory(name: String): FavouriteCategory
    fun renameCategory(id: String, newName: String)
    fun deleteCategory(id: String)
    fun categories(): List<FavouriteCategory>
    fun setWorkCategories(workId: String, categoryIds: Set<String>)
    /** Favourites view: all works, newest-added first (the default view). */
    fun favouritesNewestFirst(): List<LibraryEntry>
    /** One custom list's works, newest-added first. */
    fun worksInCategory(categoryId: String): List<LibraryEntry>
}

open class InMemoryLibraryStore : LibraryStore {
    protected val works = LinkedHashMap<String, LibraryEntry>()
    protected val chaptersByWork = mutableMapOf<String, List<StoredChapter>>()
    protected val progressByWork = mutableMapOf<String, WorkProgress>()
    protected val categoriesById = LinkedHashMap<String, FavouriteCategory>()
    private var categorySeq = 0

    override fun upsertWork(entry: LibraryEntry) { works[entry.workId] = entry }
    override fun work(workId: String) = works[workId]
    override fun allWorks() = works.values.toList()
    override fun removeWork(workId: String) {
        works.remove(workId); chaptersByWork.remove(workId); progressByWork.remove(workId)
    }

    override fun setChapters(workId: String, chapters: List<StoredChapter>) { chaptersByWork[workId] = chapters }
    override fun chapters(workId: String) = chaptersByWork[workId] ?: emptyList()

    override fun recordProgress(progress: WorkProgress) {
        progressByWork[progress.workId] = progress
        works[progress.workId]?.let { works[progress.workId] = it.copy(lastReadAtMillis = progress.lastReadAtMillis) }
    }
    override fun progress(workId: String) = progressByWork[workId]
    override fun history() = progressByWork.values.sortedByDescending { it.lastReadAtMillis }

    override fun createCategory(name: String): FavouriteCategory {
        val cat = FavouriteCategory("cat-${++categorySeq}", name.trim(), System.currentTimeMillis())
        require(cat.name.isNotEmpty()) { "Category name must not be blank" }
        categoriesById[cat.id] = cat
        return cat
    }
    override fun renameCategory(id: String, newName: String) {
        val existing = categoriesById[id] ?: throw NoSuchElementException("category $id")
        categoriesById[id] = existing.copy(name = newName.trim())
    }
    override fun deleteCategory(id: String) {
        categoriesById.remove(id)
        works.replaceAll { _, w -> w.copy(categoryIds = w.categoryIds - id) }
    }
    override fun categories() = categoriesById.values.toList()
    override fun setWorkCategories(workId: String, categoryIds: Set<String>) {
        val w = works[workId] ?: throw NoSuchElementException("work $workId")
        works[workId] = w.copy(categoryIds = categoryIds intersect categoriesById.keys)
    }
    override fun favouritesNewestFirst() = works.values.sortedByDescending { it.addedAtMillis }
    override fun worksInCategory(categoryId: String) =
        works.values.filter { categoryId in it.categoryIds }.sortedByDescending { it.addedAtMillis }

    // ---- snapshot for persistence/backup ----
    @Serializable
    data class Snapshot(
        val works: List<LibraryEntry>,
        val chapters: Map<String, List<StoredChapter>>,
        val progress: List<WorkProgress>,
        val categories: List<FavouriteCategory>,
    )

    fun snapshot() = Snapshot(allWorks(), chaptersByWork.toMap(), progressByWork.values.toList(), categories())
    fun restore(s: Snapshot) {
        works.clear(); s.works.forEach { works[it.workId] = it }
        chaptersByWork.clear(); chaptersByWork.putAll(s.chapters)
        progressByWork.clear(); s.progress.forEach { progressByWork[it.workId] = it }
        categoriesById.clear(); s.categories.forEach { categoriesById[it.id] = it }
    }
}

/** JSON-file backed store (used by the JVM harness/tests; on Android the
 *  same snapshot format can live in the app's private files dir). */
class FileLibraryStore(private val file: File) : InMemoryLibraryStore() {
    private val json = Json { ignoreUnknownKeys = true; prettyPrint = true }

    init {
        if (file.exists()) runCatching {
            restore(json.decodeFromString(Snapshot.serializer(), file.readText()))
        }
    }

    fun flush() {
        file.parentFile?.mkdirs()
        file.writeText(json.encodeToString(Snapshot.serializer(), snapshot()))
    }
}
