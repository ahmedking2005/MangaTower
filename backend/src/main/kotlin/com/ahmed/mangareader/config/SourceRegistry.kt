package com.ahmed.mangareader.config

import com.ahmed.mangareader.engine.MadaraConfig
import com.ahmed.mangareader.engine.MadaraSource
import com.ahmed.mangareader.net.MangaHttpClient
import com.ahmed.mangareader.source.AzoraSource
import com.ahmed.mangareader.source.MangaSource
import com.ahmed.mangareader.source.SwatSource
import com.ahmed.mangareader.source.TeamXSource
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

    fun sourceById(id: String): MangaSource? = sources.firstOrNull { it.id == id }

    fun enabledSources(): List<MangaSource> = sources.filter { src ->
        config.sources.firstOrNull { it.id == src.id }?.enabledByDefault ?: true
    }

    private fun instantiate(cfg: SourcesConfig): List<MangaSource> = cfg.sources.map { sc ->
        when (sc.engine) {
            EngineType.AZORA_IKEN -> AzoraSource(sc, http)
            EngineType.SWAT -> SwatSource(sc, http)
            EngineType.TEAMX -> TeamXSource(sc, http)
            EngineType.DILAR -> com.ahmed.mangareader.source.DilarSource(sc, http)
            EngineType.ARES -> com.ahmed.mangareader.source.AresSource(sc, http)
            EngineType.PROCOMIC -> com.ahmed.mangareader.source.ProComicSource(sc, http)
            EngineType.MADARA -> MadaraSource(sc, http, madaraConfigFor(sc.id))
            else -> throw IllegalArgumentException("Unknown engine '${sc.engine}' for source '${sc.id}'")
        }
    }

    private fun madaraConfigFor(sourceId: String): MadaraConfig = when (sourceId) {
        // Lek's theme lazy-loads chapters through admin-ajax.
        "mangalek" -> MadaraConfig(chaptersViaAdminAjax = true)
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
