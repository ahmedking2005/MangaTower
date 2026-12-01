# Manga Tower v2.0.0 — Stage 1 Report (extension host)

Built 2026-12-01 on the v1.4.3 base. Stage 1 of the approved v2.0 plan:
the app is now a host for remotely-updatable extension sources
(pre-installed by default, bulk-updated from the official source
repository), alongside the 14 built-in sources. Code push: complete
(7 batches). GitHub Release v2.0.0: pending — see the Release section
at the end (needs Ahmed's browser session/2FA).

## Identity (verified from the APK file itself)

- File: `packaging/MangaTower-v2.0.0.apk` — 62,097,118 bytes
- SHA-256: `0d14ba4a7ae6c791f00f7ec4549fd18054becd05b085046a6b9fd3cf2bb9fd18`
- Package `com.ahmed.mangatower`, versionCode **13**, versionName **2.0.0**
- Signer cert SHA-256 `dbca65ec12c4664bb7f5c0582bf72bbfd998c8f10c4c5af3cc66e7aa2aab8a0b`
  (the fixed keystore — installs over v1.4.3, data preserved)
- arm64-v8a only (verified in the file's `lib/`), `unzip -t` clean,
  zipalign -c 4 clean (manual re-sign recipe property, as before)
- Tests: **213/213 green** (189 pre-existing + 24 new); `grep weight(0` clean;
  forbidden brand names absent from all UI strings (guarded by a unit test)

## Architecture of the host layer

Three new pieces, designed so every testable rule lives in `:backend`
(pure JVM) and every Android-only mechanism is a thin shell:

1. **`:extlib`** — the host's own real implementation of the
   extensions-lib **1.6** API (`eu.kanade.tachiyomi.*`), which published
   artifacts ship as stubs: model classes (SManga/SChapter with the 1.6
   `memo`, Page, MangasPage, Filter*), Source/CatalogueSource
   (suspend-only), HttpSource (MD5-based id generation, host-installed
   NetworkHelper), network helpers (GET/POST, Call.await/awaitSuccess,
   HttpException), and `ExtensionHostServices.install()` — the app's one
   wiring call. Injekt is **1.16.1** from Maven Central: the exact API
   the extension packages link against, proven by full `dexdump -d`
   disassembly of the packages (`InjektKt.getInjekt`,
   `InjektFactory.getInstance`, `api.FullTypeReference`) — not assumed.
   OkHttp is **5.4.0** app-wide (backend bumped from 4.12.0, tests
   green), coroutines 1.11.0, serialization-json 1.11.0,
   okhttp-brotli + okhttp-zstd + serialization-json-okio shipped
   because extensions link against them.
2. **`:backend` `ext` package** — the current repository index schema
   parser (the old flat index schema is obsolete; the live index has
   `signingKey` + `extensionList`), `arabicSafeEntries()` filter
   (≥1 Arabic source, SAFE only, lib 1.6 — MIXED/NSFW never enter),
   `BulkUpdatePlanner` (one batch of ALL outdated packages),
   `ExtensionActivation` (stored download overrides bundled only when
   strictly newer), `ExtensionRepo` (hardcoded official index URL +
   expected signer SHA-256 `9add655a…a75d4da2` + `isTrustedSigner`),
   and `ExtensionSourceBridge` — a `MangaSource` with id
   `ext-<repository source id>` delegating to an
   `ExtensionRuntimeHandle`, so search/feed/work-page/downloads/pins/
   entry-source primacy treat extension sources exactly like built-ins.
3. **App module `ext` package** — `ExtensionManager` (first-run asset
   extraction, activation resolution, parent-first `DexClassLoader`
   loading with NO PackageManager install, `keiyoushi.source.Generated`
   handled as Source **or** SourceFactory, Arabic sources only, matched
   to the catalog by runtime id; a broken package is logged to
   `load-errors.log` and skipped, never crashes startup),
   `DexExtensionHandle` (SManga/SChapter/Page ↔ our models;
   HttpException 401/403/429/503 → `ChallengeRequiredException`),
   `ExtensionUpdateService` (bulk update below), and the glass
   `ExtensionUpdateCard` UI. Bridges merge into AppContainer's
   `orderedSources()/enabledSources()/sourceById()/aggregator()/
   latestFeed()` after the built-ins and survive registry rebuilds.
   Extension traffic runs on MangaHttpClient's own OkHttpClient via
   `NetworkHelper.clientProvider` — the shared cookie jar and the
   real-device UA apply, so the existing WebView verification flow
   covers extension sources too. The client carries application
   interceptors named exactly `UserAgentInterceptor`,
   `CloudflareInterceptor`, `UncaughtExceptionInterceptor`
   (behaviour-neutral for built-ins: same UA as before, pass-through
   others) because extension runtime code validates the client by
   interceptor class name — a contract found by the smoke harness.

## Bundled extensions (41 packages, 41 Arabic sources, 3,599,260 asset bytes)

Every candidate (all 50 SAFE Arabic-bearing packages in the live
index) was **smoke-tested live on the JVM** through the repository's
own JVM builds of the same code (popular → details → chapters →
pages) before bundling. **Runtime source ids matched index ids
50/50**, validating the host's id generation. Full table:
`research/v2-ext/smoke/SMOKE-RESULTS.md`.

- **WORKS — 30** (full chain proven): Azora (17 pop / 342 ch / 8 pg),
  MangaSwat (100/193/19), 3asq, Team X, HizoManga, MangaTime,
  Niji Translations, LavaScans, Rocks Manga, Onma, Ariatoon,
  ComicsGate, ComicVerse, DespairManga, KawiiManga, LonerTranslations,
  MangaAiland, MangaOrigin, MangaStarz, MangaTales, MangaTik,
  Oduto, ReuoManga, Xsanomanga, Yokai, FastestManga, MangaClub,
  MangaMulti, NamiComi, YSKComics.
- **CHALLENGE-GATED — 9** (load and reach the site's own verification
  gate, HTTP 403 at the build network; `needsCaptcha=true`, they open
  through the app's existing verification flow): Alkhariqun,
  Anyone Manga, Area Manga, Detective Conan Ar, Hijala, MangaDar,
  MangaLink, MangaTek, StellarSaber.
- **DEVICE-VERDICT — 2**: Dilar (browse + 253 chapters proven; its
  reader is the extension's own WebView path, untestable on JVM —
  the built-in Dilar remains available regardless), MangaLek
  (popular proven with 25 works; details returned HTTP 400 from the
  datacenter network — `needsCaptcha=true`; on-device retest decides).
- **DROPPED — 9, with reasons**: MangaMillion (site read timeouts),
  The Library of Ohara (NPE in its popular parser), MangaCloud
  (Firestore response parse failure), Dragon Ball Multiverse
  (connection dropped at details, twice), EShadow (0 chapters),
  MangaLionz + MangaSpark (empty popular lists), Manhatok + Murim
  (0 pages). Adult/BL and MIXED/NSFW packages were excluded before
  testing by the stage's scope rule (MangaDex is MIXED — excluded).

Duplicates with built-ins (Azora, MangaSwat, 3asq, Team X, Dilar,
MangaDar, MangaTime, HizoManga, Niji, Anyone, Conan) are kept as
separate `ext-…` sources per the stage-1 plan; mode selection is
stage 3. Work-page copy resolution keys by sourceId, so no
cross-contamination (v1.2.1 lesson) is possible.

## Bulk update — how it works

- The app fetches the official index (hardcoded URL — no arbitrary
  repositories in this stage), parses it with the backend parser, and
  plans with `BulkUpdatePlanner`: **one batch containing every
  outdated package** — never per-source prompts.
- A silent check runs at startup (daily, mirroring the app-update
  pattern) and stores the count in settings; the count shows as a
  badge on the Sources bottom-tab and on the Settings sources row.
- One «تحديث المصادر» button (Settings → source management, and the
  Sources tab header) downloads the whole batch with a single overall
  progress indicator. Each downloaded package is verified **before**
  activation: signer certificate SHA-256 must match the index's
  published signing key (`ExtensionRepo.isTrustedSigner`) AND the
  archive's versionCode must equal the planned target; failures keep
  the old version and are counted/reported honestly at the end.
  Verified updates land in internal storage and override the bundled
  copies (strictly-newer rule) after a reload — no APK update from us
  is needed for source fixes again.

## User-Agent audit (added at Ahmed's instruction, 2026-12-01)

Ahmed's rule: this app deliberately does NOT spoof a desktop/Firefox
UA (the trick some other hosts use); the real-device UA + harvested
cookies must win for every verification-gated source, or the v1.4.2
verification loop returns. All 41 bundled packages were audited
(full dex string sweep + disassembly of the flagged ones):

- **No desktop/Firefox UA spoofing anywhere.** No complete desktop
  UA string exists in any bundled package: the only platform-token
  hits are a UA-classification regex fragment
  (`\((?:iPhone|iPad|iPod|Macintosh);`) and the version-extraction
  regex `Firefox/(\d+)`, both inside the shared runtime code — they
  classify/parse the UA the host supplies; they are never sent as a
  header.
- **Two packages carry a hardcoded UA template** — KawiiManga and
  MangaTek: `Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36
  (KHTML, like Gecko) Chrome/…`, a generic Android Chrome UA they
  set as request-level headers. MangaTek is verification-gated, so
  this was the one case that could have mattered.
- **Normalization is structural, at the host layer, and already in
  force** — no code change was needed: every extension request runs
  on the single shared MangaHttpClient OkHttpClient, whose
  application-level `UserAgentInterceptor` calls
  `.header("User-Agent", <real-device UA>)`, which REPLACES any
  User-Agent an extension set, on every request, after the extension
  built it. No bundled package constructs its own OkHttpClient from
  scratch (builder scans show only the shared runtime deriving the
  host client to add compression interceptors — the same code that
  validates our interceptor names), so neither the UA nor the shared
  cookie jar can be bypassed. KawiiManga's and MangaTek's requests
  therefore go out with the device UA, matching the WebView-harvested
  clearance — the UA-mismatch loop cannot recur through them.
- No UA-spoofing feature was added, per the rule.

## UI naming

No user-facing string mentions any upstream project: the surfaces are
«مكتبة المصادر», «تحديث المصادر», «مصادر إضافية» (guarded by
`ForbiddenNamesTest` over both strings.xml files).

## Push status — DONE (7 batches, all confirmed)

Pushed to github.com/ahmedking2005/MangaTower on top of v1.4.3's
head `bd545a7d`; final head `cfac870a`:

1. `5bdc7ca0` — gradle wiring, backend ext host logic, host interceptors
2. `7085d421` — :extlib host implementation of the extension API
3. `33b77460` — backend ext tests, app extension runtime + update service
4. `d9b3308b` — UI wiring (AppRoot, Settings, Sources), extensions catalog
5. `f315472e` — neutral UI strings (ar/en)
6. `416f8460` — this report, build/package scripts, stage research reports
7. `cfac870a` — repo research + smoke results

The 41 bundled extension **binary** packages (3.6 MB in
`app/src/main/assets/extensions/`) cannot travel through the
connector's text snapshot channel and remain local-only for now —
the catalog (`catalog.json`) and the generator script
(`research/v2-ext/gen_catalog.py`) are pushed, so the asset set is
fully reproducible; a git-capable push can add the binaries later.
No `hidden/`, `signing/` or `packaging/` content is ever pushed.

## GitHub Release v2.0.0 — PENDING (the only open item)

Ahmed asked for the Release with the signed APK attached. It cannot
be published from this agent: the GitHub connector exposes only
read-only release tools (no create/upload), and the 62,097,118-byte
APK cannot pass its text snapshot channel. Publishing therefore
needs Ahmed's own logged-in browser session — the same route as
v1.3.2's Release — and will likely stop at his GitHub 2FA step,
which only he can complete. When it is published, verify the asset:
file `MangaTower-v2.0.0.apk`, size **62,097,118 bytes**, SHA-256
`0d14ba4a7ae6c791f00f7ec4549fd18054becd05b085046a6b9fd3cf2bb9fd18`
(the landing site reads the latest Release live, so it picks v2.0.0
up automatically once published). Everything else in this stage —
build, signing, identity verification, code push — is complete.

## Honest limits

- Extension **runtime is compile-verified + JVM-smoke-verified, not
  device-verified**: DexClassLoader loading, the interceptor-name
  contract and Injekt resolution were all proven against the real
  packages on the JVM; the on-device run is Ahmed's verdict, as with
  every previous stage.
- `JavaScriptEngine.evaluate` has no engine behind it in stage 1
  (host hook exists); an extension call that needs JS fails that call
  only. None of the 41 bundled packages needed it in smoke testing.
- Extension sources are not offered in the global preferred-source
  radio list (per-work pins, enable/reorder, health checks and
  entry-source primacy all work); stage 3's mode selection is the
  planned home for that.
- Captcha for extension sources uses the generic cookie-harvest path;
  there is no per-extension token side-channel (ProComic's built-in
  keeps its own).
- MIXED-content packages (e.g. MangaDex) stay out until a policy
  decision is made; NSFW is out of scope permanently for this app.
