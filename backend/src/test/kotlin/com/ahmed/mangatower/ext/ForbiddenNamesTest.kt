package com.ahmed.mangatower.ext

import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Assertions.fail
import org.junit.jupiter.api.Test
import java.io.File

/**
 * The upstream ecosystem's brand names must never leak into user-facing
 * strings. Checks both app string tables (comments stripped first — a name
 * mentioned in an XML comment is not user-facing).
 */
class ForbiddenNamesTest {

    private val forbidden = listOf("Mihon", "Tachiyomi", "Kotatsu", "Keiyoushi")

    private fun readStrings(relative: String): String {
        val file = File(relative)
        if (!file.isFile) {
            fail<Unit>("Expected app strings file at ${file.absolutePath} (working dir: ${File(".").absolutePath})")
        }
        // Strip XML comments before asserting: only rendered string content counts.
        return file.readText().replace(Regex("<!--.*?-->", RegexOption.DOT_MATCHES_ALL), "")
    }

    @Test
    fun `no forbidden upstream brand names in app strings`() {
        val files = listOf(
            "../app/src/main/res/values/strings.xml",
            "../app/src/main/res/values-ar/strings.xml",
        )
        for (path in files) {
            val content = readStrings(path).lowercase()
            for (name in forbidden) {
                assertTrue(
                    !content.contains(name.lowercase()),
                    "Forbidden name '$name' found in user-facing strings: $path",
                )
            }
        }
    }
}
