# Keiyoushi Extension Repo — Research for MangaTower v2.0 Stage 1

Fetched: 2026-12-01 (Africa/Cairo). All values below are quoted from files actually fetched in this session — no guesses. Raw artifacts are in this folder: `index.json`, `index.min.json`, `index.pb`, `arabic_entries.json`, `apk_summary.json`, `apk_manifests.json`, `apks/` (50 APKs), `extensions-lib-src/` (shallow clone, checked out at the pinned commit), `repo-files/libs.versions.toml`, `download_list.txt`, `dump_apks.py`.

> ⚠️ **Format warning — the task's assumed schema is obsolete.** The old flat index (`[{name, pkg, apk, lang, code, version, nsfw, sources:[{name, lang, id, baseUrl}]}]`, APKs at `repo/apk/<file>`) no longer exists for the main list. It survives **only** in `index.min.json`, which now contains just **2 placeholder entries** ("Outdated App" / "Update to Mihon 0.20.1+", both `code: 1, nsfw: 0`). Everything below is the **current** schema. Any Stage-1 code written against the old schema will fail.

---

## 1. The repo index (`index.json`)

- URL fetched: `https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json` — note `repo` is a **branch name** of `github.com/keiyoushi/extensions`, not a directory.
- HTTP 200, **1,786,900 bytes**, SHA-256 `ce62e73b91578d9cb19c74dddb9181c2fbc1ebaeece7ccd2ce9a4b5232d1ad07`. Saved as `index.json` in this folder.
- Top-level structure (new, v2-style):

```json
{
  "name": "Keiyoushi",
  "badgeLabel": "KEI",
  "signingKey": "9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2",
  "contact": { "website": "https://keiyoushi.github.io", "discord": "https://discord.gg/3FbCpdKbdY" },
  "iconUrl": "https://keiyoushi.github.io/android-chrome-192x192.png",
  "extensionList": { "extensions": [ … ] }
}
```

- **Total entries: 1,725** extensions.
- Per-entry fields (renamed vs. old schema): `name`, `packageName` (was `pkg`), `resources: {apkUrl, iconUrl, jarUrl}` (was `apk`), `extensionLib: "1.6"`, `versionCode: "106001"` (**string**, was int `code`), `versionName: "1.6.1"`, `contentWarning: "CONTENT_WARNING_SAFE" | "CONTENT_WARNING_MIXED" | "CONTENT_WARNING_NSFW"` (**replaces the `nsfw: 0/1` flag**), `sources: [{id (string), name, language (was `lang`), homeUrl (was `baseUrl`), mirrorUrls?}]`.
- There is also a protobuf index: `repo.json` at the same branch root points to `"index_v2": "https://github.com/keiyoushi/extensions/raw/repo/index.pb"` and repeats the signing key as `meta.signingKeyFingerprint`. `index.pb` (126 KB, gzip, 868,911 B decompressed) was also saved locally. Mihon ≥0.20.1 uses the `.pb`; the JSON is still published and is the easier Stage-1 target.

### Arabic entries

Counting entries that have at least one source with `language == "ar"`:

| Cut | Count |
|---|---|
| Entries with ≥1 `ar` source | **86** (87 `ar` sources total — one entry has 2) |
| Dedicated Arabic packages `eu.kanade.tachiyomi.extension.ar.*` | **62** |
| — of those: `CONTENT_WARNING_SAFE` | **42** |
| — of those: `CONTENT_WARNING_MIXED` | **5** (duskoryvile, mangaar, mangatuk, peachbl, procomic) |
| — of those: `CONTENT_WARNING_NSFW` | **15** |
| Multi-language `all.*` packages also exposing an `ar` source | **23** (8 SAFE / 8 MIXED / 7 NSFW) |
| Other (en.mangadotnet, 100+ languages incl. `ar`) | **1** (MIXED) |

Full per-entry data (name, pkg, apk/jar URLs, versionName/versionCode, contentWarning, all sources with name/lang/id/homeUrl) for all 86 is saved machine-readably in **`arabic_entries.json`**; Appendix A/B below tabulate them.

Note the mapping for the old `nsfw` flag: `CONTENT_WARNING_NSFW` ⇔ old `nsfw=1`. `CONTENT_WARNING_MIXED` has **no old equivalent** — it means the source mixes safe and adult titles. Treat MIXED as "not proven safe", not as safe.

### APK download URL pattern (current — replaces `repo/apk/<file>`)

There is **no** `repo/apk/<file>` path anymore. Each entry carries absolute URLs in `resources`:

```
apkUrl: https://github.com/keiyoushi/extensions/releases/download/<release-tag>/tachiyomi-<lang>.<shortname>-v<versionName>.apk
jarUrl: https://github.com/keiyoushi/extensions/releases/download/<release-tag>/tachiyomi-<lang>.<shortname>-v<versionName>.jar
iconUrl: https://cdn.jsdelivr.net/gh/keiyoushi/extensions-source@main/src/<lang>/<shortname>/res/mipmap-xhdpi/ic_launcher.png
```

Observed release tags in the Arabic set: `b4f9106-0`, `0793b1b`, `c5803ad`, `5244cf4` (they are build batches, not per-extension versions — always take the URL from the index, never construct it). Example (Mangalek): `https://github.com/keiyoushi/extensions/releases/download/0793b1b/tachiyomi-ar.mangalek-v1.6.76.apk`.

**The `jarUrl` is strategically important for Stage 1:** every extension is also published as a plain JAR (same dex/classes, no APK packaging). A host that loads code itself can fetch the JAR instead of installing an APK — worth evaluating before committing to an APK-install architecture.

### Version comparison

- Compare the index entry's **`versionCode`** (string in JSON, e.g. `"106076"` for Mangalek 1.6.76; parse to int/long before comparing). It encodes lib+version: `1 06 076` = extensionLib 1.6, extension version 76. The installed APK's `versionCode` from `aapt dump badging` matches it exactly (verified on all 50 downloads).
- An update exists iff `index.versionCode > installed.versionCode` **for the same `packageName`**. Do not compare `versionName` strings.
- Also gate on `extensionLib`: only install/load entries whose `extensionLib` the host implements (currently `"1.6"` for every Arabic entry — all 86 are 1.6, no exceptions found).
- Trust check: verify the APK signer against the index's `signingKey`. Verified with `apksigner` (JDK 21 at `/home/hatch/build-tools-env/jdk21`) on samples (mangalek, azora): signer DN `CN=AntsyLich, O=WorkshopOfAntsyLich`, cert SHA-256 `9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2` — **exactly the `signingKey` in index.json**. ✅

---

## 2. extensions-lib — version, publication, API

### Which version the current extensions target

- Every one of the 1,725 index entries inspected for Arabic (86/86) declares `extensionLib: "1.6"`, and every downloaded APK's manifest carries `tachiyomix.extensionLib = 1.6` (float `0x3fcccccd`).
- Source repo has moved: extension **sources** now live in **`github.com/keiyoushi/extensions-source`** (the old `keiyoushi/extensions` repo is now only the published repo/index — its `gradle/libs.versions.toml` returns 404).
- In `extensions-source/gradle/libs.versions.toml` (saved to `repo-files/libs.versions.toml`):

```toml
tachiyomi-lib-v16 = { module = "com.github.keiyoushi:extensions-lib", version = "42255ee5fa" }
```

- Sample extension declaration (`src/ar/mangalek/build.gradle.kts`, current `main` of extensions-source): `libVersion = "1.6"`, `contentWarning = ContentWarning.SAFE`, `theme = "madara"`. (Its DSL `versionCode = 14` does not map 1:1 onto the index's composite `versionCode` — the built Mangalek in the index is versionName 1.6.76 / versionCode 106076 — so treat the index values as authoritative for updates.)
- Build environment from `extensions-source/gradle/kei.versions.toml`: minSdk 26, compileSdk 37, targetSdk 37, Java 11; Kotlin 2.4.10, AGP 9.5.3, OkHttp 5.4.0 (from libs.versions.toml).

### Where extensions-lib is published

- **Current home: `github.com/keiyoushi/extensions-lib`** (a fork of `tachiyomiorg/extensions-lib`; README inside still brands it "TachiyomiX / tachiyomix", which is why manifest keys say `tachiyomix.*`).
- Maven coordinates (from `library/build.gradle.kts` `mavenPublishing { coordinates("com.github.keiyoushi", "extensions-lib", "1.6") }`): **`com.github.keiyoushi:extensions-lib:1.6`**, served via **JitPack** (`https://www.jitpack.io` / `https://jitpack.io`). JitPack resolves the version string `42255ee5fa` used by extensions-source to commit `42255ee5fa96d9425697b7c143587483207308d1` ("Merge pull request #2 from keiyoushi/1.6").
- It is **stubs only**: every method body is `throw Exception("Stub!")`. The host app must provide the real implementations (same FQCNs) at runtime — exactly the Mihon model. Usage is `compileOnly` per its README.
- Old coordinates `app.mihon` / `tachiyomiorg` are **not** what current Keiyoushi extensions are built against; do not use them for v2.0.

### Vendoring feasibility

**Yes — trivially.** Cloned shallowly to `extensions-lib-src/` in this folder and checked out at the pinned commit `42255ee5fa96d9425697b7c143587483207308d1`. The whole library is **one Gradle module** (`:library`, `settings.gradle.kts` includes only it), 33 source files, namespace `eu.kanade.tachiyomi.extensions`, minSdk 26, compileSdk 37, Apache-2.0. It can be copied in as a Gradle module, or consumed from JitPack as above. (Note: for MangaTower the lib is a *compile-time stub* — the real work is implementing these classes in the host, not vendoring the stubs.)

### Dependencies (of the stub library itself, `library/build.gradle.kts`)

```kotlin
implementation(libs.okhttp)                      // com.squareup.okhttp3:okhttp 5.4.0
implementation(libs.injekt)                      // com.github.mihonapp:injekt 91edab2317 (its own libs.versions.toml)
implementation(libs.kotlinx.serialization.json)  // org.jetbrains.kotlinx:kotlinx-serialization-json 1.11.0
```

**No RxJava anywhere** (grep for `rxjava|Observable|io.reactivex` over the whole clone: zero hits). The 1.6 API is **coroutines/suspend-only**.

Host-app requirements stated in the lib's README for 1.6 (host must ship these or newer): Kotlin stdlib 2.4.0, kotlinx-coroutines-core 1.10.2, kotlinx-serialization-json / -json-okio / -protobuf 1.7.3, OkHttp + brotli + zstd 5.4.0, jsoup 1.22.2, Injekt `com.github.mihonapp:injekt` 1.0.0. (Extensions-source itself builds extensions against a slightly different injekt — `com.github.null2264.injekt:injekt-core:4135455a2a` — plus coroutines 1.11.0 and serialization 1.11.0; the ABI surface that matters is the stub API below.)

### Full public API inventory (from `library/api/library.api`, 421 lines, at commit 42255ee)

`eu.kanade.tachiyomi`:
- `AppInfo` (object: `versionCode: Int`, `versionName: String`)

`eu.kanade.tachiyomi.network`:
- `NetworkHelper(context)` — property `client: OkHttpClient` (only; `cloudflareClient` removed/deprecated away)
- `HttpException(code: Int) : IllegalStateException`
- `JavaScriptEngine(context)` — `suspend evaluate(script: String): Any?` *(new runtime surface — extensions can require a JS engine)*
- `OkHttpExtensionsKt` — `suspend Call.await(): Response`, `suspend Call.awaitSuccess(): Response`
- `RequestsKt` — `GET(url/ HttpUrl, headers, cacheControl)`, `POST(url, headers, body, cacheControl)`

`eu.kanade.tachiyomi.source`:
- `Source` (interface): `id: Long`, `name: String`, `supportsLatest: Boolean`, `getFilterList(): FilterList`, and the **new suspend API (since 1.6)**: `suspend getPopularManga(page): MangasPage`, `suspend getLatestUpdates(page): MangasPage`, `suspend getSearchManga(page, query, filters): MangasPage`, `suspend getMangaUpdate(manga, chapters, fetchDetails, fetchChapters): SMangaUpdate`, `suspend getPageList(chapter): List<Page>`
- `CatalogueSource : Source`: `lang: String`, `supportsRelatedMangas`, `disableRelatedMangas`, `disableRelatedMangasBySearch`, `suspend fetchRelatedMangaList(manga)` (the old `fetchPopularManga/fetchLatestUpdates/fetchSearchManga` are **deprecated/removed from the stub surface** in favour of the `Source.get*` suspend functions — see CHANGELOG in the clone)
- `ConfigurableSource`: `setupPreferenceScreen(PreferenceScreen)`
- `SourceFactory`: `createSources(): List<Source>`
- `UnmeteredSource` (marker interface)

`eu.kanade.tachiyomi.source.model`:
- `SManga` (interface + `create()` companion; status constants UNKNOWN 0, ONGOING 1, COMPLETED 2, LICENSED 3, PUBLISHING_FINISHED 4, CANCELLED 5, ON_HIATUS 6): `url, title, artist, author, description, genre, status: Int, thumbnail_url, initialized: Boolean, update_strategy: UpdateStrategy, memo: JsonObject` (**new in 1.6**)
- `SChapter` (interface + `create()`): `url, name, date_upload: Long, chapter_number: Float, scanlator, memo: JsonObject` (new)
- `SMangaUpdate(manga: SManga, chapters: List<SChapter>)` (new combined details+chapters result)
- `MangasPage(mangas: List<SManga>, hasNextPage: Boolean)`
- `Page(index: Int, url: String, imageUrl: String?, uri: Uri?)`
- `UpdateStrategy` enum: `ALWAYS_UPDATE, ONLY_FETCH_ONCE`
- `FilterList(list)` and `Filter` hierarchy: `Filter.Header, Separator, CheckBox, Text, Select<T>, TriState (STATE_IGNORE/INCLUDE/EXCLUDE), Sort (Selection(index, ascending)), Group<T>`

`eu.kanade.tachiyomi.source.online`:
- `HttpSource : CatalogueSource` (abstract): `baseUrl`, `versionId: Int`, `id` (MD5-derived), `headers: Headers`, `client: OkHttpClient`, `network: NetworkHelper`, `getHomeUrl()`, `suspend getImageUrl(page): String`, `imageRequest(page)`, `headersBuilder()`, `getMangaUrl(manga)`, `getChapterUrl(chapter)`, `SManga/SChapter.setUrlWithoutDomain(url)`. **`ParsedHttpSource` no longer exists** in 1.6 (removed; grep confirms zero references).

Stub-only Android/androidx classes the host must also satisfy: `android.content.Context` (empty stub) and `androidx.preference.*`: `Preference, TwoStatePreference, CheckBoxPreference, SwitchPreferenceCompat, DialogPreference, EditTextPreference (+OnBindEditTextListener), ListPreference, MultiSelectListPreference, PreferenceScreen`.

---

## 3. Downloaded APKs & manifest findings

**Download rule applied:** dedicated `ar.*` packages with `contentWarning == SAFE` (42) **plus** SAFE multi-language `all.*` packages that expose an `ar` source (8) = **50 APKs, 4.3 MB total**, in `apks/`. Skipped: all 15 NSFW dedicated + all 7 NSFW multi; all MIXED (flagged, not downloaded — see §4); every package on the task's explicit exclusion list (all of them are in fact NSFW or, for peachbl, MIXED/BL).

Download source: the `resources.apkUrl` GitHub-Releases URLs from the index (list preserved in `download_list.txt`). Tool: `aapt` from `/home/hatch/build-tools-env/sdk/build-tools/36.0.0/aapt` (`dump badging` + `dump xmltree AndroidManifest.xml`); full raw dumps in `apk_manifests.json`, parsed summary in `apk_summary.json`, table in Appendix C.

**Uniform manifest findings (50/50 identical on these keys):**

| Meta-data / feature | Value in every downloaded APK |
|---|---|
| `tachiyomi.extension.class` | **`keiyoushi.source.Generated`** — the same generated entry class for every extension; there is no per-extension class name anymore |
| `tachiyomix.name` | Display name, e.g. `"Mangalek"` |
| `tachiyomi.extension.nsfw` | `0x0` (int 0) |
| `tachiyomix.contentWarning` | `0x0` (int 0 = SAFE; enum ordinal — NSFW/MIXED APKs were not downloaded to confirm 1/2) |
| `tachiyomix.extensionLib` | float `0x3fcccccd` = **1.6** |
| `<uses-feature>` | `android:name="tachiyomi.extension"` (the host-discovery feature flag) |
| SDK levels (badging) | minSdk 26, targetSdk 37, compileSdk 37 |
| Package / versionCode / versionName (badging) | Exactly match the index entry for that package |

Other: 37/50 also declare activity `keiyoushi.source.UrlActivity` (VIEW/BROWSABLE deep links to the source site). APK internal layout is minimal — single `classes.dex` (~100 KB for Mangalek), launcher icon resources, some `assets/i18n/messages_*.properties`; no native libs seen in the sampled APK. Signer matches the index `signingKey` (see §1).

**Loader implication:** host-side discovery = query packages with the `tachiyomi.extension` feature / read the meta-data above, then instantiate **`keiyoushi.source.Generated`** (it implements `SourceFactory`) via the extension's class loader. Do not hard-code per-extension class names from old Tachiyomi documentation.

---

## 4. Candidate verdicts (summary; full tables in Appendices A–C)

- **CANDIDATE (42):** all dedicated `ar.*`, `CONTENT_WARNING_SAFE` — downloaded & verified. This is the Stage-1 pool. Includes MangaTower-relevant known sources: **Mangalek** (مانجا ليك, id 918460697583900080), **MangaSwat** (7657007209499352344), **Azora** (2482399499047903203), **3asq** (1073624495230267708), **Team X** (4110737012647435874), **Dilar** (7634600808243438399) — Dilar is SAFE in the index, so it was downloaded; its known reader/verification issues are a runtime matter, not an index flag.
- **SECONDARY CANDIDATE (8):** SAFE `all.*` multi-language packages with an `ar` source (Dragon Ball Multiverse, Fastest Manga, Manga Club, Manga Million, Manga Multi, NamiComi, The Library of Ohara, YSK Comics) — downloaded; lower priority, their `ar` catalogues are typically thinner/machine-sourced. **MangaDex is NOT in this set** — it is `CONTENT_WARNING_MIXED` (see below).
- **FLAG — not downloaded, needs a human content decision (13):** all MIXED entries: dedicated `ar.duskoryvile, ar.mangaar, ar.mangatuk, ar.procomic` (+ `ar.peachbl`, also DROP — BL, on the exclusion list) and multi `all.comicomoe, all.globalcomix, all.kagane, all.mangaball, all.mangadex, all.manhuarm, all.saymanhwa, all.xcomic, en.mangadotnet`. MIXED means the catalogue mixes safe and adult titles; **MangaDex (all.mangadex, ar source id in arabic_entries.json) is the painful one** — flagging it means Stage 1 either accepts MIXED-with-host-side-rating-filtering or launches without MangaDex. That is a product decision, not a research finding.
- **DROP (22):** all NSFW entries — dedicated: arabhentai ("Manga Bab"), arabmanhwa, arabshentai, arabtaku, arabtoons, arbxcomix, arhentai, empirewebtoon, goonscans, hentailek, hentaislayer, mangahub, paradisebl, yonabar, yurimoonsub; multi: akuma, hentai3 (3Hentai), hentaihand, myreadingmanga, nhentaicom, toonspace, yaoime. Every package on the task's explicit exclusion list is covered by this DROP set (peachbl via FLAG/DROP above); `mangaxhentai` from the task list does not exist as a separate current package — the current equivalent is `ar.mangahub` (NSFW, dropped).

## 5. Blockers & risks for Stage 1

1. **Schema break (biggest blocker):** index format, field names, APK URL pattern, entry-class name, and the `Source` API have all changed vs. the old Tachiyomi-era assumptions in the task brief. Stage 1 must be written against this report's schema, not old docs.
2. **Suspend-only 1.6 API:** the host must implement the *stub* classes with real behaviour, including the new `getMangaUpdate` combined call, `SManga/SChapter.memo: JsonObject`, `JavaScriptEngine`, and `NetworkHelper.client` with Cloudflare handling (the lib's changelog says `client` "should support cloudflare bypass by default"). Old RxJava-era host code is not reusable.
3. **MIXED policy decision needed** (see §4) — blocks MangaDex and 12 others.
4. **No per-extension entry class:** loading depends on the generated `keiyoushi.source.Generated` + the Keiyoushi runtime/contract modules referenced in extensions-source (`com.github.keiyoushi.runtime:contract:v1`, `api-webviewpatch`) — some extensions may call runtime modules (e.g. WebView patch); a bare stub host may load a source but fail on those calls. Needs a spike with one simple (e.g. Madara-theme) and one complex extension.
5. **targetSdk 37 / compileSdk 37** on the extension APKs vs. MangaTower's current SDK levels — relevant only if Stage 1 installs APKs as packages; irrelevant if loading JAR/dex in-process. The JAR route (`jarUrl` per entry) avoids package-install, signer, and targetSdk issues entirely and should be evaluated first.
6. **No Java on PATH by default** in this VM: `apksigner` needs `JAVA_HOME=/home/hatch/build-tools-env/jdk21` (worked). Not an app blocker, a tooling note.
7. Nothing here verifies that any source's *website* is currently reachable/parseable — index presence ≠ working source. A Stage-1 smoke test per candidate is still required.

---
## Appendix A — Dedicated Arabic packages (`eu.kanade.tachiyomi.extension.ar.*`): 62 entries

| # | Name | pkg (short) | versionName / versionCode | contentWarning (=nsfw) | Source (name / lang / id) | homeUrl | Verdict |
|---|---|---|---|---|---|---|---|
| 1 | Alkhariqun | `eu.kanade.tachiyomi.extension.ar.alkhariqun` | 1.6.0 / 106000 | SAFE | Alkhariqun / ar / 7404661068058856786 | https://skrolls.alkhariqun.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 2 | Anyone Manga | `eu.kanade.tachiyomi.extension.ar.anyonemanga` | 1.6.63 / 106063 | SAFE | Anyone Manga / ar / 2056490261402651047 | https://anyonemanga.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 3 | Manga Bab | `eu.kanade.tachiyomi.extension.ar.arabhentai` | 1.6.3 / 106003 | NSFW | مانجا باب / ar / 6899943547168982381 | https://mangabab.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 4 | ArabManhwa | `eu.kanade.tachiyomi.extension.ar.arabmanhwa` | 1.6.58 / 106058 | NSFW | ArabManhwa / ar / 5823096631874106406 | https://arabmanhwa.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 5 | Arabs Hentai | `eu.kanade.tachiyomi.extension.ar.arabshentai` | 1.6.2 / 106002 | NSFW | هنتاي العرب / ar / 3472625749271868375 | https://arabshentai.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 6 | Arabtaku | `eu.kanade.tachiyomi.extension.ar.arabtaku` | 1.6.2 / 106002 | NSFW | Arabtaku / ar / 9180348693074415031 | https://arabtaku.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 7 | Arab Toons | `eu.kanade.tachiyomi.extension.ar.arabtoons` | 1.6.58 / 106058 | NSFW | عرب تونز / ar / 2424761902286195560 | https://arabtoons.net | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 8 | ArbxComix | `eu.kanade.tachiyomi.extension.ar.arbxcomix` | 1.6.62 / 106062 | NSFW | ArbxComix / ar / 6405758918736185117 | https://arbxcomix.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 9 | Area Manga | `eu.kanade.tachiyomi.extension.ar.areamanga` | 1.6.5 / 106005 | SAFE | أريا مانجا / ar / 8112280317896333809 | https://ar.kenmanga.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 10 | AR Hentai | `eu.kanade.tachiyomi.extension.ar.arhentai` | 1.6.62 / 106062 | NSFW | آر هنتاي / ar / 7652862112029693411 | https://arhentai.net | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 11 | AriaToon | `eu.kanade.tachiyomi.extension.ar.ariatoon` | 1.6.2 / 106002 | SAFE | AriaToon / ar / 8156789703798131884 | https://ariatoon.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 12 | Azora | `eu.kanade.tachiyomi.extension.ar.azora` | 1.6.75 / 106075 | SAFE | Azora / ar / 2482399499047903203 | https://azorafly.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 13 | ComicsGate | `eu.kanade.tachiyomi.extension.ar.comicsgate` | 1.6.1 / 106001 | SAFE | ComicsGate / ar / 8305275160230214656 | https://www.comicsgate.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 14 | Comic Verse | `eu.kanade.tachiyomi.extension.ar.comicverse` | 1.6.23 / 106023 | SAFE | Comic Verse / ar / 7487319247633385575 | https://arcomixverse.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 15 | Despair Manga | `eu.kanade.tachiyomi.extension.ar.despairmanga` | 1.6.3 / 106003 | SAFE | Despair Manga / ar / 886527590434722171 | https://despair-world.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 16 | Detective Conan Ar | `eu.kanade.tachiyomi.extension.ar.detectiveconanar` | 1.6.65 / 106065 | SAFE | شبكة كونان العربية / ar / 5702082694566979718 | https://manga.detectiveconanar.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 17 | Dilar | `eu.kanade.tachiyomi.extension.ar.dilar` | 1.6.23 / 106023 | SAFE | Dilar / ar / 7634600808243438399 | https://dilar.tube | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 18 | Duskoryvile | `eu.kanade.tachiyomi.extension.ar.duskoryvile` | 1.6.2 / 106002 | MIXED | Duskoryvile / ar / 4544396460505163576 | https://duskoryvile.com | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| 19 | Empire Webtoon | `eu.kanade.tachiyomi.extension.ar.empirewebtoon` | 1.6.68 / 106068 | NSFW | Empire Webtoon / ar / 2655166136445570124 | https://webtoonempire-bl.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 20 | EShadow | `eu.kanade.tachiyomi.extension.ar.eshadow` | 1.6.2 / 106002 | SAFE | EShadow / ar / 8617573161604126293 | https://eshadow.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 21 | Goon Scans | `eu.kanade.tachiyomi.extension.ar.goonscans` | 1.6.4 / 106004 | NSFW | Goon Scans / ar / 2899371341317171497 | https://goonscans.org | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 22 | Hentai Lek | `eu.kanade.tachiyomi.extension.ar.hentailek` | 1.6.3 / 106003 | NSFW | هنتاي ليك / ar / 1258840903039841012 | https://hentailek.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 23 | Hentai Slayer | `eu.kanade.tachiyomi.extension.ar.hentaislayer` | 1.6.1 / 106001 | NSFW | هنتاي سلاير / ar / 1383489648660567366 | https://hentaislayer.net | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 24 | Hijala | `eu.kanade.tachiyomi.extension.ar.hijala` | 1.6.6 / 106006 | SAFE | Hijala / ar / 917436262447415426 | https://hijala.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 25 | HizoManga | `eu.kanade.tachiyomi.extension.ar.hizomanga` | 1.6.63 / 106063 | SAFE | Hizo Manga / ar / 4177563748162518441 | https://hizomanga.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 26 | Kawii Manga | `eu.kanade.tachiyomi.extension.ar.kawiimanga` | 1.6.5 / 106005 | SAFE | Kawii Manga / ar / 5037404094705788694 | https://kawaiimanga.org | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 27 | Lava Scans | `eu.kanade.tachiyomi.extension.ar.lavascans` | 1.6.3 / 106003 | SAFE | Lava Scans / ar / 3209001028102012989 | https://lavascans.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 28 | Loner Translations | `eu.kanade.tachiyomi.extension.ar.lonertranslations` | 1.6.19 / 106019 | SAFE | Loner Translations / ar / 323105186892383931 | https://loner-tl.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 29 | 3asq | `eu.kanade.tachiyomi.extension.ar.manga3asq` | 1.6.67 / 106067 | SAFE | مانجا العاشق / ar / 1073624495230267708 | https://3asq.online | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 30 | Manga Ai Land | `eu.kanade.tachiyomi.extension.ar.mangaailand` | 1.6.19 / 106019 | SAFE | Manga Ai Land / ar / 7109397520501699498 | https://manga-ai-land.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 31 | MangaAR | `eu.kanade.tachiyomi.extension.ar.mangaar` | 1.6.2 / 106002 | MIXED | مانغا عربي / ar / 262751737011215494 | https://mangaar.com | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| 32 | MangaCloud | `eu.kanade.tachiyomi.extension.ar.mangacloud` | 1.6.3 / 106003 | SAFE | MangaCloud / ar / 1630897072449336068 | https://mangacloud.online | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 33 | MangaDar | `eu.kanade.tachiyomi.extension.ar.mangadar` | 1.6.3 / 106003 | SAFE | MangaDar / ar / 3975276517041363504 | https://mangadar.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 34 | MangaHub | `eu.kanade.tachiyomi.extension.ar.mangahub` | 1.6.62 / 106062 | NSFW | MangaHub / ar / 1214953877894211809 | https://mangaxhentai.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 35 | Mangalek | `eu.kanade.tachiyomi.extension.ar.mangalek` | 1.6.76 / 106076 | SAFE | مانجا ليك / ar / 918460697583900080 | https://mangalik.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 36 | Mangalink | `eu.kanade.tachiyomi.extension.ar.mangalink` | 1.6.67 / 106067 | SAFE | مانجا لينك / ar / 3568795724496898351 | https://link-manga.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 37 | MangaLionz | `eu.kanade.tachiyomi.extension.ar.mangalionz` | 1.6.67 / 106067 | SAFE | MangaLionz / ar / 2589550143244611118 | https://manga-lionz.org | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 38 | Manga Origin | `eu.kanade.tachiyomi.extension.ar.mangaorigin` | 1.6.1 / 106001 | SAFE | Manga Origin / ar / 4359631801518093704 | https://teammangaorigin.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 39 | MangaSpark | `eu.kanade.tachiyomi.extension.ar.mangaspark` | 1.6.70 / 106070 | SAFE | MangaSpark / ar / 2436176998646301840 | https://sparkmanga.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 40 | Manga Starz | `eu.kanade.tachiyomi.extension.ar.mangastarz` | 1.6.73 / 106073 | SAFE | Manga Starz / ar / 6058166507489091982 | https://starzmanga.net | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 41 | MangaSwat | `eu.kanade.tachiyomi.extension.ar.mangaswat` | 1.6.65 / 106065 | SAFE | MangaSwat / ar / 7657007209499352344 | https://meshmanga.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 42 | Manga Tales | `eu.kanade.tachiyomi.extension.ar.mangatales` | 1.6.6 / 106006 | SAFE | Manga Tales / ar / 5218550345649535189 | https://www.mangatales.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 43 | MangaTek | `eu.kanade.tachiyomi.extension.ar.mangatek` | 1.6.14 / 106014 | SAFE | MangaTek / ar / 1011491016492324749 | https://mangatek.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 44 | MangaTik | `eu.kanade.tachiyomi.extension.ar.mangatik` | 1.6.2 / 106002 | SAFE | MangaTik / ar / 7080835850401649994 | https://mangatik.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 45 | MangaTime | `eu.kanade.tachiyomi.extension.ar.mangatime` | 1.6.3 / 106003 | SAFE | MangaTime / ar / 215553151312092548 | https://mangatime.org | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 46 | MangaTuk | `eu.kanade.tachiyomi.extension.ar.mangatuk` | 1.6.1 / 106001 | MIXED | MangaTuk / ar / 6924751245735287034 | https://mangatuk.com | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| 47 | Manhatok | `eu.kanade.tachiyomi.extension.ar.manhatok` | 1.6.20 / 106020 | SAFE | Manhatok / ar / 743599002989616408 | https://manhatok.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 48 | Murim | `eu.kanade.tachiyomi.extension.ar.murim` | 1.6.21 / 106021 | SAFE | Murim / ar / 4966914277555229831 | https://murim-manga.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 49 | Niji Translations | `eu.kanade.tachiyomi.extension.ar.nijitranslations` | 1.6.62 / 106062 | SAFE | Niji Translations / ar / 2102294221965772686 | https://niji-translations.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 50 | Oduto | `eu.kanade.tachiyomi.extension.ar.oduto` | 1.6.2 / 106002 | SAFE | Oduto / ar / 1862668423724227387 | https://nb19u.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 51 | Onma | `eu.kanade.tachiyomi.extension.ar.onma` | 1.6.2 / 106002 | SAFE | مانجا اون لاين / ar / 335499577904379512 | https://www.onma.me | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 52 | Paradise BL | `eu.kanade.tachiyomi.extension.ar.paradisebl` | 1.6.63 / 106063 | NSFW | Paradise BL / ar / 4957859168133378262 | https://paradise-bl.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 53 | Peach BL | `eu.kanade.tachiyomi.extension.ar.peachbl` | 1.6.2 / 106002 | MIXED | Peach BL / ar / 1091157818486681267 | https://peach-bl.com | **DROP** — On explicit exclusion list (adult/BL) |
| 54 | ProComic | `eu.kanade.tachiyomi.extension.ar.procomic` | 1.6.12 / 106012 | MIXED | ProComic / ar / 8891921907305143070 | https://procomic.pro | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| 55 | REUO MANGA | `eu.kanade.tachiyomi.extension.ar.reuomanga` | 1.6.19 / 106019 | SAFE | REUO MANGA / ar / 1743225368606160379 | https://mgadoji.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 56 | Rocks Manga | `eu.kanade.tachiyomi.extension.ar.rocksmanga` | 1.6.61 / 106061 | SAFE | Rocks Manga / ar / 3301038340499911137 | https://rocksmanga.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 57 | StellarSaber | `eu.kanade.tachiyomi.extension.ar.stellarsaber` | 1.6.35 / 106035 | SAFE | StellarSaber / ar / 2142158598125421915 | https://stellarsaber.pro | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 58 | Team X | `eu.kanade.tachiyomi.extension.ar.teamx` | 1.6.35 / 106035 | SAFE | Team X / ar / 4110737012647435874 | https://olympustaff.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 59 | XSano Manga | `eu.kanade.tachiyomi.extension.ar.xsanomanga` | 1.6.19 / 106019 | SAFE | XSano Manga / ar / 6170348197605244575 | https://www.xsano-manga.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 60 | Yokai | `eu.kanade.tachiyomi.extension.ar.yokai` | 1.6.21 / 106021 | SAFE | Yokai / ar / 4337506350787725909 | https://yokai-team.blogspot.com | **CANDIDATE** — contentWarning=SAFE, dedicated ar package, APK downloaded & verified |
| 61 | Yona Bar | `eu.kanade.tachiyomi.extension.ar.yonabar` | 1.6.63 / 106063 | NSFW | Yona Bar / ar / 8019959770180418614 | https://yonaber.com | **DROP** — NSFW (contentWarning=NSFW) + on explicit exclusion list |
| 62 | Yuri Moon Sub | `eu.kanade.tachiyomi.extension.ar.yurimoonsub` | 1.6.21 / 106021 | NSFW | Yuri Moon Sub / ar / 7833471811016150678 | https://yurimoonsub.blogspot.com | **DROP** — NSFW (contentWarning=NSFW) |

## Appendix B — Multi-language (`all` / other) packages that also expose an `ar` source: 24 entries

These are NOT Arabic-first extensions; the `ar` source is one of many machine/multi-language sources. Only the 8 SAFE ones were downloaded (secondary candidates). NSFW ones are dropped, MIXED ones flagged.

| Name | pkg | versionName / versionCode | contentWarning | ar source id | Downloaded? | Verdict |
|---|---|---|---|---|---|---|
| Akuma | `eu.kanade.tachiyomi.extension.all.akuma` | 1.6.11 / 106011 | NSFW | 8600626646399125374 | no | **DROP** — NSFW (contentWarning=NSFW) |
| Comico.moe | `eu.kanade.tachiyomi.extension.all.comicomoe` | 1.6.0 / 106000 | MIXED | 5086884720719915296 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| Dragon Ball Multiverse | `eu.kanade.tachiyomi.extension.all.dragonballmultiverse` | 1.6.1 / 106001 | SAFE | 3744905183009204736 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| Fastest Manga | `eu.kanade.tachiyomi.extension.all.fastestmanga` | 1.6.62 / 106062 | SAFE | 8174656475860495815 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| GlobalComix | `eu.kanade.tachiyomi.extension.all.globalcomix` | 1.6.3 / 106003 | MIXED | 1187989220698209376 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| 3Hentai | `eu.kanade.tachiyomi.extension.all.hentai3` | 1.6.9 / 106009 | NSFW | 1533969146563051444 | no | **DROP** — NSFW (contentWarning=NSFW) |
| HentaiHand | `eu.kanade.tachiyomi.extension.all.hentaihand` | 1.6.2 / 106002 | NSFW | 5494684486943087247 | no | **DROP** — NSFW (contentWarning=NSFW) |
| Kagane | `eu.kanade.tachiyomi.extension.all.kagane` | 1.6.42 / 106042 | MIXED | 7861921616625741963 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| Manga Ball | `eu.kanade.tachiyomi.extension.all.mangaball` | 1.6.7 / 106007 | MIXED | 5763592680824441822 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| Manga Club | `eu.kanade.tachiyomi.extension.all.mangaclub` | 1.6.0 / 106000 | SAFE | 224439213405552464 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| MangaDex | `eu.kanade.tachiyomi.extension.all.mangadex` | 1.6.5 / 106005 | MIXED | 3339599426223341161 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| Manga Million | `eu.kanade.tachiyomi.extension.all.mangamillion` | 1.6.3 / 106003 | SAFE | 8929911308540155494 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| Manga Multi | `eu.kanade.tachiyomi.extension.all.mangamulti` | 1.6.2 / 106002 | SAFE | 4120878138151019796 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| Manhuarm | `eu.kanade.tachiyomi.extension.all.manhuarm` | 1.6.4 / 106004 | MIXED | 797946349800265191 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| MyReadingManga | `eu.kanade.tachiyomi.extension.all.myreadingmanga` | 1.6.1 / 106001 | NSFW | 4864082317433034574 | no | **DROP** — NSFW (contentWarning=NSFW) |
| NamiComi | `eu.kanade.tachiyomi.extension.all.namicomi` | 1.6.3 / 106003 | SAFE | 7830959603474646022 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| nHentai.com (unoriginal) | `eu.kanade.tachiyomi.extension.all.nhentaicom` | 1.6.3 / 106003 | NSFW | 1773653553472615327 | no | **DROP** — NSFW (contentWarning=NSFW) |
| SayManhwa | `eu.kanade.tachiyomi.extension.all.saymanhwa` | 1.6.5 / 106005 | MIXED | 7915151531599641879 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| The Library of Ohara | `eu.kanade.tachiyomi.extension.all.thelibraryofohara` | 1.6.2 / 106002 | SAFE | 8205252065972088770 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| ToonSpace | `eu.kanade.tachiyomi.extension.all.toonspace` | 1.6.2 / 106002 | NSFW | 1599588948828389059 | no | **DROP** — NSFW (contentWarning=NSFW) |
| XCOMIC | `eu.kanade.tachiyomi.extension.all.xcomic` | 1.6.11 / 106011 | MIXED | 1056878809650357054 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |
| Yaoi.me | `eu.kanade.tachiyomi.extension.all.yaoime` | 1.6.3 / 106003 | NSFW | 4095510774501140142 | no | **DROP** — NSFW (contentWarning=NSFW) |
| YSK Comics | `eu.kanade.tachiyomi.extension.all.yskcomics` | 1.6.3 / 106003 | SAFE | 9170389107417152397 | yes | **SECONDARY CANDIDATE** — SAFE multi-language; downloaded, lower priority than dedicated ar |
| MangaDot | `eu.kanade.tachiyomi.extension.en.mangadotnet` | 1.6.32 / 106032 | MIXED | 5133570518916566066 | no | **FLAG — do not download yet** — contentWarning=MIXED: may contain adult/BL titles; needs manual content review before any use |

## Appendix C — Downloaded APKs: size, SHA-256, manifest meta-data (aapt, build-tools 36.0.0)

Uniform for ALL 50 downloaded APKs: `tachiyomi.extension.class` = `keiyoushi.source.Generated`; `tachiyomi.extension.nsfw` = `0x0` (0); `tachiyomix.contentWarning` = `0x0` (0 = SAFE); `tachiyomix.extensionLib` = float `0x3fcccccd` = **1.6**; `<uses-feature android:name="tachiyomi.extension">`; minSdk 26, targetSdk 37, compileSdk 37. `keiyoushi.source.UrlActivity` (deep-link activity) present in 37/50.

| APK file | Bytes | SHA-256 | UrlActivity |
|---|---|---|---|
| `tachiyomi-all.dragonballmultiverse-v1.6.1.apk` | 145823 | `bd16ebe96124b46d9fe618f11a952ac9126c1599d23efd7bf47a9bf8fc449b20` | no |
| `tachiyomi-all.fastestmanga-v1.6.62.apk` | 123074 | `04221af36c9e82f08f41a1a54b9c494b75b1c2780151ef9bdfe84b1b1832a146` | yes |
| `tachiyomi-all.mangaclub-v1.6.0.apk` | 108447 | `5deff11f95738cfd676af6a79ccb51b933f150f691b84df2caf9d07c5a2bd8ed` | yes |
| `tachiyomi-all.mangamillion-v1.6.3.apk` | 77447 | `d0f9f58cab3c195d003f3554e4b504e30aae82ffedd445fc9198e32dd34d1dbf` | no |
| `tachiyomi-all.mangamulti-v1.6.2.apk` | 81711 | `417fd14579522dad43e94b45cce749aa1b14f502062636add05a1e57b8e99a62` | yes |
| `tachiyomi-all.namicomi-v1.6.3.apk` | 85231 | `f00529283b4d6d5f19b0b2ce3aa0372cc74e1c4e2e57405e6bca3274af524ffe` | yes |
| `tachiyomi-all.thelibraryofohara-v1.6.2.apk` | 123967 | `2ed7622a5a58c67acdcad1fd5d877dd18d7e7a875f64a1f71ee343f0939a99ed` | no |
| `tachiyomi-all.yskcomics-v1.6.3.apk` | 93711 | `a1ff3d798fe4281b7ba7a4f15ef6073c8430597c804cbd19545b3610ad26b2e3` | yes |
| `tachiyomi-ar.alkhariqun-v1.6.0.apk` | 77695 | `cc505a2d93d2c55e42bf3d7b93ade89557105040bbcc257fc1e46ddc2367dc0c` | yes |
| `tachiyomi-ar.anyonemanga-v1.6.63.apk` | 162238 | `43f28f6326d238167713d388effebf3a723011024430357337c220594e0ab10a` | yes |
| `tachiyomi-ar.areamanga-v1.6.5.apk` | 72067 | `26754c9eb3d5887f5a422a8a9352f57ef3b95ef19ac7a9f31b3ffb6812bb2325` | yes |
| `tachiyomi-ar.ariatoon-v1.6.2.apk` | 65443 | `5252d73f7dcb3f1539801918cdf35921fa2b2ee09562d31f90e8210645279b67` | no |
| `tachiyomi-ar.azora-v1.6.75.apk` | 71143 | `02356bf69aa8290d2177935add31083e5dc8fa4493dee9c70041d278ab18b177` | yes |
| `tachiyomi-ar.comicsgate-v1.6.1.apk` | 55463 | `34155eea50f440457401d8ea823a75cf19e46aab864329bb5c82cfbeab159846` | yes |
| `tachiyomi-ar.comicverse-v1.6.23.apk` | 151750 | `8c83782656f85601c42f3f7c633d1e0f5f2796b5b7d0928792d1fb227bfd6731` | yes |
| `tachiyomi-ar.despairmanga-v1.6.3.apk` | 83567 | `42d0c535816828c4809e96a0361fda073cfec89d4794481f37d67204576494a7` | yes |
| `tachiyomi-ar.detectiveconanar-v1.6.65.apk` | 92030 | `826292776ca8c7476df9cab63c6e976b63e7fc1a807417fdbdd194ef87edd7d3` | yes |
| `tachiyomi-ar.dilar-v1.6.23.apk` | 68891 | `a70f75b1ad74bacf58319d0ebee4bed2fb63ec470d2f7ca0a6ad988be1dec60b` | no |
| `tachiyomi-ar.eshadow-v1.6.2.apk` | 40299 | `20260cfe358e63d3158871ae0b16185d7450b7bf85f59611d133eb2f7bd805e3` | no |
| `tachiyomi-ar.hijala-v1.6.6.apk` | 112507 | `a0324558e77f83c43e743ef951dd362fb33fff1ae7406e501f5aea73dd0f6446` | yes |
| `tachiyomi-ar.hizomanga-v1.6.63.apk` | 90554 | `17c1835419b5a50968a954a930c67b38b209a3d5f349225cedd1d42490d6ba1e` | yes |
| `tachiyomi-ar.kawiimanga-v1.6.5.apk` | 100491 | `042a029e59ec2424375f03775159dc674295ad20f55ba1d1310f29cf29499ca7` | yes |
| `tachiyomi-ar.lavascans-v1.6.3.apk` | 66311 | `6adfe078e09138cb0c0450768c91aff7d7c7b691f8444b7e2468f034d7792b05` | yes |
| `tachiyomi-ar.lonertranslations-v1.6.19.apk` | 72134 | `93a604cc372112ed1eed42a6119cf471c82a9b7015904023208eec7f1a86c543` | yes |
| `tachiyomi-ar.manga3asq-v1.6.67.apk` | 86554 | `7858c797fe00c876358faa2558b62d388664cafbc8f9ebc46c583f8b86a386b4` | yes |
| `tachiyomi-ar.mangaailand-v1.6.19.apk` | 71398 | `020b395cc251ec3d8703dcbaa69df88815b35d3a73af979610c4ded9beeb4bc9` | yes |
| `tachiyomi-ar.mangacloud-v1.6.3.apk` | 64943 | `9ad1a454652a3c0153704d98959f41f28c82d727c6f72231311680b7aff7b4a5` | no |
| `tachiyomi-ar.mangadar-v1.6.3.apk` | 68639 | `df00239a69b938268edd6ce3306037cd25d7b6550bd3a4ce76e8409afd0f37f6` | no |
| `tachiyomi-ar.mangalek-v1.6.76.apk` | 89446 | `19f9b232520639d8b2086aacf7814f5191c6f4c8c0b435943280ebb71dc5b0c4` | yes |
| `tachiyomi-ar.mangalink-v1.6.67.apk` | 85530 | `2d82d39646c9b88fc6f62b9d1eed0f15ca81f0bb73da893ff7f4dd8eaeb0df4b` | yes |
| `tachiyomi-ar.mangalionz-v1.6.67.apk` | 90210 | `e5d15cb78304611151bfe49aa15cd8d5eddb710c156d7a96cf3af86e921c9c12` | yes |
| `tachiyomi-ar.mangaorigin-v1.6.1.apk` | 86627 | `2a7f78f1735b44f73470642242bedee186d1f3f5a02c8d03372dde60d35f9200` | yes |
| `tachiyomi-ar.mangaspark-v1.6.70.apk` | 88430 | `81d492d749c3e1daa702e2f5e895404d2beb4b68ac2ea0ed28accf1c4b29aef7` | yes |
| `tachiyomi-ar.mangastarz-v1.6.73.apk` | 86914 | `7ca066751d9c8742528211ea31803325a41993d775b008913e57830c88cdc475` | yes |
| `tachiyomi-ar.mangaswat-v1.6.65.apk` | 71251 | `7429e6ccb151fa801e37306ad6af0ec7aa39ef2a530b3bfa15922777f674330e` | yes |
| `tachiyomi-ar.mangatales-v1.6.6.apk` | 66223 | `d11a102e8002cbc5a3c9077c679dc7cc3428334ce1392e0edfc2be563d21ed2d` | no |
| `tachiyomi-ar.mangatek-v1.6.14.apk` | 165235 | `0541c39e5f226fe5595f8fe3f72fbb4e56fdc4f682cc95ea9ac288010532cc3b` | yes |
| `tachiyomi-ar.mangatik-v1.6.2.apk` | 85415 | `b5d898bdd4c561ffbdc36e4dd91c399debeec5b2336a62d6ccb98083c97fa2c2` | yes |
| `tachiyomi-ar.mangatime-v1.6.3.apk` | 85951 | `99e440cfcec472cae76976f2ffe4dac0911ca041e12b4eec8b7f0b0abf0f76ce` | no |
| `tachiyomi-ar.manhatok-v1.6.20.apk` | 67326 | `290250dc19fec0c0dd621a45b7d5d9cfc254f1980395e05365b4efcfe890d993` | yes |
| `tachiyomi-ar.murim-v1.6.21.apk` | 68026 | `7016fca71f77c4c515c91a038948f9d99d2e9209953303a94df53b0a311b5ba7` | yes |
| `tachiyomi-ar.nijitranslations-v1.6.62.apk` | 104630 | `a9038e47f9040b7da7a52d79668849aa9f5057d0e49c945d7306b93e1b4ab2be` | yes |
| `tachiyomi-ar.oduto-v1.6.2.apk` | 76611 | `dae5a4dce49e9c37883369a18c1bee4858fb6aa2dedcbc43c0b89ae4cda620a8` | no |
| `tachiyomi-ar.onma-v1.6.2.apk` | 68507 | `50328c92964a17f264c3b83dc65cf4ad0f5323923f385f116f2a1ddf49286d67` | no |
| `tachiyomi-ar.reuomanga-v1.6.19.apk` | 90762 | `0fe79108f8e8b963f62abe3786081fab563f17359c78bfebdbb3f6d8ed0d4ec2` | yes |
| `tachiyomi-ar.rocksmanga-v1.6.61.apk` | 103115 | `766bf9606340e2b1ea9107b91b2983501a29505135a1a4a90a58cbb16d7ad259` | no |
| `tachiyomi-ar.stellarsaber-v1.6.35.apk` | 74631 | `0a248ed25f8e058a4254565160dec1b3e936ed96aad77a9ded791a61fe720cfd` | yes |
| `tachiyomi-ar.teamx-v1.6.35.apk` | 53963 | `2b26ecb82cefefd841938a39745eed706a2ffd3b5885ce35afb9d4905a5cc50b` | yes |
| `tachiyomi-ar.xsanomanga-v1.6.19.apk` | 73366 | `97263d1b47833b6ace8e973c3d5bb31c7c09299bbef27d04847a73d26b44fa2e` | yes |
| `tachiyomi-ar.yokai-v1.6.21.apk` | 70034 | `20cb6189dea25c4d4c853af9e4fc640d7418603614d614d86833010e50ad2478` | yes |