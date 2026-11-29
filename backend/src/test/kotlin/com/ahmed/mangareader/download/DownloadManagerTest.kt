package com.ahmed.mangareader.download

import com.ahmed.mangareader.model.Chapter
import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.settings.StorageLayout
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

class DownloadManagerTest {
    private fun fakeJpeg(seed: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), seed.toByte()) + ByteArray(32)
    private val chapter = Chapter("https://s.example/c/1", "Chapter 1", 1f)

    private fun manager(dir: File, provider: suspend (Chapter) -> List<Page>, layout: StorageLayout = StorageLayout.PER_WORK_FOLDER): DownloadManager {
        val downloader = CbzDownloader { url, _ -> fakeJpeg(url.length) }
        return DownloadManager(provider, downloader, dir, layout, sleeper = { })
    }

    @Test
    fun `job completes and lands in a per-work folder`(@TempDir dir: File) = runTest {
        val m = manager(dir, { listOf(Page(0, "https://img.example/1.jpg"), Page(1, "https://img.example/2.jpg")) })
        val job = m.enqueue("w:x", "Work X", chapter)
        m.runQueue()
        val done = m.job(job.id)!!
        assertEquals(DownloadState.COMPLETED, done.state)
        assertTrue(done.cbzFile!!.exists())
        assertEquals("Work X", done.cbzFile!!.parentFile.name)
        assertTrue(m.downloadedBytes() > 0)
    }

    @Test
    fun `single collection layout puts the cbz in the root with a combined name`(@TempDir dir: File) = runTest {
        val m = manager(dir, { listOf(Page(0, "https://img.example/1.jpg")) }, StorageLayout.SINGLE_COLLECTION)
        val job = m.enqueue("w:x", "Work X", chapter)
        m.runQueue()
        assertEquals("Work X - Chapter 1.cbz", m.job(job.id)!!.cbzFile!!.name)
        assertEquals(dir.canonicalPath, m.job(job.id)!!.cbzFile!!.parentFile.canonicalPath)
    }

    @Test
    fun `failing provider is retried then succeeds`(@TempDir dir: File) = runTest {
        val calls = AtomicInteger(0)
        val m = manager(dir, {
            if (calls.incrementAndGet() < 3) throw java.io.IOException("flaky")
            listOf(Page(0, "https://img.example/1.jpg"))
        })
        val job = m.enqueue("w:x", "Work X", chapter)
        m.runQueue()
        assertEquals(DownloadState.COMPLETED, m.job(job.id)!!.state)
        assertEquals(3, calls.get())
    }

    @Test
    fun `persistent failure ends FAILED after max attempts`(@TempDir dir: File) = runTest {
        val m = manager(dir, { throw java.io.IOException("down") })
        val job = m.enqueue("w:x", "Work X", chapter)
        m.runQueue()
        val done = m.job(job.id)!!
        assertEquals(DownloadState.FAILED, done.state)
        assertEquals(RetryPolicy.MAX_ATTEMPTS, done.attempts)
        assertTrue(done.error!!.contains("IOException"))
    }

    @Test
    fun `paused job is skipped by the queue and resumes later`(@TempDir dir: File) = runTest {
        val m = manager(dir, { listOf(Page(0, "https://img.example/1.jpg")) })
        val job = m.enqueue("w:x", "Work X", chapter)
        m.pause(job.id)
        m.runQueue()
        assertEquals(DownloadState.PAUSED, m.job(job.id)!!.state)
        m.resume(job.id)
        m.runQueue()
        assertEquals(DownloadState.COMPLETED, m.job(job.id)!!.state)
    }

    @Test
    fun `storage accounting fraction is clamped`() {
        assertEquals(0.5f, StorageAccounting.fractionUsed(500, 1000))
        assertEquals(1f, StorageAccounting.fractionUsed(5000, 1000))
        assertEquals(0f, StorageAccounting.fractionUsed(10, 0))
    }
}
