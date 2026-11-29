package com.ahmed.mangareader.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.ahmed.mangareader.download.CbzDownloader
import com.ahmed.mangareader.download.DownloadManager
import com.ahmed.mangareader.download.DownloadState
import com.ahmed.mangareader.download.StorageLayoutPlanner
import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.settings.AppSettings
import com.ahmed.mangareader.settings.StorageLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

/** App-name folder inside Downloads — single constant, trivial to rename
 *  once Ahmed chooses the app's name. */
const val APP_DOWNLOADS_FOLDER = "MangaReader"

/**
 * Downloads chapters as CBZ through the backend DownloadManager/CbzDownloader
 * (staging in the app cache), then publishes the finished CBZ to the user's
 * chosen location: the public Downloads/<APP_DOWNLOADS_FOLDER> folder via
 * MediaStore (default) or a user-picked SAF tree. Records live in
 * [DownloadsStore]; the Home page is driven by them.
 */
class DownloadsRepository(
    private val context: Context,
    private val store: DownloadsStore,
    private val pagesProvider: suspend (sourceId: String, Chapter) -> List<Page>,
    private val fetchBytes: suspend (url: String, referer: String?) -> ByteArray,
) {
    private val stagingRoot = File(context.cacheDir, "cbz-staging")

    private val _jobs = MutableStateFlow<List<com.ahmed.mangareader.download.DownloadJob>>(emptyList())
    val jobs: StateFlow<List<com.ahmed.mangareader.download.DownloadJob>> = _jobs.asStateFlow()

    private fun newManager(settings: AppSettings, sourceId: String): DownloadManager =
        DownloadManager(
            pagesProvider = { chapter -> pagesProvider(sourceId, chapter) },
            downloader = CbzDownloader(fetchBytes),
            downloadsRoot = stagingRoot,
            layout = settings.storageLayout,
        )

    /** Download one chapter and publish it. Returns the stored record. */
    suspend fun downloadChapter(
        settings: AppSettings,
        workId: String,
        workTitle: String,
        thumbnailUrl: String?,
        sourceId: String,
        chapter: Chapter,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): DownloadRecord = withContext(Dispatchers.IO) {
        val manager = newManager(settings, sourceId)
        val job = manager.enqueue(workId, workTitle, chapter)
        _jobs.value = manager.allJobs()
        // Run with progress polling on the manager's job table.
        val runner = async { manager.runJob(job.id) }
        while (!runner.isCompleted) {
            manager.job(job.id)?.let { j ->
                onProgress(j.pagesDone, j.pagesTotal)
                _jobs.value = manager.allJobs()
            }
            kotlinx.coroutines.delay(200)
        }
        runner.await()
        val finished = manager.job(job.id) ?: error("download job vanished")
        _jobs.value = manager.allJobs()
        if (finished.state != DownloadState.COMPLETED || finished.cbzFile == null) {
            throw IllegalStateException(finished.error ?: "download failed")
        }
        val staged = finished.cbzFile!!
        val targetName = publishedFileName(settings.storageLayout, workTitle, chapter.name)
        val uri = publish(staged, settings, targetName, workTitle)
        val record = DownloadRecord(
            workId = workId,
            workTitle = workTitle,
            thumbnailUrl = thumbnailUrl,
            sourceId = sourceId,
            chapterUrl = chapter.url,
            chapterName = chapter.name,
            fileUri = uri.toString(),
            fileName = targetName,
            sizeBytes = staged.length(),
            pageCount = finished.pagesTotal,
            downloadedAtMillis = System.currentTimeMillis(),
        )
        store.upsert(record)
        staged.delete()
        record
    }

    private fun publishedFileName(layout: StorageLayout, workTitle: String, chapterName: String): String =
        when (layout) {
            StorageLayout.PER_WORK_FOLDER -> "${StorageLayoutPlanner.sanitize(chapterName)}.cbz"
            StorageLayout.SINGLE_COLLECTION ->
                "${StorageLayoutPlanner.sanitize(workTitle)} - ${StorageLayoutPlanner.sanitize(chapterName)}.cbz"
        }

    /** Copy the staged CBZ into the user's download location; returns its URI. */
    private fun publish(staged: File, settings: AppSettings, fileName: String, workTitle: String): Uri {
        val customTree = settings.customDownloadsPath
        return if (customTree != null) {
            val tree = DocumentFile.fromTreeUri(context, Uri.parse(customTree))
                ?: error("custom downloads folder unavailable")
            val parent = when (settings.storageLayout) {
                StorageLayout.PER_WORK_FOLDER ->
                    tree.findFile(StorageLayoutPlanner.sanitize(workTitle))
                        ?: tree.createDirectory(StorageLayoutPlanner.sanitize(workTitle))
                        ?: error("cannot create work folder")
                StorageLayout.SINGLE_COLLECTION -> tree
            }
            parent.findFile(fileName)?.delete()
            val doc = parent.createFile("application/vnd.comicbook+zip", fileName)
                ?: error("cannot create file in chosen folder")
            context.contentResolver.openOutputStream(doc.uri)?.use { out ->
                staged.inputStream().use { it.copyTo(out) }
            } ?: error("cannot open output stream")
            doc.uri
        } else {
            val relative = when (settings.storageLayout) {
                StorageLayout.PER_WORK_FOLDER ->
                    "${Environment.DIRECTORY_DOWNLOADS}/$APP_DOWNLOADS_FOLDER/${StorageLayoutPlanner.sanitize(workTitle)}"
                StorageLayout.SINGLE_COLLECTION ->
                    "${Environment.DIRECTORY_DOWNLOADS}/$APP_DOWNLOADS_FOLDER"
            }
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/vnd.comicbook+zip")
                put(MediaStore.Downloads.RELATIVE_PATH, relative)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            resolver.openOutputStream(uri)?.use { out ->
                staged.inputStream().use { it.copyTo(out) }
            } ?: error("cannot open MediaStore stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(uri, done, null, null)
            uri
        }
    }

    suspend fun deleteDownload(record: DownloadRecord) = withContext(Dispatchers.IO) {
        runCatching {
            val uri = Uri.parse(record.fileUri)
            if (record.fileUri.startsWith("content://")) {
                runCatching { DocumentFile.fromSingleUri(context, uri)?.delete() }
                    .onFailure { context.contentResolver.delete(uri, null, null) }
            }
        }
        store.remove(record)
    }

    /** Move every download to the location implied by [newSettings]
     *  (used after the user picks a new folder in Settings). */
    suspend fun moveAllTo(newSettings: AppSettings): Int = withContext(Dispatchers.IO) {
        var moved = 0
        val updated = mutableListOf<DownloadRecord>()
        for (record in store.state.value.records) {
            val bytes = readRecordBytes(record) ?: continue
            val tmp = File(stagingRoot, "move-${System.nanoTime()}.cbz")
            tmp.parentFile?.mkdirs()
            tmp.writeBytes(bytes)
            val uri = publish(tmp, newSettings, record.fileName, record.workTitle)
            deleteFileOnly(record)
            tmp.delete()
            updated += record.copy(fileUri = uri.toString())
            moved++
        }
        if (updated.isNotEmpty()) {
            val byKey = updated.associateBy { it.workId to it.chapterUrl }
            store.replaceAll(store.state.value.records.map { byKey[it.workId to it.chapterUrl] ?: it })
        }
        moved
    }

    private fun deleteFileOnly(record: DownloadRecord) {
        runCatching {
            val uri = Uri.parse(record.fileUri)
            runCatching { DocumentFile.fromSingleUri(context, uri)?.delete() }
                .onFailure { context.contentResolver.delete(uri, null, null) }
        }
    }

    fun readRecordBytes(record: DownloadRecord): ByteArray? = runCatching {
        context.contentResolver.openInputStream(Uri.parse(record.fileUri))?.use { it.readBytes() }
    }.getOrNull()

    /** Extract a downloaded CBZ to a cache folder and return its page files
     *  (offline reading). */
    suspend fun extractCbzPages(record: DownloadRecord): List<File> = withContext(Dispatchers.IO) {
        val key = Integer.toHexString((record.workId + record.chapterUrl).hashCode())
        val dir = File(context.cacheDir, "reader/$key")
        val marker = File(dir, ".done")
        if (marker.exists()) {
            return@withContext dir.listFiles { f -> f.name != ".done" }?.sortedBy { it.name } ?: emptyList()
        }
        dir.mkdirs()
        val bytes = readRecordBytes(record) ?: return@withContext emptyList()
        val tmp = File(context.cacheDir, "reader-$key.cbz")
        tmp.writeBytes(bytes)
        java.util.zip.ZipFile(tmp).use { zip ->
            zip.entries().asSequence()
                .filter { !it.isDirectory }
                .sortedBy { it.name }
                .forEach { entry ->
                    val out = File(dir, File(entry.name).name)
                    zip.getInputStream(entry).use { input -> out.outputStream().use { input.copyTo(it) } }
                }
        }
        tmp.delete()
        marker.writeText("ok")
        dir.listFiles { f -> f.name != ".done" }?.sortedBy { it.name } ?: emptyList()
    }

    fun deviceTotalBytes(): Long = runCatching {
        val stat = android.os.StatFs(Environment.getDataDirectory().path)
        stat.totalBytes
    }.getOrDefault(0L)
}
