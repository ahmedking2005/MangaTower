package com.ahmed.mangatower.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.ahmed.mangatower.`import`.ImportPlanner
import com.ahmed.mangatower.library.LibraryEntry
import com.ahmed.mangatower.library.LibraryStore
import com.ahmed.mangatower.library.SourceBinding
import com.ahmed.mangatower.library.StoredChapter
import com.ahmed.mangatower.settings.AppSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Why one picked file/chapter was skipped during an import. The UI maps
 *  these to localized strings — never raw exception text (v1.2.1 rule). */
enum class ImportSkipReason { NOT_ARCHIVE, EMPTY_ARCHIVE, READ_FAILED, DUPLICATE, FOLDER_EMPTY }

data class ImportSkip(val name: String, val reason: ImportSkipReason)

data class ImportSummary(
    val importedWorks: Int = 0,
    val importedChapters: Int = 0,
    val skips: List<ImportSkip> = emptyList(),
)

/**
 * Local import (v1.4.0), following the two modes of Ahmed's reference
 * dialog:
 *  1. comic archives — each picked CBZ/ZIP becomes its own local work
 *     with a single chapter;
 *  2. a folder — every archive or image-holding subfolder inside becomes
 *     a chapter of ONE work named after the picked folder.
 * Imported chapters are published through the normal downloads pipeline
 * (same folder, same records), so favourites, progress, delete-after-read
 * and the offline reader all treat them like downloaded chapters. Their
 * source id is "local" and their chapter urls are "local://…" — they are
 * never fetched from the network.
 */
class ImportRepository(
    private val context: Context,
    private val downloadsRepository: DownloadsRepository,
    private val downloadsStore: DownloadsStore,
    private val libraryStore: LibraryStore,
    private val flushLibrary: () -> Unit,
    private val coversDir: File,
) {
    private val stagingDir = File(context.cacheDir, "import-staging")

    // ------------------------------------------------------------ mode 1

    suspend fun importArchives(settings: AppSettings, uris: List<Uri>): ImportSummary =
        withContext(Dispatchers.IO) {
            var works = 0
            var chapters = 0
            val skips = mutableListOf<ImportSkip>()
            for (uri in uris) {
                val name = displayName(uri) ?: "import"
                if (!ImportPlanner.isArchive(name)) {
                    skips += ImportSkip(name, ImportSkipReason.NOT_ARCHIVE)
                    continue
                }
                val staged = copyUriToStaging(uri, name)
                if (staged == null) {
                    skips += ImportSkip(name, ImportSkipReason.READ_FAILED)
                    continue
                }
                try {
                    val pages = archivePages(staged)
                    if (pages.isEmpty()) {
                        skips += ImportSkip(name, ImportSkipReason.EMPTY_ARCHIVE)
                        continue
                    }
                    val title = ImportPlanner.baseName(name)
                    val workId = ImportPlanner.workIdForImport("$name|${staged.length()}")
                    val chapterName = title
                    val chapterUrl = ImportPlanner.chapterUrlFor(workId, chapterName, 0)
                    if (downloadsStore.recordFor(workId, chapterUrl) != null) {
                        skips += ImportSkip(name, ImportSkipReason.DUPLICATE)
                        continue
                    }
                    val coverUri = extractCover(staged, pages.first(), workId)
                    registerWork(workId, title, coverUri)
                    downloadsRepository.publishImportedCbz(
                        settings = settings,
                        workId = workId,
                        workTitle = title,
                        thumbnailUrl = coverUri,
                        chapterUrl = chapterUrl,
                        chapterName = chapterName,
                        stagedFile = staged,
                        pageCount = pages.size,
                    )
                    mergeChapters(
                        workId,
                        listOf(
                            StoredChapter(
                                url = chapterUrl,
                                name = chapterName,
                                number = ImportPlanner.chapterNumberFrom(name),
                            ),
                        ),
                    )
                    works++
                    chapters++
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    skips += ImportSkip(name, ImportSkipReason.READ_FAILED)
                } finally {
                    staged.delete()
                }
            }
            flushLibrary()
            ImportSummary(works, chapters, skips)
        }

    // ------------------------------------------------------------ mode 2

    suspend fun importFolder(settings: AppSettings, treeUri: Uri): ImportSummary =
        withContext(Dispatchers.IO) {
            val root = DocumentFile.fromTreeUri(context, treeUri)
            val rootName = root?.name ?: "Imported"
            if (root == null) {
                return@withContext ImportSummary(skips = listOf(ImportSkip(rootName, ImportSkipReason.FOLDER_EMPTY)))
            }
            val plan = ImportPlanner.planFolderImport(toTreeEntry(root, depth = 0))
            if (plan.isEmpty()) {
                return@withContext ImportSummary(skips = listOf(ImportSkip(rootName, ImportSkipReason.FOLDER_EMPTY)))
            }
            val workId = ImportPlanner.workIdForImport("folder:$rootName|${plan.size}")
            val skips = mutableListOf<ImportSkip>()
            val storedChapters = mutableListOf<StoredChapter>()
            var coverUri: String? = null
            plan.forEachIndexed { index, chapter ->
                val chapterUrl = ImportPlanner.chapterUrlFor(workId, chapter.name, index)
                if (downloadsStore.recordFor(workId, chapterUrl) != null) {
                    skips += ImportSkip(chapter.name, ImportSkipReason.DUPLICATE)
                    storedChapters += StoredChapter(chapterUrl, chapter.name, chapter.number)
                    return@forEachIndexed
                }
                try {
                    val built = buildChapterCbz(root, chapter) ?: run {
                        skips += ImportSkip(chapter.name, ImportSkipReason.READ_FAILED)
                        return@forEachIndexed
                    }
                    val (staged, pageCount, firstPageBytes) = built
                    try {
                        if (coverUri == null && firstPageBytes != null) {
                            coverUri = writeCoverBytes(firstPageBytes, workId)
                        }
                        if (libraryStore.work(workId) == null) {
                            registerWork(workId, rootName, coverUri)
                        }
                        downloadsRepository.publishImportedCbz(
                            settings = settings,
                            workId = workId,
                            workTitle = rootName,
                            thumbnailUrl = coverUri,
                            chapterUrl = chapterUrl,
                            chapterName = chapter.name,
                            stagedFile = staged,
                            pageCount = pageCount,
                        )
                        storedChapters += StoredChapter(chapterUrl, chapter.name, chapter.number)
                    } finally {
                        staged.delete()
                    }
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    skips += ImportSkip(chapter.name, ImportSkipReason.READ_FAILED)
                }
            }
            if (storedChapters.isNotEmpty()) {
                if (libraryStore.work(workId) == null) registerWork(workId, rootName, coverUri)
                // Keep the entry's cover in sync with the first chapter's.
                coverUri?.let { uri ->
                    libraryStore.work(workId)?.let { entry ->
                        if (entry.thumbnailUrl == null) {
                            libraryStore.upsertWork(entry.copy(thumbnailUrl = uri))
                        }
                    }
                }
                mergeChapters(workId, storedChapters)
            }
            flushLibrary()
            ImportSummary(
                importedWorks = if (storedChapters.isEmpty()) 0 else 1,
                importedChapters = storedChapters.count {
                    downloadsStore.recordFor(workId, it.url) != null
                },
                skips = skips,
            )
        }

    // ------------------------------------------------------------ helpers

    private fun registerWork(workId: String, title: String, coverUri: String?) {
        if (libraryStore.work(workId) != null) return
        libraryStore.upsertWork(
            LibraryEntry(
                workId = workId,
                title = title,
                thumbnailUrl = coverUri,
                bindings = listOf(SourceBinding("local", "local://$workId", chapterCount = null)),
                addedAtMillis = System.currentTimeMillis(),
            ),
        )
    }

    /** Union of already-stored chapters with newly imported ones (by url). */
    private fun mergeChapters(workId: String, newChapters: List<StoredChapter>) {
        val existing = libraryStore.chapters(workId)
        val byUrl = existing.associateBy { it.url }.toMutableMap()
        for (ch in newChapters) byUrl.putIfAbsent(ch.url, ch)
        libraryStore.setChapters(
            workId,
            byUrl.values.sortedWith { a, b ->
                val an = a.number
                val bn = b.number
                if (an != null && bn != null && an != bn) an.compareTo(bn)
                else ImportPlanner.naturalCompare(a.name, b.name)
            },
        )
    }

    private fun displayName(uri: Uri): String? =
        runCatching { DocumentFile.fromSingleUri(context, uri)?.name }.getOrNull()
            ?: uri.lastPathSegment?.substringAfterLast('/')

    private fun copyUriToStaging(uri: Uri, name: String): File? = runCatching {
        stagingDir.mkdirs()
        val safe = name.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val out = File(stagingDir, "${System.nanoTime()}-$safe")
        context.contentResolver.openInputStream(uri)?.use { input ->
            out.outputStream().use { input.copyTo(it) }
        } ?: return null
        out
    }.getOrNull()

    /** Sorted page entry names inside an archive (metadata dirs dropped). */
    private fun archivePages(archive: File): List<String> = runCatching {
        ZipFile(archive).use { zip ->
            val names = zip.entries().asSequence()
                .filter { !it.isDirectory }
                .map { it.name }
                .filterNot { it.startsWith("__MACOSX") || it.contains("/__MACOSX") }
                .toList()
            ImportPlanner.pageNamesInside(names)
        }
    }.getOrDefault(emptyList())

    /** Extract the first page of an archive as the work's cover file. */
    private fun extractCover(archive: File, firstPageEntry: String, workId: String): String? =
        runCatching {
            ZipFile(archive).use { zip ->
                val entry = zip.getEntry(firstPageEntry) ?: return null
                val bytes = zip.getInputStream(entry).use { it.readBytes() }
                writeCoverBytes(bytes, workId)
            }
        }.getOrNull()

    private fun writeCoverBytes(bytes: ByteArray, workId: String): String? = runCatching {
        coversDir.mkdirs()
        val file = File(coversDir, "$workId.img")
        file.writeBytes(bytes)
        Uri.fromFile(file).toString()
    }.getOrNull()

    private fun toTreeEntry(doc: DocumentFile, depth: Int): ImportPlanner.TreeEntry {
        val children = if (depth >= 2) {
            emptyList()
        } else {
            (doc.listFiles().toList()).map { child ->
                ImportPlanner.TreeEntry(
                    name = child.name ?: "",
                    isDirectory = child.isDirectory,
                    children = if (child.isDirectory && depth < 1) {
                        child.listFiles().map { gc ->
                            ImportPlanner.TreeEntry(gc.name ?: "", gc.isDirectory)
                        }
                    } else {
                        emptyList()
                    },
                )
            }
        }
        return ImportPlanner.TreeEntry(doc.name ?: "", doc.isDirectory, children)
    }

    private fun findDoc(root: DocumentFile, path: List<String>): DocumentFile? {
        var current: DocumentFile? = root
        for (segment in path) {
            current = current?.listFiles()?.firstOrNull { it.name == segment } ?: return null
        }
        return current
    }

    /** All image files under [doc] (recursive), in natural path order. */
    private fun collectImages(doc: DocumentFile, prefix: String, out: MutableList<Pair<String, DocumentFile>>) {
        val children = doc.listFiles().sortedWith { a, b ->
            ImportPlanner.naturalCompare(a.name ?: "", b.name ?: "")
        }
        for (child in children) {
            val name = child.name ?: continue
            val rel = if (prefix.isEmpty()) name else "$prefix/$name"
            when {
                child.isDirectory -> collectImages(child, rel, out)
                ImportPlanner.isImage(name) -> out += rel to child
            }
        }
    }

    /**
     * Build the staged CBZ for one planned folder chapter.
     * @return (staged file, page count, first page bytes for the cover)
     */
    private fun buildChapterCbz(
        root: DocumentFile,
        chapter: ImportPlanner.PlannedChapter,
    ): Triple<File, Int, ByteArray?>? {
        stagingDir.mkdirs()
        return when (chapter.kind) {
            ImportPlanner.ChapterKind.ARCHIVE -> {
                val doc = findDoc(root, chapter.path) ?: return null
                val staged = copyUriToStaging(doc.uri, doc.name ?: chapter.name) ?: return null
                val pages = archivePages(staged)
                if (pages.isEmpty()) {
                    staged.delete()
                    return null
                }
                val firstBytes = runCatching {
                    ZipFile(staged).use { zip ->
                        zip.getInputStream(zip.getEntry(pages.first())).use { it.readBytes() }
                    }
                }.getOrNull()
                Triple(staged, pages.size, firstBytes)
            }
            ImportPlanner.ChapterKind.IMAGE_FOLDER, ImportPlanner.ChapterKind.LOOSE_IMAGES -> {
                val folderDoc = if (chapter.path.isEmpty()) root else findDoc(root, chapter.path) ?: return null
                val images = mutableListOf<Pair<String, DocumentFile>>()
                if (chapter.kind == ImportPlanner.ChapterKind.IMAGE_FOLDER) {
                    collectImages(folderDoc, "", images)
                } else {
                    // Loose images: only files directly inside the folder.
                    folderDoc.listFiles()
                        .filter { !it.isDirectory && ImportPlanner.isImage(it.name ?: "") }
                        .sortedWith { a, b -> ImportPlanner.naturalCompare(a.name ?: "", b.name ?: "") }
                        .forEach { images += (it.name ?: "") to it }
                }
                if (images.isEmpty()) return null
                val staged = File(stagingDir, "built-${System.nanoTime()}.cbz")
                var firstBytes: ByteArray? = null
                var written = 0
                ZipOutputStream(staged.outputStream().buffered()).use { zip ->
                    for ((_, docFile) in images) {
                        val bytes = context.contentResolver.openInputStream(docFile.uri)
                            ?.use { it.readBytes() } ?: continue
                        if (firstBytes == null) firstBytes = bytes
                        val ext = ImportPlanner.extensionOf(docFile.name ?: "jpg")
                        zip.putNextEntry(java.util.zip.ZipEntry("%03d.%s".format(written + 1, ext)))
                        zip.write(bytes)
                        zip.closeEntry()
                        written++
                    }
                }
                if (written == 0) {
                    staged.delete()
                    return null
                }
                Triple(staged, written, firstBytes)
            }
        }
    }
}
