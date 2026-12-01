# MangaTower — Host Architecture Study (for a new dynamic source type)

> Read-only study of `~/workspace/new-manga-app/` at v1.4.3 (`app/build.gradle.kts`:
> `versionCode = 12, versionName = "1.4.3"`, `applicationId = "com.ahmed.mangatower"`).
> All paths below are relative to the project root unless absolute. Package everywhere:
> `com.ahmed.mangatower.*` — `:backend` is a pure-Kotlin/JVM module
> (`backend/src/main/kotlin/…`), `:app` is the Android/Compose module
> (`app/src/main/java/…`). `settings.gradle.kts`: `include(":backend"); include(":app")`;
> app depends on `implementation(project(":backend"))`.

---

## 1. Backend module

### 1.1 The source interface — `backend/src/main/kotlin/com/ahmed/mangatower/source/MangaSource.kt`

```kotlin
interface MangaSource {
    val id: String
    val name: String
    /** Current base URL, no trailing slash; may change at runtime (remote config / domain rotation). */
    val baseUrl: String
    val needsCaptcha: Boolean get() = false
    /** Page the WebView verification opens. Default = baseUrl; override when the
     *  challenge widget lives on a specific page (ProComic: "$baseUrl/$lang/series"). */
    val verificationUrl: String get() = baseUrl

    suspend fun search(query: String, page: Int = 1): List<Manga>
    suspend fun latestUpdates(page: Int = 1): List<Manga>
    suspend fun mangaDetails(mangaUrl: String): Manga
    suspend fun chapterList(mangaUrl: String): List<Chapter>
    suspend fun pageList(chapterUrl: String): List<Page>
}
```

Exceptions defined in the same file (all `Exception`, not `IOException`):

```kotlin
class ChallengeRequiredException(val sourceId: String, message: String) :
    Exception("[$sourceId] anti-bot challenge required: $message")
class ChapterLockedException(message: String) : Exception(message)   // coin/points/time lock; never bypassed
class SourceSiteDownException(val sourceId: String, message: String) :
    Exception("[$sourceId] source unreachable: $message")            // all domains failed at transport level (v1.4.2)
```

That is the **complete** contract: 3 identity properties + 2 challenge properties +
5 suspend methods. There is no `fetch*` prefix, no filter/genre/browse API, no
`supportsLatest` flag, no icon/lang property on the interface itself (language lives
on `SourceConfig`, §1.4).

### 1.2 Model types — `backend/src/main/kotlin/com/ahmed/mangatower/model/Models.kt`

Plain (non-`@Serializable`) data classes; natural key is `(sourceId, url)`:

```kotlin
enum class MangaStatus { UNKNOWN, ONGOING, COMPLETED, HIATUS, CANCELLED }

data class Manga(
    val sourceId: String,
    val url: String,                                   // absolute manga page URL, unique per source
    val title: String,
    val thumbnailUrl: String? = null,
    val author: String? = null,
    val artist: String? = null,
    val description: String? = null,
    val genres: List<String> = emptyList(),
    val status: MangaStatus = MangaStatus.UNKNOWN,
    val alternativeTitles: List<String> = emptyList(),
    val knownChapterCount: Int? = null,                // if exposed without a chapter-list fetch
)

data class Chapter(
    val url: String,                                   // absolute reader URL; may carry a #id fragment (API sources)
    val name: String,
    val number: Float? = null,
    val dateUploadMillis: Long? = null,
    val locked: Boolean = false,                       // coin/points/time locked; never bypassed
)

data class Page(
    val index: Int,
    val imageUrl: String,
    val headers: Map<String, String> = emptyMap(),     // extra CDN headers, usually just Referer
)
```

Invariant every implementation must honour: **`Manga.sourceId` must equal the
producing source's `id`** — merging, pins, downloads and the resolver all key off
`Manga.sourceId`, not off the object that returned it.

### 1.3 Base class — `backend/src/main/kotlin/com/ahmed/mangatower/source/AbstractSource.kt`

```kotlin
abstract class AbstractSource(
    protected val config: SourceConfig,
    protected val http: MangaHttpClient,
) : MangaSource {
    override val id: String get() = config.id
    override val name: String get() = config.name
    override val baseUrl: String get() = config.activeBaseUrl
    override val needsCaptcha: Boolean get() = config.needsCaptcha

    protected fun onActiveDomain(absoluteUrl: String): String   // swap any known domain/mirror prefix → active domain
    protected suspend fun getHtml(url: String, referer: String? = null): String
    protected suspend fun getDoc(url: String, referer: String? = null): Document   // Jsoup
    protected suspend fun postFormHtml(url: String, fields: Map<String, String>, referer: String? = null): String
}
```

`getHtml` semantics (the reason to extend this class): tries the active domain,
on `IOException` calls private `advanceDomain()` (`config.activeDomainIndex =
(idx+1) % domains.size`, only if `domains.size > 1`) and retries **once**;
rethrows `ChallengeRequiredException(id, …)` when `MangaHttpClient.looksLikeChallenge(html)`
or when the HTTP layer threw `ChallengeResponseException`; after both attempts, a
transport failure (`NetworkErrors.isTransportFailure`) becomes
`SourceSiteDownException(id, …)`. `postFormHtml` does the same challenge conversion
(no domain retry).

Concrete built-ins: dedicated parsers in `source/` — `AzoraSource`, `SwatSource`,
`TeamXSource` (`olympustaff.com`), `DilarSource`, `AresSource`, `ProComicSource`,
`MangaTimeSource`, `MangaDarSource` (engine name `mangaverse`); generic engine in
`engine/MadaraSource.kt`:

```kotlin
open class MadaraSource(
    config: SourceConfig, http: MangaHttpClient,
    protected val madara: MadaraConfig = MadaraConfig(),
) : AbstractSource(config, http)
```

Minimal dedicated-source shape (e.g. `AzoraSource(config: SourceConfig, http: MangaHttpClient) : AbstractSource(config, http)`):
constructor is always `(SourceConfig, MangaHttpClient)`.

### 1.4 Config — `backend/src/main/kotlin/com/ahmed/mangatower/config/SourceConfig.kt`

```kotlin
object EngineType {   // String constants, NOT an enum — unknown strings reach the registry's else-branch
    const val MADARA = "madara";  const val AZORA_IKEN = "azora-iken"; const val SWAT = "swat"
    const val TEAMX = "teamx";    const val DILAR = "dilar";           const val ARES = "ares"
    const val PROCOMIC = "procomic"; const val MANGATIME = "mangatime"; const val MANGAVERSE = "mangaverse"
}

@Serializable
data class SourceConfig(
    val id: String,
    val name: String,
    val domains: List<String>,                 // candidate base URLs, no trailing slash, tried in order
    val engine: String,
    val enabledByDefault: Boolean = true,
    val needsCaptcha: Boolean = false,
    val mirrorDomains: List<String> = emptyList(),  // same catalogue, NOT separate sources
    val language: String? = "ar",
    val notes: String? = null,
) {
    @Transient var activeDomainIndex: Int = 0
    val activeBaseUrl: String get() = domains.getOrElse(activeDomainIndex) { domains.first() }.trimEnd('/')
}

@Serializable
data class SourcesConfig(val version: Int = 1, val sources: List<SourceConfig> = emptyList())
```

User-added sources (v1.1 precedent for "a source type not in the APK's code"):

```kotlin
@Serializable
data class CustomSourceDef(val id: String, val name: String, val baseUrl: String) {
    fun toConfig(): SourceConfig   // engine = EngineType.MADARA, language = null
    companion object {
        fun idFor(baseUrl: String): String   // "custom-" + host, non-alphanumerics → '-', lowercased
        fun normalizeBaseUrl(raw: String): String?
    }
}
```

### 1.5 Registry — `backend/src/main/kotlin/com/ahmed/mangatower/config/SourceRegistry.kt`

```kotlin
class SourceRegistry(
    private val http: MangaHttpClient = MangaHttpClient(),
    initial: SourcesConfig = loadBundled(),
) {
    @Volatile var config: SourcesConfig = initial; private set
    @Volatile var sources: List<MangaSource> = instantiate(initial); private set

    fun applyRemoteConfig(newConfig: SourcesConfig)          // config = newConfig; sources = instantiate(newConfig)
    fun applyRemoteJson(jsonText: String)
    fun derive(domainOverrides: Map<String, String> = emptyMap(),
               customs: List<SourceConfig> = emptyList()): SourceRegistry
    fun sourceById(id: String): MangaSource? = sources.firstOrNull { it.id == id }
    fun enabledSources(): List<MangaSource>   // config.enabledByDefault only — user toggles are applied in the APP layer (§2.1)

    companion object {
        fun decode(text: String): SourcesConfig              // Json { ignoreUnknownKeys = true; isLenient = true }
        fun loadBundled(): SourcesConfig                     // classpath resource "/sources.json"
        fun loadFromFile(file: File): SourcesConfig
    }
}
```

Instantiation is a **closed `when (sc.engine)`** in private `instantiate(cfg)`:

```kotlin
EngineType.AZORA_IKEN -> AzoraSource(sc, http)
EngineType.SWAT       -> SwatSource(sc, http)
EngineType.TEAMX      -> TeamXSource(sc, http)
EngineType.DILAR      -> DilarSource(sc, http)
EngineType.ARES       -> AresSource(sc, http)
EngineType.PROCOMIC   -> ProComicSource(sc, http)
EngineType.MANGATIME  -> MangaTimeSource(sc, http)
EngineType.MANGAVERSE -> MangaDarSource(sc, http)
EngineType.MADARA     -> MadaraSource(sc, http, madaraConfigFor(sc.id))
else -> throw IllegalArgumentException("Unknown engine '${sc.engine}' for source '${sc.id}'")
```

`madaraConfigFor(sourceId)`: per-id special cases only — `"mangalek" ->
MadaraConfig(chaptersViaAdminAjax = true)`, `"hizomanga" -> MadaraConfig(mangaPath =
"content", listingPath = "series")`, else `MadaraConfig()`.

`derive(...)` (v1.1): returns `this` if nothing changed, else a **new**
`SourceRegistry(http, SourcesConfig(config.version, mapped + customConfigs))` where
each domain override is prepended (deduped) to that source's `domains`, and customs
whose `id` collides with an existing config id are **dropped**
(`customs.filter { c -> mapped.none { it.id == c.id } }`).

Bundled data: `backend/src/main/resources/sources.json` (classpath), mirrored at
repo-root `config/sources.json` (the published remote copy). **14 built-in ids**
(pinned by `BundledSourcesTest`, §5):

| id | engine | needsCaptcha | first domain |
|---|---|---|---|
| `azora` | `azora-iken` | false | `https://azorafly.com` |
| `mangalek` | `madara` | true | `https://mangalik.net` |
| `manga3asq` | `madara` | false | `https://3asq.online` |
| `swat` | `swat` | false | `https://meshmanga.com` |
| `teamx` | `teamx` | true | `https://olympustaff.com` |
| `dilar` | `dilar` | false | `https://dilar.tube` |
| `ares` | `ares` | false | `https://fl-ares.com` |
| `procomic` | `procomic` | true (+ hard override `needsCaptcha=true`, `verificationUrl="$baseUrl/$lang/series"` in `ProComicSource`) | `https://procomic.pro` |
| `mangadar` | `mangaverse` | true | `https://mangadar.com` |
| `mangatime` | `mangatime` | false | `https://mangatime.org` |
| `nijitranslations` | `madara` | false | `https://niji-translations.com` |
| `hizomanga` | `madara` | false | `https://hizomanga.net` |
| `anyonemanga` | `madara` | true | `https://anyonemanga.com` |
| `detectiveconanar` | `madara` | true | `https://manga.detectiveconanar.com` |

### 1.6 Remote config — `backend/src/main/kotlin/com/ahmed/mangatower/config/RemoteSourceConfigService.kt`

```kotlin
class RemoteSourceConfigService(
    private val fetchRemote: suspend (String) -> String,
    private val cacheFile: File,
    private val bundled: SourcesConfig = SourceRegistry.loadBundled(),
    private val remoteUrl: String = DEFAULT_REMOTE_URL,
) {
    @Volatile var active: SourcesConfig = loadCached() ?: bundled; private set
    @Volatile var lastRefreshError: String? = null; private set
    suspend fun refresh(): Boolean    // fetch → validate → write cacheFile → active = parsed; false + lastRefreshError on any failure
    fun registry(http: MangaHttpClient): SourceRegistry = SourceRegistry(http, active)
    companion object {
        const val DEFAULT_REMOTE_URL =
            "https://raw.githubusercontent.com/ahmedking2005/MangaTower/main/config/sources.json"
    }
}
```

Resolution order: **fresh remote → local cache file → bundled**. `refresh()`
validation: `sources` non-empty and every source has ≥1 domain, all `https://`.
A failed/malformed refresh never breaks the app (previous config stays).

### 1.7 HTTP, UA, cookies, challenges

`backend/src/main/kotlin/com/ahmed/mangatower/net/MangaHttpClient.kt` — this one file
holds the client **and both cookie jars and the `CookieStore` interface**:

```kotlin
class MangaHttpClient(
    val cookieJar: CookieJar = InMemoryCookieJar(),
    userAgent: String = DEFAULT_UA,
    private val userAgentProvider: (() -> String)? = null,   // if set, read on EVERY request; ctor UA is fallback
) {
    val okHttp: OkHttpClient            // cookieJar(cookieJar), 20s connect / 30s read, followRedirects,
                                        // env-proxy support, interceptor sets User-Agent = effectiveUserAgent()
                                        // and Accept-Language: ar,en;q=0.8 on every request
    fun effectiveUserAgent(): String
    suspend fun getString(url: String, referer: String? = null, headers: Map<String, String> = emptyMap()): String
    suspend fun postForm(url: String, fields: Map<String, String>, referer: String? = null, headers: Map<String, String> = emptyMap()): String
    suspend fun postJson(url: String, jsonBody: String, referer: String? = null, headers: Map<String, String> = emptyMap()): String
    suspend fun getDocument(url: String, referer: String? = null): Document
    suspend fun getBytes(url: String, referer: String? = null, headers: Map<String, String> = emptyMap()): ByteArray
    suspend fun statusCode(url: String): Int                // health probe; throws only on transport failure
    companion object {
        const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 14; Infinix X6882) AppleWebKit/537.36 " +
                               "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
        fun looksLikeChallenge(html: String): Boolean       // "One moment, please", "<title>Just a moment",
                                                            // "cf-challenge", Cloudflare attention page, WebShield stub test
    }
}
```

Non-2xx handling in `execute()`/`getBytes()`: headers+body are run through
`ChallengeClassifier.isChallenge(...)` **before** degrading to `IOException("HTTP …")`;
a challenge throws `ChallengeResponseException(url, statusCode)` (see §1.8).

Cookies — there is **no separate `CookieStore.kt` file**:

```kotlin
// net/MangaHttpClient.kt
class InMemoryCookieJar : CookieJar {                        // ConcurrentHashMap<host, MutableList<Cookie>>
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>)
    override fun loadForRequest(url: HttpUrl): List<Cookie>  // host == or subdomain-of match, unexpired, Cookie.matches(url)
    fun importCookieHeader(url: String, cookieHeader: String)  // parse a WebView "Cookie:" header for url's host
    fun importCookies(url: String, cookies: List<Cookie>)
    fun cookiesFor(url: String): List<Cookie>
    fun clear(); fun clearHost(host: String)                 // host + subdomains (per-source "مسح الكوكيز")
    fun exportAll(): Map<String, List<Cookie>>; fun importAll(snapshot: Map<String, List<Cookie>>)
}

interface CookieStore {                                      // the captcha-flow persistence boundary
    fun saveFromWebView(url: String, cookieHeader: String)
    fun cookiesFor(url: String): List<Cookie>
    fun clearAll()
}

class PersistentCookieJar(private val file: File) : CookieJar {   // delegate InMemoryCookieJar, JSON-serialised
    fun asCookieStore(): CookieStore                              // on every mutation; reloaded in init
    fun clearCookiesForHosts(hosts: Collection<String>)
}
```

UA — `backend/src/main/kotlin/com/ahmed/mangatower/net/UserAgentStore.kt`:

```kotlin
object UserAgentPolicy {
    fun isPlausible(ua: String?): Boolean   // trimmed length 40..512, startsWith "Mozilla/5.0", contains AppleWebKit + Safari
    fun choose(captured: String?, stored: String?): String   // captured → stored → MangaHttpClient.DEFAULT_UA
}
class UserAgentStore(private val file: File) {
    fun current(): String
    fun update(ua: String?): Boolean        // adopts only plausible UAs, persists to file, returns "changed"
}
```

Rationale (v1.4.2): Cloudflare binds `cf_clearance` to the exact UA that solved the
challenge, so the device's real WebView UA is captured and replayed by OkHttp **and**
Coil (Coil shares `container.http.okHttp`, §2.1/§4).

`backend/src/main/kotlin/com/ahmed/mangatower/net/ChallengeClassifier.kt`:

```kotlin
class ChallengeResponseException(val url: String, val statusCode: Int) :
    IOException("anti-bot challenge (HTTP $statusCode) for $url")
    // NOTE: extends IOException — challenge-aware code must catch it BEFORE plain IOException.

object ChallengeClassifier {
    fun isChallenge(statusCode: Int, headers: Map<String, String>, body: String): Boolean
    // true if header Cf-Mitigated contains "challenge" (any status); else status ∈ {401,403,429,503}
    // AND body (first 60k) contains a marker ("<title>Just a moment", "challenge-platform",
    // "cf-challenge", "__cf_chl", "Attention Required! | Cloudflare", "One moment, please");
    // OR 403 + Server: cloudflare + body mentions cloudflare. Header names case-insensitive.
}
object NetworkErrors { fun isTransportFailure(e: Throwable): Boolean }
    // UnknownHost/Connect/SocketTimeout/SSL → true; ChallengeResponseException → false;
    // other IOException → true unless message starts with "HTTP "
```

Health — `backend/src/main/kotlin/com/ahmed/mangatower/source/SourceHealth.kt`:

```kotlin
enum class SourceHealth { UNKNOWN, OK, CHALLENGE, UNREACHABLE }
data class SourceHealthResult(val sourceId: String, val health: SourceHealth,
    val httpCode: Int?, val latencyMillis: Long, val checkedAtMillis: Long)
class SourceHealthChecker(
    private val fetchStatus: suspend (String) -> Int,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    suspend fun check(source: MangaSource): SourceHealthResult   // one GET of source.baseUrl
    companion object { fun classify(httpCode: Int): SourceHealth }
    // 200..399 → OK; 401/403/429/503 → CHALLENGE; else/exception → UNREACHABLE
}
```

---

## 2. App module — wiring and consumption

### 2.1 DI — `app/src/main/java/com/ahmed/mangatower/di/AppContainer.kt`

Manual container (no DI framework), `class AppContainer(context: Context)`,
singleton via `AppContainer.instance` (set by `MangaTowerApp`, §4). Construction order:

```kotlin
val settingsStore   = SettingsStore(File(filesDir, "settings.json"), scope)
val libraryStore    = FileLibraryStore(File(filesDir, "library.json"))        // backend library/LibraryStore.kt
val favouritesStore = FavouritesStore(File(filesDir, "favourites.json"))      // data/Stores.kt
val downloadsStore  = DownloadsStore(File(filesDir, "downloads.json"))        // data/Stores.kt

val cookieJar    = PersistentCookieJar(File(filesDir, "cookies.json"))
val cookieStore  = cookieJar.asCookieStore()
val userAgentStore = UserAgentStore(File(filesDir, "user-agent.txt"))
val http = MangaHttpClient(cookieJar, userAgentProvider = { userAgentStore.current() })

private val remoteConfig = RemoteSourceConfigService(
    fetchRemote = { url -> http.getString(url) },
    cacheFile = File(filesDir, "sources-remote-cache.json"),
)
private val baseRegistry: SourceRegistry = remoteConfig.registry(http)   // cached-remote or bundled
@Volatile var registry: SourceRegistry = baseRegistry; private set       // EFFECTIVE registry; all UI reads through here

val healthStore   = SourceHealthStore(File(filesDir, "source-health.json"))  // data/Stores.kt
val healthChecker = SourceHealthChecker(fetchStatus = { url -> http.statusCode(url) })
val madaraProbe   = MadaraProbe(fetch = { url -> http.getString(url) })      // backend engine/MadaraProbe.kt, for "إضافة موقع"
```

Effective-registry rebuild (`refreshRegistry(settings)`, private): keyed by
`sourceDomainOverrides` + `customSources`; on change,
`registry = baseRegistry.derive(domainOverrides = settings.sourceDomainOverrides,
customs = settings.customSources.map { it.toConfig() })`. Called once in `init`
and again from `scope.launch { settingsStore.settings.collect { refreshRegistry(it) } }`.

Accessors the whole UI uses — **nothing in the app touches `SourceRegistry` directly
except through these**:

```kotlin
fun orderedSources(): List<MangaSource>   // registry.sources sorted by AppSettings.sourceOrder (missing ids last, config order)
fun enabledSources(): List<MangaSource>   // orderedSources().filter { settings.isSourceEnabled(it.id, defaults[it.id] ?: true) }
                                          // defaults = registry.config.sources.associate { it.id to it.enabledByDefault }
fun sourceById(id: String): MangaSource? = registry.sourceById(id)
fun aggregator(): SearchAggregator = SearchAggregator(sources = enabledSources(),
                                                      sourcePriority = orderedSources().map { it.id })
fun latestFeed(): LatestUpdatesFeed = LatestUpdatesFeed(enabledSources())
suspend fun fetchLatestReleaseJson(): String   // GitHub Releases API for MangaTower (app update checker, §4)
```

### 2.2 The one key: `sourceId: String`

There is no numeric/enum source key anywhere. The string `MangaSource.id` /
`SourceConfig.id` / `Manga.sourceId` is the reference in **every** persisted and
in-flight structure:

| Place | File | Shape |
|---|---|---|
| Library binding | `backend/…/library/LibraryEntry.kt` | `@Serializable data class SourceBinding(val sourceId: String, val mangaUrl: String, val chapterCount: Int? = null, val isPreferred: Boolean = false)` inside `LibraryEntry(val workId: String, …, val bindings: List<SourceBinding>, …)`; `LibraryEntry.preferredBinding` |
| Work identity | same file | `LibraryEntry.workIdFor(title: String): String = "w:" + TitleNormalizer.matchKey(title).replace(' ', '-')` — source-independent; history/progress/stats are keyed by `workId` only (`WorkProgress(workId, lastChapterUrl, …)`, `library/LibraryStore.kt`; `StoredChapter(url, name, number, read, …)`, `library/ChapterSync.kt`) |
| Favourites | `app/…/data/Stores.kt` | `FavouritesFile(val favouritedAtByWork: Map<String, Long>)` — keyed by `workId`, no source |
| Per-work pin | `backend/…/settings/AppSettings.kt` | `perWorkSourceOverride: Map<String, String>` (workId → sourceId) + `perWorkSourcePinnedAt` / `perWorkSourceUnpinnedAt: Map<String, Long>` tombstones; `preferredSourceId: String?` (global); `AppSettings.effectiveSourceFor(workId) = perWorkSourceOverride[workId] ?: preferredSourceId` |
| Cloud pin table | `backend/…/cloud/CloudRows.kt`, `app/…/cloud/CloudSyncManager.kt` | Supabase `work_sources(user_id, work_key, source_id, updated_at)`; `WorkSourceRow(…, @SerialName("source_id") val sourceId: String)` — synced form of the pin map |
| Downloads | `app/…/data/Stores.kt`, `app/…/data/DownloadsRepository.kt` | `@Serializable data class DownloadRecord(val workId: String, val workTitle: String, val thumbnailUrl: String?, val sourceId: String, val chapterUrl: String, val chapterName: String, val fileUri: String, val fileName: String, val sizeBytes: Long, val pageCount: Int, val downloadedAtMillis: Long)`; `QueueItem(…, val sourceId: String, …)`. Imported local files use the sentinel `sourceId = "local"` |
| Health cache | `app/…/data/Stores.kt` | `SourceHealthFile(val results: Map<String, HealthRecordDto>)` keyed by sourceId |
| Settings maps | `AppSettings.kt` | `sourceEnabled: Map<String, Boolean>`, `sourceOrder: List<String>`, `sourceDomainOverrides: Map<String, String>` — all keyed by sourceId |
| Navigation | `app/…/ui/Nav.kt` | `WorkTarget(workId, title, thumbnailUrl, sourceId: String? = null, workUrl: String? = null, fromSourceContext: Boolean = false)`, `ReaderTarget(workId, workTitle, sourceId: String, chapter: Chapter, chapters, startPage, download: DownloadRecord?)`, `CaptchaTarget(sourceId: String, url: String)`, `ChaptersTarget(workId, workTitle, thumbnailUrl, sourceId: String, chapters)` |
| Search/feed events | backend `search/SearchAggregator.kt`, `feed/LatestUpdatesFeed.kt` | `SearchEvent.SourceFailed(val sourceId: String, val error: String)`, `UnifiedWork.reportedBy: Set<String>` (sourceIds) |

Consequence: an unknown/removed sourceId degrades gracefully everywhere —
`sourceById(id)` returns `null` and callers skip (`?: continue` / `?: return`) — but
the stored string is never rewritten, so a source that later re-appears under the
**same id** silently re-binds all old pins/bindings/downloads.

### 2.3 Unified search — `backend/src/main/kotlin/com/ahmed/mangatower/search/SearchAggregator.kt`

```kotlin
data class WorkCopy(val manga: Manga, val chapterCount: Int?)
data class UnifiedWork(val workId: String, val title: String, val copies: List<WorkCopy>,
                       val preferred: WorkCopy, val reportedBy: Set<String>)
sealed interface SearchEvent {
    data class Snapshot(val works: List<UnifiedWork>, val pendingSources: Set<String>) : SearchEvent
    data class SourceFailed(val sourceId: String, val error: String) : SearchEvent
    data object Complete : SearchEvent
}
class SearchAggregator(
    private val sources: List<MangaSource>,
    private val sourcePriority: List<String> = emptyList(),
    private val resolveChapterCount: suspend (MangaSource, Manga) -> Int? =
        { src, manga -> manga.knownChapterCount ?: runCatching { src.chapterList(manga.url).size }.getOrNull() },
) {
    fun search(query: String): Flow<SearchEvent>
    suspend fun searchAll(query: String): List<UnifiedWork>
    class Merger(private val sourcePriority: List<String> = emptyList()) {
        fun addAll(copies: List<WorkCopy>); fun works(): List<UnifiedWork>
    }
}
```

Behaviour: all sources queried in parallel (`src.search(query)`, page defaults to 1);
first snapshot emitted immediately, others merge in; dedup by
`TitleNormalizer.isSameWork(title, title)`; preferred = most chapters, ties broken by
`sourcePriority` then arrival order. **Containment contract (v1.2.2): any `Throwable`
(incl. `Error`) from a source becomes `SourceFailed` — only `CancellationException`
escapes.** Consumed only by `app/…/ui/screens/SearchOverlay.kt`:
`container.aggregator().search(q).collect { … }`. The Latest tab uses the parallel
`LatestUpdatesFeed(enabledSources())` (`backend/…/feed/LatestUpdatesFeed.kt`,
`fun latest(page: Int = 1): Flow<FeedEvent>`, same `Merger`, `src.latestUpdates(page)`),
via `TabScreens.kt: LatestScreen`.

### 2.4 Work-page resolution — `backend/…/search/WorkCopyResolver.kt` + `DefaultSourcePolicy.kt`

```kotlin
data class CopyCandidate(val manga: Manga, val chapterCount: Int?, val chapters: List<Chapter> = emptyList())
data class ResolvedWork(val base: CopyCandidate, val verifiedCopies: List<CopyCandidate>, val chaptersCopy: CopyCandidate)
object WorkCopyResolver {
    fun resolve(base: CopyCandidate, candidates: List<CopyCandidate>, pinnedSourceId: String? = null): ResolvedWork
}
object WorkIdentityVerifier {   // strict gate (v1.2.1 P0 fix)
    fun titleMatches(base: Manga, candidate: Manga): Boolean          // exact normalised-key equality incl. alternativeTitles; NO prefix rule
    fun hasSecondSignal(base: Manga, baseChapters: List<Chapter>, candidate: Manga, candidateChapters: List<Chapter>): Boolean
                                                                      // firstChapterMatches OR authorMatches OR coverMatches (cover file-name key, ≥6 chars)
    fun isVerifiedSameWork(base: Manga, baseChapters: List<Chapter>, candidate: Manga, candidateChapters: List<Chapter>): Boolean
                                                                      // same (sourceId,url) → true; else titleMatches && hasSecondSignal
}
object DefaultSourcePolicy {    // search/DefaultSourcePolicy.kt (v1.4.3)
    fun pinToPersistOnEntry(entrySourceId: String?, fromSourceContext: Boolean, currentPin: String?): String?
    fun pinAfterEntry(entrySourceId: String?, fromSourceContext: Boolean, currentPin: String?): String?
    fun effectivePinnedSourceId(manualSourceId: String?, perWorkPin: String?, globalPreference: String?): String?
}
```

Integration — `app/…/ui/screens/WorkScreen.kt` (`WorkScreen(container, target: WorkTarget, …,
onOpenCaptcha: (CaptchaTarget) -> Unit)`): base copy from
`container.sourceById(baseSourceId)` → `mangaDetails(baseUrl)` + `chapterList(baseUrl)`;
deep check loops `container.enabledSources()`, calling `source.search(target.title)`
then `source.chapterList(hit.url)` per hit, building `CopyCandidate`s; result applied
as one atomic state swap of `ResolvedWork` (identity — title/cover/description/genres/
status — always from `base`; only chapters may upgrade to `chaptersCopy`).
Pin precedence: manual pick on the page → `perWorkSourceOverride[workId]` →
`preferredSourceId`; opening with `WorkTarget.fromSourceContext = true` persists the
entry source as the pin (synced via `work_sources`). Per-copy rows carry
`needsCaptcha = container.sourceById(copy.sourceId)?.needsCaptcha ?: false` and a
`challengeHit` flag set when that copy's fetch threw `ChallengeRequiredException`.

### 2.5 Downloads — backend `download/DownloadManager.kt` via app `DownloadsRepository`

```kotlin
// backend download/DownloadManager.kt
enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, COMPLETED, FAILED }
data class DownloadJob(val id: String, val workId: String, val workTitle: String, val chapter: Chapter,
    val state: DownloadState = DownloadState.QUEUED, val pagesDone: Int = 0, val pagesTotal: Int = 0,
    val attempts: Int = 0, val error: String? = null, val cbzFile: File? = null)
class DownloadManager(
    private val pagesProvider: suspend (Chapter) -> List<Page>,
    private val downloader: CbzDownloader,               // download/CbzDownloader.kt
    private val downloadsRoot: File,
    private val layout: StorageLayout = StorageLayout.PER_WORK_FOLDER,
    private val sleeper: suspend (Long) -> Unit = { delay(it) },
) {
    fun enqueue(workId: String, workTitle: String, chapter: Chapter): DownloadJob   // id = "dl-${++seq}"
    fun job(id: String): DownloadJob?; fun allJobs(): List<DownloadJob>; fun jobsForWork(workId: String)
    fun pause(id: String); fun resume(id: String)
    suspend fun runQueue(); suspend fun runJob(id: String)   // RetryPolicy: MAX_ATTEMPTS = 3, backoff 2s·2^n capped 60s
    fun downloadedBytes(): Long
}
```

The backend manager is source-agnostic (a `(Chapter) -> List<Page>` lambda). The
source binding happens in `AppContainer`:

```kotlin
val downloadsRepository = DownloadsRepository(
    context = appContext, store = downloadsStore,
    pagesProvider = { sourceId, chapter ->
        val source = registry.sourceById(sourceId) ?: error("unknown source $sourceId")
        source.pageList(chapter.url)
    },
    fetchBytes = { url, referer -> http.getBytes(url, referer) },
)
```

and `app/…/data/DownloadsRepository.kt: downloadAndPublish(...)` constructs a fresh
`DownloadManager(pagesProvider = { chapter -> pagesProvider(item.sourceId, chapter) },
downloader = CbzDownloader(fetchBytes), downloadsRoot = stagingRoot, layout =
settings.storageLayout)` per queue item, then publishes the staged CBZ and writes the
`DownloadRecord` (§2.2). Public entry points: `DownloadsRepository.enqueue(settings,
workId, workTitle, thumbnailUrl, sourceId, chapters)`, `downloadChapter(…, sourceId,
chapter)`.

### 2.6 Reader and other consumers

- `app/…/ui/screens/ReaderScreen.kt`: `val source = container.sourceById(activeSourceId)
  ?: error("source unavailable")`; `source.pageList(chapter.url)` for streaming;
  chapter-list refresh iterates `entry.bindings` → `sourceById(binding.sourceId)?.chapterList(binding.mangaUrl)`;
  a `ChallengeRequiredException` sets `challengeSource = e.sourceId` and offers
  `onOpenCaptcha(CaptchaTarget(challengeSource, source.verificationUrl))`.
  Offline path bypasses sources entirely (`downloadsRepository.extractCbzPages(record)`).
- `app/…/ui/screens/SourcesScreens.kt`: `SourcesScreen(container, settings, onSearch,
  onOpenSource: (String) -> Unit)` (Sources **tab** grid over `container.enabledSources()`,
  keyed by `it.id`) and `SourceBrowseScreen(container, settings, sourceId: String,
  onBack, onOpenWork: (WorkTarget) -> Unit, onOpenCaptcha)` — `remember(sourceId) {
  container.sourceById(sourceId) }`, blank query → `src.latestUpdates()`, else
  `src.search(q)`; catches `ChallengeRequiredException` → challenge state,
  `SourceSiteDownException` → site-down state.
- `app/…/work/NewChaptersWorker.kt`: per library entry, per binding:
  `container.sourceById(binding.sourceId) ?: continue` → `source.chapterList(binding.mangaUrl)`.
- Covers/images: Coil is built in `MangaTowerApp.newImageLoader` with
  `OkHttpNetworkFetcherFactory(callFactory = { container.http.okHttp })` — same jar/UA,
  `Page.headers`/referer supplied per request by callers (`container.sourceById(m.sourceId)?.baseUrl`).

---

## 3. Adding a NEW dynamic source type with least invasion

### 3.1 The precedent already in the tree

User-added Madara sites (`CustomSourceDef`, §1.4) are the existing "dynamic source"
mechanism: defs live in `AppSettings.customSources`, are converted with `toConfig()`,
and are merged by `SourceRegistry.derive(...)` in `AppContainer.refreshRegistry`,
which is re-run automatically whenever settings change. A new dynamic type should
follow exactly this shape — **a new persisted def list in `AppSettings` + a new
`derive`-style merge + one new instantiation branch** — rather than touching the
bundled/remote `sources.json` path.

### 3.2 What a bridge class must implement

Two viable levels:

**A. Direct interface implementation (least code, no config plumbing):**

```kotlin
class XBridgeSource(
    override val id: String,          // namespaced, see §3.3
    override val name: String,
    override val baseUrl: String,     // may be a synthetic/constant URL if the backend isn't a single site
) : MangaSource {
    override val needsCaptcha: Boolean get() = …        // optional, default false
    override val verificationUrl: String get() = …      // optional, default baseUrl
    override suspend fun search(query: String, page: Int): List<Manga>          // Manga.sourceId MUST == id
    override suspend fun latestUpdates(page: Int): List<Manga>
    override suspend fun mangaDetails(mangaUrl: String): Manga
    override suspend fun chapterList(mangaUrl: String): List<Chapter>
    override suspend fun pageList(chapterUrl: String): List<Page>               // Page.headers for CDN referer etc.
}
```

Obligations inherited from consumers, not from the interface: throw
`ChallengeRequiredException(id, msg)` (never a raw 403/`IOException("HTTP 403")`)
when the upstream answers with an anti-bot wall, so every existing catch site
(Work/Reader/SourceBrowse/Captcha) works unchanged; throw `ChapterLockedException`
for locked chapters instead of returning empty pages; let `CancellationException`
propagate (project-wide rule; the aggregator/feed rely on it).

**B. `AbstractSource` subclass (gets domain rotation + challenge conversion free):**
constructor `(config: SourceConfig, http: MangaHttpClient)`, implement the 5 methods
using `getHtml/getDoc/postFormHtml`, and let `config` supply `id/name/baseUrl/
needsCaptcha`. This is the right level if the dynamic type is still "a site with
rotating domains"; level A is right if it is an API/extension runtime whose identity
is not a single `SourceConfig.domains` list. Note `AbstractSource` hard-binds
`id = config.id`, so a level-B type still needs a `SourceConfig` instance fabricated
in code (exactly what `CustomSourceDef.toConfig()` does).

### 3.3 Where it must register — the single choke point

`SourceRegistry.instantiate()` is a closed `when (sc.engine)` that **throws on
unknown engines**, and `AppContainer.registry` is the only registry the UI reads.
Options, in increasing invasion:

1. **App-layer merge (zero backend change, recommended first step):** after
   `AppContainer.refreshRegistry(...)`, wrap/extend the effective list. Problem:
   `registry` is a `SourceRegistry` whose `sources` is derived from `config`;
   `orderedSources()/enabledSources()/sourceById()` all read `registry.sources` /
   `registry.config.sources`. A bridge not in `config.sources` would be invisible to
   `SourceManagementSection` (which iterates `container.registry.config.sources`),
   to the `enabledByDefault` defaults map, and to `derive()`. So this only works if
   `AppContainer` gains its own merged accessor — doable but forks the access pattern.
2. **New engine branch (one-line backend change + one def type):** add
   `EngineType.X = "x-…"` and `EngineType.X -> XBridgeSource(sc, http)` in
   `instantiate()`, plus a persisted `@Serializable XDef { id, name, … }` in
   `AppSettings` and pass its `toConfig()` list through a widened
   `derive(customs = …)` call in `refreshRegistry` (the existing `customs`
   parameter already accepts arbitrary `SourceConfig`s and already drops id
   collisions with bundled configs). Everything downstream — search, feed, work
   page, reader, downloads, health check, Sources tab, Settings management,
   enable/order/preference UI — then works **unmodified**, because all of it is
   keyed by `sourceId` string and `registry.config.sources`.
3. **Via remote/bundled `sources.json`:** only viable if the engine class is already
   in the APK (option 2's branch); JSON alone cannot introduce a new engine —
   `refresh()` accepts it, `instantiate()` then throws at registry construction.

Also note: `RemoteSourceConfigService.refresh()` validates that every domain starts
with `https://` — a dynamic type whose `baseUrl` is synthetic must not be routed
through that service.

### 3.4 Id namespacing (collision = silent data theft)

Stored user data keyed by the raw id string (§2.2) means a collision doesn't crash —
it **merges histories**: pins (`perWorkSourceOverride`, cloud `work_sources`),
`LibraryEntry.bindings`, `DownloadRecord.sourceId`, `sourceEnabled/sourceOrder/
sourceDomainOverrides`, and the health cache would all attach to the wrong source,
and `derive()` would drop the newcomer entirely if its id matches a bundled config.

Rules that follow from the code:

- Never reuse any of the 14 built-in ids (§1.5 table), any `custom-` id
  (`CustomSourceDef.idFor` produces `custom-<host>`), or the sentinel `"local"`
  (imported downloads).
- Use a dedicated, version-stable prefix, e.g. `ext-<slug>` / `dyn-<slug>` (the
  existing convention is a single prefix token + `-`: `custom-…`; work ids use
  `w:…`). The slug should be derived from something immutable about the source
  (its canonical host / extension id), **not** its display name or current domain —
  domains rotate, and changing the id orphans every pin/binding/download under the
  old id (they don't break; `sourceById` just returns null and they're skipped).
- Ids are compared by exact string equality everywhere (`firstOrNull { it.id == id }`,
  map keys); case/normalisation differences create a second, distinct source.
- `Manga.url` values are also keys (chapter lists, `DownloadRecord.chapterUrl`,
  `WorkProgress.lastChapterUrl`): a bridge should mint URLs in its own namespace
  (its real base URL, or a synthetic scheme it alone parses in
  `mangaDetails/chapterList/pageList`) so a foreign source's identical URL can
  never be fed to it via a stored binding.

### 3.5 How the captcha/verification flow is triggered for a source

Two independent triggers, both already generic over `sourceId`:

1. **Reactive (any source, regardless of `needsCaptcha`):** a source method throws
   `ChallengeRequiredException(sourceId, …)`. Producers: `AbstractSource.getHtml/
   postFormHtml` (via `looksLikeChallenge` / `ChallengeResponseException` from
   `ChallengeClassifier`), or a direct throw in a dedicated source (Azora/Swat/Dilar/
   MangaTime/ProComic do this for API 403s). Catch sites: `WorkScreen` (per-copy
   `challengeHit`), `ReaderScreen` (`challengeSource = e.sourceId`), `SourceBrowseScreen`
   (challenge state), `TabScreens/LatestScreen` via feed `SourceFailed`. All call
   `onOpenCaptcha(CaptchaTarget(sourceId, source.verificationUrl))` — the callback is
   threaded from `AppRoot` (`var captchaTarget by remember { mutableStateOf<CaptchaTarget?>(null) }`,
   `app/…/ui/AppRoot.kt`) into every screen.
2. **Proactive:** UI badges/buttons keyed off `source.needsCaptcha` (WorkScreen copy
   rows, Settings → SourceManagementSection row action) open the same
   `CaptchaTarget(sourceId, source.verificationUrl)` without waiting for a failure.
   For a bridge: either set `needsCaptcha = true` (via `SourceConfig.needsCaptcha`
   at level B, or the property at level A) **and** override `verificationUrl` if the
   challenge doesn't live at `baseUrl`, or just throw reactively.

The flow itself — `app/…/ui/screens/CaptchaScreen.kt`,
`CaptchaScreen(container, target: CaptchaTarget, onDone: () -> Unit)`:

- WebView (JS + DOM storage + third-party cookies on) loads `target.url`.
- On "Done": `harvestCookies()` — `CookieManager.getCookie(url)` for the target URL
  and current WebView URL → `container.cookieStore.saveFromWebView(url, header)`
  (→ `PersistentCookieJar`, persisted to `filesDir/cookies.json`), also saved under
  `container.sourceById(target.sourceId).baseUrl`.
- Special case: if the source `is ProComicSource`, the Turnstile token is extracted
  by JS (`cf-turnstile-response`) and pushed via `source.setTurnstileToken(token)`
  **before** verification — a bridge needing a token side-channel must add an
  equivalent branch here (this is the one place the flow is not fully generic).
- `verifyAccess()`: `runCatching { source.latestUpdates(1); true }` — the screen only
  closes if a real request through the source's own path succeeds; on success the
  WebView's UA is captured: `container.userAgentStore.update(webView.settings.userAgentString)`.

A bridge therefore gets verification **for free** iff it (a) is reachable via
`container.sourceById(id)`, (b) throws `ChallengeRequiredException` with its own id,
and (c) actually honours the shared `MangaHttpClient`/cookie jar for its requests
(i.e. builds on `http`, whose `okHttp` carries `cookieJar`) — a bridge using its own
HTTP client would harvest cookies that never reach it.

---

## 4. Startup flow, settings storage, and where update hooks / UI belong

### 4.1 Startup

```
MangaTowerApp : Application(), SingletonImageLoader.Factory        // app/…/MangaTowerApp.kt
  onCreate():
    1. CrashRecorder.install(this)                                  // diagnostics/CrashRecorder.kt — FIRST, before anything
    2. container = AppContainer(this); AppContainer.instance = container
  newImageLoader(context): Coil with OkHttpNetworkFetcherFactory(callFactory = { container.http.okHttp }), crossfade

AppContainer.init {                                                 // app/…/di/AppContainer.kt
    userAgentStore.update(WebSettings.getDefaultUserAgent(appContext))   // v1.4.2, before any request can race out
    scope.launch { runCatching { remoteConfig.refresh() } }              // best-effort; takes effect NEXT start (registry immutable here)
    scope.launch { runCatching { downloadsRepository.migrateLegacyDownloadsFolder() } }
    refreshRegistry(settingsStore.settings.value)
    scope.launch { settingsStore.settings.collect { refreshRegistry(it) } }
    scope.launch { favouritesStore.state.collect { cloudSync.scheduleSync() } }
    scope.launch { settingsStore.settings.collect { cloudSync.scheduleSync() } }
}

MainActivity : FragmentActivity                                     // app/…/ui/MainActivity.kt
  attachBaseContext(): SettingsStore.peek(File(filesDir, "settings.json")) → manual language/locale before UI exists
  onCreate(): enableEdgeToEdge(); handleWorkIntent(intent)          // notification tap → container.pendingWork: MutableStateFlow<WorkTarget?>
              handleAuthRedirect(intent)                            // Google sign-in deep link → container.pendingAuthRedirect
              setContent { AppRoot(container) }
  onNewIntent(): same two handlers
  dispatchKeyEvent(): volume-key paging → container.emitVolumeKey() while container.readerActive
```

There is **no first-run/extraction hook today** (no `firstRun` flag anywhere in
`app/` or `backend/`; the only "extract" code is CBZ page extraction). The natural
places for a first-run extraction + a startup source-update check, by analogy with
what exists:

- **One-shot, must-complete-before-first-request work** → `AppContainer.init`,
  alongside the UA capture (synchronous, before `remoteConfig.refresh()`), or
  `MangaTowerApp.onCreate` immediately after `container = AppContainer(this)` if it
  needs only `Context`. Guard it with a new persisted flag/file (see §4.2) — there is
  no existing first-run marker to reuse.
- **Best-effort async refresh** → the existing pattern is a fire-and-forget
  `scope.launch { runCatching { … } }` in `AppContainer.init` (exactly how
  `remoteConfig.refresh()` and the downloads-folder migration run). Caveat copied
  from that code: a refreshed remote config "takes effect on the next app start
  (registry is immutable here)" — a startup source-update check that must take
  effect **in the same session** has to call `refreshRegistry(...)` / rebuild the
  effective registry itself, not just update the cache file.
- **UI-visible startup check (badge/dialog)** → `AppRoot`'s existing update checker
  is the template (below).

Existing app-update check — `app/…/ui/AppRoot.kt`, inside `AppRoot(container)`:

```kotlin
var updateInfo by remember { mutableStateOf<ReleaseInfo?>(null) }   // backend update/UpdateChecker.kt
LaunchedEffect(Unit) {
    val now = System.currentTimeMillis()
    if (now - settings.lastUpdateCheckMillis > 24 * 3_600_000L) {   // at most once/day
        container.settingsStore.update { it.copy(lastUpdateCheckMillis = now) }
        runCatching {
            val payload = container.fetchLatestReleaseJson()        // AppContainer → GitHub Releases API
            val info = UpdateChecker.parseLatestRelease(payload)
            if (info != null && UpdateChecker.isNewer(info.version, currentVersion)
                && info.version != settings.skippedUpdateVersion) updateInfo = info
        }
    }
}
// rendered later in AppRoot as a dialog (update_available_* strings) with
// Download / Skip (writes skippedUpdateVersion) / Later actions.
```

`backend/…/update/UpdateChecker.kt`: `object UpdateChecker { fun parseLatestRelease(jsonText: String): ReleaseInfo?; fun isNewer(remoteVersion: String, currentVersion: String): Boolean }`,
`data class ReleaseInfo(val version: String, val downloadUrl: String, val htmlUrl: String, val notes: String = "")`.

### 4.2 Settings storage

- Model: `backend/…/settings/AppSettings.kt` — one `@Serializable data class
  AppSettings(…)` (§2.2 lists the source-related fields; also reader/theme/language/
  backup/lock fields, `fun validate(): AppSettings`, `fun isSourceEnabled(sourceId, defaultEnabled)`,
  `fun effectiveSourceFor(workId)`).
- Store: `app/…/data/Stores.kt: class SettingsStore(private val file: File, private val scope: CoroutineScope)`
  with `val settings: StateFlow<AppSettings>`, `fun update(transform: (AppSettings) -> AppSettings)`,
  and `companion object { fun peek(file: File): AppSettings }` (synchronous read used
  pre-UI by `MainActivity.attachBaseContext`). File: `filesDir/settings.json`.
  **A «تحديث المصادر» feature's persistent state (last check time, available-update
  version/count, skipped version) belongs in `AppSettings`** — mirroring the existing
  `lastUpdateCheckMillis: Long = 0` and `skippedUpdateVersion: String? = null` fields
  for the app update checker — because `SettingsStore.update { it.copy(…) }` is the
  only settings write path and `AppSettings` is also cloud-synced in part.

### 4.3 Where a «تحديث المصادر» entry + badge can live

Settings UI — `app/…/ui/screens/SettingsScreens.kt`:

```kotlin
enum class SettingsSection { READING, VOLUME, ORIENTATION, APPEARANCE, LANGUAGE, START_PAGE,
                             STORAGE, BACKUP, READER_PRO, NOTIFICATIONS, STATS, APP_LOCK, SOURCES, ABOUT }
@Composable fun SettingsHubScreen(container, settings, onOpenSection: (SettingsSection) -> Unit, …)
    // rows: List<Triple<SettingsSection, ImageVector, String>> — SOURCES row uses Icons.Filled.Source / R.string.settings_sources
@Composable fun SettingsSectionScreen(container, settings, section: SettingsSection, onBack, onOpenCaptcha)
    // SettingsSection.SOURCES -> SectionShell(R.string.settings_sources) { SourceManagementSection(container, settings, onOpenCaptcha) }
@Composable private fun SourceManagementSection(container: AppContainer, settings: AppSettings,
                                                 onOpenCaptcha: (CaptchaTarget) -> Unit)   // line ~767
    // already contains: preferred-source RadioRows over container.registry.config.sources,
    // per-source rows with health recheck (healthChecker.check(source) → healthStore.put),
    // "check all" loop, reorder (commitOrder → settingsStore.update { copy(sourceOrder = …) }),
    // DomainEditDialog, AddSiteDialog (MadaraProbe-gated custom source), per-source cookie clear
    // (container.cookieJar.clearCookiesForHosts(hosts)).
```

So the least-invasive homes, in order:

1. **A row/button at the top of `SourceManagementSection`** (Settings → المصادر) —
   it already owns source actions, the coroutine scope, and per-source status
   rendering; a "last checked / update available" line reads new `AppSettings`
   fields (§4.2) and the action calls a new `AppContainer` method analogous to
   `fetchLatestReleaseJson()`.
2. **A badge on the hub row**: `SettingsHubScreen`'s `rows` are static
   `Triple`s with no badge slot today — adding one means extending that row
   composable (it renders `onOpenSection(section)` clickables); the badge state
   itself can be hoisted from the same `AppSettings` fields, since `settings` is
   already collected in `AppRoot`/`SettingsHubScreen`.
3. **Sources tab badge**: the Sources **tab** is
   `app/…/ui/screens/SourcesScreens.kt: SourcesScreen(...)` (§2.6), reached from
   `AppRoot`'s bottom bar (`Tab.SOURCES`, `Icons.Filled.Source`, `R.string.tab_sources`;
   bottom-bar items are `Triple<Tab, ImageVector, String>` in `AppRoot.kt` ~line 678,
   also badge-less today). A tab badge needs the same row-composable extension as (2).

---

## 5. Test setup

### 5.1 Backend — plain JVM JUnit 5, no Android, no Robolectric

`backend/build.gradle.kts`:

```kotlin
plugins { id("org.jetbrains.kotlin.jvm"); id("org.jetbrains.kotlin.plugin.serialization") }
kotlin { jvmToolchain(21) }
dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jsoup:jsoup:1.18.3")
    implementation("org.jspecify:jspecify:1.0.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.10.2")
    testImplementation("org.junit.jupiter:junit-jupiter:5.11.4")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
tasks.test {
    useJUnitPlatform()
    testLogging { events("passed", "failed", "skipped") }
    systemProperty("live", System.getProperty("live") ?: "false")   // live-proof tests are opt-in: -Dlive=true
}
```

Run: `./gradlew :backend:test` (README; `build-v143.sh` runs
`./gradlew :backend:test :app:assembleRelease`). Sandbox alternative:
`verify-local.sh` compiles `backend/src/main` + `backend/src/test` with standalone
`kotlinc` and runs `junit-platform-console-standalone-1.11.4.jar execute
--select-package com.ahmed.mangatower` (used because a Gradle daemon can't survive
in this sandbox — the Gradle files remain canonical).

Tests live in `backend/src/test/kotlin/com/ahmed/mangatower/…`, mirroring main
packages: `config/` (`BundledSourcesTest`, `RemoteSourceConfigServiceTest`),
`search/` (`SearchAggregatorTest`, `WorkCopyResolverTest`, `DefaultSourcePolicyTest`),
`source/` (`SourceManagementTest`, `MangaDarParserTest`, `MangaTimeParserTest`,
`SwatParserTest`, `TeamXParserTest`), `net/` (`ChallengeClassifierTest`,
`UserAgentPolicyTest`), `download/`, `library/`, `settings/AppSettingsTest`, `cloud/`,
`import/`, `diagnostics/`. Parser tests are fixture-based (recorded HTML/JSON, no
network); `LiveProofMain.kt` in `backend/src/main` is a manual live harness, not a test.

Style example — `backend/src/test/kotlin/com/ahmed/mangatower/search/SearchAggregatorTest.kt`:
JUnit 5 (`org.junit.jupiter.api.Test`, `Assertions.assertEquals/assertTrue`),
backtick Arabic-free English test names, `kotlinx.coroutines.test.runTest`, and a
hand-written fake implementing the interface directly (no mocking library anywhere
in the module):

```kotlin
private class FakeSource(
    override val id: String,
    private val results: List<Manga>,
    private val delayMs: Long = 0, private val fail: Boolean = false,
    private val throwable: Throwable? = null,
) : MangaSource {
    override val name get() = id
    override val baseUrl get() = "https://$id.example"
    override suspend fun search(query: String, page: Int): List<Manga> { … }
    override suspend fun latestUpdates(page: Int) = results
    override suspend fun mangaDetails(mangaUrl: String) = results.first { it.url == mangaUrl }
    override suspend fun chapterList(mangaUrl: String): List<Chapter> = emptyList()
    override suspend fun pageList(chapterUrl: String): List<Page> = emptyList()
}

@Test
fun `same work on two sources is deduped and the copy with more chapters wins`() = runTest {
    val agg = SearchAggregator(listOf(fast, slow)) { _, m -> m.knownChapterCount }
    val works = agg.searchAll("solo")
    assertEquals(1, works.size); assertEquals("slow", works[0].preferred.manga.sourceId)
}
```

This `FakeSource` is the exact template a bridge test would reuse: any new
`MangaSource` implementation is testable in `:backend:test` with plain fakes and
injected lambdas (`fetchStatus`, `fetchRemote`, `resolveChapterCount`, `sleeper`, …)
— the codebase's consistent testability pattern is constructor-injected functions,
never statics.

`BundledSourcesTest` additionally pins the registry contract a new engine must
satisfy: source ids unique, every `engine` string in the known `EngineType` set,
and `SourceRegistry().sources.size == config.sources.size` (instantiation must not
throw for any configured source).

### 5.2 App module — no tests

`app/src/` contains only `main/` — **no `app/src/test` and no `app/src/androidTest`**
directory exists, and `app/build.gradle.kts` declares no test dependencies. All
testable logic is therefore pushed into `:backend` (settings model, library store,
search, downloads, update checker are all backend classes; the app layer is
Compose + thin file stores in `app/…/data/Stores.kt`, untested). A new dynamic
source type should likewise keep its logic in `:backend` if it is to be tested at all.

---

## Summary of the design (for the v2 extension host)

- One interface (`MangaSource`, 5 suspend methods), one string key (`sourceId`),
  one registry (`SourceRegistry` → `AppContainer.registry`), one shared
  `MangaHttpClient` (jar + UA) — everything else (search merger, work resolver,
  downloads, reader, health, captcha) is generic over those.
- A new dynamic type needs: (1) a bridge implementing `MangaSource` (directly, or via
  `AbstractSource` + a fabricated `SourceConfig`); (2) one instantiation branch —
  least invasively a new `EngineType` + a persisted def list in `AppSettings` fed
  through the existing `SourceRegistry.derive(customs = …)` merge in
  `AppContainer.refreshRegistry`; (3) a prefixed, immutable id (`ext-…`, never a
  built-in id, a `custom-…` id, or `"local"`) and self-namespaced `Manga.url`s;
  (4) `ChallengeRequiredException(id, …)` on anti-bot walls (+ `needsCaptcha` /
  `verificationUrl` if proactive verification is wanted) and requests routed
  through the shared `http` so harvested cookies/UA actually apply.
- Startup hooks: synchronous/first-run work in `AppContainer.init` /
  `MangaTowerApp.onCreate`; UI-visible checks modelled on `AppRoot`'s
  `LaunchedEffect(Unit)` update checker, with state in `AppSettings`
  (`lastUpdateCheckMillis`/`skippedUpdateVersion` pattern); UI entry in
  `SettingsScreens.kt: SourceManagementSection` (Settings → SOURCES), badge on the
  `SettingsHubScreen` row or the `Tab.SOURCES` bottom-bar item in `AppRoot.kt`.
