package com.ahmed.mangatower.config

/**
 * The three source sets the app ships (v2.1, stages 2+3). Every source in
 * the app belongs to exactly one set; the user's [SourceMode] decides
 * which sets are visible to browsing / search / work checks. The sets are
 * an internal organisation only — the UI labels them with the neutral
 * names from the string table, never with any upstream project's name.
 */
enum class SourceLibrary(val configValue: String) {
    /** Our original built-in engines (the v1.x sources + user customs). */
    APP("app"),

    /** The alternative built-in set: sources re-implemented from scratch
     *  in our own code for sites our original set did not cover (v2.1). */
    ALTERNATIVE("alt"),

    /** Dynamically loaded extension packages (v2.0 host). */
    EXTENDED("ext");

    companion object {
        fun fromConfig(value: String?): SourceLibrary =
            entries.firstOrNull { it.configValue == value } ?: APP
    }
}

/**
 * The persisted source-mode setting (v2.1 stage 3). [ALL] is the default
 * so an existing install sees exactly what it saw before the setting
 * existed; a single-set mode filters the Sources tab, unified search,
 * the latest feed and work-page source checks to that set only.
 */
enum class SourceMode {
    ALL,
    EXTENDED,
    ALTERNATIVE,
    APP;

    fun includes(library: SourceLibrary): Boolean = when (this) {
        ALL -> true
        EXTENDED -> library == SourceLibrary.EXTENDED
        ALTERNATIVE -> library == SourceLibrary.ALTERNATIVE
        APP -> library == SourceLibrary.APP
    }
}

/**
 * Pure mode-filtering rules, shared by the app container (which applies
 * them to live source objects) and the unit tests.
 */
object SourceModeFilter {

    fun isVisible(mode: SourceMode, library: SourceLibrary): Boolean =
        mode.includes(library)

    /** The subset of [items] visible under [mode], order preserved. */
    fun <T> filter(items: List<T>, mode: SourceMode, libraryOf: (T) -> SourceLibrary): List<T> =
        if (mode == SourceMode.ALL) items
        else items.filter { mode.includes(libraryOf(it)) }

    /**
     * Work-page rule (v2.1): a work's own base copy ALWAYS loads, even
     * when its set is outside the active mode — library state (progress,
     * favourites, downloads, pins) is keyed by work and must survive a
     * mode change. The page shows an "outside the current mode" notice
     * instead of silently substituting another source's copy (which
     * would be the v1.2.1 cross-contamination failure). Only the deep
     * check / extra chips are restricted to mode-visible sources.
     */
    fun baseCopyOutsideMode(mode: SourceMode, baseLibrary: SourceLibrary): Boolean =
        !mode.includes(baseLibrary)
}
