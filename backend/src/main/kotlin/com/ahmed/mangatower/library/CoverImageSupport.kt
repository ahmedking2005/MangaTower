package com.ahmed.mangatower.library

/**
 * Pure helpers for the cover viewer's "save cover to gallery" action
 * (v1.3.0): where the file lands, what it is called, and what image type
 * the bytes actually are. The Android MediaStore write itself lives in the
 * app layer; everything decidable without Android is decided here so it is
 * unit-testable.
 */
object CoverImageSupport {

    /** MediaStore relative path of the gallery folder covers are saved to.
     *  minSdk 29 = scoped storage, so no permission is needed. */
    const val GALLERY_RELATIVE_PATH = "Pictures/MangaTower"

    /**
     * The image's MIME type: magic bytes win (a CDN may serve a WebP from a
     * ".jpg" URL), then the URL's extension. Null when neither identifies
     * the bytes as a known image type.
     */
    fun mimeTypeFor(bytes: ByteArray?, url: String?): String? {
        sniffMime(bytes)?.let { return it }
        val ext = url
            ?.substringBefore('?')
            ?.substringBefore('#')
            ?.substringAfterLast('/', "")
            ?.substringAfterLast('.', "")
            ?.lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "avif" -> "image/avif"
            else -> null
        }
    }

    private fun sniffMime(bytes: ByteArray?): String? {
        if (bytes == null || bytes.size < 12) return null
        fun at(offset: Int, vararg values: Int): Boolean =
            values.indices.all { bytes[offset + it] == values[it].toByte() }
        return when {
            at(0, 0xFF, 0xD8, 0xFF) -> "image/jpeg"
            at(0, 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A) -> "image/png"
            at(0, 0x47, 0x49, 0x46, 0x38) -> "image/gif" // "GIF8"
            at(0, 0x52, 0x49, 0x46, 0x46) && at(8, 0x57, 0x45, 0x42, 0x50) -> "image/webp" // RIFF....WEBP
            at(4, 0x66, 0x74, 0x79, 0x70) && // "ftyp"
                (at(8, 0x61, 0x76, 0x69, 0x66) || at(8, 0x61, 0x76, 0x69, 0x73)) -> "image/avif" // avif/avis
            else -> null
        }
    }

    /** File extension (no dot) for a MIME type; unknown types save as jpg. */
    fun extensionForMime(mime: String?): String = when (mime) {
        "image/png" -> "png"
        "image/webp" -> "webp"
        "image/gif" -> "gif"
        "image/avif" -> "avif"
        else -> "jpg"
    }

    /** Gallery display name: sanitised work title + "-cover" + extension. */
    fun fileNameFor(title: String, mime: String?): String =
        "${sanitizeTitle(title)}-cover.${extensionForMime(mime)}"

    /**
     * Make a work title safe as a file name: path separators and other
     * filesystem-hostile characters become '-', whitespace collapses, and
     * the result is capped so the full name stays well within limits.
     */
    fun sanitizeTitle(title: String): String {
        val cleaned = title
            .map { ch -> if (ch in "\\/:*?\"<>|" || ch.code < 0x20) '-' else ch }
            .joinToString("")
            .replace(Regex("\\s+"), " ")
            .trim()
            .trim('-')
            .trim()
        return cleaned.take(60).trim().ifBlank { "cover" }
    }
}
