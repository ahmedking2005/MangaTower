package com.ahmed.mangatower.cloud

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.SecureRandom

/** Records requests (bodies included) and replays canned responses. */
private class RecordingTransport(vararg responses: SupabaseHttpResponse) : SupabaseTransport {
    data class Call(val method: String, val url: String, val body: String?)

    val calls = mutableListOf<Call>()
    private val queue = ArrayDeque(responses.toList())

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): SupabaseHttpResponse {
        calls += Call(method, url, body)
        return queue.removeFirst()
    }

    override suspend fun requestBytes(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
        contentType: String,
    ): SupabaseHttpResponse {
        calls += Call(method, url, null)
        return queue.removeFirst()
    }
}

class GoogleAuthTest {

    // ------------------------------------------------------------ PKCE

    @Test
    fun `generated verifier is 43 url-safe chars and valid`() {
        val verifier = GoogleAuth.generateCodeVerifier(SecureRandom())
        assertEquals(43, verifier.length)
        assertTrue(GoogleAuth.isValidCodeVerifier(verifier))
    }

    @Test
    fun `generated verifiers differ between calls`() {
        val random = SecureRandom()
        val a = GoogleAuth.generateCodeVerifier(random)
        val b = GoogleAuth.generateCodeVerifier(random)
        assertNotEquals(a, b)
    }

    @Test
    fun `verifier validity rejects short long and bad-charset values`() {
        assertFalse(GoogleAuth.isValidCodeVerifier("too-short"))
        assertFalse(GoogleAuth.isValidCodeVerifier("a".repeat(129)))
        assertFalse(GoogleAuth.isValidCodeVerifier("a".repeat(42) + "+")) // '+' is not in the RFC charset
        assertFalse(GoogleAuth.isValidCodeVerifier("a".repeat(42) + " "))
        assertTrue(GoogleAuth.isValidCodeVerifier("a".repeat(43)))
        assertTrue(GoogleAuth.isValidCodeVerifier("a".repeat(128)))
        assertTrue(GoogleAuth.isValidCodeVerifier("ABCabc012-._~" + "x".repeat(30)))
    }

    @Test
    fun `s256 challenge matches the RFC 7636 test vector`() {
        // RFC 7636 Appendix B.
        val verifier = "dBjftJeZ4CVP-mB92K27uhbUJU1p1r_wW1gFWFOEjXk"
        assertEquals(
            "E9Melhoa2OwvFrEMTJguCHaoeK1t8URWbuGJSstw-cM",
            GoogleAuth.codeChallengeS256(verifier),
        )
    }

    // ------------------------------------------------------- authorize URL

    @Test
    fun `authorize url targets gotrue with google pkce parameters`() {
        val url = GoogleAuth.buildAuthorizeUrl(
            "https://proj.supabase.co/",
            GoogleAuth.REDIRECT_URI,
            "challenge-123",
        )
        assertTrue(url.startsWith("https://proj.supabase.co/auth/v1/authorize?"))
        assertTrue(url.contains("provider=google"))
        assertTrue(url.contains("redirect_to=com.ahmed.mangatower%3A%2F%2Fauth-callback"))
        assertTrue(url.contains("code_challenge=challenge-123"))
        assertTrue(url.contains("code_challenge_method=s256"))
    }

    @Test
    fun `client authorize url uses the project base and fixed redirect`() {
        val client = SupabaseClient(
            SupabaseConfig("https://proj.supabase.co/", "anon-key"),
            RecordingTransport(),
        )
        val url = client.googleAuthorizeUrl("chal")
        assertTrue(url.startsWith("https://proj.supabase.co/auth/v1/authorize?provider=google"))
        assertTrue(url.contains("redirect_to=com.ahmed.mangatower%3A%2F%2Fauth-callback"))
    }

    // ------------------------------------------------------ redirect parse

    @Test
    fun `redirect matcher accepts only the app callback`() {
        assertTrue(GoogleAuth.isAuthRedirect("com.ahmed.mangatower://auth-callback?code=x"))
        assertFalse(GoogleAuth.isAuthRedirect("com.ahmed.mangatower://other?code=x"))
        assertFalse(GoogleAuth.isAuthRedirect("https://auth-callback?code=x"))
        assertFalse(GoogleAuth.isAuthRedirect("not a uri"))
    }

    @Test
    fun `pkce redirect parses the code from the query`() {
        val parsed = GoogleAuth.parseRedirect(
            "com.ahmed.mangatower://auth-callback?code=pkce-code-1",
        )
        assertEquals(AuthRedirect.Code("pkce-code-1"), parsed)
    }

    @Test
    fun `implicit redirect parses tokens from the fragment`() {
        val parsed = GoogleAuth.parseRedirect(
            "com.ahmed.mangatower://auth-callback#access_token=acc&refresh_token=ref" +
                "&expires_in=7200&token_type=bearer",
        )
        assertEquals(AuthRedirect.Tokens("acc", "ref", 7200L), parsed)
    }

    @Test
    fun `implicit redirect defaults expiry to one hour`() {
        val parsed = GoogleAuth.parseRedirect(
            "com.ahmed.mangatower://auth-callback#access_token=acc&refresh_token=ref",
        )
        assertEquals(AuthRedirect.Tokens("acc", "ref", 3600L), parsed)
    }

    @Test
    fun `access denied in query is a cancellation`() {
        val parsed = GoogleAuth.parseRedirect(
            "com.ahmed.mangatower://auth-callback?error=access_denied&error_code=access_denied" +
                "&error_description=User+denied",
        )
        assertEquals(AuthRedirect.Failure(cancelled = true), parsed)
    }

    @Test
    fun `server error in fragment is a non-cancellation failure`() {
        val parsed = GoogleAuth.parseRedirect(
            "com.ahmed.mangatower://auth-callback#error=server_error&error_description=boom",
        )
        assertEquals(AuthRedirect.Failure(cancelled = false), parsed)
    }

    @Test
    fun `unrelated or empty redirects parse as Empty`() {
        assertEquals(AuthRedirect.Empty, GoogleAuth.parseRedirect("com.ahmed.mangatower://auth-callback"))
        assertEquals(AuthRedirect.Empty, GoogleAuth.parseRedirect("com.ahmed.mangatower://auth-callback?foo=bar"))
        assertEquals(AuthRedirect.Empty, GoogleAuth.parseRedirect(":::not a uri"))
    }

    // -------------------------------------------------------- client calls

    @Test
    fun `pkce exchange posts auth_code and verifier and parses session with metadata`() = runTest {
        val body = """
            {"access_token":"acc","refresh_token":"ref","expires_in":3600,
             "user":{"id":"uid-9","email":"g@b.c",
                     "user_metadata":{"full_name":"Gina User",
                                      "avatar_url":"https://img.example/g.png"}}}
        """.trimIndent()
        val transport = RecordingTransport(SupabaseHttpResponse(200, body))
        val client = SupabaseClient(SupabaseConfig("https://proj.supabase.co/", "anon-key"), transport)
        val result = client.exchangePkceCode("the-code", "the-verifier")
        val session = (result as CloudResult.Ok).value
        assertEquals("uid-9", session.userId)
        assertEquals("g@b.c", session.email)
        assertEquals("Gina User", session.providerDisplayName)
        assertEquals("https://img.example/g.png", session.providerAvatarUrl)
        val call = transport.calls.single()
        assertEquals("POST", call.method)
        assertTrue(call.url.endsWith("/auth/v1/token?grant_type=pkce"))
        assertTrue(call.body!!.contains("\"auth_code\":\"the-code\""))
        assertTrue(call.body.contains("\"code_verifier\":\"the-verifier\""))
    }

    @Test
    fun `pkce exchange rejection maps through the auth error kinds`() = runTest {
        val transport = RecordingTransport(
            SupabaseHttpResponse(400, """{"error_code":"invalid_credentials","msg":"Invalid login credentials"}"""),
        )
        val client = SupabaseClient(SupabaseConfig("https://proj.supabase.co/", "anon-key"), transport)
        val result = client.exchangePkceCode("bad", "verifier")
        assertEquals(CloudErrorKind.INVALID_CREDENTIALS, (result as CloudResult.Err).kind)
    }

    @Test
    fun `fetch user parses metadata name and picture fallbacks`() = runTest {
        val body = """
            {"id":"uid-9","email":"g@b.c",
             "user_metadata":{"name":"Gina U","picture":"https://img.example/p.png"}}
        """.trimIndent()
        val transport = RecordingTransport(SupabaseHttpResponse(200, body))
        val client = SupabaseClient(SupabaseConfig("https://proj.supabase.co/", "anon-key"), transport)
        val user = (client.fetchUser("acc") as CloudResult.Ok).value
        assertEquals("uid-9", user.id)
        assertEquals("Gina U", user.displayName)
        assertEquals("https://img.example/p.png", user.avatarUrl)
        val call = transport.calls.single()
        assertEquals("GET", call.method)
        assertTrue(call.url.endsWith("/auth/v1/user"))
    }

    @Test
    fun `fetch user with a dead token maps to SESSION_EXPIRED`() = runTest {
        val transport = RecordingTransport(
            SupabaseHttpResponse(401, """{"code":401,"msg":"Invalid JWT"}"""),
        )
        val client = SupabaseClient(SupabaseConfig("https://proj.supabase.co/", "anon-key"), transport)
        val result = client.fetchUser("old")
        assertEquals(CloudErrorKind.SESSION_EXPIRED, (result as CloudResult.Err).kind)
    }
}
