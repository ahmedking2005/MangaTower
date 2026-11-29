# UI-REPORT — New Manga Reader App (UI phase)

Date: 2026-11-29 · Package: `com.ahmed.mangareader` (unchanged) · Version: 1.0.0 (versionCode 1)
Project: `~/workspace/new-manga-app/` — modules `:app` (17 Kotlin files) + `:backend` (33 Kotlin files, the previously delivered backend integrated as a Gradle module; its JVM bits — file cookie store, JSON library store, CBZ staging paths — are wired to Android `filesDir`/`cacheDir` by the app's DI container).

Toolchain (validated end-to-end by a disposable probe project first): Gradle 9.6.0 (wrapper), AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.11.01, compileSdk 37.2, targetSdk 35, **minSdk 29**, JVM 21. Builds on this VM run with `org.gradle.daemon=false`, in-process Kotlin compilation, `-Xmx1536m`, `--max-workers=2` (see checklist incidents).

---

## What was built, per page / section

### App shell (`ui/AppRoot.kt`, `ui/MainActivity.kt`)
- Glass bottom bar with **exactly 5 destinations** — Latest, Favourites, Home, History, Settings — floating, translucent, 28dp radius, accent-tinted selection. (Material's 5-item hard cap respected by design.)
- Start page comes from Settings (any page except Settings; default Latest).
- Full-screen overlays above the shell: Search, Work page, Captcha, Reader (bottom bar hidden while reading).
- Orientation policy applied at the activity level; manual language applied in `attachBaseContext` from the persisted setting (Auto = system); volume keys are intercepted in `dispatchKeyEvent` only while the reader is open and the setting is on.
- Tab pages re-read library state (progress %, history) every time an overlay closes (refresh key).

### Latest (آخر التحديثات)
- Streams the backend `LatestUpdatesFeed` flow: first source's snapshot renders immediately, later snapshots merge in. Deduped by stable workId (backend rule), no deep search until a work is opened — exactly per spec.
- Work cards show cover, title, and reading-progress % overlay whenever progress exists.

### Favourites (المفضلة)
- Favourite works only, **newest-added first** (app-level favourite timestamps layered on the backend library store). Default view = All.
- Custom user-named lists (backend `FavouriteCategory`): chip switcher (All + one chip per list), manage dialog to create / rename / delete lists. Works are assigned to lists from the Work page (checkbox dialog).

### Home (المنزل — downloads)
- Downloaded works only, newest first, grouped from download records. Header card shows downloaded size vs device storage with a graphical bar.
- Tapping a work opens its downloaded-chapter sheet: read (offline, from the CBZ) or delete per chapter.
- CBZs are produced by the backend `DownloadManager`/`CbzDownloader` (staging in app cache), then published to **Downloads/MangaReader** via MediaStore (default) or to the user's SAF folder. The folder name is the single constant `APP_DOWNLOADS_FOLDER = "MangaReader"` in `data/DownloadsRepository.kt` — one-line rename when Ahmed names the app.

### History (السجل)
- Backend `history()` order (most recently read first); each card shows the progress % overlay; subtitle-free, tap reopens the work via its stored preferred binding.

### Search overlay
- Search icon in the top bar of Latest/Favourites/Home/History opens a Google-like overlay: autofocused rounded capsule (28dp), 450ms debounce, backend `SearchAggregator` flow — first responder renders immediately, background results keep merging, preferred copy = most chapters (chapter count shown on each card). Progress % also shown here.

### Work page
- Cover, title, author, description, overall progress %.
- **Deep all-source check on open** (per spec): every enabled source is searched for the work, copies merge into the source selector, chapter counts are fetched per copy; the most-chapters copy is preferred. Bindings are persisted into the library entry so History/Favourites can reopen the work.
- Source selector: **Auto** chip + one chip per found copy (name + chapter count). A copy whose source needs a captcha (config flag or a live `ChallengeRequiredException`) shows a shield badge; tapping it opens the verification flow. Choosing a copy and tapping "Pin this source for this work" writes the backend per-work override (wins over global preference and Auto).
- Chapter list from the selected copy, synced through backend `ChapterSync` (deleted/renumbered-chapter tolerant); locked chapters show a lock and are not openable; per-chapter read state and in-chapter % are shown; per-chapter download button with live progress (downloaded = check mark).
- Favourite toggle + Add-to-list dialog in the top bar; **Continue reading** button resumes the last chapter at the saved page.

### Captcha / verification flow
- In-app WebView (JS + DOM storage on, third-party cookies on) opens the source's site; on **Done**, cookies are harvested from `CookieManager` and written into the backend's persistent cookie store (`CookieStore.saveFromWebView`) for both the visited URL and the source base URL — the scrapers and Coil (which shares the backend OkHttp client) reuse them, so verification is one-time. For ProComic, the Turnstile response token is additionally extracted from the page and handed to `ProComicSource.setTurnstileToken()`.

### Reader
- Four modes from the backend model: **RTL** (HorizontalPager, reversed layout + direction-aware tap zones), **LTR**, **Vertical page-by-page** (VerticalPager), **Webtoon** (LazyColumn, pages fitted to width, zero gaps).
- Immersive: system bars hidden (transient-by-swipe), no glass chrome over pages; centre tap toggles a minimal top bar (back, title, chapter name, page x/y, prev/next chapter).
- Volume-key paging honours the setting (UP_DOWN / LEFT_RIGHT / OFF) in all modes.
- Progress is written on every page change through the stored-chapter model + `ChapterSync.progressOf`, feeding History and the % on every card. Downloaded chapters read offline from their CBZ (extracted to cache once).

### Settings — the 9 specced sections, nothing else
1. **Reading mode** — RTL / LTR / Vertical / Webtoon radio rows.
2. **Volume keys** — Off / Up-Down / Left-Right.
3. **Orientation** — Free rotation / Fixed portrait / Fixed landscape.
4. **Appearance** — Dark/Light segmented control + 6 colour swatches (white, blue, red, green, purple, pink); white is disabled in light mode with the spec's note, and the backend `validate()` enforces the same rule. Theme colour overrides the accent everywhere.
5. **Language** — Auto (system) or manual; the 10 major languages from the backend whitelist (ar, en, fr, es, de, tr, id, pt, ru, ja) with native names; applying recreates the activity. UI strings are complete in **Arabic + English**; other languages currently fall back to English resources (setting exists and persists, per spec).
6. **Start page** — Latest / Favourites / Home / History (Settings excluded by design).
7. **Downloads & storage** — graphical bar (downloaded vs device), current folder display, SAF folder picker (persistable permission), **Move downloads** to the chosen folder, layout choice (per-work folder vs single collection).
8. **Backup** — manual export/import via SAF document picker on top of the backend's versioned `BackupFile` (the full library snapshot is embedded, so restore is lossless: settings + progress + favourites + lists); automatic backup interval (Off/Daily/Weekly/Monthly) scheduled with WorkManager.
9. **Sources** — the ONLY place sources appear in the UI: global preferred source (Auto default) + per-source on/off toggles (all on by default) + captcha badge for shielded sources.

## Spec → implementation mapping (condensed)
| Spec item | Where |
|---|---|
| Sources invisible; only in Settings §9 | No source UI anywhere else; Work-page selector is the spec'd exception |
| 5 bottom pages, never more | `GlassBottomBar` fixed list of 5 |
| Unified search, first-responder + merge + most-chapters preferred | `SearchOverlay` over backend `SearchAggregator` |
| Latest cheap, deduped, deep check on open only | `LatestScreen` + `WorkScreen` deep check |
| Favourites + named lists, All default, newest first | `FavouritesScreen`, backend categories |
| Home = CBZ downloads in Downloads/<AppFolder>, newest first, storage shown | `HomeScreen`, `DownloadsRepository` (`APP_DOWNLOADS_FOLDER`) |
| Progress % beside cover on History **and every listing page** | `WorkCard` progress overlay used by all grids incl. Search |
| Captcha → cookies persist into backend store | `CaptchaScreen` → `PersistentCookieJar.asCookieStore()` |
| Reader 4 modes, volume keys, orientation, per-page progress | `ReaderScreen`, `MainActivity`, `AppRoot` |
| White theme dark-only | UI disable + backend `AppSettings.validate()` |
| Backup manual + automatic, versioned | `BackupRepository` (backend `BackupCodec`) + `AutoBackupWorker` |

## Design tokens (iOS glass, Shaghal-style)
- Dark background pure black `#000000` with soft accent radial glows behind content; light background `#F2F2F7`.
- Accent default `#0A84FF` (iOS blue), overridden by the theme colour: white `#FFFFFF`, red `#FF453A/#FF3B30`, green `#30D158/#34C759`, purple `#BF5AF2/#5E5CE6`, pink `#FF375F/#FF2D55`.
- Glass surfaces: white at 14% alpha (dark) / 65% (light), 1dp border at 18% alpha, corner radii 24dp (cards) / 28dp (bottom bar, search capsule).
- iOS-style switches (accent track), iOS segmented control (glass track, raised selected pill), rounded search capsule, large-title tab headers. Arabic-first RTL throughout (`supportsRtl`, layout-direction-aware compose).

## APK facts
- **Final APK:** `~/workspace/new-manga-app/packaging/MangaReader-v1.0.0.apk` — **52,516,059 bytes**, file SHA-256 `18c7351be9cdc7a7678f7f479ebe165e350264a1fe9eef998d0fe8edb3120496`
- Badging (aapt): package `com.ahmed.mangareader`, versionCode 1, versionName `1.0.0`, minSdk 29, targetSdk 35, label "Manga Reader".
- **Single ABI verified in the final APK:** `lib/` contains only `arm64-v8a` (one `.so`: `libandroidx.graphics.path.so`). abiFilters arm64-only + splits disabled; nothing to strip.
- **Keystore (NEW, fixed, for this app only):** `~/workspace/new-manga-app/signing/mangareader.jks` + `passwords.properties`, both mode **600**, outside any repo (no repo exists yet). Alias `mangareader`, CN=MangaReader, RSA 2048, valid 2026-11-29 → 2056-11-21. **Cert SHA-256: `DB:CA:65:EC:12:C4:66:4B:B7:F5:C0:58:2B:F7:2B:BF:D9:98:C8:F1:0C:4C:5A:F3:CC:66:E7:AA:2A:AB:8A:0B`** — matches the signer cert printed by `apksigner verify --print-certs` on the final APK.
- Packaging (Shaghal recipe): unsigned release → `zipalign -p 4096` → manual `apksigner sign` with v1+v2+v3 requested → `apksigner verify`: **Verifies**; v3 true; v1/v2 false — expected for minSdk 29 (see checklist verification below). `zipalign -c 4`: OK. `unzip -t`: clean.
- Backend tests: **39/39 green** twice — via `verify-local.sh` (kotlinc + JUnit) and via Gradle `:backend:test` (39 run, 0 failures). App: `assembleDebug` and `assembleRelease` BUILD SUCCESSFUL.

## APK error checklist verification
Applied section by section from `~/workspace/custom-skills/github_android_apk_builds/APK-ERROR-CHECKLIST.md` + `SKILL.md`:

| Checklist item | Verified result |
|---|---|
| Packages/imports verified against real artifacts | ✅ Coil 3.6 `httpHeaders` confirmed as `coil3.network` extension via `javap` on the cached jars before use; jsoup/jspecify failure fixed by adding the real dependency |
| Bottom-nav ≤ 5 items (Miftah crash rule) | ✅ Exactly 5, fixed list |
| Gradle config (no `afterEvaluate` subproject wrapping; wrapper/AGP compatibility) | ✅ None used; wrapper raised to Gradle 9.6.0 for AGP 9.5.3 (incident appended) |
| Single-arch arm64-v8a only | ✅ abiFilters + splits off; final APK `lib/` = arm64-v8a only, verified by listing |
| Signing: NEW fixed keystore, outside repo, 600 perms, cert recorded | ✅ `signing/mangareader.jks` (600), cert SHA-256 DB:CA:65:EC…8A:0B, valid to 2056 |
| Packaging recipe: strip ABIs → zipalign -p 4096 → manual apksigner v1+v2+v3 | ✅ No extra ABIs present to strip; zipalign -p 4096 done pre-signing; apksigner invoked with v1+v2+v3 enabled |
| Post-signing alignment judged by reference behaviour + `zipalign -c 4` (not strict `-c 4096`) | ✅ `zipalign -c 4` passes on the final APK |
| v1=false not chased (minSdk ≥ 24 rule) | ✅ v1 false accepted per checklist; **v2 also false — new documented rule**: with minSdk ≥ 28 apksig emits v3 only by design (incident appended with evidence from build-tools 35 + 36) |
| Delivery identity from the APK itself (aapt/apksigner, never from filenames) | ✅ aapt badging: `com.ahmed.mangareader`, 1 / 1.0.0, minSdk 29; signer cert == keystore cert |
| Post-build work under `~/workspace`, never `/tmp` | ✅ All packaging in `~/workspace/new-manga-app/packaging/` |
| Structural integrity: `unzip -t` clean, size recorded | ✅ Clean; 52,516,059 bytes |
| Build-log reading on failure (fix the real error, not symptoms) | ✅ Every failure diagnosed from logs: AGP/Gradle version, daemon loss, PKIX CA rotation, AAR metadata compileSdk, jspecify, string-key drift |
| New incidents appended as rule + incident + date | ✅ 8 entries appended 2026-11-29 (AGP↔Gradle floor, no-daemon rule, journal lock, egress CA rotation, compileSdk 37.2, jspecify, Coil extension import, v3-only signing at minSdk ≥ 28) |
| No GitHub repo/push (name undecided) | ✅ None created; no remote operations performed |

## Honestly incomplete / stubbed
- **App name not chosen yet:** launcher label is the placeholder "Manga Reader"; downloads folder constant is `MangaReader` (one-line rename in `DownloadsRepository.kt`).
- **Languages beyond Arabic/English** fall back to English strings (only `values/` + `values-ar/` exist); the setting persists and switches the locale as specced.
- **Remote source-config URL** is still the backend's placeholder (`example.invalid`); the refresh attempt silently no-ops and the bundled `sources.json` rules. Domain rotation via remote JSON works the day Ahmed hosts a real file.
- **ProComic Turnstile token** extraction is best-effort (reads the response field from the WebView DOM); the cookie path is the primary, reliable mechanism.
- **Backend-inherited source limits** (from BACKEND-REPORT.md) surface as UI states, not workarounds: Dilar reader pages (encrypted-session, HTTP 426), ProComic page lists behind Turnstile, Swat unverifiable from datacenter egress (needs Ahmed's on-device check), MangaLek intermittently shielded (captcha flow covers it).
- **Reader** has no pinch-zoom or brightness control in v1; chapter prev/next follows the source's chapter-list order.
- **Auto-backup** writes to the app-private `backups/` folder (not a user-visible location); manual export is the user-facing path.
- Release build ships **without R8/minification** (deliberate for v1: avoids kotlinx-serialization keep-rule risk; size is acceptable).
- On-device behaviour (install on Ahmed's Infinix/XOS, live source fetching over his network) is **not yet verified** — that verdict is Ahmed's, as with his other apps.
