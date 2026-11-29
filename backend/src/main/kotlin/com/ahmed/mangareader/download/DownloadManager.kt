package com.ahmed.mangareader.download

import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.settings.StorageLayout
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.File

enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED }

data class DownloadJob(
    val id: String,
    val workId: String,
    val workTitle: String,
    val chapter: Chapter,
    val state: DownloadState = DownloadState.QUEUED,
    val pagesDone: Int = 0,
    val pagesTotal: Int = 0,
    val attempts: Int = 0,
    val error: String? = null,
    val cbzFile: File? = null,
)

/** Exponential backoff for failed downloads: 2s, 4s, 8s … capped at 60s. */
object RetryPolicy {
    const val MAX_ATTEMPTS = 3
    fun backoffMillis(attempt: Int): Long =
        minOf(60_000L, 2_000L * (1L shl attempt.coerceIn(0, 5)))
    fun shouldRetry(attempts: Int, error: Throwable): Boolean =
        attempts < MAX_ATTEMPTS && error !is CancellationException
}

/** Where a chapter's CBZ lands, honouring the storage-layout setting. */
object StorageLayoutPlanner {
    fun chapterFile(root: File, layout: StorageLayout, workTitle: String, chapterName: String): File {
        val safeWork = sanitize(workTitle)
        val safeChapter = sanitize(chapterName)
        return when (layout) {
            StorageLayout.PER_WORK_FOLDER -> File(File(root, safeWork), "$safeChapter.cbz")
            StorageLayout.SINGLE_COLLECTION -> File(root, "$safeWork - $safeChapter.cbz")
        }
    }
    fun sanitize(name: String) = name.replace(Regex("""[\\/:*?"<>|]"""), "_").trim().ifBlank { "untitled" }
}

/** Downloaded-size accounting for the Settings storage bar. */
object StorageAccounting {
    fun downloadedBytes(root: File): Long =
        if (!root.exists()) 0 else root.walkTopDown().filter { it.isFile && it.extension.equals("cbz", true) }.sumOf { it.length() }

    /** 0..1 fraction of the device storage used by downloads. */
    fun fractionUsed(downloadedBytes: Long, deviceCapacityBytes: Long): Float =
        if (deviceCapacityBytes <= 0) 0f else (downloadedBytes.toDouble() / deviceCapacityBytes).toFloat().coerceIn(0f, 1f)
}

/**
 * Chapter download queue with pause/resume and retry.
 *
 * Page fetching is delegated to a [ChapterPagesProvider] (in the app: the
 * work's source) and packing to [CbzDownloader]. State transitions are
 * explicit and unit-testable; [pause] works by cancelling the in-flight job
 * and keeping its page progress so [resume] continues the queue entry.
 */
class DownloadManager(
    private val pagesProvider: suspend (Chapter) -> List<com.ahmed.mangareader.model.Page>,
    private val downloader: CbzDownloader,
    private val downloadsRoot: File,
    private val layout: StorageLayout = StorageLayout.PER_WORK_FOLDER,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    private val jobs = LinkedHashMap<String, DownloadJob>()
    private val pausedIds = mutableSetOf<String>()
    private var seq = 0

    fun enqueue(workId: String, workTitle: String, chapter: Chapter): DownloadJob {
        val job = DownloadJob(id = "dl-${++seq}", workId = workId, workTitle = workTitle, chapter = chapter)
        jobs[job.id] = job
        return job
    }

    fun job(id: String): DownloadJob? = jobs[id]
    fun allJobs(): List<DownloadJob> = jobs.values.toList()
    fun jobsForWork(workId: String) = jobs.values.filter { it.workId == workId }

    fun pause(id: String) {
        val j = jobs[id] ?: return
        if (j.state == DownloadState.QUEUED || j.state == DownloadState.DOWNLOADING) {
            pausedIds += id
            jobs[id] = j.copy(state = DownloadState.PAUSED)
        }
    }

    fun resume(id: String) {
        val j = jobs[id] ?: return
        if (j.state == DownloadState.PAUSED || j.state == DownloadState.FAILED) {
            pausedIds -= id
            jobs[id] = j.copy(state = DownloadState.QUEUED, error = null)
        }
    }

    /** Process the queue sequentially (gentle on sources). Returns when the
     *  queue drains or only paused jobs remain. */
    suspend fun runQueue() {
        while (true) {
            val next = jobs.values.firstOrNull { it.state == DownloadState.QUEUED } ?: return
            runJob(next.id)
        }
    }

    suspend fun runJob(id: String) {
        var job = jobs[id] ?: return
        if (job.state == DownloadState.PAUSED) return
        job = job.copy(state = DownloadState.DOWNLOADING)
        jobs[id] = job
        var attempt = job.attempts
        while (true) {
            try {
                val pages = pagesProvider(job.chapter)
                val target = StorageLayoutPlanner.chapterFile(downloadsRoot, layout, job.workTitle, job.chapter.name)
                val cbz = downloader.downloadChapter(pages, target.parentFile!!, target.name) { p ->
                    jobs[id]?.let { jobs[id] = it.copy(pagesDone = p.pagesDone, pagesTotal = p.pagesTotal) }
                }
                jobs[id] = (jobs[id] ?: job).copy(
                    state = DownloadState.COMPLETED, cbzFile = cbz,
                    pagesDone = pages.size, pagesTotal = pages.size, attempts = attempt, error = null,
                )
                return
            } catch (e: CancellationException) {
                jobs[id] = (jobs[id] ?: job).copy(state = DownloadState.PAUSED, attempts = attempt)
                return
            } catch (e: Exception) {
                attempt++
                if (id in pausedIds) {
                    jobs[id] = (jobs[id] ?: job).copy(state = DownloadState.PAUSED, attempts = attempt)
                    return
                }
                if (!RetryPolicy.shouldRetry(attempt, e)) {
                    jobs[id] = (jobs[id] ?: job).copy(
                        state = DownloadState.FAILED, attempts = attempt,
                        error = "${e.javaClass.simpleName}: ${e.message}",
                    )
                    return
                }
                jobs[id] = (jobs[id] ?: job).copy(attempts = attempt)
                sleeper(RetryPolicy.backoffMillis(attempt))
            }
        }
    }

    fun downloadedBytes(): Long = StorageAccounting.downloadedBytes(downloadsRoot)
}
