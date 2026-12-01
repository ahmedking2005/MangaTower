package com.ahmed.mangatower.ext

/** Constants + trust check for the extension repository. */
object ExtensionRepo {

    /** The repo index lives on the `repo` BRANCH of the extensions repo (not a directory). */
    const val INDEX_URL = "https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json"

    /**
     * SHA-256 fingerprint of the signing certificate every repo extension
     * must carry. Copied exactly from the `signingKey` field of the index
     * fetched 2026-12-01 (research/v2-ext/index.json) and verified against
     * downloaded packages' signer certificates in the same research pass.
     */
    const val EXPECTED_SIGNING_KEY_SHA256 =
        "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2"

    /**
     * True iff [certSha256Hex] is the expected signer fingerprint. The
     * comparison is case-insensitive and ignores separators (`:`, spaces,
     * dashes) so both raw hex and keytool-style colon-separated output match.
     */
    fun isTrustedSigner(certSha256Hex: String): Boolean =
        normalize(certSha256Hex) == normalize(EXPECTED_SIGNING_KEY_SHA256)

    private fun normalize(value: String): String =
        value.filter { it.isLetterOrDigit() }.lowercase()
}
