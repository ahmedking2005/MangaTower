package com.ahmed.mangatower.search

/**
 * Which source is a work's PRIMARY source (v1.4.3).
 *
 * Ahmed's rule: when the user opens a work from a specific source's own
 * browse or in-source search, THAT source is the work's primary source —
 * the unified-search behaviour (deep check across all sources, chapters
 * upgraded to the copy with the most chapters) must not replace it. The
 * entry source is persisted through the existing per-work pin system
 * (AppSettings.perWorkSourceOverride → Supabase `work_sources`), so it is
 * kept and synced like a manual pin, its chip is the default on the work
 * page, and the user can still switch manually or back to Auto at any
 * time (the v1.4.0 behaviour).
 *
 * Works opened from unified search / general contexts (no source context)
 * never gain a pin from entry — aggregation behaves exactly as before.
 *
 * Pure logic, unit-tested (DefaultSourcePolicyTest).
 */
object DefaultSourcePolicy {

    /**
     * The pin value to PERSIST when a work page is opened, or null when no
     * settings write is needed.
     *
     * - Not a source-context entry → null (never pin from general entry).
     * - Source-context entry → the entry source, OVERWRITING an older pin
     *   (the source the user just came in through is the primary one now);
     *   null when it already equals the current pin (no redundant write).
     * - A source-context entry without a source id → null.
     */
    fun pinToPersistOnEntry(
        entrySourceId: String?,
        fromSourceContext: Boolean,
        currentPin: String?,
    ): String? {
        if (!fromSourceContext) return null
        val entry = entrySourceId?.takeIf { it.isNotBlank() } ?: return null
        return if (entry == currentPin) null else entry
    }

    /** The work's pin after an entry: a persisted entry pin wins, else the existing pin. */
    fun pinAfterEntry(
        entrySourceId: String?,
        fromSourceContext: Boolean,
        currentPin: String?,
    ): String? = pinToPersistOnEntry(entrySourceId, fromSourceContext, currentPin) ?: currentPin

    /**
     * Precedence for the pinned source handed to [WorkCopyResolver]:
     * an explicit manual pick on the work page beats the stored per-work
     * pin, which beats the global preferred source. Null = no pin (the
     * resolver falls back to most-chapters / the base copy).
     */
    fun effectivePinnedSourceId(
        manualSourceId: String?,
        perWorkPin: String?,
        globalPreference: String?,
    ): String? = manualSourceId ?: perWorkPin ?: globalPreference
}
