package com.ahmed.mangareader.download

import com.ahmed.mangareader.model.Page
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.util.zip.ZipFile

class CbzDownloaderTest {

    // Minimal valid JPEG header bytes (magic bytes are what the packer checks).
    private fun fakeJpeg(seed: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), seed.toByte()) + ByteArray(64) { it.toByte() }
    private fun fakePng(seed: Int) = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), seed.toByte()) + ByteArray(64) { it.toByte() }

    @Test
    fun `pages are packed into a cbz in order with sequential names`(@TempDir dir: File) = runTest {
        val pages = listOf(
            Page(0, "https://img.example/2.png"),
            Page(1, "https://img.example/1.jpg"),
            Page(2, "https://img.example/3.jpg"),
        )
        val downloader = CbzDownloader { url, _ ->
            when {
                url.endsWith(".png") -> fakePng(7)
                url.endsWith("1.jpg") -> fakeJpeg(1)
                else -> fakeJpeg(3)
            }
        }
        var lastProgress: DownloadProgress? = null
        val cbz = downloader.downloadChapter(pages, dir, "Test Chapter 1") { lastProgress = it }

        assertTrue(cbz.exists())
        assertEquals("Test Chapter 1.cbz", cbz.name)
        assertEquals(3, lastProgress?.pagesDone)
        ZipFile(cbz).use { zip ->
            val names = zip.entries().toList().map { it.name }
            assertEquals(listOf("001.png", "002.jpg", "003.jpg"), names)
        }
    }

    @Test
    fun `unsafe characters in the file name are sanitised`(@TempDir dir: File) = runTest {
        val downloader = CbzDownloader { _, _ -> fakeJpeg(1) }
        val cbz = downloader.downloadChapter(listOf(Page(0, "https://img.example/a.jpg")), dir, "a/b:c*1")
        assertEquals("a_b_c_1.cbz", cbz.name)
    }
}
