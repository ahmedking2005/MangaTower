package com.ahmed.mangatower.ext

import kotlinx.serialization.Serializable

/**
 * The recorded outcome of one extension-load pass (v2.1 diagnostics).
 *
 * v2.0.0's failure mode was silence: every package failed on the device
 * and the only trace was a hidden log file, while the UI claimed the
 * sources were up to date. This report is the opposite: it is persisted
 * (last-load.json in the extensions folder), exposed to the UI, and the
 * «مكتبة المصادر» card renders its numbers verbatim — loaded X of Y,
 * with every failure listed by package and reason.
 */
@Serializable
data class ExtensionPackageOutcome(
    val packageName: String,
    /** Arabic sources this package produced (0 when it failed). */
    val sourceCount: Int = 0,
    /** Failure class (simple name); null = the package loaded. */
    val errorClass: String? = null,
    /** Failure message in plain text (may be null for bare exceptions). */
    val errorMessage: String? = null,
) {
    val ok: Boolean get() = errorClass == null

    companion object {
        fun success(packageName: String, sourceCount: Int): ExtensionPackageOutcome =
            if (sourceCount > 0) {
                ExtensionPackageOutcome(packageName, sourceCount)
            } else {
                // A package that loads but yields no usable source is a
                // failure for the user — say so, never count it as loaded.
                ExtensionPackageOutcome(
                    packageName = packageName,
                    sourceCount = 0,
                    errorClass = "NoUsableSources",
                    errorMessage = "package loaded but produced no usable sources",
                )
            }

        fun failure(packageName: String, e: Throwable): ExtensionPackageOutcome =
            ExtensionPackageOutcome(
                packageName = packageName,
                sourceCount = 0,
                errorClass = e.javaClass.simpleName,
                errorMessage = e.message,
            )
    }
}

@Serializable
data class ExtensionLoadReport(
    val atMillis: Long,
    /** Packages in the bundled catalog. */
    val totalPackages: Int,
    /** Arabic sources the catalog promises across all packages. */
    val totalSources: Int,
    val outcomes: List<ExtensionPackageOutcome> = emptyList(),
) {
    val loadedPackages: Int get() = outcomes.count { it.ok }
    val loadedSources: Int get() = outcomes.filter { it.ok }.sumOf { it.sourceCount }
    val failures: List<ExtensionPackageOutcome> get() = outcomes.filter { !it.ok }
    val allLoaded: Boolean get() = failures.isEmpty() && loadedPackages == totalPackages
}
