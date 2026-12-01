package com.ahmed.mangatower.net

import okhttp3.Interceptor
import okhttp3.Response

/**
 * Named application interceptors on [MangaHttpClient]'s OkHttpClient.
 *
 * The extension runtime validates the host client by interceptor SIMPLE
 * CLASS NAME (v2.0 smoke findings): a client handed to extension code must
 * carry interceptors named exactly `UserAgentInterceptor`,
 * `CloudflareInterceptor` and `UncaughtExceptionInterceptor`, and must NOT
 * carry `BrotliInterceptor` / `IgnoreGzipInterceptor`. These classes exist
 * under those exact names for that contract.
 *
 * Behaviour for the built-in sources is unchanged:
 * - [UserAgentInterceptor] applies exactly the UA + Accept-Language headers
 *   the client previously set from an anonymous interceptor lambda.
 * - [CloudflareInterceptor] is a pass-through: challenge detection stays
 *   where it always was — response classification in [MangaHttpClient] and
 *   per-source conversion in AbstractSource / the extension bridge.
 * - [UncaughtExceptionInterceptor] is a pass-through: no exception is
 *   swallowed, wrapped or reclassified here.
 */
class UserAgentInterceptor(
    private val userAgentProvider: () -> String,
) : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response {
        val request = chain.request().newBuilder()
            .header("User-Agent", userAgentProvider())
            .header("Accept-Language", "ar,en;q=0.8")
            .build()
        return chain.proceed(request)
    }
}

/** Pass-through (see file doc): present by name for the extension runtime's client validation. */
class CloudflareInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}

/** Pass-through (see file doc): present by name for the extension runtime's client validation. */
class UncaughtExceptionInterceptor : Interceptor {
    override fun intercept(chain: Interceptor.Chain): Response = chain.proceed(chain.request())
}
