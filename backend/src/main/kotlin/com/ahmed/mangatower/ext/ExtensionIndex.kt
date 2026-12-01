package com.ahmed.mangatower.ext

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Models + parser for the CURRENT extension-repo index schema (v2-style,
 * fetched 2026-12-01 — see research/v2-ext/REPO-RESEARCH.md). The old flat
 * schema (`[{name, pkg, apk, code, nsfw, sources:[{lang, baseUrl}]}]`) is
 * obsolete and is NOT supported here.
 *
 * Current shape:
 * ```
 * { "signingKey": "<sha256 hex>",
 *   "extensionList": { "extensions": [
 *     { "name": ..., "packageName": ...,
 *       "resources": { "apkUrl": ..., "iconUrl": ..., "jarUrl": ... },
 *       "extensionLib": "1.6",
 *       "versionCode": "106075",            // STRING in JSON
 *       "versionName": "1.6.75",
 *       "contentWarning": "CONTENT_WARNING_SAFE" | "CONTENT_WARNING_MIXED" | "CONTENT_WARNING_NSFW",
 *       "sources": [ { "id": "2482399499047903203", "name": ..., "language": "ar", "homeUrl": ... } ] }
 *   ] } }
 * ```
 */

enum class ContentWarning { SAFE, MIXED, NSFW, UNKNOWN }

data class ExtensionSourceMeta(
    /** The extension runtime's numeric source id, kept as the raw string from the index. */
    val id: String,
    val name: String,
    val language: String,
    val homeUrl: String,
)

data class ExtensionEntry(
    val packageName: String,
    val name: String,
    /** Parsed from the index's string form; unparseable values become 0 (never an update candidate over a real install). */
    val versionCode: Int,
    val versionName: String,
    val extensionLib: String,
    val contentWarning: ContentWarning,
    val apkUrl: String,
    val jarUrl: String,
    val iconUrl: String?,
    val sources: List<ExtensionSourceMeta>,
)

data class ExtensionIndex(
    val signingKey: String,
    val entries: List<ExtensionEntry>,
) {
    fun entryByPackage(packageName: String): ExtensionEntry? =
        entries.firstOrNull { it.packageName == packageName }

    /**
     * Stage-1 pool: entries that expose at least one Arabic source, are
     * proven SAFE (MIXED mixes safe and adult titles and is excluded, as is
     * NSFW), and target the extension-lib version this host implements.
     */
    fun arabicSafeEntries(): List<ExtensionEntry> = entries.filter { entry ->
        entry.contentWarning == ContentWarning.SAFE &&
            entry.extensionLib == SUPPORTED_EXTENSION_LIB &&
            entry.sources.any { it.language == "ar" }
    }

    companion object {
        const val SUPPORTED_EXTENSION_LIB = "1.6"

        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun parse(jsonText: String): ExtensionIndex {
            val dto = json.decodeFromString(IndexDto.serializer(), jsonText)
            return ExtensionIndex(
                signingKey = dto.signingKey,
                entries = dto.extensionList.extensions.map { it.toModel() },
            )
        }
    }
}

// --- Wire DTOs (private; the public model above is the stable surface) ---

@Serializable
private data class IndexDto(
    val signingKey: String = "",
    val extensionList: ExtensionListDto = ExtensionListDto(),
)

@Serializable
private data class ExtensionListDto(
    val extensions: List<ExtensionEntryDto> = emptyList(),
)

@Serializable
private data class ExtensionEntryDto(
    val name: String = "",
    val packageName: String,
    val resources: ResourcesDto = ResourcesDto(),
    val extensionLib: String = "",
    val versionCode: String = "0",
    val versionName: String = "",
    val contentWarning: String = "",
    val sources: List<ExtensionSourceDto> = emptyList(),
) {
    fun toModel(): ExtensionEntry = ExtensionEntry(
        packageName = packageName,
        name = name,
        versionCode = versionCode.trim().toIntOrNull() ?: 0,
        versionName = versionName,
        extensionLib = extensionLib,
        contentWarning = parseContentWarning(contentWarning),
        apkUrl = resources.apkUrl,
        jarUrl = resources.jarUrl,
        iconUrl = resources.iconUrl,
        sources = sources.map { ExtensionSourceMeta(it.id, it.name, it.language, it.homeUrl) },
    )
}

@Serializable
private data class ResourcesDto(
    val apkUrl: String = "",
    val iconUrl: String? = null,
    val jarUrl: String = "",
)

@Serializable
private data class ExtensionSourceDto(
    val id: String,
    val name: String = "",
    val language: String = "",
    val homeUrl: String = "",
)

/** Accepts both the current `CONTENT_WARNING_SAFE` form and a bare `SAFE`. */
internal fun parseContentWarning(raw: String): ContentWarning =
    when (raw.trim().uppercase().removePrefix("CONTENT_WARNING_")) {
        "SAFE" -> ContentWarning.SAFE
        "MIXED" -> ContentWarning.MIXED
        "NSFW" -> ContentWarning.NSFW
        else -> ContentWarning.UNKNOWN
    }
