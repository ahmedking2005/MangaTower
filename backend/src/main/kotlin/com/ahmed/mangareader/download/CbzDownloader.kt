package com.ahmed.mangareader.download

import com.ahmed.mangareader.model.Page
import com.ahmed.mangareader.net.MangaHttpClient
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class DownloadProgress(
    val pagesDone: Int,
    val pagesTotal: Int,
    val cbzFile: File,
) {
    val fraction: Float get() = if (pagesTotal == 0) 0f else pagesDone.toFloat() / pagesTotal
}

/**
 * Downloads a chapter's pages and packs them into a single CBZ file
 * (a zip of sequentially named images: 001.jpg, 002.png, …) inside
 * [targetDir] — the app points this at `Downloads/<app name>/<work>/`.
 *
 * The byte fetcher is injectable so the packing logic is unit-testable
 * without network.
 */
class CbzDownloader(
    private val fetchBytes: suspend (url: String, referer: String?) -> ByteArray,
) {
    constructor(http: MangaHttpClient) : this({ url, referer -> http.getBytes(url, referer) })

    suspend fun downloadChapter(
        pages: List<Page>,
        targetDir: File,
        fileName: String,
        onProgress: (DownloadProgress) -> Unit = {},
    ): File {
        require(pages.isNotEmpty()) { "No pages to download" }
        targetDir.mkdirs()
        val safeName = fileName.replace(Regex("""[\\/:*?"<>|]"""), "_").trim()
        val out = File(targetDir, if (safeName.endsWith(".cbz", true)) safeName else "$safeName.cbz")
        val tmp = File(targetDir, out.name + ".part")
        try {
            ZipOutputStream(tmp.outputStream().buffered()).use { zip ->
                pages.sortedBy { it.index }.forEachIndexed { i, page ->
                    val bytes = fetchBytes(page.imageUrl, page.headers["Referer"])
                    val ext = extensionOf(page.imageUrl, bytes)
                    val entryName = "%03d.%s".format(i + 1, ext)
                    zip.putNextEntry(ZipEntry(entryName))
                    zip.write(bytes)
                    zip.closeEntry()
                    onProgress(DownloadProgress(i + 1, pages.size, out))
                }
            }
            if (out.exists()) out.delete()
            check(tmp.renameTo(out)) { "Could not move $tmp to $out" }
            return out
        } catch (e: Exception) {
            tmp.delete()
            throw e
        }
    }

    private fun extensionOf(url: String, bytes: ByteArray): String {
        // Trust magic bytes over the URL suffix.
        if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) return "jpg"
        if (bytes.size >= 4 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) return "png"
        if (bytes.size >= 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte()) return "gif"
        if (bytes.size >= 12 && bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()) return "webp"
        val fromUrl = url.substringBefore('?').substringAfterLast('.', "").lowercase()
        return fromUrl.takeIf { it in setOf("jpg", "jpeg", "png", "webp", "gif") } ?: "jpg"
    }
}
