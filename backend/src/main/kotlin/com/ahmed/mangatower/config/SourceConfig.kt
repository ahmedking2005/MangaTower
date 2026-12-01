package com.ahmed.mangatower.config

import kotlinx.serialization.Serializable

/** Engine kinds the registry knows how to instantiate. */
object EngineType {
    const val MADARA = "madara"          // generic WordPress wp-manga engine
    const val AZORA_IKEN = "azora-iken"  // Azora's JSON API (api.<domain>)
    const val SWAT = "swat"              // dedicated parser
    const val TEAMX = "teamx"            // dedicated parser (olympustaff.com)
    const val DILAR = "dilar"            // dedicated parser (dilar.tube JSON API)
    const val ARES = "ares"              // dedicated parser (fl-ares.com)
    const val PROCOMIC = "procomic"      // dedicated parser (procomic.pro JSON API)
    const val MANGATIME = "mangatime"    // dedicated parser (mangatime.org tRPC API)
    const val MANGAVERSE = "mangaverse"  // wp-manga + MangaVerse theme (mangadar.com)
}

/**
 * One source entry of the remote-configurable source list.
 *
 * These sites rotate domains constantly (Azora: azoramanga → azoramoon →
 * azorafly; Lek: lekmanga.net → mangalik.net…), so [domains] is an ordered
 * fallback list and the whole file can be replaced at runtime from a remote
 * copy without shipping an app update.
 */
@Serializable
data class SourceConfig(
    val id: String,
    val name: String,
    /** Candidate base URLs (no trailing slash), tried in order. */
    val domains: List<String>,
    val engine: String,
    val enabledByDefault: Boolean = true,
    /** Site sits behind an anti-bot shield; a WebView verification may be
     *  needed before requests succeed (cookies then live in the shared jar). */
    val needsCaptcha: Boolean = false,
    /** Alternate domains that serve the SAME catalogue (mirrors). Requests may
     *  be served by any of them; they are not separate sources. */
    val mirrorDomains: List<String> = emptyList(),
    /** Translation language code this source publishes in (v1.3.0), e.g.
     *  "ar" — every built-in source is an Arabic-translation site. Null =
     *  unknown (user-added custom sources). */
    val language: String? = "ar",
    /** Which source set this entry belongs to (v2.1 stage 3): the
     *  [SourceLibrary] config value — "app" for the original built-ins
     *  (and the default for older config files), "alt" for the
     *  alternative set re-implemented in v2.1. Extension sources do not
     *  live in this config; they are always [SourceLibrary.EXTENDED]. */
    val library: String = SourceLibrary.APP.configValue,
    val notes: String? = null,
) {
    /** The parsed source set of this entry (never fails: unknown → APP). */
    @kotlinx.serialization.Transient
    val librarySet: SourceLibrary = SourceLibrary.fromConfig(library)
    /** Index of the domain currently in use; the registry moves it on failure. */
    @kotlinx.serialization.Transient
    var activeDomainIndex: Int = 0

    val activeBaseUrl: String
        get() = domains.getOrElse(activeDomainIndex) { domains.first() }.trimEnd('/')
}

@Serializable
data class SourcesConfig(
    val version: Int = 1,
    val sources: List<SourceConfig> = emptyList(),
)

/**
 * A user-added source (v1.1, Settings → إدارة المصادر → إضافة موقع). Only
 * sites running the generic wp-manga/Madara engine can be added; the app
 * probes compatibility before creating one of these. Stored in the app
 * settings so it survives restarts and participates in search / latest /
 * toggles / reorder exactly like a built-in source.
 */
@Serializable
data class CustomSourceDef(
    val id: String,
    val name: String,
    val baseUrl: String,
) {
    fun toConfig(): SourceConfig = SourceConfig(
        id = id,
        name = name,
        domains = listOf(baseUrl.trimEnd('/')),
        engine = EngineType.MADARA,
        language = null,
        notes = "user-added custom source",
    )

    companion object {
        fun idFor(baseUrl: String): String {
            val host = runCatching {
                java.net.URI(baseUrl.trim()).host ?: baseUrl
            }.getOrDefault(baseUrl).removePrefix("www.")
            return "custom-" + host.replace(Regex("[^a-zA-Z0-9]+"), "-").trim('-').lowercase()
        }

        /** Normalise a user-pasted URL to a scheme + host root, or null. */
        fun normalizeBaseUrl(raw: String): String? {
            var text = raw.trim()
            if (text.isBlank()) return null
            if (!text.contains("://")) text = "https://$text"
            val uri = runCatching { java.net.URI(text) }.getOrNull() ?: return null
            val host = uri.host ?: return null
            val scheme = if (uri.scheme.equals("http", true)) "http" else "https"
            val port = if (uri.port > 0) ":${uri.port}" else ""
            return "$scheme://$host$port"
        }
    }
}
