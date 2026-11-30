# Manga Tower v1.3.0 — Build Report (2026-11-30)

Ahmed's order: beautify the downloads page / downloaded manga to match the
information richness of the reference app (Manga Epic screenshots), in OUR
iPhone-glass style — plus (follow-up steer) a fullscreen cover viewer with
save-to-gallery. Version: **versionCode 6 / versionName 1.3.0**.

## Inspection findings (before editing)

- `LibraryEntry` already persisted `genres` (captured on the Work page) but
  NOT description / status / translation language → those three fields were
  added (nullable, JSON-compatible with v1.2.x data).
- All downloads/progress data needed was already local: `DownloadRecord`
  (size, page count, source), `StoredChapter` (read, fraction), `WorkProgress`
  (last chapter + fraction), `ReadingTimeEstimator` (existing).
- Home showed downloaded works in a grid; tapping opened a poor AlertDialog
  (title + per-chapter play/delete). The dialog is REMOVED; play/delete now
  live in the details screen / chapter rows.
- The Work-page cover was not clickable. Coil 3.6.3 confirmed to expose
  `BitmapImage.getBitmap()` + `allowHardware` for the offline cover-save path.

## What changed

### Backend (pure Kotlin, JVM-tested)
- `LibraryEntry`: + `description`, `status: MangaStatus?`, `language`
  (all nullable with defaults — old library JSON decodes unchanged).
- `SourceConfig.language: String? = "ar"` (all built-ins are Arabic
  translation sources; custom sources pass null).
- NEW `library/DownloadedWork.kt` — `DownloadedWorkSummaryCalculator.compute`:
  dedupes downloads by chapter URL; total size; total chapters (stored list →
  known total → download count); progress fraction (progress record, else
  ChapterSync); continue chapter (in-progress chapter → next unread after a
  finished one → lowest unread → first); last-read chapter; reading-time
  estimate via the existing estimator.
- NEW `library/CoverImageSupport.kt` — gallery path `Pictures/MangaTower`,
  image MIME sniffing from magic bytes (JPEG/PNG/GIF/WEBP/AVIF) with URL
  extension fallback, safe cover file names (hostile chars stripped,
  60-char cap).

### App
- **Home tab**: each downloaded work is now a rich glass card — cover,
  title, "N downloaded chapters • size", overall progress bar + %, and a
  next-chapter / last-read line. Storage header + queue card unchanged.
  Tap → full details screen (dialog deleted).
- **NEW `DownloadedWorkScreen`** (fully offline): header (clickable cover,
  title, favourite heart toggle), glass info card with CONDITIONAL rows only
  (sources, translation language, status, chapters read-of-total + estimated
  reading time, on-device size) + always-on progress row with bar and %;
  description with المزيد/أقل when present; genre chips when present;
  downloaded-chapter rows (read = dimmed, size, play = offline CBZ read,
  per-chapter delete); delete-all with confirm; bottom glass action bar —
  morphing Start/Continue button showing the next chapter number
  («أكمل · 126») + chapters-list button. Continue prefers the downloaded CBZ
  (resumes at the saved page) and falls back to streaming. Deleting the last
  download pops back automatically. No empty rows, no dead buttons.
- **Work page**: `captureDetails()` persists description/status/genres/
  language from the IDENTITY copy only (v1.2.1 anchoring rule preserved)
  whenever the work is opened with chapters or a loaded base copy; cover is
  now tappable → cover viewer.
- **Chapters list polish**: read = dimmed + normal weight, unread =
  SemiBold, current chapter (saved progress chapter, else lowest unread) =
  Bold + accent play marker + accent border; "#N" chapter number shown in
  the sub-row; download/queue indicators untouched.
- **NEW cover viewer** (`CoverViewerScreen` + `CoverTarget`): fullscreen
  black, pinch-to-zoom (1–5×, clamped pan, offsets reset at fit),
  double-tap toggles fit ↔ 2.5× zoom with spring animation, clear back
  button + title, glass save capsule. **Save** (`data/CoverSaver.kt`):
  online = original bytes via the app's HTTP client (with referer);
  offline/downloaded = the locally cached cover via Coil (hardware bitmaps
  disabled for that request) re-encoded as PNG; written through MediaStore
  into `Pictures/MangaTower` (minSdk 29 → no permission needed);
  localized success/failure message (no Snackbar — glass capsule).
- Strings: 19 new keys in EN + AR.
- Version bumped to 6 / "1.3.0".

## Tests
- Backend suite: **96/96 green** (was 84): +7 `DownloadedWorkSummaryTest`,
  +4 `CoverImageSupportTest`, +1 library-details round-trip/compat test.
  Verified twice: `./verify-local.sh` (kotlinc + JUnit) and Gradle
  `:backend:test` inside the release build (96 tests, 0 failures/errors).
- No search/source/reader behavior changed; v1.2.x library + downloads data
  fully compatible (new fields default to null).

## APK identity (verified from the final file)
- File: `packaging/MangaTower-v1.3.0.apk`
- Size: **55,660,854 bytes**
- SHA-256: **56bbbbf58cc1d98f925f952cf4a80a2d7aa4e4ec90fc29e1268f6a3584f3cc2a**
- Package `com.ahmed.mangatower`, versionCode **6**, versionName **1.3.0**,
  minSdk 29, targetSdk 35, labels "Manga Tower" / «مانجا تاور»
- Cert SHA-256 **dbca65ec12c4664bb7f5c0582bf72bbfd998c8f10c4c5af3cc66e7aa2aab8a0b**
  (same fixed keystore as every version → installs over v1.2.2, data kept)
- Signature profile v3=true only (expected for minSdk 29 with the v1.0.0
  recipe: Gradle unsigned → `zipalign -p 4096` → manual apksigner v1+v2+v3)
- `zipalign -c 4` OK · `lib/` contains **arm64-v8a only** · `unzip -t` clean
- Build: `./build-v130.sh` (`:backend:test :app:assembleRelease`) — BUILD
  SUCCESSFUL; packaged by `./package-v130.sh`.

## Checklist walk-through (APK-ERROR-CHECKLIST)
- §أ identity: versionCode raised 5 → 6 (install-over works), same fixed
  keystore, cert re-verified from the final APK.
- §ب build env: JAVA_HOME/ANDROID_HOME pinned, proxy-derived
  JAVA_TOOL_OPTIONS rebuilt from the CURRENT proxy, egress CA fingerprint
  compared before import (script does both) — no TLS failures.
- §ج packaging: v1.0.0 recipe verbatim (scripts copied from the proven
  v1.2.2 pair); judged by `zipalign -c 4` + cert + single arch, not by the
  v1/v2 flags (v3-only is the expected profile at minSdk 29).
- §د identity from file: badging + apksigner + size + SHA-256 all read from
  `packaging/MangaTower-v1.3.0.apk` itself (above).
- FocusRequester rule (v1.2.2 incident): no new focus requests introduced.
- apksigner needs `$JAVA_HOME/bin` on PATH — applied in the verify step.
- No new incidents this build; nothing appended to the checklist.

## Honest limits
- No on-device test in this environment: the new screens, pinch gestures and
  MediaStore save are compile-verified and logic-tested, but Ahmed's phone
  is the real check (especially: cover save on XOS gallery, continue-button
  chapter number, progress % on his existing downloads).
- Offline cover save depends on the cover still being in Coil's cache (it is,
  for any work whose cover was displayed); if the cache was evicted AND the
  device is offline, the viewer shows the localized "cover unavailable /
  save failed" message instead of a dead button.
- Details fields (description/status/language) appear only for works opened
  online at least once on v1.3.0+; older library entries degrade gracefully
  (rows hidden) until the work is opened again.
- No Compose UI tests exist in this project setup; UI correctness rests on
  the backend unit tests + compile + code review.
