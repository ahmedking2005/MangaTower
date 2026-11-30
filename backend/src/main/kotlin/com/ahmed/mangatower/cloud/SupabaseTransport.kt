package com.ahmed.mangatower.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** One raw HTTP exchange with the Supabase REST/Auth/Storage endpoints. */
data class SupabaseHttpResponse(val code: Int, val body: String)

/**
 * Transport boundary for the Supabase client: the production implementation
 * rides the app's shared OkHttp client; unit tests substitute a fake, so
 * the client's request shaping and error mapping stay verifiable offline.
 */
interface SupabaseTransport {
    suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): SupabaseHttpResponse

    suspend fun requestBytes(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
        contentType: String,
    ): SupabaseHttpResponse
}

class OkHttpSupabaseTransport(
    private val client: OkHttpClient = OkHttpClient(),
) : SupabaseTransport {

    override suspend fun request(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
    ): SupabaseHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        when (method.uppercase()) {
            "GET" -> builder.get()
            "DELETE" -> builder.delete()
            "POST" -> builder.post(
                (body ?: "").toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            "PATCH" -> builder.patch(
                (body ?: "").toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            "PUT" -> builder.put(
                (body ?: "").toRequestBody("application/json; charset=utf-8".toMediaType()),
            )
            else -> builder.method(method, body?.toRequestBody("application/json".toMediaType()))
        }
        client.newCall(builder.build()).execute().use { resp ->
            SupabaseHttpResponse(resp.code, resp.body?.string().orEmpty())
        }
    }

    override suspend fun requestBytes(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: ByteArray,
        contentType: String,
    ): SupabaseHttpResponse = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (k, v) -> builder.header(k, v) }
        builder.method(method.uppercase(), body.toRequestBody(contentType.toMediaType()))
        client.newCall(builder.build()).execute().use { resp ->
            SupabaseHttpResponse(resp.code, resp.body?.string().orEmpty())
        }
    }
}
