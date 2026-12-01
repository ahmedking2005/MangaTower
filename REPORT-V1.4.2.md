# MangaTower v1.4.2 (versionCode 11) — Sources & Verification Fix Release

Built 2026-12-01 on top of v1.4.1. This release fixes the verification
loop, moves Swat to its new home, adds two sources Ahmed asked for
(MangaDar, Manga Time), applies the documented SOURCES-AUDIT-2026-12-01
updates, and turns Dilar into a readable source via a rendered-reader
WebView. CrashRecorder and every v1.4.x feature are kept; same fixed
keystore and packaging recipe as always.

## APK identity (verified from the file itself)

- Package `com.ahmed.mangatower`, versionCode **11**, versionName **1.4.2**
- File: `packaging/MangaTower-v1.4.2.apk` — **56,463,894 bytes**
- SHA-256: `a59b06dffd75476118cc1cf574e0d1e97d3383108aeb64d85b0e431e9a946431`
- Signer cert SHA-256: `dbca65ec12c4664bb7f5c0582bf72bbfd998c8f10c4f5af3cc66e7aa2aab8a0b`
  (the fixed MangaTower key — installs over v1.4.1, data preserved)
- `lib/` contains **arm64-v8a only**; zipalign -p 4096 verified
- Unit tests: **171/171 green** (was 164; +7 new). `grep "weight(0"` over
  app+backend sources: **0 hits** (the v1.3.1 search-crash class stays dead).

## Live proof (through the real backend code, 2026-12-01, build network)

| Source | Result |
|---|---|
| Swat | latest (releases feed) 20 · search 12 · details ✓ · chapters 221 · pages 18 real image URLs |
| Manga Time | latest 18 · search 13 · details ✓ · chapters 201 · pages 29 real image URLs |
| Dilar | latest 20 · chapters ✓ (URL carries `?release=`) · pageList hands over the rendered-reader URL |
| Manga 3asq | **700 chapters** for a 700-chapter series (was 50 before the pagination fix) |
| Team X | surfaces as **CHALLENGE** (verification state), not a generic load failure |
| MangaDar | surfaces as **CHALLENGE** (verification state), not a generic load failure |

## The verification-loop root cause — FIXED (all sources)

Cloudflare's `cf_clearance` cookie is bound to the exact User-Agent that
earned it. The app was harvesting cookies in the WebView (real device UA)
but replaying them from OkHttp with a fabricated constant UA
(`MangaHttpClient.DEFAULT_UA`), so the site rejected the clearance and
demanded verification forever — exactly the loop in Ahmed's ProComic video.

- At startup the app now captures the device's **real** WebView UA
  (`WebSettings.getDefaultUserAgent`) into a persisted `UserAgentStore`.
- `MangaHttpClient` sends that UA on **every** request (parser + Coil
  image loads share the client), and the store is refreshed after every
  successful verification harvest. The old constant remains only as a
  last-resort fallback when capture is impossible.
- `CaptchaScreen` no longer closes silently: after harvesting cookies
  (from the target URL, the WebView's current URL, and the source's base
  URL, with flush), it runs a **real request through the source's own
  path** (`latestUpdates(1)`). Only on success does it close; on failure
  it stays open with a clear localised message («لسه التحقق ما اتقبلش —
  كمّل التحدي في الصفحة وحاول تاني»). ProComic's Turnstile token is
  extracted in the same pass.
- WebView "shape" complaint fixed: the verification (and rendered-reader)
  WebViews now use full browser settings — `useWideViewPort`,
  `loadWithOverviewMode`, zoom support (built-in controls, no on-screen
  buttons), `textZoom = 100`, DOM storage, third-party cookies — so
  sites render as they do in Chrome.
- A new `ChallengeClassifier` turns Cloudflare refusals (403 +
  `Cf-Mitigated: challenge`, "Just a moment…" pages, etc.) into a proper
  **"needs verification"** state with a verify button everywhere, instead
  of the generic "couldn't load this source". Plain JSON API errors
  (e.g. ProComic's token message) are NOT misclassified as challenges.

## Per-source sections

### ProComic
- The Turnstile widget lives on **`/ar/series`** (found in the site's own
  JS bundle; header `x-turnstile-token`, sitekey in the bundle). The
  verification button now opens that page, not the homepage.
- Two real bugs fixed: the harvested token was stored but **never sent**;
  it is now attached as the `x-turnstile-token` header on API calls.
  And the source no longer blocks browsing pre-emptively — content loads
  first, verification is requested only when the API actually refuses.
- Token lifetime is ~5 minutes (the site's rule, same as Keiyoushi's
  design); expiry now re-enters the verification state for that request
  instead of wedging the whole source.
- Mirror **procomic.net** added (SOURCES-AUDIT: live, redirects to /ar).
- Device verdict pending: solve once on Ahmed's phone, then browse/search.

### Team X (olympustaff.com)
- Confirmed behind a Cloudflare managed challenge (403 +
  `Cf-Mitigated: challenge`). `needsCaptcha=true` is now set, and CF
  refusals surface as the verification state (proven live: CHALLENGE).
- After one WebView pass on the device, the harvested cookies (bound to
  the device's real UA — see the root-cause fix) are reused by the
  parser. Final verdict is Ahmed's device; nothing more can be proven
  from a datacenter network Cloudflare distrusts.

### Swat — MOVED, parser rebuilt, proven live
- Every old domain is dead/parked/stopped. The team's Telegram channel
  points to **meshmanga.com** ("Swat Manga") — now the source's primary
  (and remotely-updatable) domain.
- meshmanga.com is a Next.js shell; the data is the team's public REST
  API at `https://appswat.com/v2/api/v2/`. The parser was rewritten
  against it and **fully proven live**: list/search/details/chapters/
  pages all return real data (a 221-chapter series, real page images).
- Per the audit: latest updates now come from the dedicated
  **`series/releases/`** feed, and API calls are **paced to ~1/second**
  (Keiyoushi parity).
- Two live drifts found by the proof run and fixed: `author`/`artist`
  arrive sometimes as objects (`{"id":…,"name":…}`), now decoded either
  way.
- If the API ever becomes unreachable, the source shows an honest
  "site is down on the site's side" state instead of a misleading
  empty page (`SourceSiteDownException`).

### Dilar — readable now, via the rendered web reader
- Browse/search/details/chapters stay on the public API — all retested
  live (200s). One real drift fixed: `synonyms.arabic` arrives as a
  plain **string** for some series (it killed the whole listing);
  string-or-list is now accepted. One automatic retry on transient
  network errors was added, and transport failure after the retry
  surfaces as the honest site-down state.
- The reader API still answers **426 DH_REQUIRED** (encrypted session,
  rotating keys). Following Keiyoushi's 2026-11-30 approach, the app no
  longer uses it: chapter URLs now carry the release id, `pageList`
  hands over the site's own web-reader URL
  (`/reader/<series>/<chapter>?release=<id>`), and the reader opens it
  in an in-app WebView, lets it render, scrolls to trigger lazy loads,
  and reads back the page image URLs (uploads/CDN paths, DOM order)
  into the normal reader pipeline. Bounded at 90 s with an honest
  failure message («تعذّر تجهيز صفحات الفصل من الموقع») if no pages
  appear. Chapter **downloads** still resolve pages headlessly and so
  still surface the session-required state for Dilar — the rendered
  path is a reader-screen flow; documented here honestly.
- Device verdict pending for the rendered extraction itself (the reader
  page only renders its images in a real browser session).

### MangaLek (control case for the verification path)
- The WebShield verification flow is unchanged and now benefits from
  the real-UA fix like every source.
- **Mirror refresh (SOURCES-AUDIT, config-only):** the dead mirrors
  mangaspark.com, mangalionz.com, mangalink.io (404, confirmed) and
  starzmanga.com (unverified redirect) are **removed**. The domain list
  is now Keiyoushi's tested set: **mangalik.net** (primary) +
  lekmanga.online + like-manga.net + lekmanga.site + manga-leko.site +
  **starzmanga.net** (verified live, kept) + lekmanga.net **last**
  (it 301-redirects to mangalik.net anyway — kept as a harmless alias,
  documented choice). `mirrorDomains` is emptied because this app's
  failover cycles the `domains` list; every live mirror now sits in
  `domains` where it is actually tried.
- Protected domains confirmation (Ahmed's note): **azorafly.com**
  remains Azora's primary domain, **mangalik.net** remains MangaLek's
  primary, **starzmanga.net** remains in the MangaLek family — present
  and unweakened in the final local + pushed `sources.json`.

### Azora
- Untouched parser (audit: matches the reference, API proven live).
  Config cleanup only: **azoramanga.com removed** (no longer answers);
  azorafly.com primary + azoramoon.com (301 → azorafly) remain.

### ARES
- Untouched parser (audit: fl-ares.com SSR proven live). Config
  cleanup only: **aresmanga.com removed** (no longer answers);
  fl-ares.com is the sole domain.

### Manga 3asq — chapter-list pagination FIXED
- Keiyoushi's latest 3asq fix was "fetch all chapter pages"; ours now
  does the same: Madara chapter lists are paginated (3asq serves 50
  chapters per page via `POST ajax/chapters/?t=<page>`, discovered live
  from the response's `div.pagination a[data-page]`). The parser follows
  every page (cap 100) and merges. **Proven live: 700/700 chapters** for
  Naruto Digital Colored (previously 50). The fix lives in the shared
  Madara engine, so every Madara source benefits.

### MangaDar — NEW source (mangadar.com)
- Added at Ahmed's request with `needsCaptcha=true`; enters through the
  fixed verification flow.
- Engine correction from the audit: the site runs wp-manga with the
  **MangaVerse theme**, not raw Madara — so it gets a dedicated engine
  (`mangaverse`): search via `admin-ajax.php?action=mangaverse_search`,
  chapters read from **JSON embedded in the series page**, with
  Madara-style listing/details/pages as the base and fallbacks.
- Honest limit: the site is behind a Cloudflare managed challenge and
  **nothing could be fetched live from the build network** (proven:
  CHALLENGE state surfaces correctly). The parsers are written
  defensively (loose JSON walking + HTML fallbacks, unit-tested against
  the documented shapes), but the engine identification rests on the
  audit's Keiyoushi evidence — the final verdict is Ahmed's device
  after one verification pass.

### Manga Time — NEW source (mangatime.org)
- Added at Ahmed's request. A React SPA over a public **tRPC API**;
  the parser uses `homepage.getPopularUpdates`, `content.search`
  (input key must be `query`), `content.getSeriesBySlug`,
  `content.getChapters` (limit 1000 = full list), and
  `content.getChapterPagesWeb`. **Fully proven live**: latest 18,
  search 13, details, 201 chapters, 29 pages with real image URLs.
  Premium/blocked chapters are flagged, never bypassed.

## Config changes summary (both `sources.json` copies, byte-identical)

10 sources. Swat → meshmanga.com; Team X `needsCaptcha=true`; ProComic
+ procomic.net mirror; MangaLek mirrors refreshed (above); Azora −
azoramanga.com; ARES − aresmanga.com; MangaDar added (engine
`mangaverse`, needsCaptcha); Manga Time added (engine `mangatime`).

## What still depends on Ahmed's device + network

- ProComic token solve, Team X and MangaDar verification passes
  (Cloudflare distrusts the build network by design).
- MangaDar's MangaVerse shapes — first real exercise happens on-device.
- Dilar's rendered-reader extraction in a real WebView session.
- Everything else was proven live from here through the real code.
