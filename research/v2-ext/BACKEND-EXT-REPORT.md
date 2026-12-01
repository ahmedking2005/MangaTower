# MangaTower v2.0 Stage 1 — Backend Extension Host Logic Report

Date: 2026-12-01 (Africa/Cairo). Scope: pure-JVM `:backend` module only.
`app/` and `extlib` untouched. Nothing pushed to GitHub.

## Result

`./gradlew :backend:test` (env per build-v143.sh: JAVA_TOOL_OPTIONS rebuilt
from `$https_proxy`, egress CA check, `GRADLE_USER_HOME=.gradle-home-v121`):
**BUILD SUCCESSFUL — 213 tests, 0 failures, 0 errors, 0 skipped**
(189 pre-existing + 24 new).

## Files created

Production — `backend/src/main/kotlin/com/ahmed/mangatower/ext/`:

| File | Contents |
|---|---|
| `ExtensionIndex.kt` | kotlinx-serialization DTOs (private) + public model for the CURRENT index schema: `ExtensionIndex.parse(jsonText)`, `ExtensionEntry` (packageName, name, versionCode:Int parsed from the JSON string, versionName, extensionLib, `ContentWarning` enum, apkUrl, jarUrl, iconUrl, sources), `ExtensionSourceMeta` (id:String, name, language, homeUrl). `arabicSafeEntries()` = ≥1 source with language `"ar"` AND `contentWarning == SAFE` AND `extensionLib == "1.6"`. |
| `ExtensionVersioning.kt` | `InstalledExtension`, `ExtensionUpdate`, `UpdateBatch` (single list + `count` / `hasUpdates` for the badge), `BulkUpdatePlanner.plan(...)`, `compareVersions`, `isOutdated`. |
| `ExtensionActivation.kt` | `BundledExtension` (packageName, versionCode, assetFileName, sources metadata), `StoredOverride` (versionCode, fileName), `ActiveExtension`, `ExtensionOrigin { BUNDLED, OVERRIDE }`, `ExtensionActivation.resolve(bundled, overrides: Map, disabled: Set)`. |
| `ExtensionSourceBridge.kt` | `ExtensionRuntimeHandle` interface (popular/latest/search/details/chapters/pages returning our `Manga`/`Chapter`/`Page`), `ExtensionSourceBridge : MangaSource`, `ExtensionRuntimeException`. |
| `ExtensionRepo.kt` | `INDEX_URL = https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.json`, `EXPECTED_SIGNING_KEY_SHA256 = 9add655a78e96c4ec7a53ef89dccb557cb5d767489fac5e785d671a5a75d4da2` (copied exactly from the fetched index.json `signingKey`), `isTrustedSigner(...)` — case-insensitive, separator-insensitive (`:`, space, `-` stripped). |

Tests — `backend/src/test/kotlin/com/ahmed/mangatower/ext/` + fixture
`backend/src/test/resources/ext/index-fixture.json`:

| Test class | Tests |
|---|---|
| `IndexParsingTest` | 5 |
| `BulkUpdatePlannerTest` | 5 |
| `ExtensionActivationTest` | 5 |
| `ExtensionSourceBridgeTest` | 8 |
| `ForbiddenNamesTest` | 1 |
| **Total new** | **24** |

The fixture is 4 REAL entries extracted verbatim from
`research/v2-ext/index.json` (top-level fields incl. `signingKey` preserved):
Azora (dedicated ar, SAFE), Manga Multi (`all.*`, SAFE, has an ar source),
Manga Bab (dedicated ar, NSFW), MangaDex (`all.*`, MIXED, has an ar source).

Test names (all passing):
- IndexParsingTest: `parses top level signing key and all fixture entries`;
  `parses entry fields including string versionCode and resources urls`;
  `content warning values map from the prefixed wire form`;
  `arabicSafeEntries keeps ar SAFE lib 1_6 and excludes NSFW and MIXED`;
  `trusted signer accepts the index signing key in raw and colon separated forms`.
- BulkUpdatePlannerTest: `all outdated installed extensions land in ONE batch`;
  `none outdated gives an empty batch`;
  `installed newer than index is not downgraded into the batch`;
  `installed package missing from the index is ignored`;
  `entries outside the safe arabic pool never join the batch`.
- ExtensionActivationTest: `bundled only resolves every bundled extension in declaration order`;
  `strictly newer override wins over the bundled copy`;
  `older or equal override is ignored`;
  `disabled packages are excluded even with a newer override`;
  `override for a package that is not bundled is ignored`.
- ExtensionSourceBridgeTest: `id is namespaced with ext- prefix and identity comes from index metadata`;
  `search maps results to absolute urls stamped with the bridge source id`;
  `latest and popular map through the handle`;
  `details chapters and pages pass through with urls absolutized`;
  `challenge exception propagates unwrapped`;
  `site down exception propagates unwrapped`;
  `other runtime failures are wrapped in ExtensionRuntimeException with cause`;
  `needsCaptcha is configurable`.
- ForbiddenNamesTest: `no forbidden upstream brand names in app strings`
  (reads `../app/src/main/res/values/strings.xml` and `values-ar/strings.xml`
  relative to the backend module dir, fails with a clear message if absent,
  strips XML comments before asserting — both files currently contain zero
  occurrences even in comments).

## Design decisions

1. **Wire `contentWarning` is prefixed** (`CONTENT_WARNING_SAFE` etc.), not
   the bare `SAFE/MIXED/NSFW` shorthand used in prose. The parser strips the
   `CONTENT_WARNING_` prefix and also accepts the bare form; unknown values
   map to `ContentWarning.UNKNOWN` (never treated as safe).
2. **Unparseable `versionCode` → 0**, so a malformed index entry can never
   look newer than a real install.
3. **BulkUpdatePlanner plans over `arabicSafeEntries()` only** — an installed
   package whose index entry is now MIXED/NSFW (or lost its ar source) is
   never auto-updated in Stage 1. One batch, index order, never per-source;
   no downgrades; missing-from-index installs ignored.
4. **Activation**: override wins only on strictly-greater versionCode;
   overrides for non-bundled packages are ignored (no source metadata to
   activate against); disabled wins over everything; output order = bundled
   declaration order (deterministic).
5. **Bridge URL handling mirrors the built-ins** (checked AzoraSource:
   parsers emit absolute `baseUrl + path` urls). The runtime handle may
   return relative urls; the bridge absolutizes manga/chapter/page urls
   against `baseUrl` (homeUrl, trailing slash trimmed) and re-stamps every
   `Manga.sourceId` with the bridge id — the invariant all consumers key off.
   Absolute urls pass through byte-identical.
6. **Bridge error policy**: `ChallengeRequiredException`,
   `SourceSiteDownException`, `ChapterLockedException` and
   `CancellationException` propagate untouched (same instance — asserted with
   `assertSame`); anything else is wrapped in `ExtensionRuntimeException`
   with the original as `cause`. `id = "ext-" + <index source id>`,
   `needsCaptcha` is a constructor flag (default false).
7. **Forbidden-names check on new code**: the only occurrences of the
   upstream names in the new production code are inside the mandated
   `ExtensionRepo.INDEX_URL` constant (a URL, not a user-facing string) —
   and in the real-index fixture's package names/repo name (test data).
   No user-facing string was created. `grep weight(0` over all new code: none.

## Concurrency note

During the run, `settings.gradle.kts` gained `include(":extlib")` (the other
agent's module) — left untouched, as instructed; the suite above ran green
with it present. Backend `okhttp` was still 4.12.0 at the time of the run.

## Blocked / open

Nothing blocked. Next stage (another agent): the Android-side
`ExtensionRuntimeHandle` implementation via DexClassLoader, registry/app
wiring, and the bundled-asset extraction + update-download plumbing that
feeds `ExtensionActivation` / `BulkUpdatePlanner`.
