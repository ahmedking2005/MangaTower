package com.ahmed.mangareader.config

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
    val notes: String? = null,
) {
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
