package com.ahmed.mangatower.library

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** v1.3.0: cover-save naming and type detection (pure logic behind the
 *  cover viewer's save button). */
class CoverImageSupportTest {

    private val jpeg = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(),
        0, 0, 0, 0, 0, 0, 0, 0,
    )
    private val png = byteArrayOf(
        0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A,
        0, 0, 0, 0,
    )
    private val webp = "RIFF".toByteArray() + ByteArray(4) + "WEBP".toByteArray()
    private val gif = "GIF89a".toByteArray() + ByteArray(6)

    @Test
    fun `magic bytes win over the url extension`() {
        assertEquals("image/png", CoverImageSupport.mimeTypeFor(png, "https://cdn/x/cover.jpg"))
        assertEquals("image/jpeg", CoverImageSupport.mimeTypeFor(jpeg, "https://cdn/x/cover.png"))
        assertEquals("image/webp", CoverImageSupport.mimeTypeFor(webp, null))
        assertEquals("image/gif", CoverImageSupport.mimeTypeFor(gif, null))
    }

    @Test
    fun `falls back to the url extension ignoring query and fragment`() {
        assertEquals("image/webp", CoverImageSupport.mimeTypeFor(null, "https://cdn/a/b.WEBP?v=3"))
        assertEquals("image/jpeg", CoverImageSupport.mimeTypeFor(ByteArray(3), "https://cdn/a/b.jpeg#x"))
        assertNull(CoverImageSupport.mimeTypeFor(null, "https://cdn/a/b"))
        assertNull(CoverImageSupport.mimeTypeFor(null, null))
        assertNull(CoverImageSupport.mimeTypeFor(null, "https://cdn/a/b.bmp"))
    }

    @Test
    fun `file names are sanitised and carry the right extension`() {
        assertEquals(
            "Solo Leveling-cover.png",
            CoverImageSupport.fileNameFor("Solo Leveling", "image/png"),
        )
        assertEquals(
            "A-B- C-cover.jpg",
            CoverImageSupport.fileNameFor("A/B: C?", "image/jpeg"),
        )
        assertEquals("cover-cover.webp", CoverImageSupport.fileNameFor("   ", "image/webp"))
        assertEquals("x-cover.jpg", CoverImageSupport.fileNameFor("x", null))
        assertEquals("x-cover.jpg", CoverImageSupport.fileNameFor("x", "image/unknown"))
    }

    @Test
    fun `long titles are capped`() {
        val name = CoverImageSupport.fileNameFor("a".repeat(200), "image/png")
        assertTrue(name.length <= 60 + "-cover.png".length)
        assertTrue(name.endsWith("-cover.png"))
    }
}
