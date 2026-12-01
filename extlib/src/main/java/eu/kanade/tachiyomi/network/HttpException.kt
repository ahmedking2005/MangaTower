package eu.kanade.tachiyomi.network

/**
 * Exception that handles HTTP codes considered not successful by OkHttp.
 * Standardised error across extensions (extensions-lib 1.6).
 */
class HttpException(val code: Int) : IllegalStateException("HTTP error $code")
