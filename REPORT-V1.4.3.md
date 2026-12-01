# Manga Tower v1.4.3 — Report

Built 2026-12-01 on the v1.4.2 base. Two user-reported fixes, plus the two
addenda Ahmed ordered mid-build (Tachiyomi/Mihon pattern for huge chapter
lists; new Keiyoushi Arabic sources). All v1.4.x features and CrashRecorder
kept. No GitHub Release created (per standing instruction).

## Identity (verified from the APK file itself)

- File: `packaging/MangaTower-v1.4.3.apk` — 56,484,374 bytes
- SHA-256: `5d63eabd4171963426458b55805d6d120499b4d731ea5ed76b618b28dabd8f0f`
- Package `com.ahmed.mangatower`, versionCode **12**, versionName **1.4.3**
- Signer cert SHA-256 `dbca65ec12c4664bb7f5c0582bf72bbfd998c8f10c4c5af3cc66e7aa2aab8a0b`
  (the fixed keystore — installs over v1.4.2, data preserved)
- arm64-v8a only; same zipalign + manual apksigner (v1+v2+v3) recipe as always
- Tests: **189/189 green** (v1.4.2: 171; +18 new). `grep weight(0` clean.
- Note: `zipalign -c` on the signed APK reports the same entry offsets as
  v1.4.2's delivered APK (checked side by side — identical recipe property,
  not a v1.4.3 regression; the aligned pre-sign APK verifies clean, and
  v1.4.2 with the same property is device-proven).

## Fix 1 — the entry source becomes the work's primary source

Ahmed's report: opening a work from a specific source's browse/search let
the unified deep check replace it with the "most chapters" copy.

- `WorkTarget` gains `fromSourceContext`, set **only** at the single
  source-context entry point (SourcesScreens — that screen's grid serves
  both source browse and in-source search). Unified search, Latest,
  Favourites, History, continue-reading and notification entries keep the
  default `false` and behave exactly as before.
- New pure policy `DefaultSourcePolicy` (backend, search package):
  entry pinning (source-context only, overwrites an older pin — the source
  you came in through is primary now), and precedence
  manual pick > per-work pin > global preference > none.
- `WorkScreen`'s load effect persists the entry pin FIRST, through the
  exact v1.4.0 pin write pattern (`perWorkSourceOverride` +
  `perWorkSourcePinnedAt`, unpin tombstone removed) + `cloudSync.scheduleSync()`,
  so it is kept and synced via `work_sources` like a manual pin. The
  resolver is then called with the fresh in-effect pin (not the
  composition-captured value, which cannot see the write yet), so the deep
  check and the most-chapters rule can never override the entry source.
  Its chip shows the pin badge and its chapters are the default — the same
  UX as a manual v1.4.0 pin. Manual switching and «تلقائي» (Auto, which
  clears the pin with a tombstone) work exactly as in v1.4.0.
- Tests: `DefaultSourcePolicyTest` — 9 tests covering every entry path
  (source-context pin / overwrite / no-op, unified-search never pins,
  general entry preserves an existing pin, missing id, precedence chain).

## Fix 2 — Team X chapter list truncated (41 of ~961)

Root cause: olympustaff renders chapters as `div.chapter-card` elements
and paginates them; the old parser scanned only the first document's
anchors.

- New parser follows Keiyoushi's TeamX extension (the approved reference):
  cards parsed for `data-number`, `data-date` (unix s → ms),
  `div.chapter-info div.chapter-title`; locked cards (buy-modal anchor
  `href="#"`, `span.locked` badge) are **flagged, not skipped** (our app
  flags locked chapters; Keiyoushi skips them) and get a synthesised
  `/series/<slug>/<number>` URL since they carry no real anchor. Chapter
  names follow Keiyoushi's rule: «الفصل N» plus " - title" only when the
  title is a real subtitle, not a restated number.
- Pagination: last page from `ul.pagination a.page-link`; pages fetched as
  `<series>?page=N` and merged (dedupe by URL, stable newest-first sort),
  stopping on exhaustion (a page adding nothing new). The legacy anchor
  scan is kept and merged as a fallback for non-card markup.
- **Honesty:** olympustaff.com is behind a Cloudflare managed challenge
  from the build network, so no live end-to-end proof was possible here.
  Proof = multi-page fixtures modelled on the real series page saved in
  `research/olympus_series.html` + the reference extension's mechanism.
  `TeamXParserTest` — 5 tests (card fields, locked synthesis, last-page,
  3-page merge/dedupe/sort, legacy anchors, name builder).

## Addendum A — the Tachiyomi/Mihon pattern for huge chapter lists

Per heavy-chapter source, the adopted mechanism vs the reference:

| Source | Mechanism now | Reference approach |
|---|---|---|
| Madara (Lek family) | **Bulk first**: `admin-ajax?action=manga_get_chapters` returns the whole list in ONE response; pagination only as fallback | wp-manga's own bulk endpoint; Keiyoushi themes that lazy-load use it the same way |
| Madara (3asq & generic) | Inline → `ajax/chapters/` → `?t=N` pages until the site's own page count, now stopping on **exhaustion** (empty-gain page), guard raised 100 → 500 pages (runaway guard only) | Keiyoushi's 2026-10-24 3asq fix (same endpoint/walk) |
| Team X | Card pagination to the site's last page + exhaustion stop (guard 1000) | Keiyoushi TeamX: same `?page=N` card walk |
| Swat | API pages while `hasNext`; arbitrary cap 40 pages **removed** (500-page runaway guard) | Keiyoushi MangaSwat: same DRF-style next-driven walk |
| ProComic | API pages until the API's own `total` / empty page; hard stop at page 20 **removed** (200-page runaway guard = 20,000 chapters) | API-total-driven, as the site's own client |
| MangaTime | Single tRPC call with `limit=1000` (the API's one-shot design; proven 379 chapters) | Keiyoushi MangaTime: same single call |
| Dilar | Single API call — the response carries `totalItems` equal to the chapters array size (verified on a real captured response: 146 = 146), i.e. complete by design | Keiyoushi Dilar: same single call |
| Azora | `/api/post` embedded list, `/api/chapters` fallback when `totalChapterCount` exceeds it (already correct, unchanged) | Site's own client behaviour |
| MangaDar | Embedded-JSON chapters with Madara fallback (unchanged; Cloudflare-gated, device verdict pending) | Keiyoushi MangaDar: same |

UI: the chapters screen already renders with a keyed `LazyColumn`
(ChaptersScreen), so 1000+ chapter lists scroll without composing the
whole list — no UI change needed.

## Addendum B — new sources from Keiyoushi's Arabic list

Evaluated all **62** Arabic extensions in Keiyoushi's current index
(name, home URL, content warning) and live-probed every plausible
candidate from the build network on 2026-12-01.

### Added (4 sources + 2 mirrors)

| Source | Engine | Evidence |
|---|---|---|
| **Niji Translations** (niji-translations.com) | Madara | Live-verified: 17 listing cards on /manga/, series details (post-title + data-id) on a real series page |
| **Hizo Manga** (hizomanga.net) | Madara, `mangaPath=content`, `listingPath=series` (new config knob) | Live-verified: 30 listing cards, series details, **119 inline chapters** on one series page. Its admin-ajax bulk endpoint rejected our probe (HTTP 400) → chapters stay on the inline/ajax path |
| **Anyone Manga** (anyonemanga.com) | Madara, `needsCaptcha` | Keiyoushi's build file declares `theme=madara`; homepage live; series pages Cloudflare-gated from the build network → enters via the WebView verification flow; full-chain verdict = Ahmed's device (MangaDar precedent) |
| **Detective Conan Ar** (manga.detectiveconanar.com) | Madara, `needsCaptcha` | Keiyoushi declares `theme=madara`; Cloudflare-gated here → verification flow; device verdict pending |
| MangaLek mirrors | — | `sparkmanga.net` + `manga-lionz.org` added to the family's domain list: both are Keiyoushi's current index domains for the family and answer with the same WebShield gate page as mangalik.net |

New sources ship in both `sources.json` copies (bundled + remote config),
so they also reach the app through the remote-config channel. Pinned by
`BundledSourcesTest` (4 tests).

### Rejected, with reasons

- **Adult / BL (out of scope for this app)** — Keiyoushi flags them NSFW
  or they are BL-specific: arabmanhwa, arabtaku, arabtoons, arbxcomix,
  goonscans, yonabar, mangahub (mangaxhentai), arabshentai (mangabab),
  arhentai, hentailek, hentaislayer, paradisebl, peachbl, empirewebtoon,
  yurimoonsub.
- **Blogger-based custom themes** (need dedicated parsers; not our
  generic engines): comicverse, lonertranslations, mangaailand,
  mangaorigin, manhatok, murim, oduto, reuomanga, yokai, xsanomanga.
- **Custom non-Madara platforms** (dedicated Keiyoushi parsers; beyond a
  config/engine patch): alkhariqun, ariatoon, comicsgate (2.7 KB shell),
  despairmanga, eshadow (Next.js), kawiimanga (Next.js), mangaar,
  mangatales, mangatik, mangatuk (Next.js), onma, rocksmanga (hybrid),
  duskoryvile (WordPress but no public listing structure found),
  lavascans (WordPress, but chapters are root-level posts and the reader
  markup is non-Madara — needs its own parser).
- **Cloudflare-gated AND not a generic theme we run**: areamanga and
  hijala (theme=mangathemesia), mangatek (standalone custom parser).
- **Dead/unreachable from the build network**: mangacloud.online,
  stellarsaber.pro.
- **Already ours**: azora, dilar, manga3asq, mangadar, mangatime,
  mangaswat (Swat), procomic, teamx, and the whole Lek family
  (mangalek/mangalink/mangalionz/mangaspark/mangastarz).

## Push

Push batches prepared in `~/workspace/mt-push-manifest-v143/`
(all_paths.json + batch*.nul). Push attempted via the GitHub connector;
see the delivery message for the resulting head SHA or the exact batches
still awaiting approval. No GitHub Release was created.

## Still awaiting Ahmed's device verdict

- Team X: open Demonic Emperor after one verification — expect ~961
  chapters instead of 41.
- Fix 1: open a work from a source's own tab — that source must stay
  primary (pin badge on its chip); opening from unified search unchanged.
- New sources: Niji + Hizo should just work; Anyone Manga + Detective
  Conan need one WebView verification first, like MangaDar/Team X.
- Everything outstanding from v1.4.2 (ProComic/MangaDar verification,
  Dilar rendered reading, Google sign-in) is unaffected.
