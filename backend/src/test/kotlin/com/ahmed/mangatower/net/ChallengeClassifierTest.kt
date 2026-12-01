package com.ahmed.mangatower.net

import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

class ChallengeClassifierTest {

    private val cloudflareChallengeBody = """
        <!DOCTYPE html><html><head><title>Just a moment...</title></head>
        <body><script src="/cdn-cgi/challenge-platform/h/g/orchestrate/chl_page/v1"></script></body></html>
    """.trimIndent()

    @Test
    fun `cf-mitigated challenge header is definitive`() {
        assertTrue(
            ChallengeClassifier.isChallenge(
                403, mapOf("cf-mitigated" to "challenge", "server" to "cloudflare"), "anything",
            ),
        )
        // Header names are matched case-insensitively.
        assertTrue(
            ChallengeClassifier.isChallenge(403, mapOf("Cf-Mitigated" to "challenge"), ""),
        )
    }

    @Test
    fun `cloudflare just-a-moment 403 body is a challenge`() {
        assertTrue(ChallengeClassifier.isChallenge(403, mapOf("server" to "cloudflare"), cloudflareChallengeBody))
        assertTrue(ChallengeClassifier.isChallenge(503, emptyMap(), cloudflareChallengeBody))
    }

    @Test
    fun `plain API errors are not challenges`() {
        // ProComic's own token refusal: JSON, no challenge markers.
        assertFalse(
            ChallengeClassifier.isChallenge(403, mapOf("server" to "cloudflare"), """{"message":"Turnstile token required"}"""),
        )
        assertFalse(ChallengeClassifier.isChallenge(404, emptyMap(), """{"error":"not found"}"""))
        assertFalse(ChallengeClassifier.isChallenge(500, emptyMap(), "Internal Server Error"))
    }

    @Test
    fun `challenge markers on a 200 are not classified here`() {
        // Successful bodies are the sources' own looksLikeChallenge check.
        assertFalse(ChallengeClassifier.isChallenge(200, emptyMap(), cloudflareChallengeBody))
    }

    @Test
    fun `403 from a non-cloudflare server without markers is not a challenge`() {
        assertFalse(ChallengeClassifier.isChallenge(403, mapOf("server" to "nginx"), "<html>Forbidden</html>"))
    }

    @Test
    fun `transport failures are recognised`() {
        assertTrue(NetworkErrors.isTransportFailure(UnknownHostException("no dns")))
        assertTrue(NetworkErrors.isTransportFailure(ConnectException("refused")))
        assertTrue(NetworkErrors.isTransportFailure(SocketTimeoutException("slow")))
        assertTrue(NetworkErrors.isTransportFailure(IOException("connection reset")))
        assertFalse(NetworkErrors.isTransportFailure(IOException("HTTP 500 for https://x")))
        assertFalse(NetworkErrors.isTransportFailure(ChallengeResponseException("https://x", 403)))
        assertFalse(NetworkErrors.isTransportFailure(IllegalStateException("bug")))
    }
}
