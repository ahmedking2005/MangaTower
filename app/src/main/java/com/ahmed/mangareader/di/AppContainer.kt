package com.ahmed.mangareader.di

import android.content.Context
import com.ahmed.mangareader.config.RemoteSourceConfigService
import com.ahmed.mangareader.config.SourceRegistry
import com.ahmed.mangareader.data.BackupRepository
import com.ahmed.mangareader.data.DownloadsRepository
import com.ahmed.mangareader.data.DownloadsStore
import com.ahmed.mangareader.data.FavouritesStore
import com.ahmed.mangareader.data.SettingsStore
import com.ahmed.mangareader.feed.LatestUpdatesFeed
import com.ahmed.mangareader.library.FileLibraryStore
import com.ahmed.mangareader.net.MangaHttpClient
import com.ahmed.mangareader.net.PersistentCookieJar
import com.ahmed.mangareader.search.SearchAggregator
import com.ahmed.mangareader.source.MangaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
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
    val http = MangaHttpClient(cookieJar)
    private val remoteConfig = RemoteSourceConfigService(
        fetchRemote = { url -> http.getString(url) },
        cacheFile = File(filesDir, "sources-remote-cache.json"),
    )
    /** Registry seeded from the locally cached remote config when one exists
     *  (the service falls back to the bundled config otherwise). */
    val registry: SourceRegistry = remoteConfig.registry(http)

    val downloadsRepository = DownloadsRepository(
        context = appContext,
        store = downloadsStore,
        pagesProvider = { sourceId, chapter ->
            val source = registry.sourceById(sourceId)
                ?: error("unknown source $sourceId")
            source.pageList(chapter.url)
        },
        fetchBytes = { url, referer -> http.getBytes(url, referer) },
    )

    val backupRepository = BackupRepository(
        store = libraryStore,
        settingsStore = settingsStore,
        favouritesStore = favouritesStore,
        backupsDir = File(filesDir, "backups"),
    )

    /** Volume-key events forwarded from MainActivity while the reader is open. */
    private val _volumeKeys = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val volumeKeys: SharedFlow<Int> = _volumeKeys.asSharedFlow()
    @Volatile var readerActive: Boolean = false
    fun emitVolumeKey(keyCode: Int) { _volumeKeys.tryEmit(keyCode) }

    init {
        // Best-effort remote source-config refresh (domain rotations) —
        // bundled config stays active if the fetch fails. A refreshed config
        // takes effect on the next app start (registry is immutable here).
        scope.launch { runCatching { remoteConfig.refresh() } }
    }

    /** Sources the user has enabled in Settings → Sources (all on by default). */
    fun enabledSources(): List<MangaSource> {
        val settings = settingsStore.settings.value
        val defaults = registry.config.sources.associate { it.id to it.enabledByDefault }
        return registry.sources.filter { settings.isSourceEnabled(it.id, defaults[it.id] ?: true) }
    }

    fun sourceById(id: String): MangaSource? = registry.sourceById(id)

    fun aggregator(): SearchAggregator = SearchAggregator(enabledSources())

    fun latestFeed(): LatestUpdatesFeed = LatestUpdatesFeed(enabledSources())

    /** Persist library mutations (FileLibraryStore keeps state in memory). */
    fun flushLibrary() {
        scope.launch(Dispatchers.IO) { runCatching { libraryStore.flush() } }
    }

    companion object {
        @Volatile lateinit var instance: AppContainer
    }
}
