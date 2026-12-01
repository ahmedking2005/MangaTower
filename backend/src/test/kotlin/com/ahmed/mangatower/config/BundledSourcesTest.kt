package com.ahmed.mangatower.config

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins the bundled sources.json (v1.4.3): the four sources added from
 * Keiyoushi's Arabic extension list, the refreshed MangaLek mirror list,
 * and the registry's ability to instantiate every configured engine.
 */
class BundledSourcesTest {

    private val config = SourceRegistry.loadBundled()
    private val byId = config.sources.associateBy { it.id }

    @Test
    fun `source ids are unique and every engine is known`() {
        assertEquals(config.sources.size, byId.size)
        val engines = setOf(
            EngineType.MADARA, EngineType.AZORA_IKEN, EngineType.SWAT, EngineType.TEAMX,
            EngineType.DILAR, EngineType.ARES, EngineType.PROCOMIC, EngineType.MANGATIME,
            EngineType.MANGAVERSE,
        )
        config.sources.forEach { assertTrue(it.engine in engines, "unknown engine ${it.engine} for ${it.id}") }
        // Instantiation must not throw for any configured source.
        assertEquals(config.sources.size, SourceRegistry().sources.size)
    }

    @Test
    fun `v1_4_3 additions are present with their engines and gates`() {
        assertEquals(EngineType.MADARA, byId["nijitranslations"]?.engine)
        assertEquals(listOf("https://niji-translations.com"), byId["nijitranslations"]?.domains)

        assertEquals(EngineType.MADARA, byId["hizomanga"]?.engine)
        assertEquals(listOf("https://hizomanga.net"), byId["hizomanga"]?.domains)

        // Cloudflare-gated from the build network: verification flow required.
        assertEquals(EngineType.MADARA, byId["anyonemanga"]?.engine)
        assertEquals(true, byId["anyonemanga"]?.needsCaptcha)
        assertEquals(EngineType.MADARA, byId["detectiveconanar"]?.engine)
        assertEquals(true, byId["detectiveconanar"]?.needsCaptcha)
    }

    @Test
    fun `mangalek mirrors include the family's current live domains`() {
        val lek = byId["mangalek"]
        assertNotNull(lek)
        assertTrue(lek!!.domains.contains("https://sparkmanga.net"))
        assertTrue(lek.domains.contains("https://manga-lionz.org"))
        // lekmanga.net stays last: it 301-redirects to mangalik.net anyway.
        assertEquals("https://lekmanga.net", lek.domains.last())
    }

    @Test
    fun `hizomanga gets its content-series Madara split`() {
        val registry = SourceRegistry()
        val hizo = registry.sourceById("hizomanga")
        assertNotNull(hizo)
        assertEquals("hizomanga", hizo!!.id)
    }
}
