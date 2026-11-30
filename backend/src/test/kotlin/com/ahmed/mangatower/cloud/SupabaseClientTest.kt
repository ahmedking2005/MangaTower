package com.ahmed.mangatower.cloud

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** Records requests and replays canned responses, in order. */
private class FakeTransport(vararg responses: SupabaseHttpResponse) : SupabaseTransport {
    val requests = mutableListOf<Triple<String, String, Map<String, String>>>()
    private val queue = ArrayDeque(responses.toList())

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): SupabaseHttpResponse {
        requests += Triple(method, url, headers)
        return queue.removeFirst()
    }

    override suspend fun requestBytes(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
        contentType: String,
    ): SupabaseHttpResponse {
        requests += Triple(method, url, headers)
        return queue.removeFirst()
    }
}

class SupabaseClientTest {

    private val config = SupabaseConfig("https://proj.supabase.co/", "anon-key")

    private val sessionJson = """
        {"access_token":"acc","refresh_token":"ref","expires_in":3600,
         "user":{"id":"uid-1","email":"a@b.c"}}
    """.trimIndent()

    @Test
    fun `sign in parses the session and targets the token endpoint`() = runTest {
        val transport = FakeTransport(SupabaseHttpResponse(200, sessionJson))
        val client = SupabaseClient(config, transport)
        val result = client.signIn("a@b.c", "secret")
        val session = (result as CloudResult.Ok).value
        assertEquals("uid-1", session.userId)
        assertEquals("acc", session.accessToken)
        val (method, url, headers) = transport.requests.single()
        assertEquals("POST", method)
        assertTrue(url.startsWith("https://proj.supabase.co/auth/v1/token?grant_type=password"))
        assertEquals("anon-key", headers["apikey"])
    }

    @Test
    fun `sign in with bad credentials maps to INVALID_CREDENTIALS`() = runTest {
        val transport = FakeTransport(
            SupabaseHttpResponse(400, """{"error_code":"invalid_credentials","msg":"Invalid login credentials"}"""),
        )
        val client = SupabaseClient(config, transport)
        val result = client.signIn("a@b.c", "wrong")
        assertEquals(CloudErrorKind.INVALID_CREDENTIALS, (result as CloudResult.Err).kind)
    }

    @Test
    fun `sign up without a session means confirmation required`() = runTest {
        val transport = FakeTransport(
            SupabaseHttpResponse(200, """{"id":"uid-1","email":"a@b.c","identities":[]}"""),
        )
        val client = SupabaseClient(config, transport)
        val result = client.signUp("a@b.c", "secret123")
        assertTrue((result as CloudResult.Ok).value is SignUpOutcome.ConfirmationRequired)
    }

    @Test
    fun `sign up duplicate maps to USER_EXISTS`() = runTest {
        val transport = FakeTransport(
            SupabaseHttpResponse(422, """{"error_code":"user_already_exists","msg":"User already registered"}"""),
        )
        val client = SupabaseClient(config, transport)
        val result = client.signUp("a@b.c", "secret123")
        assertEquals(CloudErrorKind.USER_EXISTS, (result as CloudResult.Err).kind)
    }

    @Test
    fun `fetch rows sends the user filter and bearer token`() = runTest {
        val body = """[{"user_id":"uid-1","work_key":"w:a","chapter_key":"ch-1","page":4,"updated_at":"2026-11-30T10:00:00Z"}]"""
        val transport = FakeTransport(SupabaseHttpResponse(200, body))
        val client = SupabaseClient(config, transport)
        val result = client.fetchOwnRows<ProgressRow>("progress", "user_id", "uid-1", "acc")
        val rows = (result as CloudResult.Ok).value
        assertEquals(1, rows.size)
        assertEquals("ch-1", rows.single().chapterKey)
        val (_, url, headers) = transport.requests.single()
        assertTrue(url.contains("user_id=eq.uid-1"))
        assertEquals("Bearer acc", headers["Authorization"])
    }

    @Test
    fun `expired session on rest maps to SESSION_EXPIRED`() = runTest {
        val transport = FakeTransport(SupabaseHttpResponse(401, """{"code":"PGRST301","message":"JWT expired"}"""))
        val client = SupabaseClient(config, transport)
        val result = client.fetchOwnRows<ProgressRow>("progress", "user_id", "uid-1", "old")
        assertEquals(CloudErrorKind.SESSION_EXPIRED, (result as CloudResult.Err).kind)
    }

    @Test
    fun `avatar upload returns the public url and upserts`() = runTest {
        val transport = FakeTransport(SupabaseHttpResponse(200, """{"Key":"avatars/uid-1/avatar.jpg"}"""))
        val client = SupabaseClient(config, transport)
        val result = client.uploadAvatar("uid-1", byteArrayOf(1, 2, 3), "acc")
        assertEquals(
            "https://proj.supabase.co/storage/v1/object/public/avatars/uid-1/avatar.jpg",
            (result as CloudResult.Ok).value,
        )
        val (_, url, headers) = transport.requests.single()
        assertTrue(url.endsWith("/storage/v1/object/avatars/uid-1/avatar.jpg"))
        assertEquals("true", headers["x-upsert"])
    }

    @Test
    fun `transport failure maps to NETWORK`() = runTest {
        val transport = object : SupabaseTransport {
            override suspend fun request(
                method: String, url: String, headers: Map<String, String>, body: String?,
            ): SupabaseHttpResponse = throw java.io.IOException("no route")

            override suspend fun requestBytes(
                method: String, url: String, headers: Map<String, String>,
                body: ByteArray, contentType: String,
            ): SupabaseHttpResponse = throw java.io.IOException("no route")
        }
        val client = SupabaseClient(config, transport)
        val result = client.signIn("a@b.c", "secret")
        assertEquals(CloudErrorKind.NETWORK, (result as CloudResult.Err).kind)
    }
}
