package eu.kanade.tachiyomi.host

import android.app.Application
import android.content.Context
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.json.Json
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.FullTypeReference

/**
 * The single entry point the host app uses to wire its services into the
 * extension runtime.
 *
 * Extensions resolve services through Injekt
 * (`InjektKt.getInjekt().getInstance(type)` — the injekt 1.16.1 API their
 * packages link against, verified from dex), so [install] registers the
 * host's [NetworkHelper] and application [Context] there, and also keeps
 * a direct reference for our own HttpSource implementation.
 */
object ExtensionHostServices {

    @Volatile
    private var installedHelper: NetworkHelper? = null

    @Volatile
    private var installed: Boolean = false

    fun install(context: Context, networkHelper: NetworkHelper) {
        installedHelper = networkHelper
        if (!installed) {
            installed = true
            runCatching {
                Injekt.addSingleton(object : FullTypeReference<NetworkHelper>() {}, networkHelper)
            }
            val appContext = context.applicationContext ?: context
            runCatching {
                Injekt.addSingleton(object : FullTypeReference<Context>() {}, appContext)
            }
            (appContext as? Application)?.let { app ->
                runCatching {
                    Injekt.addSingleton(object : FullTypeReference<Application>() {}, app)
                }
            }
            // Extensions also resolve a shared Json instance (the host's
            // configuration: lenient, ignores unknown keys).
            runCatching {
                Injekt.addSingleton(
                    object : FullTypeReference<Json>() {},
                    Json {
                        ignoreUnknownKeys = true
                        isLenient = true
                        coerceInputValues = true
                    },
                )
            }
        }
    }

    /** The installed helper, or a clear error if the host forgot to install one. */
    fun networkHelper(): NetworkHelper =
        installedHelper
            ?: runCatching {
                Injekt.getInstance(object : FullTypeReference<NetworkHelper>() {}.type) as? NetworkHelper
            }.getOrNull()
            ?: throw IllegalStateException("Extension host services are not installed")
}
