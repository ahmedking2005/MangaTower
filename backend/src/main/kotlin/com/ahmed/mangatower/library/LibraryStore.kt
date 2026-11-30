package com.ahmed.mangatower.library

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

/** Accumulated reading activity for one work (v1.1 إحصائيات القراءة). */
@Serializable
data class WorkReadingStats(
    val workId: String,
    val chaptersFinished: Int = 0,
    val pagesRead: Int = 0,
    val readingSeconds: Long = 0,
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

    // Reading statistics (v1.1)
    /** Accumulate one reading-session delta for a work. */
    fun recordReading(workId: String, pagesDelta: Int, chaptersFinishedDelta: Int, secondsDelta: Long)
    /** Replace one work's accumulated statistics wholesale (v1.4.0 cloud
     *  sync applies merged values through here). */
    fun setReadingStats(stats: WorkReadingStats)
    fun readingStats(workId: String): WorkReadingStats?
    fun allReadingStats(): List<WorkReadingStats>
    fun clearReadingStats()

    // Favourites & custom lists
    fun createCategory(name: String): FavouriteCategory
    fun renameCategory(id: String, newName: String)
    fun setCategoryAutoDownload(id: String, enabled: Boolean)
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
    protected val statsByWork = mutableMapOf<String, WorkReadingStats>()
    private var categorySeq = 0

    override fun upsertWork(entry: LibraryEntry) { works[entry.workId] = entry }
    override fun work(workId: String) = works[workId]
    override fun allWorks() = works.values.toList()
    override fun removeWork(workId: String) {
        works.remove(workId); chaptersByWork.remove(workId); progressByWork.remove(workId)
        statsByWork.remove(workId)
    }

    override fun setChapters(workId: String, chapters: List<StoredChapter>) { chaptersByWork[workId] = chapters }
    override fun chapters(workId: String) = chaptersByWork[workId] ?: emptyList()

    override fun recordProgress(progress: WorkProgress) {
        progressByWork[progress.workId] = progress
        works[progress.workId]?.let { works[progress.workId] = it.copy(lastReadAtMillis = progress.lastReadAtMillis) }
    }
    override fun progress(workId: String) = progressByWork[workId]
    override fun history() = progressByWork.values.sortedByDescending { it.lastReadAtMillis }

    override fun recordReading(workId: String, pagesDelta: Int, chaptersFinishedDelta: Int, secondsDelta: Long) {
        val old = statsByWork[workId] ?: WorkReadingStats(workId)
        statsByWork[workId] = old.copy(
            chaptersFinished = old.chaptersFinished + chaptersFinishedDelta.coerceAtLeast(0),
            pagesRead = old.pagesRead + pagesDelta.coerceAtLeast(0),
            readingSeconds = old.readingSeconds + secondsDelta.coerceAtLeast(0),
            lastReadAtMillis = System.currentTimeMillis(),
        )
    }
    override fun setReadingStats(stats: WorkReadingStats) { statsByWork[stats.workId] = stats }
    override fun readingStats(workId: String) = statsByWork[workId]
    override fun allReadingStats() = statsByWork.values.toList()
    override fun clearReadingStats() { statsByWork.clear() }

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
    override fun setCategoryAutoDownload(id: String, enabled: Boolean) {
        val existing = categoriesById[id] ?: throw NoSuchElementException("category $id")
        categoriesById[id] = existing.copy(autoDownloadNew = enabled)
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
        /** v1.1 reading statistics; defaulted so v1.0.0 snapshots still load. */
        val readingStats: List<WorkReadingStats> = emptyList(),
    )

    fun snapshot() = Snapshot(
        allWorks(), chaptersByWork.toMap(), progressByWork.values.toList(), categories(),
        statsByWork.values.toList(),
    )
    fun restore(s: Snapshot) {
        works.clear(); s.works.forEach { works[it.workId] = it }
        chaptersByWork.clear(); chaptersByWork.putAll(s.chapters)
        progressByWork.clear(); s.progress.forEach { progressByWork[it.workId] = it }
        categoriesById.clear(); s.categories.forEach { categoriesById[it.id] = it }
        statsByWork.clear(); s.readingStats.forEach { statsByWork[it.workId] = it }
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
