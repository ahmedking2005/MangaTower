package eu.kanade.tachiyomi.network

import android.content.Context

/**
 * JavaScript evaluation for extensions (extensions-lib 1.6).
 *
 * This host does not bundle a JavaScript engine in stage 1: [evaluate]
 * delegates to a host-installed [evaluator] when present and throws
 * [UnsupportedOperationException] otherwise, failing only the call that
 * needed it (documented stage-1 limit).
 */
class JavaScriptEngine(context: Context) {

    @Suppress("UNCHECKED_CAST")
    suspend fun <T> evaluate(script: String): T {
        val ev = evaluator
            ?: throw UnsupportedOperationException("JavaScript evaluation is not available in this host")
        return ev(script) as T
    }

    companion object {
        /** Host hook: an optional JS evaluator installed by the app. */
        @Volatile
        var evaluator: (suspend (String) -> Any?)? = null
    }
}
