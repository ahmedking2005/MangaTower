package com.ahmed.mangatower.cloud

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64

/** Outcome of parsing the OAuth redirect that returns the user from the
 *  browser to the app. Only coarse shapes are carried — the raw `error`
 *  text is reduced to "was this a user cancellation" so no server text
 *  can ever reach the UI (the v1.2.1 rule). */
sealed interface AuthRedirect {
    /** PKCE success: an authorization code to exchange. */
    data class Code(val code: String) : AuthRedirect

    /** Implicit fallback: tokens delivered in the fragment. */
    data class Tokens(
        val accessToken: String,
        val refreshToken: String,
        val expiresInSeconds: Long,
    ) : AuthRedirect

    /** The provider returned an error (in query or fragment). */
    data class Failure(val cancelled: Boolean) : AuthRedirect

    /** Nothing auth-shaped in the URI at all. */
    data object Empty : AuthRedirect
}

/**
 * Google sign-in over Supabase OAuth (v1.4.1), PKCE flow — pure logic
 * only: verifier/challenge generation, the authorize URL, and redirect
 * parsing. The network exchange lives in [SupabaseClient]; the browser
 * round-trip lives in the app. Everything here is unit-tested offline.
 */
object GoogleAuth {

    /** The allow-listed redirect target registered in Supabase Auth:
     *  a custom scheme equal to the applicationId, so no other app can
     *  claim it, with host `auth-callback`. */
    const val REDIRECT_URI: String = "com.ahmed.mangatower://auth-callback"
    const val REDIRECT_SCHEME: String = "com.ahmed.mangatower"
    const val REDIRECT_HOST: String = "auth-callback"

    /** 32 random bytes → a 43-character verifier (RFC 7636 §4.1). */
    fun generateCodeVerifier(random: SecureRandom = SecureRandom()): String {
        val bytes = ByteArray(32)
        random.nextBytes(bytes)
        return base64Url(bytes)
    }

    /** RFC 7636 §4.1: 43–128 chars of [A-Z a-z 0-9 - . _ ~]. */
    fun isValidCodeVerifier(verifier: String): Boolean =
        verifier.length in 43..128 && verifier.all {
            it in 'A'..'Z' || it in 'a'..'z' || it in '0'..'9' || it in "-._~"
        }

    /** S256 challenge: BASE64URL(SHA-256(verifier)) without padding. */
    fun codeChallengeS256(verifier: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(verifier.toByteArray(Charsets.US_ASCII))
        return base64Url(digest)
    }

    /** GoTrue authorize URL for the Google provider with a PKCE
     *  challenge. Opened in a Custom Tab by the app. */
    fun buildAuthorizeUrl(base: String, redirectTo: String, codeChallenge: String): String =
        base.trimEnd('/') + "/auth/v1/authorize?provider=google" +
            "&redirect_to=" + urlEncode(redirectTo) +
            "&code_challenge=" + urlEncode(codeChallenge) +
            "&code_challenge_method=s256"

    /** True when [uri] is this app's OAuth return address. */
    fun isAuthRedirect(uri: String): Boolean {
        val parsed = runCatching { URI(uri) }.getOrNull() ?: return false
        return parsed.scheme == REDIRECT_SCHEME && parsed.host == REDIRECT_HOST
    }

    /**
     * Parse the return URI. Success arrives as `?code=…` (PKCE) in the
     * query; the implicit fallback carries tokens in the `#fragment`;
     * failures may put `error=…` in either part. Query values use form
     * decoding (`+` = space); fragment values keep `+` literal, as
     * fragments are not form-encoded.
     */
    fun parseRedirect(uri: String): AuthRedirect {
        val parsed = runCatching { URI(uri) }.getOrNull() ?: return AuthRedirect.Empty
        val query = parseParams(parsed.rawQuery, plusAsSpace = true)
        val fragment = parseParams(parsed.rawFragment, plusAsSpace = false)

        val error = fragment["error"] ?: query["error"]
        val errorCode = fragment["error_code"] ?: query["error_code"]
        if (error != null || errorCode != null) {
            return AuthRedirect.Failure(
                cancelled = error == "access_denied" || errorCode == "access_denied",
            )
        }
        val code = query["code"] ?: fragment["code"]
        if (!code.isNullOrEmpty()) return AuthRedirect.Code(code)

        val access = fragment["access_token"] ?: query["access_token"]
        val refresh = fragment["refresh_token"] ?: query["refresh_token"]
        if (!access.isNullOrEmpty() && !refresh.isNullOrEmpty()) {
            val expires = (fragment["expires_in"] ?: query["expires_in"])
                ?.toLongOrNull() ?: 3600L
            return AuthRedirect.Tokens(access, refresh, expires)
        }
        return AuthRedirect.Empty
    }

    private fun parseParams(raw: String?, plusAsSpace: Boolean): Map<String, String> {
        if (raw.isNullOrEmpty()) return emptyMap()
        return raw.split('&').mapNotNull { part ->
            val idx = part.indexOf('=')
            if (idx < 0) return@mapNotNull null
            val key = decode(part.substring(0, idx), plusAsSpace)
            val value = decode(part.substring(idx + 1), plusAsSpace)
            key to value
        }.toMap()
    }

    private fun decode(value: String, plusAsSpace: Boolean): String = runCatching {
        if (plusAsSpace) {
            URLDecoder.decode(value, "UTF-8")
        } else {
            // Percent-decode only; a literal '+' in a fragment is data.
            val bytes = java.io.ByteArrayOutputStream()
            var i = 0
            while (i < value.length) {
                val c = value[i]
                if (c == '%' && i + 2 < value.length) {
                    val hex = value.substring(i + 1, i + 3).toIntOrNull(16)
                    if (hex != null) {
                        bytes.write(hex)
                        i += 3
                        continue
                    }
                }
                bytes.write(c.toString().toByteArray(Charsets.UTF_8))
                i++
            }
            bytes.toString("UTF-8")
        }
    }.getOrDefault(value)

    private fun base64Url(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun urlEncode(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
}
