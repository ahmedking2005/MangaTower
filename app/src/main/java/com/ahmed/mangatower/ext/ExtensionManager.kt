package com.ahmed.mangatower.ext

import android.content.Context
import android.util.Log
import com.ahmed.mangatower.ext.ExtensionActivation
import com.ahmed.mangatower.ext.ExtensionSourceBridge
import com.ahmed.mangatower.ext.StoredOverride
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.source.CatalogueSource
import eu.kanade.tachiyomi.source.Source
import eu.kanade.tachiyomi.source.SourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Loads the bundled extension packages (the APK files in
 * assets/extensions/ plus catalog.json) and any downloaded repo updates, and produces one
 * [ExtensionSourceBridge] per Arabic source.
 *
 * Layout under filesDir/extensions/:
 * - `bundled/<assetFile>` — extracted asset APKs (first run / version bump).
 * - `updates/<packageName>.apk` — verified repo updates (see
 *   [ExtensionUpdateService]).
 * - `overrides.json` — packageName → versionCode of the stored updates.
 * - `load-errors.log` — diagnostics: one line per skipped package.
 *
 * Everything here is best-effort: a package that fails to load (any
 * Throwable) is skipped and logged; startup never crashes because of an
 * extension.
 */
class ExtensionManager(private val context: Context) {

    private val appContext = context.applicationContext
    private val rootDir = File(appContext.filesDir, "extensions")
    private val bundledDir = File(rootDir, "bundled")
    private val updatesDir = File(rootDir, "updates")
    private val optDir = File(appContext.codeCacheDir, "extensions-opt")
    private val overridesFile = File(rootDir, "overrides.json")
    private val errorLog = File(rootDir, "load-errors.log")

    @Volatile
    var catalog: List<CatalogEntry> = emptyList()
        private set

    @Volatile
    var activeVersionCodes: Map<String, Int> = emptyMap()
        private set

    /** Extract assets (first run), resolve the active set, load bridges. */
    suspend fun load(): List<ExtensionSourceBridge> = withContext(Dispatchers.IO) {
        runCatching { loadInternal() }.getOrElse { e ->
            logError("manager", e)
            emptyList()
        }
    }

    /** Re-resolve + reload after updates were downloaded (or on demand). */
    suspend fun refresh(): List<ExtensionSourceBridge> = load()

    private fun loadInternal(): List<ExtensionSourceBridge> {
        val catalogText = appContext.assets.open("extensions/catalog.json")
            .bufferedReader().use { it.readText() }
        val entries = ExtensionCatalog.parse(catalogText)
        catalog = entries
        extractBundled(entries)

        val overrides = readOverrides()
        val active = ExtensionActivation.resolve(
            bundled = entries.map { with(ExtensionCatalog) { it.toBundled() } },
            overrides = overrides,
        )
        activeVersionCodes = active.associate { it.packageName to it.versionCode }

        val bridges = mutableListOf<ExtensionSourceBridge>()
        for (ext in active) {
            val apkFile = if (ext.origin == com.ahmed.mangatower.ext.ExtensionOrigin.OVERRIDE) {
                File(updatesDir, ext.fileName)
            } else {
                File(bundledDir, ext.fileName)
            }
            if (!apkFile.isFile) {
                logError(ext.packageName, IllegalStateException("apk missing: ${apkFile.path}"))
                continue
            }
            bridges += runCatching { loadPackage(ext, apkFile) }
                .getOrElse { e -> logError(ext.packageName, e); emptyList() }
        }
        return bridges
    }

    private fun loadPackage(
        ext: com.ahmed.mangatower.ext.ActiveExtension,
        apkFile: File,
    ): List<ExtensionSourceBridge> {
        optDir.mkdirs()
        val loader = DexClassLoader(
            apkFile.absolutePath,
            optDir.absolutePath,
            null,
            appContext.classLoader, // parent-first: host API + OkHttp + stdlib win
        )
        val generated = loader.loadClass("keiyoushi.source.Generated")
            .getDeclaredConstructor().newInstance()
        val sources: List<Source> = when (generated) {
            is SourceFactory -> generated.createSources()
            is Source -> listOf(generated)
            else -> throw IllegalStateException(
                "Generated is neither Source nor SourceFactory: ${generated.javaClass.name}",
            )
        }
        val entry = catalog.firstOrNull { it.packageName == ext.packageName }
        val needsCaptcha = entry?.needsCaptcha ?: false
        val bridges = mutableListOf<ExtensionSourceBridge>()
        for (source in sources) {
            val catalogue = source as? CatalogueSource ?: continue
            if (catalogue.lang != "ar") continue
            val meta = ext.sources.firstOrNull { it.id.toLongOrNull() == source.id } ?: continue
            val handle = DexExtensionHandle(
                source = source,
                homeUrl = meta.homeUrl,
                bridgeId = "ext-" + meta.id,
            )
            bridges += ExtensionSourceBridge(handle, meta, needsCaptcha = needsCaptcha)
        }
        return bridges
    }

    private fun extractBundled(entries: List<CatalogEntry>) {
        bundledDir.mkdirs()
        val marker = File(bundledDir, ".catalog-version")
        val stamp = entries.sumOf { it.versionCode }.toString() + ":" + entries.size
        val fresh = marker.isFile && runCatching { marker.readText() }.getOrNull() == stamp &&
            entries.all { File(bundledDir, it.assetFile).isFile }
        if (fresh) return
        for (entry in entries) {
            val dest = File(bundledDir, entry.assetFile)
            val tmp = File(bundledDir, entry.assetFile + ".tmp")
            appContext.assets.open("extensions/${entry.assetFile}").use { input ->
                tmp.outputStream().use { input.copyTo(it) }
            }
            if (dest.exists()) dest.delete()
            check(tmp.renameTo(dest)) { "rename failed for ${entry.assetFile}" }
        }
        marker.writeText(stamp)
    }

    // --- overrides (downloaded updates) ---

    @Serializable
    private data class OverridesFile(val versions: Map<String, Int> = emptyMap())

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun readOverrides(): Map<String, StoredOverride> {
        if (!overridesFile.isFile) return emptyMap()
        val parsed = runCatching {
            json.decodeFromString(OverridesFile.serializer(), overridesFile.readText())
        }.getOrNull() ?: return emptyMap()
        return parsed.versions.mapValues { (pkg, code) ->
            StoredOverride(versionCode = code, fileName = "$pkg.apk")
        }.filterKeys { pkg -> File(updatesDir, "$pkg.apk").isFile }
    }

    /** Record a verified update: [apkFile] already sits in updatesDir. */
    fun recordOverride(packageName: String, versionCode: Int) {
        val current = readOverrides().mapValues { it.value.versionCode }.toMutableMap()
        current[packageName] = versionCode
        overridesFile.parentFile?.mkdirs()
        overridesFile.writeText(json.encodeToString(OverridesFile.serializer(), OverridesFile(current)))
    }

    fun updatesDir(): File = updatesDir.apply { mkdirs() }

    private fun logError(tag: String, e: Throwable) {
        Log.w("ExtensionManager", "skipping $tag: ${e.javaClass.simpleName}: ${e.message}", e)
        runCatching {
            rootDir.mkdirs()
            errorLog.appendText("${System.currentTimeMillis()} $tag ${e.javaClass.name}: ${e.message}\n")
        }
    }
}
