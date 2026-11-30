# UI-REPORT — MangaReader v1.1.0 (versionCode 2)

Built 2026-11-30, piece by piece in Ahmed's order («قسمه حته حته»), each piece
self-verified before moving on. Final gate: full backend suite green
(70/70, both via `./verify-local.sh` and Gradle `:backend:test`) +
APK-ERROR-CHECKLIST applied section by section (table at the end).

## Ahmed's 7 points

### 1. Contrast / font bug (P0) — FIXED AT THE ROOT
Root cause found and documented in `ui/theme/Theme.kt`: Material 3's
`MaterialTheme` does **not** provide `LocalContentColor` (it keeps its
`Color.Black` default unless a `Surface` sets it), and this app draws text
directly over glass backgrounds — so every `Text`/`Icon` without an
explicit colour rendered near-black in dark mode (settings labels, work
titles under covers). Fix: the theme now provides
`LocalContentColor = scheme.onBackground` app-wide, and key texts across
all screens additionally carry explicit `onSurface`/`onSurfaceVariant`
colours (WorkCard titles, SectionTitle, settings rows, reader overlay,
stats, source rows). Audited screen by screen in both themes.

### 2. Work page primary button — start → continue (also scope B)
One morphing primary button on the work page (`ui/screens/WorkScreen.kt`):
before any reading it is **بدء القراءة** and opens chapter 1 (the smallest
chapter number in the list); after any reading the same button becomes
**أكمل • الفصل N** and resumes the last-read chapter at the exact saved
page (`ReaderTarget.startPage`).

### 3. Download-all on the work page
A download card at the top area of the work page: **تحميل الكل • N** (total
chapter count of the selected copy) and under it **تحميل غير المقروءة**.
Both enqueue through the single shared download queue
(`data/DownloadsRepository.kt`); locked chapters are skipped and the
result line reports queued count + locked-skipped count.

### 4. Work page metadata
ABOVE the description: **الحالة** (مستمر/متوقف/مكتمل/ملغي mapped from the
backend `MangaStatus`) and the **estimated total reading time** from the
new backend `ReadingTimeEstimator` (pages-aware when downloaded chapters'
page counts are known — exact sum or sample-average projection — else a
20-pages-per-chapter × 40 s/page heuristic; Arabic/English formatting with
proper Arabic counting rules; 8 unit tests). BELOW the description:
**التصنيفات** genre chips, parsed from the sources (Madara genre links,
Azora fields, others best-effort — added for Ares/Swat; Dilar's reader is
still blocked by the site's own encrypted session, see BACKEND-REPORT).

### 5. Chapters get their own screen
The work page shows a chapters entry row (count + chevron) opening
`ui/screens/ChaptersScreen.kt`: chapter search, ascending/descending sort,
read/unread markers with in-chapter %, and per-chapter download buttons
with live states (queued/downloading %/paused/done/locked). The active
download queue card sits at the top of BOTH the work page and the
Chapters screen (and on Home).

### 6. Reader settings sheet
From inside the reader (`ui/screens/ReaderScreen.kt`): reading-mode
segmented control, **تذكّر الإعدادات لهذه المانجا** per-work override
toggle (persisted as `WorkReaderSettings` in the library layer; when on,
sheet changes write the override, when off they write the global
settings), تدوير الشاشة segmented control, تمرير تلقائي with speed
(0.5×/1×/2×), plus the pro additions (below).

### 7. Reader centre-tap overlay
Centre tap toggles an auto-hiding (~4 s, fade in/out) overlay: top bar
(back, work title, chapter title, incognito quick toggle, settings
button) and a bottom panel (brightness slider + system reset, page
indicator, الفصل السابق/التالي, bookmark-current-page toggle, قائمة
الفصول). The chapter drawer offers list/grid views, a bookmarks-only
filter, highlights the current chapter, and jumps on tap. Side zones keep
paging. **Bug fixed from v1.0.0:** chapter lists are newest-first, so
next-to-read is index−1 and previous is index+1 — v1.0.0 had the
prev/next labels swapped; corrected and covered by the drawer/overlay
wiring.

## Pro additions (point 8)
- Reader: in-reader brightness slider, إبقاء الشاشة مضيئة, preload-next-N
  pages (Coil prefetch, remote pages), page transition انزلاق/تلاشي/بدون
  (fade via per-page alpha; none = instant programmatic jumps),
  double-tap zoom in paged modes (2× at the tap point).
- Downloads: Wi-Fi-only toggle (queue parks items in WAITING_NETWORK and
  auto-resumes on a suitable network), pause-all/resume-all.
- Library: sort (الأحدث إضافة/الأحدث قراءة/الاسم/نسبة التقدم) on
  Favourites and History, grid density 2/3/4 columns everywhere.
- Work page: mark-all-read / mark-all-unread, share (title + copy URL),
  per-work auto-download toggle (checkmark menu row).
- Settings: a dedicated **القارئ** pro section grouping the reader
  toggles; image cache size + مسح الكاش in Storage.

## Scope expansion A (the approved big five)
- **A1 New-chapter notifications:** `work/NewChaptersWorker.kt`
  (WorkManager periodic 6/12/24 h per setting, network-connected
  constraint) checks favourited works; growth posts a notification (work
  title + total + new count) whose tap opens the work page (pending-work
  intent in `MainActivity`). Settings: enable + interval, POST_NOTIFICATIONS
  requested on enable (API 33+).
- **A2 Reading statistics:** the library layer records chapters finished,
  pages read, reading seconds (flushed on chapter switch/dispose, 120 s
  cap per flush) and last-read timestamps; **إحصائيات القراءة** in
  Settings aggregates via `ReadingStatsAggregator` (chapters, pages,
  total time, in-progress/completed works, top genre) with backend tests;
  includes a reset action.
- **A3 App lock:** optional قفل التطبيق (`androidx.biometric:1.1.0`,
  BiometricPrompt with device-credential fallback) on cold start and
  after a configurable background timeout (0/1/5/15 min). OFF by default.
  **Fails open** when no biometric/credential is enrolled — the user can
  never be locked out of his own app. `MainActivity` became a
  `FragmentActivity` for the prompt.
- **A4 Reader backgrounds + tap zones:** أسود/رمادي غامق/سيبيا reader
  backgrounds; tap-zone presets قياسي/معكوس/اللمس للصفحات فقط (in
  pages-only mode a long-press opens the overlay).
- **A5 "New chapters" badge:** work cards (Favourites/Latest/History/
  Home) show a pill with the count of chapters beyond the last-known
  position (`WorkUpdates`: first check initialises the baseline silently,
  the count never rewinds, opening the work clears the badge). Backend
  tests included.

## Scope expansion B (continue reading)
Covered in point 2 (morphing button) plus a prominent **أكمل القراءة**
hero card at the top of the start page (above the grid): last-read work's
cover, title, chapter number and progress %; one tap opens the READER
directly at the saved position (falling back to the work page if the
stored copy is incomplete). Absent when nothing has been read.

## Scope expansion C (source management — إدارة المصادر)
Settings §9 is now a full source-management screen; sources still appear
nowhere else. Per source: name, active domain, live status chip
(شغال/يحتاج تحقق/لا يرد from a real lightweight health check —
2xx/3xx → OK, 401/403/429/503 → challenge, else unreachable), enable
toggle, drag-to-reorder handle. **Reorder semantics (decided and
documented): the order breaks chapter-count TIES only and sets
first-responder preference; the most-chapters rule still wins.**
Overflow per source: فتح شاشة التحقق (captcha WebView), مسح الكوكيز
(per-host cookie-jar clear), إعادة فحص الحالة, تعديل الدومين (known
mirrors + free-text custom domain), إعادة تعيين, and حذف for custom
sites. **فحص الكل** runs all checks with progress; results are cached
with timestamps ("آخر فحص …"). **إضافة موقع**: paste a URL → Madara
probe; compatible wp-manga/Madara sites are added as custom sources
(name from the site) and participate like built-ins; incompatible sites
get a clear "الموقع غير متوافق". Backend: `CustomSourceDef` store,
`SourceRegistry.derive`, `MadaraProbe`, aggregator priority — all with
unit tests.

## Research batch (RESEARCH-FEATURES.md quick wins 1–9)
1. **Delete-after-read downloads** — planner in the backend
   (`DownloadCleanup`: read chapters only, bookmarked chapters NEVER
   deleted, newest N per work always kept; unit tests). **OFF BY
   DEFAULT (Ahmed's binding clarification):** `AppSettings.deleteAfterRead`
   defaults to `OFF`; existing v1.0.0 settings files have no such field
   and deserialize to OFF; the downloads settings show an explicit
   إيقاف/تشغيل choice and the keep-last-N controls only appear after the
   user turns it on; the cleanup entry point returns immediately unless
   the mode is enabled. When off, nothing is ever auto-deleted.
2. **Real remote source config** — `RemoteSourceConfigService
   .DEFAULT_REMOTE_URL` now points at
   `https://raw.githubusercontent.com/ahmedking2005/MangaReader/main/config/sources.json`,
   and the bundled `sources.json` is published to the repo at
   `config/sources.json` in this build's upload. Resolution order
   unchanged: fresh remote → local cache → bundled. Domain rotations are
   now a one-file edit, no APK update.
3. **Auto-backup destination** — Settings → Backup lets the user pick a
   folder (SAF, e.g. cloud-synced); auto backups are written there in
   addition to the app-private copy. The update dialog (item 9) carries
   a "back up before updating" button that writes a backup first.
4. **Notification reliability** — when notifications are enabled, the
   settings show battery-optimisation status and offer the system
   exemption intent (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`);
   a visible **آخر فحص للتحديثات** line plus an 8-entry check log
   (`UpdateCheckLogStore`, written by every worker run) makes a
   silently-killed checker (Infinix/XOS) obvious instead of invisible.
5. **In-reader page failure handling** — a failed page shows an in-place
   retry button (fresh cache keys) and, when the work has other bound
   copies, **جرّب نسخة أخرى**: the chapter is re-fetched from another
   copy (matched by chapter number) and reading continues there. The
   same escape hatch exists on chapter-level error/challenge screens.
6. **Auto-download new chapters** — per-work toggle (work page menu)
   and per-list toggle (Favourites list management); when the update
   check finds new chapters for an opted-in work, they are enqueued
   automatically through the same queue (Wi-Fi-only gate respected).
7. **Incognito mode** — وضع التخفي toggle in Settings → القارئ and as a
   quick toggle in the reader overlay; while on, the reader writes
   NOTHING to history, progress or statistics, and the overlay shows a
   persistent "not recorded" notice.
8. **Automatic webtoon detection** — after a chapter's pages load, the
   first pages' aspect ratios are sampled (Coil decode / bitmap bounds);
   `WebtoonDetector` (≥3 samples, ≥60% at height/width ≥ 2.0) switches
   the work to webtoon mode, remembers it via the per-work reader
   settings, and shows a one-time notice. Works with an explicit mode
   choice are never overridden.
9. **In-app update checker** — at most once a day the app polls GitHub
   Releases of ahmedking2005/MangaReader (`UpdateChecker`: release-JSON
   parsing + dotted version comparison, unit tests); a newer version
   shows a dialog with release notes, **تنزيل التحديث** (opens the
   release APK link), **تخطي هذا الإصدار** (never nags again for that
   version), لاحقًا, and the back-up-first button from item 3.
Item 10 (recommendations) and the honourable mentions stay queued for
v1.2, per the research brief.

## Design compliance (standing order + PERMANENT-THEME.md)
Per screen, against the iPhone-glass system (glow-orb background,
frosted cards/capsules, floating glass bottom bar, large-title headers,
iOS switches/segmented controls, smooth motion, Inter):
- **Tabs (Latest/Favourites/Home/History/Settings hub):** glow
  background, glass WorkCards/cards, floating glass bottom bar (exactly
  5 destinations, 16dp side margins, never edge-to-edge), iOS switches
  and segmented controls throughout. ✓
- **Work page / Chapters screen (new):** restyled in this build to sit
  on `GlowBackground` like every other screen; glass cards and
  glass-surface chapter rows; glass icon buttons. ✓
- **Reader:** the page surface is intentionally the chosen reader
  background (black/gray/sepia); all chrome is glass-styled — overlay
  bars fade in/out (AnimatedVisibility), sheets use a 94%-alpha surface
  tint with iOS segmented controls and switches. ✓
- **Settings sections incl. source management, stats, notifications,
  lock:** inside the glow background; source rows use the shared
  `glassSurface` treatment; switches everywhere (the one checkbox-style
  toggle — auto-download in the work menu — was converted to an iOS
  checkmark row per the theme's ممنوعات). ✓
- **Lock screen:** glow background + glass-consistent content. ✓
- **Typography:** Inter (regular/medium/semibold/bold, OFL) is now
  bundled (`res/font/inter*.ttf`) and applied to the full Material
  Typography; Arabic falls back to the system Arabic font. Semantic
  colours match the spec (#0A84FF dark accent, pure-black dark
  background, #F2F2F7 light grouped background).
- **No-blur fallback:** the app's glass is simulated frosted surfaces
  (translucent fill + hairline border) — i.e. the spec's mandatory
  no-blur fallback is the only rendering path, so it behaves identically
  on battery-saver / weak-GPU / API 29–30 devices, with theme-token
  contrast in both modes.
- Honest residuals: cards use the app's established 24–28dp radii (the
  app-specific locked spec from v1.0.0) rather than the generic 16–20dp;
  tab content does not scroll under the floating bar (bar sits in the
  layout column); Material ripple remains on some tappables; system
  dialogs (AlertDialog) are platform-styled, as in v1.0.0.

## Final name + logo (Ahmed's binding decision, 2026-11-30)
- **Official name: «مانجتي» / Mangaty.** `app_name` = "Mangaty" (EN) /
  «مانجتي» (AR) — verified in the final APK badging
  (`application-label:'Mangaty'`, `application-label-ar:'مانجتي'`); the
  app-lock prompt title follows the same names. The package stays
  `com.ahmed.mangareader` so v1.1.0 installs over v1.0.0; the GitHub
  repo name and the `sources.json` raw URL stay "MangaReader" (internal
  only, per Ahmed).
- **Downloads folder renamed with a safe migration:**
  `APP_DOWNLOADS_FOLDER` is now `"Mangaty"`. On every cold start
  `DownloadsRepository.migrateLegacyDownloadsFolder()` rewrites the
  MediaStore `RELATIVE_PATH` of every app-owned entry from
  `Download/MangaReader/…` to `Download/Mangaty/…` — files move in
  place, their content URIs (what the download records point at) stay
  valid, nothing is lost; the pass is idempotent (no rows match the
  legacy prefix after the move). User-picked SAF locations are
  untouched (they were the user's own choice).
- **New official logo integrated:** Ahmed's approved AI artwork
  (glass open book on black with violet/blue glow, 1600×1600) is now
  the launcher icon: adaptive icon = black background + the artwork as
  foreground PNGs at every density (108dp canvas: 108–432 px), plus
  legacy `ic_launcher`/`ic_launcher_round` PNGs at every density
  (48–192 px) generated from the same image. The v1.0.0 placeholder
  vector foreground was removed. The notification small icon stays the
  monochrome vector, as before. Verified in the final APK's resource
  table (`mipmap/ic_launcher`, `ic_launcher_foreground`,
  `ic_launcher_round` all present as per-density PNGs).

## Checklist verification (APK-ERROR-CHECKLIST applied section by section)
| Check | Result |
|---|---|
| Backend tests (local harness) | 70/70 green |
| Backend tests (Gradle `:backend:test`) | 70 run, 0 failed |
| `:app:assembleDebug` | green |
| `:app:assembleRelease` (incl. lint vital) | green |
| Package identity (aapt badging) | `com.ahmed.mangareader`, versionCode **2**, versionName **1.1.0** |
| minSdk / targetSdk | 29 / 35 |
| Signer certificate | `DB:CA:65:EC:12:C4:66:4B:…:2A:AB:8A:0B` (CN=MangaReader) — **identical to v1.0.0 → installs over it** |
| Signature schemes | v3 = true (v1/v2 false is EXPECTED at minSdk ≥ 28 per checklist; same profile as the installed v1.0.0) |
| ABI | `lib/` = **arm64-v8a only** |
| zipalign | `zipalign -c 4` OK; native libs page-aligned (`-p 4096` input verified) |
| ZIP integrity | `unzip -t` clean |
| Final APK | `packaging/MangaReader-v1.1.0.apk` — 55,488,822 bytes — SHA-256 `0c77a607b616cc1bee65ab6f47949bd6441fd33de2f9bb816ba82bd183276b0a` (rebuilt after the Mangaty rename + logo; an earlier pre-rename build with SHA `3922a6f3…` was superseded and discarded) |
| Launcher label | `Mangaty` / `مانجتي` (ar) in badging |
| Bottom bar | exactly 5 items (unchanged rule) |
| Sources visibility | only inside Settings → إدارة المصادر (unchanged rule) |
| Keystore | same fixed `signing/mangareader.jks`; signing/ never uploaded |

New incidents recorded in the checklist during this build (rule +
incident + date): shared-Gradle-home journal-lock contention between
parallel agents (isolated `GRADLE_USER_HOME` seeded with the cache is
the fix), egress CA rotating twice in one day, SDK components
disappearing between sessions, and aapt2's misleading
"Invalid unicode escape" error for unescaped apostrophes.

## Honest gaps / not verified on a device
- Everything above is code- and build-verified; the on-device verdict
  (visual contrast, biometric prompt, notification delivery on XOS,
  battery-exemption flow, webtoon auto-switch on a real manhwa) is
  Ahmed's, as always.
- Dilar's reader remains blocked by that site's encrypted session
  (426 DH_REQUIRED) — unchanged from v1.0.0, not defeated.
- Reader "بدون" transition makes programmatic page jumps instant; a
  user's own swipe still uses the pager's physics.
- The update checker polls the GitHub API unauthenticated (60 req/h per
  IP shared egress) — throttled to once a day in-app; a failed poll is
  silent and retries next day.
