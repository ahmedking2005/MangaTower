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

    /**
     * v2.1 stage 3: the source-mode labels are the newest user-facing
     * strings and the ones most at risk of leaking an upstream name —
     * assert each of them exists in BOTH locales and is clean.
     */
    @Test
    fun `source mode labels exist in both locales and carry no forbidden names`() {
        val keys = listOf(
            "source_mode_title", "source_mode_desc", "source_mode_all",
            "source_mode_extended", "source_mode_alternative", "source_mode_app",
            "work_source_outside_mode",
        )
        val files = listOf(
            "../app/src/main/res/values/strings.xml",
            "../app/src/main/res/values-ar/strings.xml",
        )
        for (path in files) {
            val content = readStrings(path)
            for (key in keys) {
                val match = Regex("""<string name="$key">(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
                    .find(content)
                assertTrue(match != null, "Missing string '$key' in $path")
                val value = match!!.groupValues[1].lowercase()
                for (name in forbidden) {
                    assertTrue(
                        !value.contains(name.lowercase()),
                        "Forbidden name '$name' in string '$key' of $path",
                    )
                }
            }
        }
    }
}
