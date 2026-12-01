package com.ahmed.mangatower.config

import com.ahmed.mangatower.engine.MadaraConfig
import com.ahmed.mangatower.engine.MadaraSource
import com.ahmed.mangatower.net.MangaHttpClient
import com.ahmed.mangatower.source.AzoraSource
import com.ahmed.mangatower.source.MangaSource
import com.ahmed.mangatower.source.SwatSource
import com.ahmed.mangatower.source.TeamXSource
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Loads [SourcesConfig] (bundled `sources.json`, a local override file, or a
 * remote copy fetched by the app) and instantiates sources from it.
 *
 * Applying a new config at runtime is the whole point: when a site rotates
 * its domain, only this JSON changes — no app update.
 */
class SourceRegistry(
    private val http: MangaHttpClient = MangaHttpClient(),
    initial: SourcesConfig = loadBundled(),
) {
    @Volatile var config: SourcesConfig = initial
        private set

    @Volatile var sources: List<MangaSource> = instantiate(initial)
        private set

    fun applyRemoteConfig(newConfig: SourcesConfig) {
        config = newConfig
        sources = instantiate(newConfig)
    }

    fun applyRemoteJson(jsonText: String) = applyRemoteConfig(decode(jsonText))

    /**
     * A derived registry (v1.1 source management): per-source manual domain
     * overrides are prepended to that source's domain list, and user-added
     * custom sources (generic Madara configs) are appended. The base
     * registry (and its remote-config behaviour) is left untouched.
     */
    fun derive(
        domainOverrides: Map<String, String> = emptyMap(),
        customs: List<SourceConfig> = emptyList(),
    ): SourceRegistry {
        val mapped = config.sources.map { sc ->
            val override = domainOverrides[sc.id]?.trim()?.trimEnd('/')
            if (!override.isNullOrBlank() && override != sc.domains.firstOrNull()) {
                sc.copy(domains = (listOf(override) + sc.domains).distinct())
            } else sc
        }
        val customConfigs = customs.filter { c -> mapped.none { it.id == c.id } }
        if (mapped == config.sources && customConfigs.isEmpty()) return this
        return SourceRegistry(http, SourcesConfig(config.version, mapped + customConfigs))
    }

    fun sourceById(id: String): MangaSource? = sources.firstOrNull { it.id == id }

    fun enabledSources(): List<MangaSource> = sources.filter { src ->
        config.sources.firstOrNull { it.id == src.id }?.enabledByDefault ?: true
    }

    private fun instantiate(cfg: SourcesConfig): List<MangaSource> = cfg.sources.map { sc ->
        when (sc.engine) {
            EngineType.AZORA_IKEN -> AzoraSource(sc, http)
            EngineType.SWAT -> SwatSource(sc, http)
            EngineType.TEAMX -> TeamXSource(sc, http)
            EngineType.DILAR -> com.ahmed.mangatower.source.DilarSource(sc, http)
            EngineType.ARES -> com.ahmed.mangatower.source.AresSource(sc, http)
            EngineType.PROCOMIC -> com.ahmed.mangatower.source.ProComicSource(sc, http)
            EngineType.MANGATIME -> com.ahmed.mangatower.source.MangaTimeSource(sc, http)
            EngineType.MANGAVERSE -> com.ahmed.mangatower.source.MangaDarSource(sc, http)
            EngineType.MADARA -> MadaraSource(sc, http, madaraConfigFor(sc.id))
            else -> throw IllegalArgumentException("Unknown engine '${sc.engine}' for source '${sc.id}'")
        }
    }

    private fun madaraConfigFor(sourceId: String): MadaraConfig = when (sourceId) {
        // Lek's theme lazy-loads chapters through admin-ajax.
        "mangalek" -> MadaraConfig(chaptersViaAdminAjax = true)
        // Hizo Manga (v1.4.3): series live under /content/<numeric-id>
        // while the archive/listing page is /series/ — verified live
        // 2026-12-01 (listing cards, series details, 119 inline chapters
        // on one series page). Its admin-ajax bulk endpoint rejects our
        // probe (HTTP 400), so chapters stay on the inline/ajax path.
        "hizomanga" -> MadaraConfig(mangaPath = "content", listingPath = "series")
        else -> MadaraConfig()
    }

    companion object {
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun decode(text: String): SourcesConfig = json.decodeFromString<SourcesConfig>(text)

        fun loadBundled(): SourcesConfig {
            val stream = SourceRegistry::class.java.getResourceAsStream("/sources.json")
                ?: error("sources.json missing from classpath")
            return decode(stream.readBytes().decodeToString())
        }

        fun loadFromFile(file: File): SourcesConfig = decode(file.readText())
    }
}
