# MangaTower v2.0.0 Stage 1 — App-Module Integration Report

Date: 2026-12-01 (Africa/Cairo). Scope: `app/` module + the two small backend
additions named in the task. No packaging/signing (`package-*.sh` untouched),
nothing pushed to GitHub.

## Result

`bash build-v200.sh` → **BUILD SUCCESSFUL**: `:backend:test` **213 tests,
0 failures / 0 errors / 0 skipped** and `:app:assembleRelease` green
(unsigned intermediate `app-release-unsigned.apk`, 62,050,983 B — signing is
the packaging stage's job, out of scope here). App is now
**versionCode 13 / versionName "2.0.0"**, minSdk 29 / target 35 / arm64-only
unchanged.

## 1. Catalog + bundled assets

- Generator: `research/v2-ext/gen_catalog.py` (committed, re-runnable). It
  reads `research/v2-ext/index.json`, walks the fixed 41-package bundle set
  (30 WORKS + 9 CHALLENGE + 2 DEVICE-VERDICT from SMOKE-RESULTS.md, with the
  task's per-package `needsCaptcha` flags), copies each APK from
  `research/v2-ext/apks/` into `app/src/main/assets/extensions/`, and writes
  `app/src/main/assets/extensions/catalog.json`.
- Verified: **41 entries, 41 Arabic sources** (every bundled package exposes
  exactly one `language=="ar"` source; non-Arabic sources of `all.*`
  packages are excluded), every `assetFile` present on disk.
- **Total asset bytes: 3,599,260** (41 APKs + catalog.json = 42 files).
- Dropped packages were not bundled (mangamillion, thelibraryofohara,
  mangacloud, dragonballmultiverse, eshadow, mangalionz, mangaspark,
  manhatok, murim).

## 2. Backend small additions (tests stay 213/213 green)

- `backend/.../net/HostInterceptors.kt` (new): `UserAgentInterceptor`,
  `CloudflareInterceptor`, `UncaughtExceptionInterceptor` — exact simple
  class names, because the extension runtime validates the host OkHttp
  client by interceptor class name (smoke finding #1).
- `MangaHttpClient`: the previous anonymous UA lambda was replaced by
  `UserAgentInterceptor { effectiveUserAgent() }` followed by the two
  pass-through interceptors, and a public `val okHttpClient` alias of the
  existing public `okHttp` was added for `NetworkHelper.clientProvider`.
- **Why behaviour-neutral for built-ins:** `UserAgentInterceptor` sets the
  identical `User-Agent` (same provider, read per request) and
  `Accept-Language: ar,en;q=0.8` headers the lambda set, in the same
  position (first application interceptor). `CloudflareInterceptor` and
  `UncaughtExceptionInterceptor` call `chain.proceed(chain.request())`
  untouched — challenge classification/conversion stays exactly where it
  was (`ChallengeClassifier` in the client, `AbstractSource`, and the
  bridge). No `BrotliInterceptor`/`IgnoreGzipInterceptor` is present.
- `AppSettings`: new fields `extensionUpdatesAvailable: Int = 0` and
  `extensionLastCheckMillis: Long = 0` (defaults keep old settings files
  valid).

## 3. Runtime (new package `app/.../ext/`)

- `ExtensionCatalog.kt` — catalog DTOs + parse + `BundledExtension` mapping.
- `ExtensionManager.kt` — on `AppContainer` init, in a background
  `scope.launch` (never blocks startup): extracts
  `assets/extensions/*.apk` → `filesDir/extensions/bundled/` (guarded by a
  catalog stamp marker), reads `filesDir/extensions/overrides.json`
  (packageName → versionCode, only for files actually present in
  `updates/`), resolves the active set with backend `ExtensionActivation`,
  then per package: parent-first `DexClassLoader(apk, codeCacheDir/
  extensions-opt, null, app classloader)`, loads
  `keiyoushi.source.Generated`, handles **both** shapes (`Source` directly,
  or `SourceFactory.createSources()`), keeps `CatalogueSource`s with
  `lang == "ar"`, matches them to catalog sources by
  `source.id == catalog id (Long)`, wraps each in a `DexExtensionHandle`
  and a backend `ExtensionSourceBridge` (`needsCaptcha` from the catalog).
  Any Throwable per package → skipped, logged via `Log.w` + appended to
  `filesDir/extensions/load-errors.log` (the diagnostics path; CrashRecorder
  itself only records uncaught crashes, so it is not reused for recoverable
  load failures). `refresh()` re-runs the whole load after updates.
- `DexExtensionHandle.kt` — SManga↔Manga (genres split on `,`; status
  constants mapped: ONGOING→ONGOING, COMPLETED/PUBLISHING_FINISHED→
  COMPLETED, ON_HIATUS→HIATUS, CANCELLED→CANCELLED, else UNKNOWN;
  `knownChapterCount = null`), SChapter↔Chapter (`chapter_number >= 0`
  else null, `date_upload`, `locked = false`), pages via `getPageList`
  with `imageUrl ?: (source as? HttpSource)?.getImageUrl(page) ?: page.url`
  and `Referer = homeUrl` headers. Details/chapters go through
  `getMangaUpdate(SManga(url), emptyList(), fetchDetails, fetchChapters)`
  in separate calls; popular = `getPopularManga`; latest =
  `getLatestUpdates` when `supportsLatest`, else popular; search =
  `getSearchManga(page, query, FilterList())`. Inbound URLs are
  de-absolutized (home-URL prefix stripped) because extension sources mint
  relative URLs and expect them back; outbound URLs are absolutized and
  re-stamped by the bridge. `eu.kanade.tachiyomi.network.HttpException`
  with code 401/403/429/503 → `ChallengeRequiredException(bridgeId, …)`,
  which the bridge passes through unwrapped; everything else propagates
  and the bridge wraps it.
- Host services, wired in `AppContainer` **before** any load:
  `NetworkHelper.clientProvider = { http.okHttpClient }`,
  `ExtensionHostServices.install(application, NetworkHelper(application))`,
  `AppInfo.hostVersionCode/hostVersionName = 13 / "2.0.0"`.
  `app/build.gradle.kts` now depends on `project(":extlib")`.

### Registry wiring

`AppContainer` merges bridges into the same accessors the whole UI already
uses — built-ins first (registry order), bridges after in catalog order:
`orderedSources()` = `registry.sources + extensionBridges`, `enabledSources()`
filters both (extension sources default enabled, user toggles/order in
settings apply by `ext-…` id exactly like built-ins), `sourceById()` falls
back to the bridges, and `aggregator()` / `latestFeed()` are built from
those accessors, so unified search, Latest feed, Sources tab, work page,
reader and pins work unchanged. `DownloadsRepository.pagesProvider` was
switched from `registry.sourceById` to the container's merged `sourceById`
(the only direct-registry consumer that would have missed extensions).
Bridges live in a `MutableStateFlow` on the container, so a settings-driven
registry `derive()` rebuild can never drop them, and a post-update
`ExtensionManager.refresh()` simply replaces the flow value. The Sources
tab and Settings → Sources collect that flow so rows appear when the
background load lands. Source-management rows (enable toggle, reorder,
health recheck) work for extension sources through the same code paths;
the preferred-source radio list and the language label are config-driven —
extension sources show the Arabic language label via an `ext-` special
case, and are not offered as preferred-source radio options (honest limit
below).

## 4. Bulk update

- `ExtensionUpdateService` (app/ext): `check()` fetches
  `ExtensionRepo.INDEX_URL` via `MangaHttpClient`, parses with backend
  `ExtensionIndex`, plans ONE batch with `BulkUpdatePlanner` over the
  active set (bundled or override versionCode per package), and stores the
  count + timestamp in the new `AppSettings` fields.
- Silent startup check: `AppRoot` runs `check()` in a `LaunchedEffect`
  when the last check is > 24 h old — the same pattern as the existing
  daily app-update check.
- Badge: the count renders as a small accent badge on the **Sources
  bottom-tab item** (`AppRoot.GlassBottomBar`, which had no badge
  mechanism, so a simple count bubble was added) and as a count on the
  **Settings hub «المصادر» row**.
- «تحديث المصادر»: one button in the shared `ExtensionUpdateCard`
  (new `ui/screens/ExtensionUpdateUi.kt`), placed at the top of Settings →
  SourceManagementSection **and** under the Sources tab header. It runs
  check → `updateAll()`: for each planned package, download `apkUrl` to
  `updates/<packageName>.apk.tmp`, verify the archive — signer SHA-256 via
  `PackageManager.getPackageArchiveInfo` (`GET_SIGNING_CERTIFICATES` flags
  on API 33+, deprecated `GET_SIGNATURES` path below; `signingInfo` on
  API 28+) must pass `ExtensionRepo.isTrustedSigner` **and** the archive
  `longVersionCode` must equal the planned target — then move into place,
  record `overrides.json`, and after the batch reload via
  `ExtensionManager.refresh()` and clear the badge to the remaining count.
  Progress is a single overall `done/total` state in the card. Any single
  failure keeps that package's old version, counts it as failed, and the
  final card state reports updated/failed counts honestly.

## 5. UI strings

Added to `values/` + `values-ar/` (neutral wording only): `ext_library_title`
(«مكتبة المصادر»), `ext_update_action` («تحديث المصادر`),
`ext_additional_sources` («مصادر إضافية»), `ext_checking`,
`ext_updates_available`, `ext_updating`, `ext_up_to_date`, `ext_update_done`,
`ext_update_failed_some`, `ext_update_check_failed`. Pre-build greps:
`weight(0` — none in app+backend+extlib; forbidden upstream brand names —
none in `app/src/main/res` or any new UI literal. (One pre-existing
occurrence of a brand name sits in a KDoc comment inside
`MangaHttpClient.kt` from v1.4.2 — not user-facing, not UI code, left
untouched.) No new bottom tabs; the glass styling reuses `GlassCard` and
the existing bottom-bar.

## 6. Build

- `build-v200.sh` created from `build-v143.sh` (identical env recipe; only
  the header comment changed — the script already ran
  `:backend:test :app:assembleRelease`).
- One build incident, fixed: a KDoc in `ExtensionManager.kt` contained the
  literal `/*.apk` (from `assets/extensions/*.apk`); Kotlin's nested block
  comments made that an unclosed comment, which surfaced as misleading
  "Unresolved reference ExtensionManager" errors in three files. Reworded;
  worth adding to the APK error checklist.
- Final run: **BUILD SUCCESSFUL in 4m 53s** — 213 backend tests green,
  full release compile + lintVital green.

## 7. Honest limits / deviations

- **Runtime behaviour is compile-verified only.** No device/emulator run
  was part of this stage: whether all 41 packages actually instantiate and
  serve pages on-device (the smoke harness proved 39 on JVM; Dilar's
  reader is its own WebView path and MangaLek's details returned HTTP 400
  from the datacenter network) needs Ahmed's on-device verdict, exactly as
  flagged in the bundle set.
- **Captcha flow for extension sources** works through the generic path
  (bridge throws `ChallengeRequiredException` with the `ext-` id;
  `verificationUrl` defaults to the source's home URL). The shared cookie
  jar applies because extension traffic runs on `MangaHttpClient`'s client.
  Per-source verification quirks beyond cookies (e.g. a token side-channel
  like ProComic's) are not handled.
- **Preferred-source radio** in Settings lists only registry-config
  sources; extension sources can be enabled/disabled, reordered and
  health-checked, and per-work pins work (they key off the source id), but
  they cannot be picked as the global preferred source from that radio
  list in this stage.
- **Health checks** for extension sources probe their home URL via the
  shared HTTP status probe, like built-ins.
- The silent startup check waits for the extension load only via the
  manager's active-version map; if the daily check fires before the first
  background load finishes, it plans over an empty installed set (count 0)
  and the next day/button press corrects it. The manual button always
  re-checks against the loaded set.
- `overrides.json` is written by the app only; a manually deleted update
  APK is ignored on read (entry filtered when the file is missing), and a
  stale override never shadows a newer bundled copy (backend activation
  rule, covered by backend tests).
