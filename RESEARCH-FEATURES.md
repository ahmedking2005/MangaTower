# RESEARCH-FEATURES — MangaReader: open-source feature mining + real user complaints

Date: 2026-11-30 · Researched by web search + project docs/READMEs + store-review aggregations.
Scope note: "Already covered" is judged against **v1.0.0 shipped** (see UI-REPORT.md / BACKEND-REPORT.md)
**plus the v1.1 round already in progress** (contrast fix, start/continue button + continue card,
download all/unread, genres/status/reading-time, separate chapters screen, reader settings sheet +
centre-tap overlay, new-chapter notifications, reading stats, app lock, reader backgrounds/tap zones,
new-chapter badges, full source management incl. custom Madara sites).
Effort key: **S** = days, fits a polish release · **M** = a focused feature round · **L** = its own project phase.

---

# TRACK 1 — Feature ideas from open-source readers that we do NOT (fully) have

### 1.1 Tracker integration (AniList · MyAnimeList · Kitsu · Shikimori · MangaUpdates)
- **What:** Log in to a tracking service; the app pushes your read progress (and optionally pulls it back — Komikku does 2-way sync), so your list survives any app/device and is visible on the web.
- **Who has it:** Mihon (9 trackers incl. MangaUpdates, Bangumi, Comick), Komikku (2-way), Kotatsu/Kototoro (Shikimori, AniList, MAL, Kitsu).
- **Why users love it:** It is the ecosystem's insurance policy — Tachiyomi's death in Jan 2024 hurt far less for users whose lists lived on AniList/MAL. Also powers recommendations.
- **Effort:** L (OAuth per service, mapping our works to tracker IDs is the hard part — Arabic sources rarely carry tracker IDs, so matching is title-based and fuzzy).
- **Covered?** ❌ No. Our backup is local-file only.

### 1.2 Source migration for a library entry
- **What:** One tap moves a favourited work from its current source to another source, carrying read chapters, position and history.
- **Who has it:** Mihon, Aniyomi (explicit "Migrate" flow), Komikku (incl. range-selection mass migration).
- **Why users love it:** Sources die constantly; migration is the difference between "re-bind in seconds" and "lose 200 chapters of progress".
- **Effort:** M — our entity model (stable workId + per-source bindings + per-work pin) already holds everything needed; what's missing is the guided UI ("this source stopped responding → pick a replacement copy").
- **Covered?** ⚠️ Partially — bindings and per-work source pinning exist, and ChapterSync tolerates renumbering, but there is no migration flow and no proactive "source looks dead, migrate?" prompt.

### 1.3 Auto-download new chapters when updates are found
- **What:** When the scheduled update check finds new chapters for works in chosen lists/categories, it downloads them automatically (Wi-Fi-only option), ready to read offline.
- **Who has it:** Mihon (per-category auto-download), Kotatsu.
- **Why users love it:** The commute scenario — chapters are simply *there* in the morning. Mihon's own FAQ steers users to it.
- **Effort:** M — we already have the update scheduler, the notifications (v1.1) and the DownloadManager queue; this is wiring + a per-list toggle + storage guardrails.
- **Covered?** ⚠️ Partially — v1.1 notifies about new chapters but does not fetch them.

### 1.4 Delete downloaded chapters after reading (keep last N)
- **What:** Setting: after a chapter is marked read, delete its download, always keeping the most recent N downloaded chapters of the series.
- **Who has it:** Mihon/Tachiyomi (DownloadPendingDeleter), fork changelogs keep re-adding/fixing it — a perennial request.
- **Why users love it:** Downloads silently grow to gigabytes (see complaint 2.8); this is the set-and-forget fix.
- **Effort:** S — DownloadManager + read-state already exist; needs a deferred-delete queue and a "protect bookmarked chapters" guard (Tachiyomi learned that one the hard way, issue #2082).
- **Covered?** ❌ No — deletion is manual per chapter today.

### 1.5 Download-ahead while reading
- **What:** While you read chapter N online, the app quietly downloads N+1…N+k so page turns never wait on the network.
- **Who has it:** Mihon ("Auto download while reading" — recommended in its FAQ as the polite alternative to bulk downloads).
- **Why users love it:** Kills the two biggest reading pains at once: mid-chapter stalls and bulk-download rate limits.
- **Effort:** S/M — reader already preloads pages; extending the horizon to whole next chapters via the existing queue is incremental.
- **Covered?** ❌ No (page preload only, within the open chapter).

### 1.6 Upcoming-chapter calendar / release prediction
- **What:** A calendar view predicting when each library series' next chapter lands, learned from its release history.
- **Who has it:** Mihon (Upcoming calendar; its smart-update engine is built on the same prediction).
- **Why users love it:** Turns "check the app ten times a day" into one glance; also explains *why* a series wasn't checked yet.
- **Effort:** M — needs release-date capture per chapter (some of our sources expose dates; Madara does) + a simple cadence model.
- **Covered?** ❌ No. Our UpdateScheduler uses status-based intervals + jitter, invisible to the user.

### 1.7 A real "new chapters" feed with bulk actions
- **What:** A chronological feed of *only the chapters that are new to your library* (not the sources' global latest), each row actionable: download, mark read, bookmark — in bulk.
- **Who has it:** Mihon Updates tab, Kotatsu updates feed, Komikku (grouped by entry).
- **Why users love it:** It's the daily-driver screen for ongoing series; our Latest page answers a different question ("what did the sites publish?").
- **Effort:** M — v1.1 badges + notifications prove the detection exists; the feed is a presentation of update-check results we currently throw away.
- **Covered?** ⚠️ Partially — Latest = sources' global feed; badges show counts; no per-library new-chapter list.

### 1.8 Incognito mode (pause history & progress recording)
- **What:** A quick toggle: while on, nothing is written to History and no progress is saved; a persistent banner reminds you it's on.
- **Who has it:** Tachiyomi/Mihon (born as feature request #3772 "option to turn off history"), Kotatsu-Redo.
- **Why users love it:** Reading something you don't want in your history/shared-device record; also "sampling" a series without polluting stats/recommendations.
- **Effort:** S — a flag checked at the two write points (history + progress) + a banner.
- **Covered?** ❌ No.

### 1.9 Hidden / locked lists
- **What:** Mark a favourites list as hidden: it disappears from the UI until unlocked with fingerprint/PIN.
- **Who has it:** Komikku (hidden categories "for nosy people"), plus its lewd filter.
- **Why users love it:** Shared phones and curious siblings are a real use case, especially in our region.
- **Effort:** S — v1.1 adds a global app lock; per-list hiding reuses the same gate.
- **Covered?** ⚠️ Partially — v1.1 locks the whole app, not individual lists.

### 1.10 Automatic webtoon detection per series
- **What:** The reader inspects page aspect ratios and auto-switches a series to webtoon (long-strip) mode — and remembers it — instead of the user setting it manually.
- **Who has it:** TachiyomiSY/Komikku (headline SY feature).
- **Why users love it:** Arabic sources are manhwa-heavy; most series Ahmed's users open *are* webtoons, so the default paged mode is wrong most of the time until fixed by hand.
- **Effort:** S/M — page dimensions are known after the first page loads; a tall-aspect heuristic + per-work override (v1.1 already stores per-work reader settings).
- **Covered?** ❌ No — mode is global or manually per-work (v1.1).

### 1.11 Recommendations: related titles + "Because you read…"
- **What:** On a work page, a "related / readers also read" row (from the source site's own related section, or MAL/AniList data); on Home/Latest, personalised rows built from your reading genres.
- **Who has it:** Komikku (Suggestions from the source site for *every* source — its signature feature), TachiyomiSY (MAL/AniList recommendations), Kotatsu-Redo (a full Explore screen: "For You" rows + Top 100 of day/week/month, genre-filterable).
- **Why users love it:** Discovery is the weakest part of every reader; finishing a series and instantly getting a good next one is the feature users describe as "smart".
- **Effort:** M/L — Madara sites (most of our sources) render a related-series block we don't currently parse; a local "because you read" row can be built from genres we already fetch in v1.1.
- **Covered?** ❌ No discovery beyond Latest + search.

### 1.12 Reader: automatic white-margin cropping
- **What:** Detect and trim blank page borders so the art fills the screen, especially valuable for scanned manga pages.
- **Who has it:** Mihon (auto border crop), Kotatsu ("smart cropping tools").
- **Why users love it:** Pages get visibly bigger with zero effort; on small phones it's the difference between squinting and reading.
- **Effort:** M — edge-scan on decoded bitmaps, cached per page; must be a toggle (some art uses white space deliberately).
- **Covered?** ❌ No.

### 1.13 Reader: double-page spreads — split or pair
- **What:** In landscape, show two pages side by side like a printed volume; conversely, split a joined double-page image back into two pages.
- **Who has it:** Mihon (both directions).
- **Why users love it:** Tablet/foldable owners and spread-heavy manga (seinen action spreads read wrong as single pages).
- **Effort:** M.
- **Covered?** ❌ No — single page only, any orientation.

### 1.14 Reader: colour filters & smart background
- **What:** Grayscale, invert, sepia and custom brightness/contrast filters; "smart background" that tints the reader background from the current page's edge colour.
- **Who has it:** Mihon (colour filters), TachiyomiSY (smart background per reading mode).
- **Why users love it:** Night reading comfort (invert for white-heavy pages), and grayscale measurably saves battery on OLED.
- **Effort:** S — Compose colour matrices over the page image; background tint samples the bitmap edge.
- **Covered?** ⚠️ Partially — v1.1 adds fixed reader backgrounds, not filters or adaptive tint.

### 1.15 Page-level bookmarks
- **What:** Bookmark a *specific page* inside a chapter ("that scene"), listed per work, tap to jump back to it.
- **Who has it:** Requested loudly by users of store apps (a Manga Monster reviewer begs for it verbatim: "I want to bookmark a page WITHIN the chapter… to reread my favourite parts"); Kotatsu's bookmarks are the closest mainstream implementation.
- **Why users love it:** Fight scenes, confessions, plot twists — readers re-read *moments*, not chapters.
- **Effort:** S — (workId, chapterId, pageIndex, thumbnail) rows in the library store + a list UI.
- **Covered?** ❌ No — our bookmarks are chapter-level (v1.1 chapter drawer bookmark).

### 1.16 Erase gesture for scanlator credit/ad pages
- **What:** Rub over a recurring non-story image (scan group credit page, Discord promo, "read at our site" banner) once; the app fingerprints it and auto-hides it in every chapter of every series, with an un-hide screen.
- **Who has it:** Kotatsu-Redo v9.8.6 (Nov 2026) — its headline new feature; nobody else has it.
- **Why users love it:** Arabic scanlation chapters almost always carry 1–3 promo pages; removing them forever is a daily delight, and it's a genuine differentiator.
- **Effort:** M/L — perceptual image hashing + a hidden-images store (Redo includes them in backups).
- **Covered?** ❌ No.

### 1.17 Animated pages (GIF / animated WebP) in the reader
- **What:** Pages that are GIFs or animated WebPs actually animate, including in webtoon mode and when zoomed.
- **Who has it:** Kotatsu-Redo (added Nov 2026, Android 9+).
- **Why users love it:** A small but growing set of manhwa use animated panels; in other readers they show as frozen first frames.
- **Effort:** S — Coil (already our image loader) has a GIF decoder; it's mostly enabling + testing.
- **Covered?** ❌ Not verified — likely static today.

### 1.18 Custom covers + work-info editing
- **What:** Long-press a work: set a custom cover from the gallery, share/save the cover, edit the displayed title/author.
- **Who has it:** TachiyomiSY/Komikku ("Manga info edit", "Cover view + share and save").
- **Why users love it:** Fixes ugly/wrong covers and Arabic-vs-English title preferences; custom covers make a big library feel personal.
- **Effort:** S.
- **Covered?** ❌ No.

### 1.19 Multi-select / bulk operations everywhere
- **What:** Long-press to multi-select works or chapters: bulk favourite, bulk assign-to-list, bulk download, bulk mark read/unread, bulk delete downloads — with duplicate-add detection ("already in library, skip?").
- **Who has it:** Komikku (bulk-favourite + bulk category change are headline features).
- **Why users love it:** Library housekeeping at 50+ works is unbearable one-by-one.
- **Effort:** S/M — v1.1 adds mark-all-read on the work page; grid-level multi-select is the missing half.
- **Covered?** ⚠️ Partially.

### 1.20 Search history + saved searches
- **What:** The search sheet remembers recent queries; a query can be saved as a standing "feed" that re-runs across sources.
- **Who has it:** Komikku (search history; saved-search feeds), TachiyomiSY (Feed tab of saved searches).
- **Why users love it:** Re-checking "is X translated yet?" weekly is a real ritual; one tap instead of retyping Arabic titles on a phone keyboard.
- **Effort:** S.
- **Covered?** ❌ No — search is stateless today.

### 1.21 Library filters, sorts and cover badges (depth pass)
- **What:** Filter favourites by status / unread / downloaded / has-updates; sort by total chapters or last-checked; optional cover badges showing downloaded-count and unread-count.
- **Who has it:** Mihon (the full matrix, badges are a Display setting).
- **Why users love it:** It's how a 200-work library stays navigable.
- **Effort:** S — v1.1 adds several sorts; filters + badges are the remainder.
- **Covered?** ⚠️ Partially (v1.1: sorts + new-chapter badge; no filters, no download-count badge).

### 1.22 Genre browsing & filtered search
- **What:** Browse by genre/tag per source (Madara exposes genre pages), and filter search results by genre/status — not just title text.
- **Who has it:** Kotatsu ("search by name, genres and more filters" is its pitch), all Madara sites themselves.
- **Why users love it:** "I want a new revenge manhwa" is a more common intent than a known title.
- **Effort:** M — our Madara engine can fetch genre listings; aggregator needs a browse mode distinct from title search.
- **Covered?** ❌ No — search is title-only (genres are display-only from v1.1).

### 1.23 Multi-device sync (WebDAV / cloud folder)
- **What:** Library, history and favourites auto-sync across the user's devices via a WebDAV server or a cloud-synced folder — no account system of ours needed.
- **Who has it:** Kotatsu ("sync across devices on the same account"), Kototoro (WebDAV sync is its headline), Mihon points users at backups for this.
- **Why users love it:** Phone + tablet reading is common; losing your place between them is complaint 2.5's twin.
- **Effort:** L — our backup file is already a complete versioned snapshot, which is 70% of the work; the rest is conflict policy (last-write-wins is acceptable) + a sync transport.
- **Covered?** ❌ No — backup/restore is manual or local-auto only.

### 1.24 Import external CBZ/ZIP the user already owns
- **What:** Home gains "Import": pick CBZ/ZIP files or a folder (e.g. from Manga Epic downloads or a PC) and read them in our reader with progress tracking.
- **Who has it:** Mihon (Local source), Kotatsu ("third-party CBZ archives supported" is a headline feature).
- **Why users love it:** Users arrive with existing collections; an app that can only read what *it* downloaded feels like a walled garden.
- **Effort:** M — our reader already reads CBZ from Downloads; import = indexing foreign files into the library model as a "local" binding.
- **Covered?** ⚠️ Partially — Home shows only app-downloaded CBZs.

### 1.25 Network troubleshooting kit: DNS-over-HTTPS + custom user-agent + clear cookies
- **What:** Advanced settings: built-in DoH (Cloudflare/Google) to bypass ISP-level site blocks, an editable user-agent string, and one-tap clear-cookies/WebView-data per source.
- **Who has it:** Mihon (all three are standard troubleshooting steps in its guides).
- **Why users love it:** Half of all "source not working" threads end at one of these three switches (see complaint 2.3).
- **Effort:** S — OkHttp supports a DoH DNS resolver; UA is one header in our central client; cookie clear already exists per-source in v1.1 source management (app-level clear is the addition).
- **Covered?** ⚠️ Partially — v1.1 source management has per-source cookie clearing + captcha; no DoH/UA.

### 1.26 Searchable settings
- **What:** A search box at the top of Settings that jumps to any option.
- **Who has it:** Tachiyomi (added 2020, PR #3683), Kotatsu-Redo (reorganised settings around it in 2026).
- **Why users love it:** Our settings are already 9 sections and growing with every round (v1.1 adds reader + source-management depth) — findability is becoming our problem too.
- **Effort:** S.
- **Covered?** ❌ No.

### 1.27 "Downloaded only" travel mode
- **What:** One toggle hides everything not downloaded, app-wide.
- **Who has it:** Mihon (banner mode across views).
- **Why users love it:** On a plane / out of data, the app stops showing you things you can't open.
- **Effort:** S — a filter flag on the existing grids.
- **Covered?** ❌ No (Home approximates it for downloads only).

### 1.28 In-app update checker
- **What:** On launch (throttled), check the GitHub releases feed; if a newer version exists, show a dismissible "update available" card with the changelog and a direct APK link; allow skipping a version.
- **Who has it:** Mihon (checks GitHub on launch + every 6 h; v0.21 added per-version skip after user pushback).
- **Why users love it:** Sideloaded apps have no Play Store to update them — users otherwise run broken old builds for months and blame the app (see complaint 2.4).
- **Effort:** S — one JSON fetch against our own repo's releases + version compare.
- **Covered?** ❌ No — and our distribution *is* GitHub releases, so this is table stakes.

### 1.29 Per-work downloaded-size display
- **What:** The work page shows "on device: 143 MB · 12 chapters" next to the download controls.
- **Who has it:** Kototoro (details strip shows local size), Mihon (download badges + storage screens).
- **Why users love it:** Makes storage decisions concrete instead of a scary global bar.
- **Effort:** S — StorageAccounting already walks the tree; per-work is a scoping change.
- **Covered?** ⚠️ Partially — global storage bar exists; per-work doesn't.

### 1.30 First-run coach marks / empty-state guidance
- **What:** One friendly first-launch screen: "Search is up top · sources are automatic · downloads land in Downloads/MangaReader", plus designed empty states with a next action on every page.
- **Who has it:** Learned the hard way by Mihon/Aniyomi — their #1 support burden is users staring at an empty app not knowing setup is required (see complaint 2.10).
- **Why users love it:** Our app works out of the box (built-in sources), which is our biggest structural advantage — a 20-second tour makes sure users *notice*.
- **Effort:** S.
- **Covered?** ⚠️ Partially — no tour; empty states are plain.

---

# TRACK 2 — Recurring user complaints about manga reader apps, and our position

### 2.1 "The ads make it unusable"
- **Severity/commonness:** ★★★★★ — the single dominant complaint across Play/App Store reader apps. Cookie Manga reviews: "2 back-to-back ads every 2 chapters… take you to the app store"; MangaFire sits at **1.83★** with reviews like "every click is an unskippable 10-sec ad… deleted within 2 min"; ReadManga and Qivora reviews repeat "an ad awaits after every chapter". Arabic GManga listings likewise list "annoying auto ads" as the top defect.
- **Fix users ask for:** Fewer/no ads, or a fair one-time removal.
- **Our position:** ✅ **Already avoided by design** — MangaReader has zero ads and no IAP (Ahmed's standing rule). This is our strongest marketing line and must never regress.

### 2.2 "Pages/chapters don't load" (blank pages, black screens, >3 pages fail)
- **Severity/commonness:** ★★★★★ — Manga Monster's top complaints are "missing/unloadable chapters" and post-update black-screen crashes; Cookie Manga: "More than 3 pages didn't load"; Manga Reader King: "pages not loading… not my Wi-Fi".
- **Fix:** Per-page error placeholder with tap-to-retry; automatic retry with backoff; and — uniquely available to us — **one-tap "try another copy"** when a page fails, since most works exist on several of our sources.
- **Our position:** ⚠️ **Needs a change** — downloads have retry/backoff, but in-reader page failures have no dedicated retry/fallback UI. Our multi-copy binding model makes the fallback fix cheaper for us than for any single-source app.

### 2.3 "Source stopped working" — Cloudflare 403s, dead sites, domain moves
- **Severity/commonness:** ★★★★★ — the chronic disease of the whole category. Entire troubleshooting sites exist for Mihon's 403/Cloudflare errors; the standard cure is "open in WebView, pass the check, cookies carry over". Sites also rot: our own backend proof found Swat's domain parked and Dilar's reader behind a session protocol.
- **Fix:** WebView-captcha → persistent cookies (have it); remote domain config so a moved site is fixed without an app update (have the mechanism — the hosted config URL is still a placeholder, **someone must publish a real sources.json**); per-source health status (v1.1 source management); DoH/custom-UA/clear-cookies kit (item 1.25).
- **Our position:** ⚠️ **Mostly covered, one open hole** — the placeholder remote-config URL means a domain rotation today still needs an APK update. Closing that hole is cheap and high-value.

### 2.4 "The update broke the app / ate my library"
- **Severity/commonness:** ★★★★☆ — Mihon's 0.21.x cycle is a case study: updates from 0.20.x left users "stuck on the updating screen", crashing on launch, downloads forgotten, updates taking hours on duplicate-heavy libraries — each fixed in point releases with "make a backup before updating" warnings. Manga Monster reviews blame v1.1.1 for breaking reading entirely.
- **Fix:** Versioned backup format (have it), automatic backup *before* an app update is applied, defensive migrations with a progress screen, and a restore path that never blocks launch.
- **Our position:** ⚠️ **Partially covered** — schema-versioned backup + auto-backup exist, but auto-backup writes to an app-private folder and nothing nudges a backup before updating. Add: in-app update checker (1.28) that offers "back up now" before downloading the new APK.

### 2.5 "I changed phones and lost everything"
- **Severity/commonness:** ★★★★☆ — the recurring heartbreak across reader apps (Mihon FAQ: "Can I sync between multiple devices? No — use backup/restore"). Progress, favourites and history live only on one device.
- **Fix:** Let the automatic backup write to a **user-chosen SAF folder** (e.g. a Google Drive-synced folder) so a new phone restores from the same file; longer term, WebDAV sync (1.23) or trackers (1.1).
- **Our position:** ⚠️ **Needs a small change with outsized value** — the backup file is already complete and versioned; only its auto-backup destination is wrong (app-private `backups/`).

### 2.6 "Updates/notifications silently never happen"
- **Severity/commonness:** ★★★★☆ — a whole support genre for Mihon: background jobs killed by OEM battery savers (Xiaomi/Huawei/Samsung especially), "only when charging + only on Wi-Fi" restrictions that never coincide, and smart-update rules that silently skip any series with unread chapters — users discover weeks later that nothing was checked.
- **Fix:** Ask for battery-optimisation exemption in-app; show "last check ran …, next …" and a per-source error log; never skip silently — if a work is skipped, say why in its update status.
- **Our position:** ⚠️ **Applies directly to v1.1's new notifications** — WorkManager + OEM battery killers (Ahmed's phone is Infinix/XOS, an aggressive killer) will eat scheduled checks unless we request exemption and surface the last-run status. Cheap insurance; add it with the notifications feature, not after the complaints.

### 2.7 "Bulk updates/downloads get me rate-limited and drain the battery"
- **Severity/commonness:** ★★★☆☆ — Mihon's FAQ explicitly warns users about bulk operations triggering anti-bot measures and battery drain, and advises small batches and download-while-reading instead.
- **Fix:** Gentle pacing (we already pace ~2 s and jitter update checks), visible queue with pause, Wi-Fi-only downloads, download-ahead (1.5) as the polite default path.
- **Our position:** ✅ **Mostly covered** — pacing/jitter exist in the backend; v1.1 adds Wi-Fi-only. Remaining: a visible global download queue screen (today progress lives on work/chapters screens).

### 2.8 "Downloads ate my whole storage"
- **Severity/commonness:** ★★★★☆ — a long series is gigabytes; Mihon's guides warn "storage disappears fast" with auto-download on. Users discover it from Android's "storage full" alert, not from the app.
- **Fix:** Delete-after-read (1.4), per-work size display (1.29), a soft storage cap/warning in download settings, low-space guard before enqueueing (Tachiyomi refuses downloads under 50 MB free — from its own issue history).
- **Our position:** ⚠️ **Needs change** — we show a global storage bar but take no protective action.

### 2.9 "Duplicate chapters / wrong chapter order"
- **Severity/commonness:** ★★★☆☆ — multiple scanlation groups per series produce duplicate chapter numbers; Qivora review: "I was in chapter 20, then the list shows chapter 1 again". Mihon's FAQ has a whole entry on ignoring duplicate chapters.
- **Fix:** Number-based dedupe in the chapter list (prefer the copy/group already bound), stable sort by parsed chapter number (never by source order), and duplicates folded under a "also from …" affordance rather than deleted.
- **Our position:** ⚠️ **Partially covered** — ChapterSync is renumber-tolerant and our aggregator dedupes *works*, but chapter-level duplicates across groups within one source aren't folded.

### 2.10 "I opened the app and it was empty / setup is a research project"
- **Severity/commonness:** ★★★★☆ for extension-based apps — Mihon/Aniyomi ship with zero content; every beginner guide spends most of its length on repos and extensions, and Aniyomi's own docs must reassure users "an empty app is not a bug".
- **Fix:** Built-in sources, zero setup — plus a 20-second first-run tour so users understand the invisible-sources model (1.30).
- **Our position:** ✅ **Structurally avoided** — this is MangaReader's core design advantage; only the tour is missing.

### 2.11 "The APK is huge / the app is heavy"
- **Severity/commonness:** ★★★☆☆ — Aniyomi's APK is ~80 MB and guides apologise for it; Ahmed himself already asked about our 52.5 MB.
- **Fix:** Enable R8 + resource shrinking (v1 deliberately shipped without), drop unused library weight; arm64-only already halves the native side.
- **Our position:** ⚠️ **Known and planned** — UI-REPORT already flags no-R8 as a deliberate v1 choice; a size pass belongs in the polish release, with the size delta reported honestly.

### 2.12 "Next/previous chapter buttons are backwards"
- **Severity/commonness:** ★★☆☆☆ but visceral — Manga Reader King reviews: "the next and back buttons are swapped, I keep going to the last chapter". In RTL interfaces this bug class doubles.
- **Fix:** Chapter navigation must follow the *reading direction* setting, and the centre-tap overlay's prev/next must be tested in RTL specifically.
- **Our position:** ⚠️ **Watch item for v1.1 QA** — the new centre-tap overlay introduces exactly this surface; verify Arabic/RTL order on-device.

### 2.13 "Search can't find it under its other name"
- **Severity/commonness:** ★★★☆☆ — Manga Monster reviewer: "add alternative titles… so I don't have to search the alternative title as well"; Arabic users hit this constantly (Arabic title vs English title vs romanised title).
- **Fix:** Index alternative titles (Madara details pages carry them) into the work entity and match search against all of them; our TitleNormalizer already handles Arabic orthography — extend it across the title set.
- **Our position:** ❌ **Not covered** — search matches the primary title only.

### 2.14 "Images load slowly on my connection"
- **Severity/commonness:** ★★★☆☆ — the top technical complaint in Arabic GManga reviews ("تحميل الصور بطيء، يحتاج نت قوي").
- **Fix:** A data-saver mode: prefer smaller image variants where the source offers them, cap preload count on mobile data, and make the disk cache generous and visible (with a clear-cache button so it never becomes complaint 2.8).
- **Our position:** ❌ **Not covered** — no quality/preload adaptation by network type.

### 2.15 "It downloads files I didn't ask for / I don't trust it"
- **Severity/commonness:** ★★☆☆☆ — a Tachimanga reviewer panics over unexplained folders of ZIPs the app wrote to Files; trust, once lost, is a 1-star review forever.
- **Fix:** Downloads only ever user-initiated, into a visible, human-named folder, with the folder path shown in Settings.
- **Our position:** ✅ **Covered** — CBZs land in the public `Downloads/MangaReader` via MediaStore/SAF, nothing is fetched silently (auto-download, if added per 1.3, must be opt-in per list for exactly this reason).

### 2.16 Paywalls, VIP double-charges, chapter lock scams
- **Severity/commonness:** ★★★☆☆ in store apps — ReadManga reviews report double VIP charges and subscriptions that stayed locked ("scam app").
- **Our position:** ✅ **Avoided** — no payments, no accounts, nothing to charge. (Source-side coin locks are flagged, never circumvented, per the backend's standing rule.)

---

# RANKED SHORTLIST — Top 10 by user value ÷ effort

| # | Addition / fix | Why it ranks here | Effort | Tag |
|---|---|---|---|---|
| 1 | **Delete-after-read downloads (keep last N, protect bookmarked)** (1.4 / fixes 2.8) | Kills the storage complaint forever; all machinery exists | S | QUICK-WIN |
| 2 | **Publish the real remote sources.json + wire the placeholder URL** (fixes 2.3) | One hosting decision turns domain rotations from "ship an APK" into "edit a file"; our #1 open hole | S | QUICK-WIN |
| 3 | **Auto-backup to a user-chosen (cloud-synced) folder + "back up before updating" in the update flow** (fixes 2.5, 2.4) | The backup file is already complete; only the destination is wrong. Prevents the worst data-loss story | S | QUICK-WIN |
| 4 | **Battery-exemption prompt + visible update status/log for notifications** (fixes 2.6) | Without it, v1.1's headline notifications will silently fail on Infinix/XOS-class phones | S | QUICK-WIN |
| 5 | **In-reader page retry + "try another copy" fallback** (fixes 2.2) | Attacks the joint-#1 complaint; our multi-copy model makes it a differentiator no single-source app can copy | M | QUICK-WIN |
| 6 | **Auto-download new chapters for chosen lists** (1.3) | Scheduler + queue + notifications all exist; this is the last wire. The "chapters waiting for me" feeling is what users praise most | M | QUICK-WIN |
| 7 | **Incognito mode** (1.8) | Two write-points and a banner; outsized privacy value on shared phones | S | QUICK-WIN |
| 8 | **Automatic webtoon detection** (1.10) | Manhwa dominates our sources; the right default mode with zero user effort, remembered per work | S/M | QUICK-WIN |
| 9 | **In-app update checker against GitHub releases (with skip-version)** (1.28) | Sideloaded distribution has no other update channel; prevents "old broken build" blame (2.4) | S | QUICK-WIN |
| 10 | **Recommendations: related titles on the work page + a "لأنك قرأت" row** (1.11) | The only discovery feature on the list; Madara related-blocks make the first half parseable today, but ranking/personalisation is real work | M/L | BIG |

**Honourable mentions (next round candidates):** tracker integration (1.1, L) · WebDAV multi-device sync (1.23, L) · source-migration flow (1.2, M) · import external CBZ (1.24, M) · erase gesture for credit pages (1.16, M/L) · network kit DoH/UA (1.25, S) · data-saver image mode (2.14, M) · alt-title search (2.13, M) · page bookmarks (1.15, S) · settings search (1.26, S) · R8 size pass (2.11, S) · margin cropping (1.12, M) · split/paired spreads (1.13, M).

---

## Sources (strongest claims)
- Mihon features/library/reader/download-manager overview — https://vectree.io/pdf/c/mihon and https://mihon.app/docs/faq/library (bulk-update warnings, smart-update skips, auto-download-while-reading, backup guidance)
- Komikku unique features (suggestions, hidden categories, bulk-favourite, 2-way tracker sync, merge entries) — https://github.com/komikku-app/komikku
- Kotatsu feature list (categories, trackers, app lock, cross-device sync, third-party CBZ) — https://emmapeel.gitlab.io/fdroid-website/packages/org.koitharu.kotatsu/
- Kotatsu-Redo changelog (erase gesture, Explore/For You, animated pages, self-updating sources) — https://appteka.store/app/6c1r335485
- Store-review complaint evidence — Cookie Manga https://www.appbrain.com/app/manga-reader-cookie-manga/chat.kijang.manga.cookie.browser · MangaFire (1.83★) https://www.appbrain.com/app/mangafire-read-manga-online/com.mangafire.firenowmanheashee · ReadManga https://www.appbrain.com/app/readmanga-manga-comics-webtoon/com.comic.en.flutter.comic_en · Qivora https://www.appbrain.com/app/qtoon%EF%BC%9Awebtoon-manga/com.panlix.app · Manga Monster https://appshunter.io/ios/app/manga-monster-manga-reader/id1550893764/reviews
- Update-breakage case history (Mihon 0.21.x fixes: stuck updating screen, forgotten downloads, hours-long updates) — https://github.com/mihonapp/mihon/releases/ and https://mihon.app/changelogs/v0.21.1
- Silent-notification failure modes (battery optimisation, restriction combos, smart-update skips) — https://pawakalabs.com/2026/10/15/mihon-new-chapter-notification-not-working/ and https://tachiyomi.wiki/library-update-failed/
- Cloudflare/403 troubleshooting consensus (WebView cookie cure, clear cookies, UA change) — https://tachiyomi.wiki/troubleshooting-cat/ and https://tachiyomiguide.com/tachiyomi-troubleshooting/
