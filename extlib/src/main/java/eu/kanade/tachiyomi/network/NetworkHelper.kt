package eu.kanade.tachiyomi.network

import android.content.Context
import okhttp3.OkHttpClient

/**
 * Network service handed to extensions (extensions-lib 1.6).
 *
 * The host overrides [client] by setting [clientProvider] before any
 * extension is loaded, so extension traffic runs on the host's own
 * OkHttpClient (shared cookie jar + real-device user agent). When no
 * provider is installed, a plain client is used.
 */
class NetworkHelper(context: Context) {

    @Volatile
    private var cachedClient: OkHttpClient? = null

    val client: OkHttpClient
        get() = cachedClient ?: synchronized(this) {
            cachedClient ?: (clientProvider?.invoke() ?: OkHttpClient()).also { cachedClient = it }
        }

    companion object {
        /** Host hook: supplies the OkHttpClient extensions must use. */
        @Volatile
        var clientProvider: (() -> OkHttpClient)? = null
    }
}
