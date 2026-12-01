package com.ahmed.mangatower.ext

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Parses a trimmed REAL fixture: 4 entries extracted verbatim from the
 * fetched repo index (research/v2-ext/index.json) — Azora (dedicated ar,
 * SAFE), Manga Multi (all.*, SAFE, has an ar source), Manga Bab (dedicated
 * ar, NSFW) and MangaDex (all.*, MIXED, has an ar source).
 */
class IndexParsingTest {

    private val index: ExtensionIndex by lazy {
        val text = javaClass.getResourceAsStream("/ext/index-fixture.json")!!
            .readBytes().decodeToString()
        ExtensionIndex.parse(text)
    }

    @Test
    fun `parses top level signing key and all fixture entries`() {
        assertEquals(ExtensionRepo.EXPECTED_SIGNING_KEY_SHA256, index.signingKey)
        assertEquals(4, index.entries.size)
    }

    @Test
    fun `parses entry fields including string versionCode and resources urls`() {
        val azora = index.entryByPackage("eu.kanade.tachiyomi.extension.ar.azora")
        assertNotNull(azora)
        azora!!
        assertEquals(106075, azora.versionCode) // "106075" in JSON — a string there
        assertEquals("1.6.75", azora.versionName)
        assertEquals("1.6", azora.extensionLib)
        assertEquals(ContentWarning.SAFE, azora.contentWarning)
        assertTrue(azora.apkUrl.endsWith("tachiyomi-ar.azora-v1.6.75.apk"), azora.apkUrl)
        assertTrue(azora.jarUrl.endsWith("tachiyomi-ar.azora-v1.6.75.jar"), azora.jarUrl)

        val src = azora.sources.single()
        assertEquals("2482399499047903203", src.id)
        assertEquals("ar", src.language)
        assertEquals("https://azorafly.com", src.homeUrl)
    }

    @Test
    fun `content warning values map from the prefixed wire form`() {
        assertEquals(
            ContentWarning.NSFW,
            index.entryByPackage("eu.kanade.tachiyomi.extension.ar.arabhentai")!!.contentWarning,
        )
        assertEquals(
            ContentWarning.MIXED,
            index.entryByPackage("eu.kanade.tachiyomi.extension.all.mangadex")!!.contentWarning,
        )
    }

    @Test
    fun `arabicSafeEntries keeps ar SAFE lib 1_6 and excludes NSFW and MIXED`() {
        val safe = index.arabicSafeEntries().map { it.packageName }
        assertEquals(
            setOf(
                "eu.kanade.tachiyomi.extension.ar.azora",
                "eu.kanade.tachiyomi.extension.all.mangamulti",
            ),
            safe.toSet(),
        )
        // The all.* entry qualifies through its ar source specifically.
        val multi = index.entryByPackage("eu.kanade.tachiyomi.extension.all.mangamulti")!!
        assertTrue(multi.sources.any { it.language == "ar" && it.id == "4120878138151019796" })
    }

    @Test
    fun `trusted signer accepts the index signing key in raw and colon separated forms`() {
        assertTrue(ExtensionRepo.isTrustedSigner(index.signingKey))
        val colonSeparated = index.signingKey.uppercase().chunked(2).joinToString(":")
        assertTrue(ExtensionRepo.isTrustedSigner(colonSeparated))
        assertTrue(!ExtensionRepo.isTrustedSigner("00".repeat(32)))
    }
}
