package com.ahmed.mangatower.ext

/** An extension currently present on the device (bundled or previously downloaded). */
data class InstalledExtension(
    val packageName: String,
    val versionCode: Int,
)

/** One entry of an update batch: download [apkUrl] to move [packageName] to [targetVersionCode]. */
data class ExtensionUpdate(
    val packageName: String,
    val installedVersionCode: Int,
    val targetVersionCode: Int,
    val targetVersionName: String,
    val apkUrl: String,
    val jarUrl: String,
)

/**
 * The result of one bulk-update check: a SINGLE batch covering every
 * outdated extension at once. Updates are never planned per-source — the
 * UI offers one «update all» action (and one badge count) over this list.
 */
data class UpdateBatch(
    val updates: List<ExtensionUpdate>,
) {
    val count: Int get() = updates.size
    val hasUpdates: Boolean get() = updates.isNotEmpty()
}

object BulkUpdatePlanner {

    /** Index versionCodes are composite ints (lib + version); plain Int comparison is the rule. */
    fun compareVersions(a: Int, b: Int): Int = a.compareTo(b)

    fun isOutdated(installedVersionCode: Int, indexVersionCode: Int): Boolean =
        indexVersionCode > installedVersionCode

    /**
     * Plans one batch over the Stage-1 pool ([ExtensionIndex.arabicSafeEntries]):
     * an installed extension joins the batch iff the index carries the same
     * packageName with a strictly greater versionCode. Installed packages
     * missing from the index (or no longer in the safe pool) are ignored;
     * an installed version newer than the index is never downgraded.
     * Batch order follows the index order — deterministic for a given index.
     */
    fun plan(installed: List<InstalledExtension>, index: ExtensionIndex): UpdateBatch {
        val installedByPackage = installed.associateBy { it.packageName }
        val updates = index.arabicSafeEntries().mapNotNull { entry ->
            val current = installedByPackage[entry.packageName] ?: return@mapNotNull null
            if (!isOutdated(current.versionCode, entry.versionCode)) return@mapNotNull null
            ExtensionUpdate(
                packageName = entry.packageName,
                installedVersionCode = current.versionCode,
                targetVersionCode = entry.versionCode,
                targetVersionName = entry.versionName,
                apkUrl = entry.apkUrl,
                jarUrl = entry.jarUrl,
            )
        }
        return UpdateBatch(updates)
    }
}
