# RENAME-REPORT — v1.2.0 «مانجا تاور» / Manga Tower

Date: 2026-11-30 · Full rename executed per Ahmed's final order: the app is
now **Manga Tower** in everything, shipped as a new release **v1.2.0**.

## What changed

| Area | Before | After |
|---|---|---|
| applicationId / namespace | `com.ahmed.mangareader` | `com.ahmed.mangatower` |
| Kotlin package (app + backend + tests) | `com.ahmed.mangareader.*` | `com.ahmed.mangatower.*` (source dirs moved) |
| Display name (label) | Mangaty / مانجتي | **Manga Tower / مانجا تاور** |
| Application class | `MangaReaderApp` | `MangaTowerApp` |
| Theme / theme composable | `Theme.MangaReader` / `MangaReaderTheme` | `Theme.MangaTower` / `MangaTowerTheme` |
| Version | 2 / 1.1.0 | **3 / 1.2.0** |
| Downloads folder | `Downloads/Mangaty` | `Downloads/MangaTower` |
| Remote-config URL | `…/ahmedking2005/MangaReader/main/config/sources.json` | `…/ahmedking2005/MangaTower/main/config/sources.json` |
| Update checker | `api.github.com/repos/ahmedking2005/MangaReader/…` | `…/ahmedking2005/MangaTower/…` |
| Backup export filename | `mangareader-backup.json` | `mangatower-backup.json` |
| Backup `appPackage` default | `com.ahmed.mangareader` | `com.ahmed.mangatower` |

- **Signing key UNCHANGED:** same `signing/mangareader.jks` (filename kept
  deliberately — it is an internal artifact, never shipped), same alias,
  cert SHA-256 `DB:CA:65:EC:…:2A:AB:8A:0B` identical to v1.0.0/v1.1.0.
  Because the **package** changed, v1.2.0 installs as a separate app next
  to the old one (Ahmed was told; data carries over via backup restore +
  downloads migration below).
- **Downloads migration extended:** `LEGACY_APP_DOWNLOADS_FOLDERS =
  ["Mangaty", "MangaReader"]`; the existing MediaStore RELATIVE_PATH
  rewrite now loops over both legacy folders into `Downloads/MangaTower`.
  Same mechanism as v1.1, idempotent, content URIs stay valid.
- **User-visible text:** `app_name` + lock prompt in `values/` and
  `values-ar/`, and the storage-folder default string
  (`Default (Downloads/MangaTower)`) updated. Notifications carry work
  titles (no app name) — nothing else user-visible carried the old name.
  The glass-book logo is unchanged.
- **README.md** created with the new identity (the project had no local
  README before; the repo README was web-UI only).
- Historical reports (BACKEND-REPORT, UI-REPORT, UI-REPORT-V1.1) were NOT
  rewritten — they are dated records of v1.0.0/v1.1.0 under the old name.

## Backup compatibility (old → new)

- `BackupCodec.import` validates **schemaVersion only** (1..current); the
  `appPackage` field is informational and is never checked on restore.
  `BackupRepository.importJson` likewise has no package gate.
- New test added: `backup written by the old package still imports after
  the rename` — builds a backup with `appPackage =
  "com.ahmed.mangareader"`, exports, re-imports, and also imports a
  literal old-format JSON string; asserts contents survive and that new
  exports carry `com.ahmed.mangatower`. ✅ green.

## Test gate

| Suite | Result |
|---|---|
| `verify-local.sh` (kotlinc + JUnit console) | **71/71 green** (70 baseline + 1 new backup-compat test) |
| Gradle `:backend:test` (XML reports) | **71 run, 0 failures, 0 errors** |
| Gradle `:app:assembleRelease` | BUILD SUCCESSFUL |

## Packaging — v1.0.0 recipe copied literally

unsigned release → `zipalign -p 4096` → manual `apksigner sign`
(v1+v2+v3 requested) with the fixed keystore. No new packaging steps were
invented (v1.1.0's unresolved on-device install rejection is noted; the
recipe is byte-for-byte the v1.0.0 one, whose profile installed fine).

## Final APK identity — verified from the file itself

- File: `packaging/MangaTower-v1.2.0.apk`
- Size: **55,488,822 bytes** · SHA-256:
  `61d1d541436e967e21f9d90ca2bf1d54ab1a2c25451ea69d02fb9a7f82a55c55`
  (Byte-size equality with v1.1.0 is a coincidence of near-cancelling
  string deltas + alignment padding; the SHA and badging differ and are
  the new build's.)
- Badging: `com.ahmed.mangatower`, versionCode **3**, versionName
  **1.2.0**, minSdk 29, targetSdk 35, label `Manga Tower` / `مانجا تاور`
- Signer cert SHA-256: `DB:CA:65:EC:12:C4:66:4B:…:2A:AB:8A:0B` — identical
  to v1.0.0/v1.1.0. Schemes: v3 true (v1/v2 false is the documented
  expected profile at minSdk ≥ 28 — same as the installed v1.0.0).
- `zipalign -c 4` OK · `unzip -t` clean · `lib/` = **arm64-v8a only**
  (`libandroidx.graphics.path.so`)
- Binary scan of the APK: **zero** occurrences of `com.ahmed.mangareader`,
  `com/ahmed/mangareader`, `ahmedking2005/MangaReader`, or
  `mangareader-backup`. The single `Mangaty` occurrence is the intended
  legacy-folder migration literal.

## APK-ERROR-CHECKLIST — applied section by section

- (أ) No new packages/libraries; bottom bar still exactly 5; no dotted
  style without parent introduced (`Theme.MangaTower` keeps its explicit
  parent); manifest/permissions unchanged apart from class/theme names.
- (ب) Full change assembled and reviewed locally as one unit (code +
  strings + resources + imports) before any upload; Gradle scripts
  inspected (namespace/applicationId/group/version in the two
  `build.gradle.kts` files); wrapper/AGP versions untouched.
- (ج) Signing values verified locally before use: keystore opened with
  the recorded store password, `getKey` with the recorded alias/key
  password succeeded during signing; the key is the SAME fixed key as
  every previous release (cert compared, identical); `signing/` remains
  local-only, mode 600, excluded from the push. Reminder stands: Ahmed
  should keep an off-machine copy of the keystore + passwords.
- (د) Upload via the connector's grouped snapshot batches, same
  exclusions as before (no `signing/`, `packaging/`, build outputs,
  `research/`). **Status at report time: PREPARED BUT NOT PUSHED** — the
  94-file / 15-batch snapshot (batch manifests preserved next to the
  sync record in `~/workspace/mt-push-manifest/`) was submitted once and
  its approval card expired before Ahmed could tap it, so nothing was
  written to GitHub by this build. The old package paths also still
  exist remotely for the same reason. Re-run the batches when Ahmed is
  at his phone; then delete the old `com/ahmed/mangareader` paths and
  spot-check blob SHAs.
- (هـ) Build failures diagnosed from logs only, each fix addressing the
  named cause (recorded below); warnings not chased.
- (و) Identity verified from the APK itself with aapt/apksigner (above);
  version advanced (3/1.2.0 > 2/1.1.0); cert matches the previous
  release's; all post-build work under `~/workspace`, never `/tmp`;
  `unzip -t` clean; `lib/` listed file-by-file — arm64-v8a only, the one
  `.so` present and accounted for.
- (ز) No post-install behaviour changed by this release (rename only);
  the v1.1.0 XOS install question remains Ahmed's on-device verdict and
  is NOT claimed resolved — the packaging recipe was deliberately kept
  identical to v1.0.0's instead of inventing new steps.

## Build incidents hit during this rename (for the checklist)

1. **Gradle daemon channel dead out of the box** — `JAVA_TOOL_OPTIONS`
   was empty in this shell (the previous build agent's env did not
   persist): client↔daemon messages failed ("Could not receive/dispatch
   a message from the daemon"). Fix per checklist: rebuild
   `JAVA_TOOL_OPTIONS`/`GRADLE_OPTS` programmatically from the current
   `$https_proxy` (incl. `-Djava.net.preferIPv4Stack=true`); no values
   written to any file.
2. **Egress CA rotated again** — first dependency resolution died with
   `PKIX path validation failed: signature check failed` on
   dl.google.com. Current CA on disk `95:05:74:CE…74:04` was not among
   the JDK's imported aliases (E6:0A…, 64:8B…, 67:3F…); imported as
   `hatch-egress-3` into the JDK 21 cacerts; downloads then succeeded.
   (Same rule as the existing checklist entry — third distinct CA seen
   for this project.)
3. **`const val` cannot hold a `List<String>`** — the extended legacy
   folder list first landed as `const val LEGACY_APP_DOWNLOADS_FOLDERS`
   and `:app:compileReleaseKotlin` failed with
   `TYPE_CANT_BE_USED_FOR_CONST_VAL`; downgraded to a plain `val`.

## Honest limits

- On-device verdict (install + run on Ahmed's Infinix/XOS) is still
  Ahmed's — as with every previous release, and specifically open for
  the v1.1.0 install question this recipe-copy is meant to sidestep.
- Dilar reader pages remain blocked by that site's encrypted session
  (unchanged). Languages beyond Arabic/English still fall back to
  English strings (setting persists).
- The remote repo still carries the old name `MangaReader` at push time
  (the parent renames it after this build); the app already points at
  `MangaTower` URLs per Ahmed's order, so remote config/update checks
  start working the moment the repo rename lands (GitHub redirects
  cover the transition for web links; the raw/API URLs use the new
  name directly).
