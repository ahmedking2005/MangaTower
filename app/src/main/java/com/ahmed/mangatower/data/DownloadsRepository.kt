package com.ahmed.mangatower.data

import android.content.ContentValues
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.documentfile.provider.DocumentFile
import com.ahmed.mangatower.download.CbzDownloader
import com.ahmed.mangatower.download.DownloadManager
import com.ahmed.mangatower.download.DownloadState
import com.ahmed.mangatower.download.StorageLayoutPlanner
import com.ahmed.mangatower.model.Chapter
import com.ahmed.mangatower.model.Page
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.settings.StorageLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** App-name folder inside Downloads. Ahmed's final name decision
 *  (2026-11-30): «مانجا تاور» / Manga Tower. */
const val APP_DOWNLOADS_FOLDER = "MangaTower"

/** Folder names used by earlier releases — kept only for the one-time
 *  migration below: v1.1.0 («مانجتي») published into "Mangaty" and
 *  v1.0.0 into "MangaReader". */
val LEGACY_APP_DOWNLOADS_FOLDERS = listOf("Mangaty", "MangaReader")

/** One chapter in the shared download queue (v1.1). */
enum class QueueState { QUEUED, DOWNLOADING, PAUSED, WAITING_NETWORK, COMPLETED, FAILED }

data class QueueItem(
    val id: String,
    val workId: String,
    val workTitle: String,
    val thumbnailUrl: String?,
    val sourceId: String,
    val chapter: Chapter,
    val state: QueueState = QueueState.QUEUED,
    val pagesDone: Int = 0,
    val pagesTotal: Int = 0,
    val error: String? = null,
)

/**
 * Downloads chapters as CBZ through the backend DownloadManager/CbzDownloader
 * (staging in the app cache), then publishes the finished CBZ to the user's
 * chosen location: the public Downloads/<APP_DOWNLOADS_FOLDER> folder via
 * MediaStore (default) or a user-picked SAF tree. Records live in
 * [DownloadsStore]; the Home page is driven by them.
 *
 * v1.1: all downloads (single chapter, download-all, download-unread) go
 * through ONE sequential queue exposed as [queue], with pause-all /
 * resume-all and an optional Wi-Fi-only gate.
 */
class DownloadsRepository(
    private val context: Context,
    private val store: DownloadsStore,
    private val pagesProvider: suspend (sourceId: String, Chapter) -> List<Page>,
    private val fetchBytes: suspend (url: String, referer: String?) -> ByteArray,
) {
    private val stagingRoot = File(context.cacheDir, "cbz-staging")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _queue = MutableStateFlow<List<QueueItem>>(emptyList())
    val queue: StateFlow<List<QueueItem>> = _queue.asStateFlow()

    private var processor: Job? = null
    private var currentItemId: String? = null
    private var lastSettings: AppSettings? = null
    private var seq = 0

    /**
     * One-time rename migration: v1.0.0 published CBZ files into
     * Downloads/MangaReader and v1.1.0 into Downloads/Mangaty; the app
     * now uses Downloads/MangaTower. Every MediaStore entry the app owns
     * under either legacy folder gets its RELATIVE_PATH rewritten in
     * place — the file moves, its content URI (what download records
     * point at) stays valid, nothing is lost.
     * Idempotent: after the move no rows match a legacy prefix.
     */
    suspend fun migrateLegacyDownloadsFolder() {
        withContext(Dispatchers.IO) {
            for (legacyFolder in LEGACY_APP_DOWNLOADS_FOLDERS) {
                runCatching {
                val resolver = context.contentResolver
                val legacyPrefix = "${Environment.DIRECTORY_DOWNLOADS}/$legacyFolder"
                val newPrefix = "${Environment.DIRECTORY_DOWNLOADS}/$APP_DOWNLOADS_FOLDER"
                val updates = mutableListOf<Pair<Uri, String>>()
                resolver.query(
                    MediaStore.Downloads.EXTERNAL_CONTENT_URI,
                    arrayOf(MediaStore.Downloads._ID, MediaStore.Downloads.RELATIVE_PATH),
                    "${MediaStore.Downloads.RELATIVE_PATH} LIKE ?",
                    arrayOf("$legacyPrefix%"),
                    null,
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads._ID)
                    val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Downloads.RELATIVE_PATH)
                    while (cursor.moveToNext()) {
                        val oldPath = cursor.getString(pathCol) ?: continue
                        val newPath = newPrefix + oldPath.removePrefix(legacyPrefix)
                        val uri = android.content.ContentUris.withAppendedId(
                            MediaStore.Downloads.EXTERNAL_CONTENT_URI, cursor.getLong(idCol),
                        )
                        updates += uri to newPath
                    }
                }
                for ((uri, newPath) in updates) {
                    runCatching {
                        resolver.update(uri, ContentValues().apply {
                            put(MediaStore.Downloads.RELATIVE_PATH, newPath)
                        }, null, null)
                    }
                }
                }
            }
        }
    }

    init {
        // When a suitable network appears, a Wi-Fi-waiting queue resumes itself.
        runCatching {
            val cm = context.getSystemService(ConnectivityManager::class.java)
            val request = NetworkRequest.Builder()
                .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                .build()
            cm?.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (_queue.value.any { it.state == QueueState.WAITING_NETWORK }) kick()
                }
            })
        }
    }

    // ------------------------------------------------------------ queue API

    /**
     * Add chapters to the queue. Chapters already downloaded or already in
     * the queue are skipped. Returns how many were actually added.
     */
    fun enqueue(
        settings: AppSettings,
        workId: String,
        workTitle: String,
        thumbnailUrl: String?,
        sourceId: String,
        chapters: List<Chapter>,
    ): Int {
        lastSettings = settings
        val downloaded = store.state.value.records
            .filter { it.workId == workId }
            .map { it.chapterUrl }
            .toSet()
        val inQueue = _queue.value
            .filter { it.state != QueueState.FAILED }
            .map { it.workId to it.chapter.url }
            .toSet()
        val fresh = chapters.filter { ch ->
            ch.url !in downloaded && (workId to ch.url) !in inQueue
        }
        if (fresh.isEmpty()) return 0
        _queue.value = _queue.value + fresh.map { ch ->
            QueueItem(
                id = "q-${++seq}",
                workId = workId, workTitle = workTitle, thumbnailUrl = thumbnailUrl,
                sourceId = sourceId, chapter = ch,
            )
        }
        kick()
        return fresh.size
    }

    fun queueItemFor(workId: String, chapterUrl: String): QueueItem? =
        _queue.value.firstOrNull { it.workId == workId && it.chapter.url == chapterUrl }

    fun pauseAll() {
        processor?.cancel()
        processor = null
        currentItemId = null
        _queue.value = _queue.value.map { item ->
            when (item.state) {
                QueueState.QUEUED, QueueState.DOWNLOADING,
                QueueState.WAITING_NETWORK -> item.copy(state = QueueState.PAUSED)
                else -> item
            }
        }
    }

    fun resumeAll() {
        _queue.value = _queue.value.map { item ->
            when (item.state) {
                QueueState.PAUSED, QueueState.FAILED, QueueState.WAITING_NETWORK ->
                    item.copy(state = QueueState.QUEUED, error = null)
                else -> item
            }
        }
        kick()
    }

    /** Pause or resume one queued chapter (used by the Chapters screen). */
    fun togglePauseItem(id: String) {
        val item = _queue.value.firstOrNull { it.id == id } ?: return
        when (item.state) {
            QueueState.QUEUED, QueueState.WAITING_NETWORK -> updateItem(id) { it.copy(state = QueueState.PAUSED) }
            QueueState.DOWNLOADING -> {
                updateItem(id) { it.copy(state = QueueState.PAUSED) }
                if (currentItemId == id) {
                    processor?.cancel()
                    processor = null
                    currentItemId = null
                    kick()
                }
            }
            QueueState.PAUSED, QueueState.FAILED -> {
                updateItem(id) { it.copy(state = QueueState.QUEUED, error = null) }
                kick()
            }
            QueueState.COMPLETED -> Unit
        }
    }

    fun dismissItem(id: String) {
        if (currentItemId == id) {
            processor?.cancel()
            processor = null
            currentItemId = null
        }
        _queue.value = _queue.value.filterNot { it.id == id }
        kick()
    }

    // ------------------------------------------------------------ processor

    private fun kick() {
        if (processor?.isActive == true) return
        val settings = lastSettings ?: return
        processor = scope.launch { processQueue(settings) }
    }

    private suspend fun processQueue(settings: AppSettings) {
        while (true) {
            val next = _queue.value.firstOrNull { it.state == QueueState.QUEUED } ?: return
            if (settings.wifiOnlyDownloads && !isOnWifiOrUnmetered()) {
                updateItem(next.id) { it.copy(state = QueueState.WAITING_NETWORK) }
                return
            }
            currentItemId = next.id
            updateItem(next.id) { it.copy(state = QueueState.DOWNLOADING, error = null) }
            try {
                val record = downloadAndPublish(settings, next) { done, total ->
                    updateItem(next.id) { it.copy(pagesDone = done, pagesTotal = total) }
                }
                store.upsert(record)
                _queue.value = _queue.value.filterNot { it.id == next.id }
            } catch (e: CancellationException) {
                // pauseAll / per-item pause: state was already set to PAUSED.
                val current = _queue.value.firstOrNull { it.id == next.id }
                if (current != null && current.state == QueueState.DOWNLOADING) {
                    updateItem(next.id) { it.copy(state = QueueState.PAUSED) }
                }
                currentItemId = null
                return
            } catch (e: Exception) {
                updateItem(next.id) {
                    // Fixed token, never the raw exception text (v1.2.1).
                    it.copy(state = QueueState.FAILED, error = "download failed")
                }
            }
            currentItemId = null
        }
    }

    private fun updateItem(id: String, transform: (QueueItem) -> QueueItem) {
        _queue.value = _queue.value.map { if (it.id == id) transform(it) else it }
    }

    private fun isOnWifiOrUnmetered(): Boolean = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return true
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_METERED)
    }.getOrDefault(true)

    /** Download one chapter's CBZ into staging and publish it. */
    private suspend fun downloadAndPublish(
        settings: AppSettings,
        item: QueueItem,
        onProgress: (done: Int, total: Int) -> Unit,
    ): DownloadRecord {
        val manager = DownloadManager(
            pagesProvider = { chapter -> pagesProvider(item.sourceId, chapter) },
            downloader = CbzDownloader(fetchBytes),
            downloadsRoot = stagingRoot,
            layout = settings.storageLayout,
        )
        val job = manager.enqueue(item.workId, item.workTitle, item.chapter)
        val runner = scope.async { manager.runJob(job.id) }
        try {
            while (!runner.isCompleted) {
                manager.job(job.id)?.let { j -> onProgress(j.pagesDone, j.pagesTotal) }
                kotlinx.coroutines.delay(200)
            }
            runner.await()
        } catch (e: CancellationException) {
            runner.cancel()
            throw e
        }
        val finished = manager.job(job.id) ?: error("download job vanished")
        if (finished.state != DownloadState.COMPLETED || finished.cbzFile == null) {
            throw IllegalStateException(finished.error ?: "download failed")
        }
        val staged = finished.cbzFile!!
        val targetName = publishedFileName(settings.storageLayout, item.workTitle, item.chapter.name)
        val uri = publish(staged, settings, targetName, item.workTitle)
        val record = DownloadRecord(
            workId = item.workId,
            workTitle = item.workTitle,
            thumbnailUrl = item.thumbnailUrl,
            sourceId = item.sourceId,
            chapterUrl = item.chapter.url,
            chapterName = item.chapter.name,
            fileUri = uri.toString(),
            fileName = targetName,
            sizeBytes = staged.length(),
            pageCount = finished.pagesTotal,
            downloadedAtMillis = System.currentTimeMillis(),
        )
        staged.delete()
        return record
    }

    // ------------------------------------------------------------ single-shot API (compat)

    /** Download one chapter now (via the queue) and return its record. */
    suspend fun downloadChapter(
        settings: AppSettings,
        workId: String,
        workTitle: String,
        thumbnailUrl: String?,
        sourceId: String,
        chapter: Chapter,
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): DownloadRecord {
        store.recordFor(workId, chapter.url)?.let { return it }
        enqueue(settings, workId, workTitle, thumbnailUrl, sourceId, listOf(chapter))
        // Wait until the record lands or the item fails.
        while (true) {
            store.recordFor(workId, chapter.url)?.let { return it }
            val item = queueItemFor(workId, chapter.url)
            if (item != null) {
                onProgress(item.pagesDone, item.pagesTotal)
                if (item.state == QueueState.FAILED) {
                    throw IllegalStateException(item.error ?: "download failed")
                }
            }
            kotlinx.coroutines.delay(200)
        }
    }

    // ------------------------------------------------------------ publishing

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

    /** Free space actually available to the app on the device (v1.4.0 —
     *  the storage bar states this number explicitly). */
    fun deviceAvailableBytes(): Long = runCatching {
        val stat = android.os.StatFs(Environment.getDataDirectory().path)
        stat.availableBytes
    }.getOrDefault(0L)

    /**
     * Publish a locally imported CBZ (v1.4.0 import) into the downloads
     * location exactly like a downloaded chapter, and record it. The
     * staged file is consumed (deleted) on success. Source id "local".
     */
    suspend fun publishImportedCbz(
        settings: AppSettings,
        workId: String,
        workTitle: String,
        thumbnailUrl: String?,
        chapterUrl: String,
        chapterName: String,
        stagedFile: File,
        pageCount: Int,
    ): DownloadRecord = withContext(Dispatchers.IO) {
        val targetName = publishedFileName(settings.storageLayout, workTitle, chapterName)
        val uri = publish(stagedFile, settings, targetName, workTitle)
        val record = DownloadRecord(
            workId = workId,
            workTitle = workTitle,
            thumbnailUrl = thumbnailUrl,
            sourceId = "local",
            chapterUrl = chapterUrl,
            chapterName = chapterName,
            fileUri = uri.toString(),
            fileName = targetName,
            sizeBytes = stagedFile.length(),
            pageCount = pageCount,
            downloadedAtMillis = System.currentTimeMillis(),
        )
        stagedFile.delete()
        store.upsert(record)
        record
    }
}
