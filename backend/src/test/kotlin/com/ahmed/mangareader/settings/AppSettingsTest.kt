package com.ahmed.mangareader.settings

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AppSettingsTest {
    @Test
    fun `white theme is not allowed with light mode and is corrected`() {
        val s = AppSettings(themeMode = ThemeMode.LIGHT, themeColor = ThemeColor.WHITE).validate()
        assertEquals(ThemeColor.BLUE, s.themeColor)
    }

    @Test
    fun `white theme stays with dark mode`() {
        val s = AppSettings(themeMode = ThemeMode.DARK, themeColor = ThemeColor.WHITE).validate()
        assertEquals(ThemeColor.WHITE, s.themeColor)
    }

    @Test
    fun `unsupported manual language falls back to auto`() {
        val s = AppSettings(language = LanguageSetting.Manual("xx")).validate()
        assertEquals(LanguageSetting.Auto, s.language)
        val ok = AppSettings(language = LanguageSetting.Manual("ar")).validate()
        assertEquals(LanguageSetting.Manual("ar"), ok.language)
    }

    @Test
    fun `per-work override beats global preference which beats auto`() {
        val s = AppSettings(
            preferredSourceId = "azora",
            perWorkSourceOverride = mapOf("w:one-piece" to "manga3asq"),
        )
        assertEquals("manga3asq", s.effectiveSourceFor("w:one-piece"))
        assertEquals("azora", s.effectiveSourceFor("w:other"))
        assertNull(AppSettings().effectiveSourceFor("w:anything"))
    }

    @Test
    fun `source toggles default to enabled`() {
        val s = AppSettings(sourceEnabled = mapOf("swat" to false))
        assertFalse(s.isSourceEnabled("swat"))
        assertTrue(s.isSourceEnabled("azora"))
    }

    @Test
    fun `auto backup is due only after its interval`() {
        val s = AppSettings(autoBackupInterval = AutoBackupInterval.DAILY, lastBackupMillis = 0)
        assertFalse(AutoBackupPolicy.isDue(s, 12 * 3_600_000L))
        assertTrue(AutoBackupPolicy.isDue(s, 25 * 3_600_000L))
        assertFalse(AutoBackupPolicy.isDue(AppSettings(autoBackupInterval = AutoBackupInterval.OFF), Long.MAX_VALUE / 2))
    }
}
