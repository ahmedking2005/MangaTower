package com.ahmed.mangatower.ext

/**
 * Pure activation resolution for bundled extensions + downloaded updates.
 *
 * Model: extension packages ship inside the app as bundled assets and are
 * extracted on first run. A repo update downloaded later is stored in
 * internal storage and must OVERRIDE the bundled copy — but only when it is
 * strictly newer; a stale or equal leftover file must never shadow the
 * bundled copy. Disabled packages are excluded entirely.
 */

/** An extension shipped inside the app. [sources] is the index metadata for its sources. */
data class BundledExtension(
    val packageName: String,
    val versionCode: Int,
    val assetFileName: String,
    val sources: List<ExtensionSourceMeta> = emptyList(),
)

/** A downloaded update stored in internal storage (the value side of the overrides map). */
data class StoredOverride(
    val versionCode: Int,
    val fileName: String,
)

enum class ExtensionOrigin { BUNDLED, OVERRIDE }

/** The effective copy of an extension the runtime should load. */
data class ActiveExtension(
    val packageName: String,
    val versionCode: Int,
    /** Bundled asset file name, or the internal-storage file name when [origin] is OVERRIDE. */
    val fileName: String,
    val origin: ExtensionOrigin,
    val sources: List<ExtensionSourceMeta>,
)

object ExtensionActivation {

    /**
     * Resolves the active set. Rules:
     * - Output order = bundled declaration order (deterministic).
     * - A stored override wins ONLY if its versionCode > the bundled one.
     * - Overrides for packages that are not bundled are ignored (no metadata to activate against).
     * - Packages in [disabled] are excluded, override or not.
     */
    fun resolve(
        bundled: List<BundledExtension>,
        overrides: Map<String, StoredOverride> = emptyMap(),
        disabled: Set<String> = emptySet(),
    ): List<ActiveExtension> = bundled.mapNotNull { base ->
        if (base.packageName in disabled) return@mapNotNull null
        val override = overrides[base.packageName]
        if (override != null && override.versionCode > base.versionCode) {
            ActiveExtension(
                packageName = base.packageName,
                versionCode = override.versionCode,
                fileName = override.fileName,
                origin = ExtensionOrigin.OVERRIDE,
                sources = base.sources,
            )
        } else {
            ActiveExtension(
                packageName = base.packageName,
                versionCode = base.versionCode,
                fileName = base.assetFileName,
                origin = ExtensionOrigin.BUNDLED,
                sources = base.sources,
            )
        }
    }
}
