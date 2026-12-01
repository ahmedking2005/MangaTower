package com.ahmed.mangatower.ext

import com.ahmed.mangatower.ext.BundledExtension
import com.ahmed.mangatower.ext.ExtensionSourceMeta
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * One bundled extension package, as recorded in
 * `assets/extensions/catalog.json` (generated from the repo index by
 * research/v2-ext/gen_catalog.py — see INTEGRATION-REPORT.md).
 */
@Serializable
data class CatalogEntry(
    val packageName: String,
    val versionCode: Int,
    val versionName: String,
    val assetFile: String,
    val needsCaptcha: Boolean = false,
    val sources: List<CatalogSource> = emptyList(),
)

@Serializable
data class CatalogSource(
    val id: String,
    val name: String,
    val language: String,
    val homeUrl: String,
) {
    fun toMeta(): ExtensionSourceMeta = ExtensionSourceMeta(id, name, language, homeUrl)
}

object ExtensionCatalog {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun parse(jsonText: String): List<CatalogEntry> =
        json.decodeFromString<List<CatalogEntry>>(jsonText)

    fun CatalogEntry.toBundled(): BundledExtension = BundledExtension(
        packageName = packageName,
        versionCode = versionCode,
        assetFileName = assetFile,
        sources = sources.map { it.toMeta() },
    )
}
