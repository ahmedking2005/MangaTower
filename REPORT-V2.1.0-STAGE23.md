# Manga Tower v2.1.0 — P0 fix + Stages 2 & 3 report

Date: 2026-12-01. Coordinator session for the approved v2.0 plan
(stages 2 + 3) with the 2026-12-01 ~14:36 device P0 folded in as the
top priority. **The GitHub Release is NOT published by this session** —
the prepared release-notes text is at the end; the parent publishes it.

## Deliverable (verified from the file)

- APK: `packaging/MangaTower-v2.1.0.apk`
- Size: **62,154,462 bytes**
- SHA-256: **`ad9060e07478b428508a86535d7dbeedc5e5182e0b7dc6c8d52d9af49bebbc0e`**
- Package `com.ahmed.mangatower`, **versionCode 14 / versionName 2.1.0**,
  minSdk 29 / targetSdk 35, **arm64-v8a only**, 41 extension packages bundled
- Signer: the fixed project keystore, cert SHA-256
  `dbca65ec12c4664bb7f5c0582bf72bbfd998c8f10c4c5af3cc66e7aa2aab8a0b`
  (installs over v2.0.0, data preserved)
- zip integrity OK; zipalign `-c 4` OK (the `-c 4096` failure after manual
  re-signing is the known accepted property of this signing routine)
- **Tests: 231/231 green** (`:backend:test`, counted from the result XMLs;
  213 at v2.0.0 + 18 new). `grep weight(0` over app+backend sources: clean.
  String keys: 437 EN / 437 AR.

## P0 — extension sources invisible on device (TOP priority)

**Symptom (Ahmed's video, v2.0.0):** the Sources tab showed only the
built-in sources; zero extension sources anywhere, while the
«مكتبة المصادر» card claimed «المصادر محدثة».

**Root cause (plain):** the app extracted the 41 bundled extension
packages to ordinary **writable** files and handed them straight to
`DexClassLoader`. The app targets SDK 35, and since Android 14 the
platform **refuses to load dex from a writable file**
(SecurityException). Every package threw at load; each failure was
swallowed into a hidden log file, so the app silently ran built-ins
only. The JVM smoke suite (50/50 green) structurally cannot catch a
platform file-permission rule. The bulk-update path (downloaded
override packages) had the same bug.

**Fix shipped:**
1. `DexFileGuard` (backend, new): `makeReadOnly` / `installStaged`
   (delete-first replace, then read-only) / `requireLoadable`
   (load-time guard). Writability is judged on the **POSIX permission
   bits**, not `File.canWrite()` — root bypasses permission checks and
   canWrite() lies on a 444 file (this bit the first implementation:
   4 guard tests failed on the root-run build VM until the check moved
   to the bits; incident recorded in APK-ERROR-CHECKLIST.md).
2. `ExtensionManager` calls `makeReadOnly` before **every** package
   load — so files v2.0.0 already extracted while writable **heal on
   the next start** — and `requireLoadable` immediately before the
   app's only `DexClassLoader` construction. Extraction uses
   `installStaged`; `ExtensionUpdateService` installs verified
   downloads through `installStaged` too.
3. **Diagnostics (mandatory):** every load now produces an
   `ExtensionLoadReport` (per-package outcome; a package yielding zero
   usable sources counts as a failure, never as loaded), persisted to
   `last-load.json` and published as a `StateFlow`. The
   «مكتبة المصادر» card's FIRST line is always the truth —
   «تم تحميل X من ٤١ مصدرًا» (or «جارٍ تحميل المصادر…» before the
   first report) — with an error-coloured «تعذّر تحميل N من الحزم»
   line when N > 0; the update state («المصادر محدثة»…) is demoted to
   a second line and can never stand alone over a shortfall. Tapping
   the card (or its «التفاصيل» button) opens a details sheet listing
   each failed package with its error class + message in plain,
   screenshot-able text. The card renders in both the Sources tab and
   Settings → المصادر.
4. **Regression guard:** `DexFileGuardTest` (9 tests) asserts the
   read-only lifecycle (fresh install, replacing a read-only
   destination, guard refusal of writable/missing files, report
   counting) and structurally scans the app sources: `DexClassLoader(`
   may exist ONLY in `ExtensionManager.kt`, which must call the guard,
   and the update service must use `installStaged`.

**What is claimed — and what is not:** the root cause is fixed in code
and guarded by tests, and the diagnostics are shipped. This report
does **NOT** claim the extensions now work on the device. **Ahmed's
device verdict is the decider:** after installing v2.1.0, the Sources
grid must show extension sources (e.g. LavaScans / Rocks / Onma) and
the card must show the true «تم تحميل X من ٤١»; if X < 41, the
details sheet now says exactly which packages failed and why.

## Stage 2 — the "alternative library" gap set: the gap is ZERO

Method: the Kotatsu project's Arabic catalogue was listed by **name +
domain only** (from its parser annotations) and used purely as a site
list. **No GPL code was copied — not a file, class, or translated
snippet**; every candidate was judged from the live site's own
behaviour. The reference clone used to read the catalogue was deleted
after the analysis; the captured facts live in
`research/v21-alt/GAP-ANALYSIS.md`. Full evidence:
`research/v21-alt/PROBE-RESULTS.md` (pass 1, 23 sites) and
`research/v21-alt/PROBE-PASS2.md` (pass 2: reader-proxy, Wayback
snapshots, DNS-over-HTTPS for the 12 sites that refuse this network).

### Comparison table (Arabic catalogue, 64 entries)

| Bucket | Count | Detail |
|---|---|---|
| Covered by our 14 built-in sources | 16 | incl. the whole Lek family (10 entries → `mangalek`), AzoraMoon → `azora`, Fl-Ares → `ares`, MangaSwat → `swat` |
| Covered by stage-1 extension packages | 12 | AriaToon, Hijala, RocksManga, StellarSaber, Lava Scans, Onma, LonerTl, MangaAiLand, XsanoManga, YokaiTeam… |
| Excluded — adult/BL (catalogue's own HENTAI type) | 10 | Hentaman, HentaiSlayer, ArabToons, … |
| Excluded — novels, not manga | 2 | TeamXNovel (manga side already built-in), NovelsTown |
| **Gap candidates probed** | **24 entries / 23 sites** | below |

### Per-candidate final verdicts — all dropped, with evidence

| Candidate | Verdict |
|---|---|
| FlixScans | English content (fails the Arabic criterion); domain now serves an ad-redirect stub |
| MangaStorm | Domain NXDOMAIN (expired after Jul 2025) |
| 4uScans | On the same ad-stub host now; chapters were never in server HTML (chain unverifiable even in archive) |
| ComicArab | **Adult/hentai by its own title** (content exclusion); DNS also dead (SERVFAIL) |
| Hadess | Ad-redirect stub, no manga content |
| GateManga | Chapter "list" is plain text with **zero chapter URLs** in the page; no reader step exists |
| Gmanga | Domain repurposed (unrelated spam page) |
| MangaPeak | Never a web reader (Android-app landing page); NXDOMAIN now |
| MangaRose | Real Madara site in archive (Oct 2025), but the domain TODAY serves only an ad-redirect stub on a shared traffic host |
| ShadowxManga | Gambling takeover (May 2024); NXDOMAIN now |
| YonaBar | Parked ("domain for sale") |
| Olaoe | Real Madara site in archive (Jul 2025), but the domain TODAY serves only the same ad-redirect stub |
| MangaAtrend / MangaFlame | Ad-click redirects |
| MangaNoon (vrnoin) | NXDOMAIN — both platform eras gone |
| MangaPro | **Not a gap** — redirects to procomic.net = built-in `procomic` |
| NoonScan | NXDOMAIN (parked Aug 2025, DNS gone) |
| PotatoManga | Parked ("Coming Soon") |
| ScarManga | Domain hijacked to a gambling site |
| UmiManga / MangaSoul | Static Wayback-recovery DEMO snapshots; deep pages are stubs |
| VexManga | Working chain but **English** scanlator (fails the Arabic criterion) |
| ManhaTok | No chapter structure (posts embed images, no chapter index); its extension copy already failed stage-1 smoke with 0 pages |

**Consequence, stated plainly:** no filler sources were invented. The
alternative set ships with the complete registration machinery — the
`library` field on source configs (default `"app"`; remote-config
safe), mode filtering, its own selector mode — and **zero sources**,
because zero candidates are Arabic + non-adult + real + reachable
today. `config/sources.json` is therefore **unchanged** in v2.1.0.
Re-check candidates for a future audit: MangaRose and Olaoe (real
Madara sites weeks ago; if their domains ever serve the sites again
they become one-line config entries, Olaoe with `mangaPath: "works"`).

## Stage 3 — source-mode selector (neutral names only)

- `SourceMode` (backend, persisted in settings; **default «الكل»** so
  nothing disappears for existing users; pre-v2.1 settings files load
  as «الكل»): «الكل» / «المكتبة الموسّعة» (extension sources) /
  «المكتبة البديلة» (the stage-2 set) / «مصادر التطبيق» (built-ins).
- The same persisted value is edited from **two entry points**: a
  glass pill row at the top of the Sources tab, and «وضع المصادر» in
  Settings → source management.
- Filtering is centralised in `AppContainer.enabledSources()`, which
  feeds the Sources tab, the unified search aggregator, the latest
  feed and the WorkScreen deep check — so tab, search and source
  chips all follow the mode. Source *management* (enable/reorder)
  stays unfiltered in every mode; `sourceById()` stays unfiltered so
  the reader, downloads and library never lose a work.
- **Library state is mode-proof:** pins, favourites and progress are
  keyed by work, not by mode, and a mode change never touches them
  (unit-tested). A work whose source sits outside the current mode
  still opens on its own base copy (never silently substituted, never
  cross-source resolved — the v1.2.1 lesson) and shows the notice
  «هذا المصدر خارج وضع المصادر الحالي — يظهر لأنه مصدر هذا العمل»
  under its source chips.
- The bulk «تحديث المصادر» flow is unchanged (extensions only).
- The forbidden-names test now also asserts all seven mode strings
  exist in BOTH locales and contain none of the forbidden names; no
  user-facing string in the app names any upstream project.

New tests: `SourceModeTest` (8: includes-matrix, filter order,
base-copy notice rule, default, pin survival across mode changes,
legacy-settings load, config `library` parsing) + the
`ForbiddenNamesTest` extension + `DexFileGuardTest` (9). All 213
previous tests stay green (231 total).

## Push status (repo ahmedking2005/MangaTower, branch main)

All v2.1.0 code pushed in 8 small batches (source only — no APK, no
`hidden/`, no `signing/`; the 41 extension binaries remain local-only
assets exactly as in stage 1, reproducible from the pushed catalog +
generator):

| Batch | Content | Commit |
|---|---|---|
| 1/8 | backend: SourceSets, SourceConfig.library, AppSettings.sourceMode, DexFileGuard, ExtensionLoadReport | `1032e922` |
| 2/8 | tests: SourceModeTest, DexFileGuardTest, ForbiddenNamesTest | `37b69468` |
| 3/8 | ExtensionManager + ExtensionUpdateService (read-only fix), AppContainer (mode filter), version 2.1.0/14 | `5b461822` |
| 4/8 | UI: mode picker, load-truth card + details sheet, outside-mode notice | `b4c80084` |
| 5/8 | strings EN+AR | `efc9c1be` |
| 6/8 | research: GAP-ANALYSIS + PROBE-RESULTS + PROBE-PASS2 | `47beeed5` |
| 7/8 | build-v210.sh + package-v210.sh | `376d399b` |
| 8/8 | this report | (this commit — repo head at delivery) |

## Prepared GitHub Release notes (parent publishes the Release)

Tag: `v2.1.0` — Title: «مانجا تاور v2.1.0» — Asset: `MangaTower-v2.1.0.apk`

```text
مانجا تاور v2.1.0 — إصلاح تحميل المصادر الإضافية + وضع المصادر

• إصلاح السبب الجذري الذي منع ظهور المصادر الإضافية على الجهاز في v2.0.0: ملفات حزم المصادر تُهيَّأ الآن بالشكل الذي يقبله أندرويد الحديث قبل تحميلها، في مسارَي التثبيت الأول والتحديث المجمع، والحزم المثبتة من الإصدار السابق تُشفى تلقائيًا عند أول تشغيل.
• بطاقة «مكتبة المصادر» تعرض الحقيقة الآن: «تم تحميل X من ٤١ مصدرًا»، والضغط عليها يفتح تفاصيل أي حزمة تعذّر تحميلها مع سبب الفشل كنص واضح.
• وضع المصادر: من أعلى تبويب «المصادر» أو من الإعدادات اختر «الكل» (الافتراضي) أو «المكتبة الموسّعة» أو «المكتبة البديلة» أو «مصادر التطبيق» — التبويب والبحث الموحد يتبعان اختيارك، والمفضلة والتقدم والدبابيس لا تتأثر بتغيير الوضع، والعمل الذي مصدره خارج الوضع الحالي يفتح على مصدره مع تنبيه واضح.
• فحص شامل لمصادر بديلة مرشحة (٢٣ موقعًا): كلها إما أُغلقت أو انتهت نطاقاتها أو تغيّر محتواها أو ليست عربية — فلم تُضف أي مصادر ميتة. التفاصيل والأدلة في تقرير الإصدار داخل المستودع.
```

## Honest limits

- **Extensions on device remain UNVERIFIED until Ahmed's verdict** —
  the fix targets the proven root cause and the diagnostics now make
  the device report its own truth, but only the device run decides.
- The alternative («alt») set is empty by evidence, not by omission;
  its mode currently shows an empty sources grid.
- Stage-2 probes ran from the build network + archives: sites that
  refuse this network were judged on their own archived pages plus
  live DNS/HTTP state; a site that returns under its domain later can
  be re-added by config (see the MangaRose/Olaoe note above).
- All stage-1 limits stand (extension runtime is JVM-smoke-verified;
  captcha for extensions uses the generic cookie-harvest path;
  extension sources are not in the global preferred-source radio list).
