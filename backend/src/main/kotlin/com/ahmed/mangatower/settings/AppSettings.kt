package com.ahmed.mangatower.settings

import com.ahmed.mangatower.config.CustomSourceDef
import com.ahmed.mangatower.config.SourceMode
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

/** How pages animate in the paged reader modes (v1.1 pro addition). */
enum class PageTransition { SLIDE, FADE, NONE }

/** Library grid ordering for Favourites / History (v1.1 pro addition). */
enum class LibrarySort { NEWEST_ADDED, RECENTLY_READ, TITLE, PROGRESS }

/** How often the app checks favourited works for new chapters (v1.1). */
enum class ChapterUpdateInterval { EVERY_6_HOURS, EVERY_12_HOURS, DAILY }

/** Reader page background (v1.1): behind fitted pages and around webtoon strips. */
enum class ReaderBackground { BLACK, DARK_GRAY, SEPIA }

/** What the reader's three tap zones do (v1.1). PAGES_ONLY: every tap turns
 *  the page; the overlay opens with a long press instead. */
enum class TapZonePreset { STANDARD, INVERTED, PAGES_ONLY }

/** Delete downloaded chapters once read (research batch, Mihon-style).
 *  KEEP_LAST_N always keeps the newest [AppSettings.deleteKeepLastN]
 *  downloaded chapters of each work; bookmarked chapters are never deleted. */
enum class DeleteAfterRead { OFF, KEEP_LAST_N }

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
    // v1.4.0 (ح): the BLUE glass theme is the first-run default (Ahmed's
    // reference screenshot). Existing installs keep whatever their saved
    // settings file already holds — this default only reaches fresh ones.
    val themeColor: ThemeColor = ThemeColor.BLUE,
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
    // ---- v1.1 pro additions ----
    /** Downloads only run on unmetered/Wi-Fi networks when on. */
    val wifiOnlyDownloads: Boolean = false,
    /** Reader: keep the screen awake while a chapter is open. */
    val readerKeepScreenOn: Boolean = true,
    /** Reader: how many upcoming pages to prefetch (0 = off). */
    val readerPreloadPages: Int = 4,
    /** Reader: page-change animation in paged modes. */
    val readerPageTransition: PageTransition = PageTransition.SLIDE,
    /** Reader: double-tap to zoom in paged modes. */
    val readerDoubleTapZoom: Boolean = true,
    /** Reader: default auto-scroll speed multiplier for new works. */
    val readerAutoScrollSpeed: Float = 1.0f,
    /** Library: ordering applied to Favourites and History grids. */
    val librarySort: LibrarySort = LibrarySort.NEWEST_ADDED,
    /** Library: grid density (columns) for the work grids; 2..4. */
    val gridColumns: Int = 3,
    // ---- scope expansion (Ahmed, 2026-11-30) ----
    /** New-chapter notifications for favourited works. */
    val chapterUpdatesEnabled: Boolean = false,
    val chapterUpdateInterval: ChapterUpdateInterval = ChapterUpdateInterval.DAILY,
    /** Optional app lock (biometric / device credential). Off by default. */
    val appLockEnabled: Boolean = false,
    /** Re-lock after this many minutes in the background; 0 = immediately. */
    val appLockTimeoutMinutes: Int = 1,
    /** Reader page background colour. */
    val readerBackground: ReaderBackground = ReaderBackground.BLACK,
    /** Reader tap-zone behaviour preset. */
    val tapZonePreset: TapZonePreset = TapZonePreset.STANDARD,
    /** Source management: user's source order (ids); empty = config order.
     *  Breaks chapter-count ties in search and orders first responders. */
    val sourceOrder: List<String> = emptyList(),
    /** Source management: manual per-source domain override (sourceId → base URL). */
    val sourceDomainOverrides: Map<String, String> = emptyMap(),
    /** Source management: user-added Madara-compatible sites. */
    val customSources: List<CustomSourceDef> = emptyList(),
    // ---- research batch (2026-11-30) ----
    /** Delete read chapters' downloads automatically (see [DeleteAfterRead]). */
    val deleteAfterRead: DeleteAfterRead = DeleteAfterRead.OFF,
    /** How many newest downloaded chapters per work survive delete-after-read. */
    val deleteKeepLastN: Int = 5,
    /** SAF tree URI for automatic backups (e.g. a cloud-synced folder);
     *  null = app-private backups folder only. */
    val autoBackupFolderUri: String? = null,
    /** Incognito: while on, reading writes nothing to history/progress/stats. */
    val incognitoMode: Boolean = false,
    /** Update checker: versionName the user chose to skip. */
    val skippedUpdateVersion: String? = null,
    /** Update checker: last time GitHub Releases was polled. */
    val lastUpdateCheckMillis: Long = 0,
    // ---- v2.0 extension sources ----
    /** Bulk extension-update check: how many bundled extension packages
     *  have a newer version in the repo index (drives the Sources badge). */
    val extensionUpdatesAvailable: Int = 0,
    /** Bulk extension-update check: last time the repo index was polled. */
    val extensionLastCheckMillis: Long = 0,
    // ---- v2.1 source modes ----
    /** Which source set(s) browsing / search / work checks use. ALL is
     *  the default (and the pre-v2.1 behaviour): every set is visible.
     *  Switching modes never touches pins, favourites or progress —
     *  those are keyed by work, not by set. */
    val sourceMode: SourceMode = SourceMode.ALL,
    // ---- v1.4.0 ----
    /** Downloads-tab storage bar hidden permanently by the user (the ✕ on
     *  the bar itself). Reversible only from Settings → Storage. */
    val storageBarHidden: Boolean = false,
    /** When each per-work source pin was set (workId → epoch millis); the
     *  cloud sync merges pins by this timestamp. Pins set before v1.4.0
     *  have no entry and merge as timestamp 0. */
    val perWorkSourcePinnedAt: Map<String, Long> = emptyMap(),
    /** Tombstones for removed per-work pins (workId → epoch millis), so a
     *  pin deleted on this device is not resurrected by an older cloud
     *  row during sync. */
    val perWorkSourceUnpinnedAt: Map<String, Long> = emptyMap(),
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
        if (s.gridColumns !in 2..4) s = s.copy(gridColumns = s.gridColumns.coerceIn(2, 4))
        if (s.readerPreloadPages !in 0..10) {
            s = s.copy(readerPreloadPages = s.readerPreloadPages.coerceIn(0, 10))
        }
        if (s.readerAutoScrollSpeed <= 0f || s.readerAutoScrollSpeed > 5f) {
            s = s.copy(readerAutoScrollSpeed = 1.0f)
        }
        if (s.deleteKeepLastN !in 1..50) s = s.copy(deleteKeepLastN = s.deleteKeepLastN.coerceIn(1, 50))
        return s
    }
}

/** Auto-backup scheduling policy (pairs with the versioned [com.ahmed.mangatower.library.BackupFile]). */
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
