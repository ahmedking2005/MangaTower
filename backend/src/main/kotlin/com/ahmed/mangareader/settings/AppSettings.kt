package com.ahmed.mangareader.settings

import kotlinx.serialization.Serializable

/** Reader page direction / layout, per Ahmed's settings spec. */
enum class ReadingMode { RTL, LTR, VERTICAL_PAGED, WEBTOON }

enum class VolumeKeyPaging { OFF, UP_DOWN, LEFT_RIGHT }

enum class OrientationPolicy { FREE_ROTATION, FIXED_PORTRAIT, FIXED_LANDSCAPE }

enum class ThemeMode { DARK, LIGHT }

/** Accent colours merged over the dark/light base. WHITE is dark-mode only
 *  (a white accent on a light base would be invisible) — enforced in
 *  [AppSettings.validate]. */
enum class ThemeColor { WHITE, BLUE, RED, GREEN, PURPLE, PINK }

@Serializable
sealed interface LanguageSetting {
    @Serializable data object Auto : LanguageSetting
    @Serializable data class Manual(val code: String) : LanguageSetting

    companion object {
        /** The major world languages offered in v1 (Arabic included, per spec). */
        val SUPPORTED = listOf("ar", "en", "fr", "es", "de", "tr", "id", "pt", "ru", "ja")
    }
}

/** The page the app opens on. Settings itself is excluded by design. */
enum class StartPage { LATEST, FAVOURITES, HOME, HISTORY }

enum class StorageLayout {
    /** Downloads/<app>/<Work Title>/<chapter>.cbz */
    PER_WORK_FOLDER,
    /** Downloads/<app>/<Work Title> - <chapter>.cbz all in one folder. */
    SINGLE_COLLECTION,
}

enum class AutoBackupInterval { OFF, DAILY, WEEKLY, MONTHLY }

/**
 * The full settings model (one serializable object; the Android app will
 * back it with DataStore/Room later — the shape is storage-agnostic).
 */
@Serializable
data class AppSettings(
    val readingMode: ReadingMode = ReadingMode.RTL,
    val volumeKeyPaging: VolumeKeyPaging = VolumeKeyPaging.OFF,
    val orientationPolicy: OrientationPolicy = OrientationPolicy.FIXED_PORTRAIT,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val themeColor: ThemeColor = ThemeColor.PURPLE,
    val language: LanguageSetting = LanguageSetting.Auto,
    val startPage: StartPage = StartPage.LATEST,
    /** Per-source on/off toggles from the Settings → Sources section. */
    val sourceEnabled: Map<String, Boolean> = emptyMap(),
    /** Global source preference: null = "Auto" (most-chapters rule decides). */
    val preferredSourceId: String? = null,
    /** Per-work manual source choice, keyed by stable workId. Wins over Auto. */
    val perWorkSourceOverride: Map<String, String> = emptyMap(),
    val storageLayout: StorageLayout = StorageLayout.PER_WORK_FOLDER,
    /** Custom downloads folder chosen by the user (SAF URI on Android); null = default. */
    val customDownloadsPath: String? = null,
    val autoBackupInterval: AutoBackupInterval = AutoBackupInterval.OFF,
    val lastBackupMillis: Long? = null,
) {
    fun isSourceEnabled(sourceId: String, defaultEnabled: Boolean = true): Boolean =
        sourceEnabled[sourceId] ?: defaultEnabled

    /** The source a work should be read from: manual per-work override →
     *  global preference → null (Auto: aggregator's most-chapters choice). */
    fun effectiveSourceFor(workId: String): String? =
        perWorkSourceOverride[workId] ?: preferredSourceId

    /** Returns a copy with invalid combinations fixed; never throws. */
    fun validate(): AppSettings {
        var s = this
        if (s.themeColor == ThemeColor.WHITE && s.themeMode == ThemeMode.LIGHT) {
            s = s.copy(themeColor = ThemeColor.BLUE)
        }
        if (s.language is LanguageSetting.Manual &&
            (s.language as LanguageSetting.Manual).code !in LanguageSetting.SUPPORTED
        ) {
            s = s.copy(language = LanguageSetting.Auto)
        }
        return s
    }
}

/** Auto-backup scheduling policy (pairs with the versioned [com.ahmed.mangareader.library.BackupFile]). */
object AutoBackupPolicy {
    fun intervalMillis(interval: AutoBackupInterval): Long? = when (interval) {
        AutoBackupInterval.OFF -> null
        AutoBackupInterval.DAILY -> 24 * 3_600_000L
        AutoBackupInterval.WEEKLY -> 7 * 24 * 3_600_000L
        AutoBackupInterval.MONTHLY -> 30 * 24 * 3_600_000L
    }

    fun isDue(settings: AppSettings, nowMillis: Long): Boolean {
        val interval = intervalMillis(settings.autoBackupInterval) ?: return false
        val last = settings.lastBackupMillis ?: return true
        return nowMillis - last >= interval
    }

    fun nextDueMillis(settings: AppSettings): Long? {
        val interval = intervalMillis(settings.autoBackupInterval) ?: return null
        val last = settings.lastBackupMillis ?: return 0L
        return last + interval
    }
}
