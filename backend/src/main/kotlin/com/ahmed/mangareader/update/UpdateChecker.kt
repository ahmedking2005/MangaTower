package com.ahmed.mangareader.update

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** A newer release found on GitHub (research batch: in-app update checker
 *  for a direct-install app — there is no store to update through). */
data class ReleaseInfo(
    val version: String,
    val downloadUrl: String,
    val htmlUrl: String,
    val notes: String = "",
)

/**
 * Parses the GitHub "latest release" API payload and compares version
 * names. Pure/JVM so it is unit-testable; the app supplies the HTTP fetch.
 */
object UpdateChecker {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** The release's version (tag without a leading "v"), the first .apk
     *  asset's download URL, and the release page URL. Null when the
     *  payload carries nothing usable. */
    fun parseLatestRelease(jsonText: String): ReleaseInfo? = runCatching {
        val root = json.parseToJsonElement(jsonText).jsonObject
        val tag = root["tag_name"]?.jsonPrimitive?.content?.trim()?.removePrefix("v")
            ?.takeIf { it.isNotBlank() } ?: return null
        val htmlUrl = root["html_url"]?.jsonPrimitive?.content ?: ""
        val apkUrl = root["assets"]?.jsonArray?.firstNotNullOfOrNull { asset ->
            val obj = asset.jsonObject
            val name = obj["name"]?.jsonPrimitive?.content ?: ""
            if (name.endsWith(".apk", ignoreCase = true)) {
                obj["browser_download_url"]?.jsonPrimitive?.content
            } else {
                null
            }
        } ?: return null
        ReleaseInfo(
            version = tag,
            downloadUrl = apkUrl,
            htmlUrl = htmlUrl,
            notes = root["body"]?.jsonPrimitive?.content?.take(500) ?: "",
        )
    }.getOrNull()

    /** Dotted-numeric comparison ("1.10.0" > "1.9.9"); non-numeric segments
     *  compare lexically. Equal or unparsable → not newer. */
    fun isNewer(remoteVersion: String, currentVersion: String): Boolean {
        val remote = remoteVersion.trim().removePrefix("v").split(".", "-")
        val current = currentVersion.trim().removePrefix("v").split(".", "-")
        val size = maxOf(remote.size, current.size)
        for (i in 0 until size) {
            val r = remote.getOrNull(i) ?: "0"
            val c = current.getOrNull(i) ?: "0"
            val rn = r.toIntOrNull()
            val cn = c.toIntOrNull()
            val cmp = if (rn != null && cn != null) rn.compareTo(cn) else r.compareTo(c)
            if (cmp != 0) return cmp > 0
        }
        return false
    }
}
