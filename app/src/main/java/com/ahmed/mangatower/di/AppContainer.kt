package com.ahmed.mangatower.di

import android.content.Context
import com.ahmed.mangatower.cloud.CloudSyncManager
import com.ahmed.mangatower.cloud.OkHttpSupabaseTransport
import com.ahmed.mangatower.cloud.PendingGoogleAuthStore
import com.ahmed.mangatower.cloud.ProfileStore
import com.ahmed.mangatower.cloud.SessionStore
import com.ahmed.mangatower.cloud.SupabaseClient
import com.ahmed.mangatower.cloud.SupabaseSecrets
import com.ahmed.mangatower.config.RemoteSourceConfigService
import com.ahmed.mangatower.config.SourceRegistry
import com.ahmed.mangatower.data.BackupRepository
import com.ahmed.mangatower.data.CoverSaver
import com.ahmed.mangatower.data.DownloadsRepository
import com.ahmed.mangatower.data.DownloadsStore
import com.ahmed.mangatower.data.FavouritesStore
import com.ahmed.mangatower.data.ImportRepository
import com.ahmed.mangatower.data.SettingsStore
import com.ahmed.mangatower.data.SourceHealthStore
import com.ahmed.mangatower.engine.MadaraProbe
import com.ahmed.mangatower.feed.LatestUpdatesFeed
import com.ahmed.mangatower.library.FileLibraryStore
import com.ahmed.mangatower.net.MangaHttpClient
import com.ahmed.mangatower.net.PersistentCookieJar
import com.ahmed.mangatower.search.SearchAggregator
import com.ahmed.mangatower.settings.AppSettings
import com.ahmed.mangatower.source.MangaSource
import com.ahmed.mangatower.source.SourceHealthChecker
import com.ahmed.mangatower.ui.WorkTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import java.io.File

/** Manual dependency container (no DI framework — keeps the app lean). */
class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private val filesDir = appContext.filesDir

    // --- persistence ---
    val settingsStore = SettingsStore(File(filesDir, "settings.json"), scope)
    val libraryStore = FileLibraryStore(File(filesDir, "library.json"))
    val favouritesStore = FavouritesStore(File(filesDir, "favourites.json"))
    val downloadsStore = DownloadsStore(File(filesDir, "downloads.json"))

    // --- networking / sources ---
    /** Persistent cookie jar: the WebView captcha flow writes into it via
     *  [cookieStore]; every scraper (and Coil, via [http]) reuses it. */
    val cookieJar = PersistentCookieJar(File(filesDir, "cookies.json"))
    val cookieStore = cookieJar.asCookieStore()
    /** The device's REAL WebView User-Agent (v1.4.2). Cloudflare binds
     *  cf_clearance cookies to the UA that solved the challenge; replaying
     *  them with a different (fabricated) UA caused the endless
     *  verification loop. Captured at startup below and refreshed at every
     *  successful verification harvest. */
    val userAgentStore = com.ahmed.mangatower.net.UserAgentStore(File(filesDir, "user-agent.txt"))
    val http = MangaHttpClient(cookieJar, userAgentProvider = { userAgentStore.current() })
    // --- extension sources (v2.0) ---
    /** Bridges of the dynamically loaded extension sources, in catalog
     *  order. Empty until the background load in [init] finishes; every
     *  source accessor below merges these AFTER the built-ins. */
    val extensionBridges = MutableStateFlow<List<com.ahmed.mangatower.ext.ExtensionSourceBridge>>(emptyList())

    val extensionManager = com.ahmed.mangatower.ext.ExtensionManager(appContext)

    /** Host services for the extension runtime — installed BEFORE any
     *  extension is loaded: extension traffic runs on [http]'s client
     *  (shared cookie jar + real-device UA). */
    @Suppress("unused")
    private val extensionNetworkHelper = eu.kanade.tachiyomi.network.NetworkHelper(appContext).also { helper ->
        eu.kanade.tachiyomi.network.NetworkHelper.clientProvider = { http.okHttpClient }
        eu.kanade.tachiyomi.host.ExtensionHostServices.install(appContext, helper)
        eu.kanade.tachiyomi.AppInfo.hostVersionCode = 14
        eu.kanade.tachiyomi.AppInfo.hostVersionName = "2.1.0"
    }

    val extensionUpdateService = com.ahmed.mangatower.ext.ExtensionUpdateService(
        manager = extensionManager,
        http = http,
        settingsStore = settingsStore,
        packageManager = appContext.packageManager,
        onReloaded = { bridges -> extensionBridges.value = bridges },
    )

    private val remoteConfig = RemoteSourceConfigService(
        fetchRemote = { url -> http.getString(url) },
        cacheFile = File(filesDir, "sources-remote-cache.json"),
    )
    /** Registry seeded from the locally cached remote config when one exists
     *  (the service falls back to the bundled config otherwise). */
    private val baseRegistry: SourceRegistry = remoteConfig.registry(http)

    /**
     * The EFFECTIVE registry (v1.1 source management): the base registry
     * derived with the user's domain overrides and custom sources. Rebuilt
     * whenever those settings change; everything in the app reads sources
     * through here.
     */
    @Volatile var registry: SourceRegistry = baseRegistry
        private set

    private var lastDeriveKey: String? = null

    private fun refreshRegistry(settings: AppSettings) {
        val key = settings.sourceDomainOverrides.entries.joinToString { "${it.key}=${it.value}" } +
            "|" + settings.customSources.joinToString { "${it.id}@${it.baseUrl}" }
        if (key == lastDeriveKey) return
        lastDeriveKey = key
        registry = baseRegistry.derive(
            domainOverrides = settings.sourceDomainOverrides,
            customs = settings.customSources.map { it.toConfig() },
        )
    }

    /** Source health-check results, cached with timestamps (إدارة المصادر). */
    val healthStore = SourceHealthStore(File(filesDir, "source-health.json"))
    val healthChecker = SourceHealthChecker(fetchStatus = { url -> http.statusCode(url) })

    /** wp-manga/Madara compatibility probe for "إضافة موقع". */
    val madaraProbe = MadaraProbe(fetch = { url -> http.getString(url) })

    /** A work page to open, delivered by a notification tap. */
    val pendingWork = MutableStateFlow<WorkTarget?>(null)

    val downloadsRepository = DownloadsRepository(
        context = appContext,
        store = downloadsStore,
        pagesProvider = { sourceId, chapter ->
            val source = sourceById(sourceId)
                ?: error("unknown source $sourceId")
            source.pageList(chapter.url)
        },
        fetchBytes = { url, referer -> http.getBytes(url, referer) },
    )

    /** Cover viewer save-to-gallery (v1.3.0): original file via HTTP first,
     *  Coil's cache as the offline fallback. */
    val coverSaver = CoverSaver(
        context = appContext,
        fetchBytes = { url, referer -> http.getBytes(url, referer) },
    )

    val backupRepository = BackupRepository(
        context = appContext,
        store = libraryStore,
        settingsStore = settingsStore,
        favouritesStore = favouritesStore,
        backupsDir = File(filesDir, "backups"),
    )

    // --- cloud account + sync (v1.4.0, Supabase, optional) ---
    val sessionStore = SessionStore(File(filesDir, "cloud-session.json"))
    val profileStore = ProfileStore(
        File(filesDir, "cloud-profile.json"),
        File(filesDir, "avatar.jpg"),
    )
    /** PKCE verifier of an in-flight Google sign-in (v1.4.1). */
    val pendingGoogleAuth = PendingGoogleAuthStore(File(filesDir, "pending-google-auth.txt"))
    /** A Google sign-in return URI delivered by MainActivity's deep
     *  link; AppRoot consumes it and completes the sign-in. */
    val pendingAuthRedirect = MutableStateFlow<String?>(null)
    val cloudSync = CloudSyncManager(
        client = SupabaseClient(SupabaseSecrets.config, OkHttpSupabaseTransport(http.okHttp)),
        sessionStore = sessionStore,
        profileStore = profileStore,
        pendingGoogleAuth = pendingGoogleAuth,
        libraryStore = libraryStore,
        favouritesStore = favouritesStore,
        settingsStore = settingsStore,
        scope = scope,
    )

    /** Local CBZ/folder import (v1.4.0) into the downloads location. */
    val importRepository = ImportRepository(
        context = appContext,
        downloadsRepository = downloadsRepository,
        downloadsStore = downloadsStore,
        libraryStore = libraryStore,
        flushLibrary = { flushLibrary() },
        coversDir = File(filesDir, "covers"),
    )

    /** Visible log of new-chapter update checks (research batch #4). */
    val updateCheckLog = com.ahmed.mangatower.data.UpdateCheckLogStore(
        File(filesDir, "update-check-log.json"),
    )

    /** Fetch the latest GitHub release payload for the update checker. */
    suspend fun fetchLatestReleaseJson(): String =
        http.getString("https://api.github.com/repos/ahmedking2005/MangaTower/releases/latest")

    /**
     * Delete-after-read cleanup (research batch #1): when a chapter of
     * [workId] has just been marked read, plan deletions with the backend
     * policy (bookmarked chapters protected, newest N kept) and delete.
     */
    fun runDeleteAfterReadCleanup(workId: String) {
        val settings = settingsStore.settings.value
        if (settings.deleteAfterRead != com.ahmed.mangatower.settings.DeleteAfterRead.KEEP_LAST_N) return
        scope.launch {
            runCatching {
                val entry = libraryStore.work(workId)
                val records = downloadsStore.state.value.records.filter { it.workId == workId }
                if (records.isEmpty()) return@runCatching
                val readUrls = libraryStore.chapters(workId)
                    .filter { it.read }.map { it.url }.toSet()
                val protectedUrls = entry?.bookmarks?.map { it.chapterUrl }?.toSet() ?: emptySet()
                val plan = com.ahmed.mangatower.library.DownloadCleanup.planDeletions(
                    downloads = records.map {
                        com.ahmed.mangatower.library.DownloadedChapterRef(
                            it.workId, it.chapterUrl, it.downloadedAtMillis,
                        )
                    },
                    readChapterUrls = readUrls,
                    protectedChapterUrls = protectedUrls,
                    keepLastN = settings.deleteKeepLastN,
                )
                val byUrl = records.associateBy { it.chapterUrl }
                plan.forEach { ref -> byUrl[ref.chapterUrl]?.let { downloadsRepository.deleteDownload(it) } }
            }
        }
    }

    /** Volume-key events forwarded from MainActivity while the reader is open. */
    private val _volumeKeys = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val volumeKeys: SharedFlow<Int> = _volumeKeys.asSharedFlow()
    @Volatile var readerActive: Boolean = false
    fun emitVolumeKey(keyCode: Int) { _volumeKeys.tryEmit(keyCode) }

    init {
        // v1.4.2: capture the device's real WebView UA before any request
        // can race out with the fallback constant.
        runCatching {
            android.webkit.WebSettings.getDefaultUserAgent(appContext)
        }.getOrNull()?.let { userAgentStore.update(it) }
        // Best-effort remote source-config refresh (domain rotations) —
        // bundled config stays active if the fetch fails. A refreshed config
        // takes effect on the next app start (registry is immutable here).
        scope.launch { runCatching { remoteConfig.refresh() } }
        // rename migrations: Downloads/MangaReader and Downloads/Mangaty → Downloads/MangaTower
        // (MediaStore RELATIVE_PATH rewrite; URIs in records stay valid).
        scope.launch { runCatching { downloadsRepository.migrateLegacyDownloadsFolder() } }
        // Source management: rebuild the effective registry when the user's
        // domain overrides or custom sources change.
        refreshRegistry(settingsStore.settings.value)
        scope.launch { settingsStore.settings.collect { refreshRegistry(it) } }
        // Extension sources (v2.0): extract + load in the background —
        // never blocks startup; failures are logged per package inside
        // the manager and simply leave the built-ins working alone.
        scope.launch {
            extensionBridges.value = extensionManager.load()
        }
        // Cloud sync (v1.4.0): any favourites/settings change while signed
        // in schedules a debounced push (a no-op when signed out).
        scope.launch { favouritesStore.state.collect { cloudSync.scheduleSync() } }
        scope.launch { settingsStore.settings.collect { cloudSync.scheduleSync() } }
    }

    /** All sources in the user's priority order (Settings → إدارة المصادر);
     *  sources missing from the saved order keep config order at the end. */
    fun orderedSources(): List<MangaSource> {
        // Built-ins first (registry order), extension bridges after them in
        // catalog order (v2.0). A saved user order ranks both groups alike.
        val all = registry.sources + extensionBridges.value
        val order = settingsStore.settings.value.sourceOrder
        if (order.isEmpty()) return all
        val rank = order.withIndex().associate { (i, id) -> id to i }
        return all.sortedBy { rank[it.id] ?: Int.MAX_VALUE }
    }

    /** Which source set a source belongs to (v2.1 stage 3): extension
     *  bridges are EXTENDED; config sources carry their set in the
     *  config (originals + user customs = APP, the v2.1 re-implemented
     *  set = ALTERNATIVE). Unknown ids fall back to APP. */
    fun libraryOf(sourceId: String): com.ahmed.mangatower.config.SourceLibrary =
        if (sourceId.startsWith("ext-")) com.ahmed.mangatower.config.SourceLibrary.EXTENDED
        else registry.config.sources.firstOrNull { it.id == sourceId }?.librarySet
            ?: com.ahmed.mangatower.config.SourceLibrary.APP

    /** True when [sourceId]'s set is visible under the current source
     *  mode. Used by the work page for its outside-mode notice; the
     *  listing surfaces go through [enabledSources] instead. */
    fun isModeVisible(sourceId: String): Boolean =
        com.ahmed.mangatower.config.SourceModeFilter.isVisible(
            settingsStore.settings.value.sourceMode, libraryOf(sourceId),
        )

    /** Sources the user has enabled in Settings → Sources (all on by default),
     *  in priority order, restricted to the sets the current source mode
     *  shows (v2.1 stage 3). Extension sources default to enabled. This
     *  feeds the Sources tab, unified search, the latest feed and the
     *  work-page deep check; source MANAGEMENT keeps using
     *  [orderedSources] so every set stays manageable in every mode. */
    fun enabledSources(): List<MangaSource> {
        val settings = settingsStore.settings.value
        val defaults = registry.config.sources.associate { it.id to it.enabledByDefault }
        val enabled = orderedSources().filter { settings.isSourceEnabled(it.id, defaults[it.id] ?: true) }
        return com.ahmed.mangatower.config.SourceModeFilter.filter(enabled, settings.sourceMode) {
            libraryOf(it.id)
        }
    }

    fun sourceById(id: String): MangaSource? =
        registry.sourceById(id) ?: extensionBridges.value.firstOrNull { it.id == id }

    fun aggregator(): SearchAggregator = SearchAggregator(
        sources = enabledSources(),
        sourcePriority = orderedSources().map { it.id },
    )

    fun latestFeed(): LatestUpdatesFeed = LatestUpdatesFeed(enabledSources())

    /** Persist library mutations (FileLibraryStore keeps state in memory). */
    fun flushLibrary() {
        scope.launch(Dispatchers.IO) { runCatching { libraryStore.flush() } }
    }

    companion object {
        @Volatile lateinit var instance: AppContainer
    }
}
