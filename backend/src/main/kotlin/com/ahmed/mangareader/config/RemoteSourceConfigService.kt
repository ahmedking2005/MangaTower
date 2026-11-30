package com.ahmed.mangareader.config

import kotlinx.serialization.json.Json
import java.io.File

/**
 * Remote source-config service.
 *
 * The list of sources (and their domains) ships inside the app as a bundled
 * `sources.json`, but these sites rotate domains so often that the app must
 * be able to refresh the list without an update:
 *
 *  resolution order: fresh remote copy → locally cached copy → bundled copy.
 * A failed or malformed remote fetch never breaks the app: it falls back
 * silently and keeps the last known-good config.
 */
class RemoteSourceConfigService(
    private val fetchRemote: suspend (String) -> String,
    private val cacheFile: File,
    private val bundled: SourcesConfig = SourceRegistry.loadBundled(),
    private val remoteUrl: String = DEFAULT_REMOTE_URL,
) {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    @Volatile var active: SourcesConfig = loadCached() ?: bundled
        private set

    @Volatile var lastRefreshError: String? = null
        private set

    private fun loadCached(): SourcesConfig? {
        if (!cacheFile.exists()) return null
        return runCatching { json.decodeFromString<SourcesConfig>(cacheFile.readText()) }.getOrNull()
    }

    /** Try to refresh from the remote URL. Returns true when a new config
     *  was applied; on any failure the previous config stays active. */
    suspend fun refresh(): Boolean {
        return try {
            val text = fetchRemote(remoteUrl)
            val parsed = json.decodeFromString<SourcesConfig>(text)
            require(parsed.sources.isNotEmpty()) { "remote config has no sources" }
            // Sanity: every source must carry at least one https domain.
            parsed.sources.forEach { s ->
                require(s.domains.isNotEmpty() && s.domains.all { it.startsWith("https://") }) {
                    "source ${s.id} has invalid domains"
                }
            }
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(text)
            active = parsed
            lastRefreshError = null
            true
        } catch (e: Exception) {
            lastRefreshError = "${e.javaClass.simpleName}: ${e.message}"
            false
        }
    }

    fun registry(http: com.ahmed.mangareader.net.MangaHttpClient): SourceRegistry =
        SourceRegistry(http, active)

    companion object {
        // Real remote config (research batch, 2026-11-30): the bundled
        // sources.json is published in the app's own GitHub repo at
        // config/sources.json, so a source-domain rotation is fixed by
        // editing that one file — no APK update needed. Resolution order
        // stays: fresh remote → local cache → bundled.
        const val DEFAULT_REMOTE_URL =
            "https://raw.githubusercontent.com/ahmedking2005/MangaReader/main/config/sources.json"
    }
}
