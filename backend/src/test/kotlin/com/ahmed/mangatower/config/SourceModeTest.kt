package com.ahmed.mangatower.config

import com.ahmed.mangatower.settings.AppSettings
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * v2.1 stage 3: the source-mode system. Three sets (APP / ALTERNATIVE /
 * EXTENDED), four modes (ALL default + one per set). Filtering applies
 * to browsing surfaces only; pins and library state are keyed by work
 * and must be untouched by mode changes.
 */
class SourceModeTest {

    @Test
    fun `ALL mode includes every library`() {
        for (lib in SourceLibrary.entries) {
            assertTrue(SourceMode.ALL.includes(lib), "ALL must include $lib")
        }
    }

    @Test
    fun `single-set modes include exactly their own library`() {
        assertTrue(SourceMode.EXTENDED.includes(SourceLibrary.EXTENDED))
        assertFalse(SourceMode.EXTENDED.includes(SourceLibrary.APP))
        assertFalse(SourceMode.EXTENDED.includes(SourceLibrary.ALTERNATIVE))

        assertTrue(SourceMode.ALTERNATIVE.includes(SourceLibrary.ALTERNATIVE))
        assertFalse(SourceMode.ALTERNATIVE.includes(SourceLibrary.APP))
        assertFalse(SourceMode.ALTERNATIVE.includes(SourceLibrary.EXTENDED))

        assertTrue(SourceMode.APP.includes(SourceLibrary.APP))
        assertFalse(SourceMode.APP.includes(SourceLibrary.ALTERNATIVE))
        assertFalse(SourceMode.APP.includes(SourceLibrary.EXTENDED))
    }

    @Test
    fun `filter keeps only visible items and preserves order`() {
        val items = listOf("a1", "x1", "b1", "a2", "x2")
        val libs = mapOf(
            "a1" to SourceLibrary.APP, "a2" to SourceLibrary.APP,
            "x1" to SourceLibrary.EXTENDED, "x2" to SourceLibrary.EXTENDED,
            "b1" to SourceLibrary.ALTERNATIVE,
        )
        assertEquals(items, SourceModeFilter.filter(items, SourceMode.ALL) { libs.getValue(it) })
        assertEquals(listOf("a1", "a2"), SourceModeFilter.filter(items, SourceMode.APP) { libs.getValue(it) })
        assertEquals(listOf("x1", "x2"), SourceModeFilter.filter(items, SourceMode.EXTENDED) { libs.getValue(it) })
        assertEquals(listOf("b1"), SourceModeFilter.filter(items, SourceMode.ALTERNATIVE) { libs.getValue(it) })
    }

    @Test
    fun `base copy notice shows exactly when its library is outside the mode`() {
        assertFalse(SourceModeFilter.baseCopyOutsideMode(SourceMode.ALL, SourceLibrary.EXTENDED))
        assertFalse(SourceModeFilter.baseCopyOutsideMode(SourceMode.APP, SourceLibrary.APP))
        assertTrue(SourceModeFilter.baseCopyOutsideMode(SourceMode.APP, SourceLibrary.EXTENDED))
        assertTrue(SourceModeFilter.baseCopyOutsideMode(SourceMode.EXTENDED, SourceLibrary.ALTERNATIVE))
        assertTrue(SourceModeFilter.baseCopyOutsideMode(SourceMode.ALTERNATIVE, SourceLibrary.APP))
    }

    @Test
    fun `default mode is ALL so existing installs see everything`() {
        assertEquals(SourceMode.ALL, AppSettings().sourceMode)
    }

    @Test
    fun `changing the mode never touches pins or the global preference`() {
        val base = AppSettings(
            perWorkSourceOverride = mapOf("work-1" to "ext-123", "work-2" to "azora"),
            perWorkSourcePinnedAt = mapOf("work-1" to 42L),
            preferredSourceId = "mangalek",
        )
        for (mode in SourceMode.entries) {
            val changed = base.copy(sourceMode = mode)
            assertEquals(base.perWorkSourceOverride, changed.perWorkSourceOverride)
            assertEquals(base.perWorkSourcePinnedAt, changed.perWorkSourcePinnedAt)
            assertEquals(base.preferredSourceId, changed.preferredSourceId)
            // …and the work's pinned source still resolves as its source.
            assertEquals("ext-123", changed.effectiveSourceFor("work-1"))
            assertEquals("azora", changed.effectiveSourceFor("work-2"))
        }
    }

    @Test
    fun `settings written before v2_1 (no sourceMode field) load as ALL`() {
        val json = Json { ignoreUnknownKeys = true }
        val loaded = json.decodeFromString<AppSettings>("""{"gridColumns":3}""")
        assertEquals(SourceMode.ALL, loaded.sourceMode)
    }

    @Test
    fun `source config library defaults to APP and parses ALT`() {
        val cfg = SourceRegistry.decode(
            """{"sources":[
                {"id":"a","name":"A","domains":["https://a.example"],"engine":"madara"},
                {"id":"b","name":"B","domains":["https://b.example"],"engine":"madara","library":"alt"},
                {"id":"c","name":"C","domains":["https://c.example"],"engine":"madara","library":"bogus"}
            ]}""",
        )
        assertEquals(SourceLibrary.APP, cfg.sources[0].librarySet)
        assertEquals(SourceLibrary.ALTERNATIVE, cfg.sources[1].librarySet)
        assertEquals(SourceLibrary.APP, cfg.sources[2].librarySet)
    }
}
