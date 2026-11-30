package com.ahmed.mangatower.data

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.provider.MediaStore
import coil3.BitmapImage
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import com.ahmed.mangatower.library.CoverImageSupport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

/**
 * Saves a work's cover into the device gallery (v1.3.0):
 * Pictures/MangaTower via MediaStore — minSdk 29 is scoped storage, so no
 * permission is needed.
 *
 * Byte source, in order:
 * 1. the original file fetched from its URL through the app's HTTP client
 *    (highest available quality);
 * 2. whatever Coil already holds for that URL (memory/disk cache) — this
 *    is what makes saving work offline for a downloaded work whose cover
 *    was loaded before.
 *
 * Naming and type detection are the backend's [CoverImageSupport] (unit
 * tested); this class is only the Android plumbing.
 */
class CoverSaver(
    private val context: Context,
    private val fetchBytes: suspend (url: String, referer: String?) -> ByteArray,
) {
    /** True when the cover landed in the gallery. */
    suspend fun saveToGallery(title: String, imageUrl: String?, referer: String?): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val bytes = loadBytes(imageUrl, referer) ?: return@runCatching false
                val mime = CoverImageSupport.mimeTypeFor(bytes, imageUrl) ?: "image/jpeg"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, CoverImageSupport.fileNameFor(title, mime))
                    put(MediaStore.Images.Media.MIME_TYPE, mime)
                    put(MediaStore.Images.Media.RELATIVE_PATH, CoverImageSupport.GALLERY_RELATIVE_PATH)
                    put(MediaStore.Images.Media.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@runCatching false
                val written = runCatching {
                    resolver.openOutputStream(uri)?.use { it.write(bytes) } != null
                }.getOrDefault(false)
                if (!written) {
                    runCatching { resolver.delete(uri, null, null) }
                    return@runCatching false
                }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
                true
            }.getOrDefault(false)
        }

    private suspend fun loadBytes(imageUrl: String?, referer: String?): ByteArray? {
        if (imageUrl.isNullOrBlank()) return null
        runCatching { fetchBytes(imageUrl, referer) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
            ?.let { return it }
        // Offline fallback: re-encode the bitmap Coil already has cached.
        return runCatching {
            val loader = SingletonImageLoader.get(context)
            val request = ImageRequest.Builder(context)
                .data(imageUrl)
                .allowHardware(false)
                .build()
            val bitmap = ((loader.execute(request) as? SuccessResult)?.image as? BitmapImage)?.bitmap
                ?: return@runCatching null
            ByteArrayOutputStream().also { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }.toByteArray().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }
}
