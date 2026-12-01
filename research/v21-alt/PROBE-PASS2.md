# v21-alt Probe — PASS 2 (structural probe of the 12 curl-52 sites + GateManga follow-up)

Date: 2026-12-01 (~14:20–14:45 EET). Facts only, observed from the sites' own pages.
No app code was changed and no other project's parser code was consulted.

## Methods used, in order

1. **Reader proxy (r.jina.ai)** — `curl -sL "https://r.jina.ai/https://<domain>/"` and the `www.` variant, for all 12 sites. **Result: no content for any site.** Every request returned Jina's own bare `403 Forbidden` page (~190 bytes; saved as `pass2/jina-apex.txt` / `jina-www.txt`). A control fetch of `https://example.com/` through the same route returned a Jina `429 RateLimitTriggeredError` ("Per IP rate limit exceeded"), which proves the route itself was reachable but rate-limited on this shared egress IP; Jina calls were stopped there (429 = hard stop). So the proxy route neither confirmed nor refuted any site's structure.
2. **Wayback Machine** — availability API + CDX API per domain, then homepage + one series page + (where chapter links existed) one chapter page fetched as raw HTML via `https://web.archive.org/web/<timestamp>id_/<url>` (gzip captures decompressed locally). **This is the source of nearly all structural facts below; every fact taken from a snapshot is labelled with its snapshot date.** Archive HTML proves what the site *was* at that date, not what it serves today.
3. **Fallbacks (run for all sites anyway, for a current-status check)** — plain-HTTP direct curl, and DNS-over-HTTPS (`dns.google/resolve`) A/CNAME/AAAA lookups. Results are reported per site under "Live today". Headline: **HTTPS still returns curl 52 for all 12 from this VM; five domains are now NXDOMAIN in public DNS, one is SERVFAIL, and the six that still resolve serve only an ad-redirect stub, a parking page, or unrelated spam over plain HTTP.** None of the 12 could be verified live as a working manga site on 2026-12-01.

## Summary table

| # | Site | Verdict | Platform (archive-verified) | Chain in server HTML? |
|---|------|---------|------------------------------|------------------------|
| 1 | flixscans.net | REAL-MANGA (EN) — archive; currently unreachable/stub | WordPress, theme `nermangareader` (MangaReader family, **not** Madara) | Listing ✓, series ✓, chapters ✓ (257 links), reader images ✓ via `ts_reader` JSON (external host) |
| 2 | mangastorm.org | REAL-MANGA — archive; **DEAD** now (NXDOMAIN) | Custom (Rails-style asset pipeline) | Listing/home ✓, series ✓, chapters ✓ (157 links); chapter page not archived — reader unverified |
| 3 | 4uscans.com | REAL-MANGA (AR UI) — archive; currently unreachable/stub | Custom SPA — Astro SSR + htmx | Listing ✓, series ✓, chapters ✗ (0 links in HTML), reader ✗ unverified |
| 4 | comicarab.com | REAL-MANGA but **ADULT/HENTAI** — archive; DNS dead now | WordPress **Madara** + WP-Manga | Listing ✓, series/chapter URL pattern ✓ in listing HTML |
| 5 | gmanga.site | REAL-MANGA (AR) — archive; **DEAD/repurposed** now | WordPress **Madara** + WP-Manga | Series ✓, chapter list ✗ (AJAX holder), chapter pages ✓ with images in HTML |
| 6 | mangapeak.org | **DEAD** — never a web reader (app landing page); NXDOMAIN now | WordPress, theme `appilo` (app promo) | No chain exists |
| 7 | mangarose.net | REAL-MANGA (AR) — archive; currently unreachable/stub | WordPress **Madara** + WP-Manga | Full chain ✓ (1,068 chapter links; 18 reader images on own CDN) |
| 8 | shadowxmanga.com | REAL-MANGA (AR) — archive Feb–Mar 2024; **DEAD/repurposed** (gambling by May 2024; NXDOMAIN now) | WordPress **Madara** + WP-Manga | Series ✓, chapter list ✗ (AJAX holder), chapter pages ✓ (69 preloaded images in HTML) |
| 9 | vrnoin.site (MangaNoon) | REAL-MANGA (AR) — archive, two platform eras; **DEAD** now (NXDOMAIN) | Era A: WordPress theme `mangastream`; Era B: custom Laravel + Livewire | Era A full chain ✓; Era B: only homepage archived |
| 10 | noonscan.com | REAL-MANGA (AR) — archive; **DEAD** now (NXDOMAIN, parked Aug 2025) | WordPress, theme `mangareader` (MangaReader family, **not** Madara) | Full chain ✓ (reader images via `ts_reader` JSON) |
| 11 | potatomanga.xyz | REAL-MANGA (AR) — archive; **PARKED** now ("Coming Soon") | WordPress, theme `mangareader` (MangaReader family) | Full chain ✓ (reader images via `ts_reader` JSON) |
| 12 | olaoe.cyou | REAL-MANGA (AR) — archive; currently unreachable/stub | WordPress **Madara** + WP-Manga — **confirmed in pass 2** (pass 1 could not verify) | Full chain ✓ (430 chapter links; images on `sm1.` subdomain) |

---

## 1. FlixScans — flixscans.net

- **Verdict:** REAL-MANGA (English-language manhwa/manga aggregator — *not* Arabic). Archive-verified Apr 2025; live today it is unreachable on HTTPS and a redirect stub on HTTP (see "Live today").
- **Evidence source:** Wayback snapshots — homepage 2025-04-01, series 2025-04-27, chapter 2025-04-07. Files: `flixscans/pass2/archive-home.html`, `archive-series.html`, `archive-chapter.html`.
- **Platform:** WordPress 6.7.2 (generator meta). Theme **`nermangareader`** (`/wp-content/themes/nermangareader/style.css?ver=2.1.8`) — the MangaReader/ThemeSphere family, **not** Madara: `wp-content` ×109, `admin-ajax` ×2, but **zero** `wp-manga` / `page-item-detail` markers.
- **URL patterns:**
  - Listing: `/serie` (filter form `GET https://flixscans.net/serie`); genres `/genres/<genre>/`.
  - Series: `/serie/<slug>/` (e.g. `/serie/nano-machine/`).
  - Chapter: root-level post `/<series-slug>-chapter-<n>/` (e.g. `/nano-machine-chapter-257/`).
  - Search: `GET /?s={query}` (form `id="form"`, schema SearchAction target `https://flixscans.net/?s={query}`).
- **Chain completeness (all server-rendered):**
  - Series page (Nano Machine, 131 KB) contains **257 distinct chapter links** (chapters 1–257) as plain `<a href>` — chapters in HTML ✓.
  - Chapter page (ch. 51, 60 KB): the visible reader div is empty (`<div id="readerarea"></div>` + spinner), **but** the page embeds `ts_reader.run({…"post_id":91884,…"sources":[{"source":"Server 1","images":[…]}]})` — **9 reader image URLs in the static HTML**, all on the external host **phitoria.com**: `https://phitoria.com/series/data/nano-machine/51/image1-50670.webp` … `image9-10117.webp`. A headless parser can extract them from the `ts_reader` JSON without executing the reader.
- **Live today:** DNS A = 162.4.84.239. HTTPS = curl 52 (as pass 1). Plain HTTP = 200 with a 5,504-byte `<title>Redirecting...</title>` ad-redirect stub (saved `flixscans/pass2/live-http.html`) — the manga site is **not** what the domain serves over HTTP now.

## 2. MangaStorm — mangastorm.org

- **Verdict:** REAL-MANGA in its archive era (English series titles, Arabic UI touches); **DEAD** today — the domain no longer exists in DNS.
- **Evidence source:** Wayback — homepage + series page both 2024-02-22 (`mangastorm/pass2/archive-home-active.html`, `archive-series.html`). Later captures tell the death story: Mar–Apr 2025 captures shrink to ~1.4 KB, and the latest capture (2025-07-14) is a default **"Welcome to nginx!"** page (saved as `archive-home.html`).
- **Platform:** Custom web app — **not** WordPress/Madara despite cover images living under a legacy `/wp-content/manga/image/<series-id>/<timestamp>.jpg` path. Fingerprints: Rails-style fingerprinted asset `/assets/application-db4e585c8e04d53f74f341d57c4fc9e98695746bec62bde254c6f2d4ff67fb24.css`, Bootstrap 4 RTL + Tajawal font, jQuery/slick. No generator meta, no `wp-manga` classes.
- **URL patterns:**
  - Series: `/mangas/<numeric-id>-<slug>` (e.g. `/mangas/12176-duke-please-fail`, `/mangas/1016-the-rebirth-of-an-8th-circled-mage`).
  - Chapter: `/mangas/<id>-<slug>/chapter/<n>`.
  - Search: **could not verify** — the archived homepage HTML contains no search form and no `/search` link.
- **Chain completeness:**
  - Homepage (368 KB) links series *and* latest chapters directly (e.g. `/mangas/636-yu-ling-shi/chapter/316`) ✓.
  - Series page (The Rebirth of an 8th-Circled Mage) contains **157 chapter links** in server HTML ✓ — full chapter list is server-rendered.
  - Chapter/reader page: **not verified** — no archived snapshot of any sampled chapter URL exists (CDX returned `[]` and the availability API returned `{}` for `/mangas/1016-…/chapter/1` and `/mangas/636-yu-ling-shi/chapter/316`), so reader-image structure is unknown.
- **Live today:** DoH A/AAAA/CNAME all **NXDOMAIN** (Status 3, authority from the `.org` registry). HTTP and HTTPS both curl 52 / no DNS. Domain expired after Jul 2025.

## 3. 4uScans — 4uscans.com

- **Verdict:** REAL-MANGA (Arabic scanlation team "4U SCANS"; Arabic genre taxonomy and UI, English series titles). Archive-verified May–Jun 2025; live today unreachable on HTTPS / redirect stub on HTTP.
- **Evidence source:** Wayback — homepage 2025-06-03, series page 2025-05-07 (`4uscans/pass2/archive-home.html`, `archive-series.html`; series page is 762 KB in full, saved capped at 400 KB and also analysed in full in memory).
- **Platform:** Custom SPA — **Astro SSR** (7 `astro` markers / Astro island markup) + **htmx** (`unpkg.com/htmx.org@1.9.3`), Tailwind utility classes throughout. Not WordPress (zero `wp-content`).
- **URL patterns:**
  - Listing + search: `/series/` — search form `action="/series/"` with input `name="q"` (i.e. `/series/?q=…`); genre filter `/series/?genre=<Arabic genre>` (e.g. `?genre=أكشن`, 107 such links on the series page's catalogue sidebar).
  - Series: `/series/<11-hex-id>/` (e.g. `/series/6347954233d/` = "The Ember Knight"). IDs are opaque hex, not slugs.
  - Covers are proxied: `https://wsrv.nl/?url=cdn.meowing.org/uploads/<hash>&w=…` (origin host **cdn.meowing.org**).
  - Chapter/reader: **no pattern observable** — see below.
- **Chain completeness:**
  - Listing ✓ and series page ✓ in server HTML (metadata, status, catalogue sidebar).
  - Chapters ✗: the full 762 KB series HTML contains **zero chapter hrefs**; the only "Chapters" UI block is commented out (`<!-- … <span>Chapters</span> … 0 … -->`). A CDX prefix query for `4uscans.com/series/6347954233d*` returned **no sub-URLs at all** — Wayback never archived a chapter/reader page under a series. Chapters and reader images are therefore **not in server-rendered HTML** (client/API-loaded) and their structure could not be determined from the sites' own archived pages.
- **Live today:** DNS A = 162.4.84.239 (same host as flixscans/mangarose/olaoe). HTTPS = curl 52. Plain HTTP = 200, 5,496-byte "Redirecting..." ad-redirect stub (`4uscans/pass2/live-http.html`).

## 4. ComicArab — comicarab.com

- **Verdict:** REAL-MANGA, but **ADULT / HENTAI** — the homepage title is literally «كوميك العرب | موقع مشاهدة مانجا هنتاي وسكس كوميك مترجمة للعربي» ("watch hentai manga and sex comics translated to Arabic"), and the sampled catalogue slugs are explicit adult titles. Flagged so it can be excluded on content grounds; structure reported for completeness. (No series/chapter page was fetched in this pass — the platform and URL patterns are already fully proven by the homepage + listing HTML.)
- **Evidence source:** Wayback — homepage 2024-12-06 (`comicarab/pass2/archive-home.html`), listing 2024-07-30 (`archive-listing.html`).
- **Platform:** WordPress 6.7.1, **Madara** theme (`/wp-content/themes/madara/style.css?ver=1.7.4.1`): `madara` ×66, `wp-manga` ×16, `page-item-detail` ×25, `admin-ajax` ×5.
- **URL patterns:**
  - Listing: `/manga/` (title «مانجا الأرشيف»).
  - Series: `/manga/<arabic-slug>/` (slugs are percent-encoded Arabic).
  - Chapter: `/manga/<slug>/<chapter-slug>/` — 55 series+chapter links of this shape appear in the listing HTML itself (e.g. `…/01/`, `…/02-النهاية/`, `…/ون-شوت/`).
  - Search: `GET /?s={query}` (Madara `manga-search-form ajax`, schema target `https://comicarab.com/?s={search_term_string}`).
- **Chain completeness:** listing → series → chapter URL chain is present in server HTML (listing sample). Reader-image step not sampled (see verdict note).
- **Live today:** DoH returns **SERVFAIL — "Name servers refused query (lame delegation)"** (Cloudflare NS addresses that no longer answer for the domain). HTTP/HTTPS both curl 52. Effectively dead/unresolvable now.

## 5. Gmanga — gmanga.site

- **Verdict:** REAL-MANGA (Arabic, «Gmanga - جي مانجا - أفضل قارئ مانجا عربي»). Archive-verified 2024–2025; **DEAD/repurposed today** (see "Live today").
- **Evidence source:** Wayback — homepage 2024-05-06, series 2025-01-21, chapter 2025-02-11 (`gmanga/pass2/archive-home-active.html`, `archive-series.html`, `archive-chapter.html`).
- **Platform:** WordPress 6.5.2, **Madara + madara-child** (`themes/madara/style.css`, `themes/madara-child/style.css?ver=1.6.6`): `madara` ×73, `wp-manga` ×16, `page-item-detail` ×27, `admin-ajax` ×4.
- **URL patterns:**
  - Series: `/manga/<slug>/` (e.g. `/manga/catastrophic-necromancer/`).
  - Chapter: `/manga/<slug>/<slug>-<n>/` (e.g. `/manga/our-secret-marriage/our-secret-marriage-27/`) — chapter links of this shape appear on the homepage.
  - Search: `GET /?s={query}` (Madara ajax search forms).
- **Chain completeness:**
  - Series → chapters ✗ **in HTML**: the series page's chapter container is `<div … id="manga-chapters-holder" data-id="2358"><i class="fas fa-spinner fa-spin fa-3x"></i></div>` — a spinner only; the chapter list is loaded afterwards via Madara's admin-ajax chapter endpoint. **Zero** chapter links in the series HTML. (The post ID needed for that AJAX call, 2358, *is* in the static HTML as `data-id`.)
  - Chapter page ✓: sampled chapter 27 contains **7 reader images** in server HTML in `.page-break` divs, on the site's own host: `https://gmanga.site/wp-content/uploads/WP-manga/data/manga_66208a6c439db/our-secret-marriage-27/image-1.jpeg` … `image-4.jpeg` visible in the extracted set (7 page-breaks total).
- **Live today:** DNS A = 133.125.148.28. HTTPS = curl 52. Plain HTTP = 200 with a **Japanese spam/SEO page** (title «福岡でゲイパパから月10万円のお小遣いを得るためのサイト紹介», saved `gmanga/pass2/live-http.html`). The latest Wayback capture (2026-01-17) is already the generic "Redirecting..." ad stub (`gmanga/pass2/archive-home.html`). The manga site is gone from this domain.

## 6. MangaPeak — mangapeak.org

- **Verdict:** **DEAD** as a web source — in its archive era it was **not a web manga reader at all**, only a landing page promoting an Android app; today the domain is NXDOMAIN.
- **Evidence source:** Wayback — homepage 2025-02-23 (`mangapeak/pass2/archive-home-active.html`); latest capture 2026-03-03 (`archive-home-decompressed.html`).
- **Platform:** WordPress 6.7.2, theme **`appilo`** (an app-showcase theme). Title «الرئيسية - Manga Peak - تطبيق مانجا بيك» ("Manga Peak **app**").
- **URL patterns:** none for manga — the homepage contains **no** series, chapter or reader links. Its outbound links are an APK download (`github.com/hema995/Mangapeak/releases/download/v0.3/MangaPeak.v0.3-release.apk`), Telegram (`t.me/mangapeak`) and Discord. Only search is the generic WP schema target `/?s={search_term_string}`, which searches blog posts, not manga.
- **Chain completeness:** no chain exists (no listing/series/chapter/reader).
- **Live today:** DoH **NXDOMAIN** for A/AAAA/CNAME. Latest archived capture (2026-03-03) is a FingerprintJS bot-gate redirect stub (`redirect_link = 'http://mangapeak.org/?tr_uuid=…'`), i.e. the domain was already just a traffic gate before it expired.

## 7. MangaRose — mangarose.net

- **Verdict:** REAL-MANGA (Arabic, «Manga Rose – اقرأ المانجا بالعربية»). Archive-verified Oct 2025 (homepage/series) and May 2024 (chapter); live today unreachable on HTTPS / redirect stub on HTTP.
- **Evidence source:** Wayback — homepage + series 2025-10-18, chapter 2024-05-08 (`mangarose/pass2/archive-home.html`, `archive-series.html`, `archive-chapter.html`; series page is 1.31 MB and chapter page 1.74 MB in full — saved capped at ~400 KB and also analysed in full in memory).
- **Platform:** WordPress (Site Kit generator), **Madara + madara-child** (`themes/madara/style.css?ver=6.8.3`, `madara-child?ver=2.2.3`): `wp-manga` ×47, `page-item-detail` ×28, `admin-ajax` ×5.
- **URL patterns:**
  - Listing: `/manga/`; genres `/manga-genre/<arabic-genre>/`.
  - Series: `/manga/<slug>/` (e.g. `/manga/martial-peak/`).
  - Chapter: `/manga/<slug>/<chapter-number>/` (e.g. `/manga/martial-peak/3835/`, some with suffixes like `3625-1/`).
  - Search: `GET /?s={query}` (Madara ajax search forms).
- **Chain completeness — full chain in server HTML ✓:**
  - Series page contains the complete chapter list as static links: **1,068 distinct chapter hrefs within just the first 400 KB** (`/manga/martial-peak/1/` … `/3835/`), i.e. this Madara install does **not** AJAX-gate its chapters (unlike Gmanga/ShadowX).
  - Chapter page (Martial Peak ch. 1) contains **18 reader images** in `.page-break` divs inside `.reading-content`, hosted on the site's own CDN subdomain: `https://cdn.mangarose.net/manga_63ea648d45841/1/1.jpg`, `…/1/2.jpg`, … (Note: the images sit ~1.16 MB into the page source, past the 400 KB saved cap — the saved file alone shows only the logo; the count comes from the full archived page.)
- **Live today:** DNS A = 162.4.84.239. HTTPS = curl 52. Plain HTTP = 200, 5,504-byte "Redirecting..." ad-redirect stub (`mangarose/pass2/live-http.html`).

## 8. ShadowxManga — shadowxmanga.com

- **Verdict:** REAL-MANGA (Arabic, «مانجا الظل اكس») in Feb–Mar 2024; **DEAD/repurposed** — by the 2024-05-20 capture the domain was already a gambling site, and today it is NXDOMAIN.
- **Evidence source:** Wayback — homepage 2024-02-02, series 2024-02-24, chapter 2024-03-29 (`shadowxmanga/pass2/archive-home-20240202.html`, `archive-series.html`, `archive-chapter.html`). The availability API's "closest" snapshot (2024-05-20, saved decompressed as `archive-home-decompressed.html`) is **not** the manga site: its title is «MAHJONG88: Maxwin Slot Gacor Situs Judi Slot Online…» — an Indonesian slot-gambling page built on Squarespace. Anyone re-probing must not mistake that snapshot for the manga site.
- **Platform (manga era):** WordPress 6.4.3, **Madara**: `wp-content` ×194, `wp-manga` ×77, `madara` ×88, `page-item-detail` ×20, `admin-ajax` ×4 (counts from the Feb 2024 homepage).
- **URL patterns:**
  - Series: `/manga/<slug>/` (e.g. `/manga/bita-sasumi-land/`).
  - Chapter (two shapes, both linked from the Feb 2024 homepage): `/manga/<slug>/volume-<v>/chapter-<c>/` (e.g. `/manga/bita-sasumi-land/volume-1/chapter-1/`) and `/manga/<slug>/chapter-<n>/` (e.g. `/manga/return-of-the-mount-hua-sect/chapter-2/`). A query-style reader also appears: `/manga/<slug>/?display=wp-manga&chapter=chapter-1&style=paged`.
  - Search: `GET /?s={query}` (Madara ajax search forms, action `https://www.shadowxmanga.com/`).
- **Chain completeness:**
  - Series → chapters ✗ **in HTML**: same Madara AJAX pattern as Gmanga — `<div … id="manga-chapters-holder" data-id="308"><i class="fas fa-spinner fa-spin"></i></div>`, zero chapter links on the series page itself. Chapter URLs are still discoverable from the homepage's latest-chapters links.
  - Chapter page ✓: "Return of the Mount Hua Sect – Chapter 2" embeds `var chapter_preloaded_images = […]` with **69 image URLs** in the static HTML, all on the site's own host: `http://www.shadowxmanga.com/wp-content/uploads/WP-manga/data/manga_657b42a470d6c/chapter-2/1.jpg` … `/69.jpg`. (The `<img>` tags themselves are JS-rendered from this array, but the full URL list is in the page source.)
- **Live today:** DoH **NXDOMAIN** (A/AAAA/CNAME, authority from the `.com` registry). Domain expired after the gambling takeover.

## 9. MangaNoon — vrnoin.site (pass-1 slug: `manganoon`; pass-2 files saved under both `vrnoin/pass2/` and `manganoon/pass2/`)

- **Verdict:** REAL-MANGA (Arabic). Unusual case: **two different platforms** are visible in the archive record. **DEAD today** (NXDOMAIN; latest capture is an ad-redirect stub).
- **Evidence source:** Wayback — chapter post 2024-11-14 and homepage 2025-01-28 (`vrnoin/pass2/archive-chapter.html`, `archive-home-active.html`); latest homepage capture 2025-11-02 is the "Redirecting..." ad stub (`archive-home.html`).
- **Era A — WordPress (chapter post, 2024-11-14):** WordPress 6.7, theme **`mangastream`** (`/wp-content/themes/mangastream/…`, MangaStream/MangaReader family), site branded «manjanoon - مانجا نون».
  - Chapter posts at root: `/<series-slug>-الفصل-<nn>/` (e.g. `/a-savage-proposal-%D8%A7%D9%84%D9%81%D8%B5%D9%84-01/`); CDX shows many such posts (`a-happy-ending-for-villains-الفصل-52/` … `-88/`, etc.).
  - Chapter page embeds `ts_reader.run({…"post_id":52744,…})` with **19 reader images** in the static HTML, own host: `https://vrnoin.site/wp-content/uploads/manganoon/a-savage-proposal/01/01.jpg` … `/19.jpg`. Full chain ✓ for this era (same shape as NoonScan below).
- **Era B — Laravel (homepage, 2025-01-28):** custom **Laravel + Livewire** app (`wire:` ×14, `livewire` ×6, Vite assets `/build/assets/app-*.css|js`, `/auth/discord`, `/auth/google`, Cairo font), rebranded «مانجانون» (title «الرئيسية - مانجانون»).
  - Listing/search hub: `/search/` with query params (e.g. `/search/?main_genres=romance`, 59 such links).
  - Series: `/series/<uuid>` (e.g. `/series/91c4a959-2a02-46fe-be94-c9a7c85f1b5c`) — many series links in homepage HTML ✓.
  - Chapters/reader for this era: **could not verify** — a CDX prefix query for `vrnoin.site/series/*` returned **no archived series pages at all**, so no Era-B series or chapter page exists in the archive to inspect.
- **Live today:** DoH **NXDOMAIN** (A/AAAA/CNAME). HTTPS/HTTP curl 52 with no DNS. The Nov 2025 ad-redirect stub was the last archived state before expiry.

## 10. NoonScan — noonscan.com

- **Verdict:** REAL-MANGA (Arabic, «نون سكان - لترجمة القصص المصورة»). Archive-verified 2024; **DEAD today** — parked in Aug 2025 and now NXDOMAIN.
- **Evidence source:** Wayback — homepage 2024-11-08, series 2024-04-18, chapter 2024-11-21 (`noonscan/pass2/archive-home-active.html`, `archive-series.html`, `archive-chapter.html`). The *latest* homepage capture (2025-08-06, `archive-home.html`) is a **parking page** (`data-adblockkey=…`, `window.park = …`), not the manga site.
- **Platform:** WordPress 6.6.2, theme **`mangareader`** + `mangareader-child` (`themes/mangareader/style.css?ver=2.2.0`) — MangaReader family, **not** Madara (no `wp-manga`/`page-item-detail` markers).
- **URL patterns:**
  - Listing: `/az-lists/` (A–Z) and `/genres/<arabic-genre>/`.
  - Series: `/manga/<slug>/` (e.g. `/manga/the-maid-no-longer-desires-her-master/`).
  - Chapter: root-level post `/<series-slug>-الفصل-<n>/` («الفصل» percent-encoded in URLs, e.g. `/the-maid-no-longer-desires-her-master-%d8%a7%d9%84%d9%81%d8%b5%d9%84-21/`).
  - Search: `GET /?s={query}` (schema SearchAction target `https://noonscan.com/?s={search_term_string}`).
- **Chain completeness — full chain in server HTML ✓:**
  - Series page links its chapters directly (**21 distinct chapter links** in the sampled page).
  - Chapter page (ch. 50, 60 KB): `<div id="readerarea"></div>` is empty, but `ts_reader.run({…"post_id":4545,…})` embeds **9 reader image URLs** in the static HTML, own host: `https://noonscan.com/wp-content/uploads/manganoon/the-maid-no-longer-desires-her-master/50/01.webp` … `/09.webp`.
- **Live today:** DoH **NXDOMAIN** (A/AAAA/CNAME). Timeline: real site through ~Jul 2025 (69 archived chapter captures Jan–Jul 2025), parking page Aug 2025, DNS gone by Dec 2026.

## 11. PotatoManga — potatomanga.xyz

- **Verdict:** REAL-MANGA (Arabic, «PotatoManga | افضل موقع للمانجا و المانهوا المترجمة»). Archive-verified 2023–2024; **PARKED today** ("Coming Soon" page).
- **Evidence source:** Wayback — homepage 2024-02-01, series 2023-11-02, chapter 2023-09-04 (`potatomanga/pass2/archive-home-active.html`, `archive-series.html`, `archive-chapter.html`). Captures from Nov 2024 onward shrink to ~1.4 KB, and the latest (2025-07-10) is the "Redirecting..." ad stub (`archive-home.html`).
- **Platform:** WordPress, theme **`mangareader`** + `mangareader-child` (`themes/mangareader/style.css?ver=2.1.7`) — MangaReader family, not Madara.
- **URL patterns:**
  - Listing: `/series` (filter form `GET https://potatomanga.xyz/series`), plus `/az-lists/` and `/genres/<genre>/`.
  - Series: `/series/<slug>/` (e.g. `/series/yeon-lok-heun/`).
  - Chapter: root-level post `/<series-slug>-<n>/` (e.g. `/yeon-lok-heun-182/`).
  - Search: `GET /?s={query}` (schema target `https://potatomanga.xyz/?s={search_term_string}`).
- **Chain completeness — full chain in server HTML ✓:**
  - Series page (Yeon Lok Heun) contains **181 distinct chapter links** (`/yeon-lok-heun-1/` … `-182/`).
  - Chapter page (ch. 174): `ts_reader.run({…"post_id":522069,…})` embeds **12 reader image URLs**, served via the WordPress Photon CDN (`i0/i1/i3.wp.com`) with origin `potatomanga.xyz/wp-content/uploads/2023/09/…webp`. **Data quirk observed in the post itself:** the image filenames name a *different* work — "His Majesty's Secret Heroine … Chapter 174" — although the post is titled Yeon Lok Heun 174; the mismatch is in the site's own uploaded data, reported here as found.
- **Live today:** DNS resolves (3 A records, Linode ranges). HTTPS = curl 52. Plain HTTP = 200, 1,393-byte **"potatomanga.xyz - Coming Soon"** parking page (`potatomanga/pass2/live-http.html`).

## 12. Olaoe — olaoe.cyou

- **Verdict:** REAL-MANGA (Arabic, «مانجا اولاو – قراءة المانجا بدون اعلانات منبثقة ومزعجة»). **Pass 2 resolves the pass-1 open question: the expected WordPress/Madara structure is CONFIRMED** — from archive HTML, since the live site still refuses this VM. Live today: unreachable on HTTPS / redirect stub on HTTP.
- **Evidence source:** Wayback — homepage 2025-10-13, series 2025-07-15, chapter 2025-07-19 (`olaoe/pass2/archive-home.html`, `archive-series.html`, `archive-chapter.html`).
- **Platform:** WordPress 6.8.3, **Madara** — generator meta literally reads `Powered by Madara - A powerful manga, novel theme from Mangabooth.com`; theme `madara` (`style.css?ver=1.6.6`): `wp-manga` ×19, `page-item-detail` ×18, `admin-ajax` ×3 on the homepage.
- **URL patterns — note the non-default post-type slug:**
  - Series: **`/works/<slug>/`** (e.g. `https://olaoe.cyou/works/vinland-saga/`) — *not* `/manga/<slug>/`. (The `/manga/` path exists only as the listing URL `/manga/?m_orderby=trending` linked in the header.)
  - Chapter: `/works/<slug>/<chapter-slug>/` (e.g. `/works/vinland-saga/219/`, also titled variants like `/works/vinland-saga/1-_-نورماني/`).
  - Search: `GET /?s={query}` (Madara `manga-search-form ajax` forms).
- **Chain completeness — full chain in server HTML ✓:**
  - Series page (Vinland Saga) contains **430 distinct chapter hrefs / 436 `li.wp-manga-chapter` elements** — like MangaRose, this Madara install renders its chapter list statically (no AJAX holder).
  - Chapter page (ch. 219, 505 KB): **27 reader images within the first 400 KB** in `.page-break` divs, hosted on the subdomain **sm1.olaoe.cyou** — the URLs leak the server's filesystem path: `https://sm1.olaoe.cyou//home/admin/domains/olaoe.cyou/olaoe/final_upload/vinland-saga/219/1.webp`, `…/2.webp`, …
- **Live today:** DNS A = 162.4.84.239. HTTPS = curl 52 (every path, as in pass 1). Plain HTTP = 200, 5,492-byte "Redirecting..." ad-redirect stub (`olaoe/pass2/live-http.html`). So even the currently-served HTTP content is not the manga site; the Madara verification rests on the archive snapshots listed above.

---

## GateManga follow-up — is the chapter list extractable from static HTML?

File inspected: `gatemanga/series.html` (pass 1; 389,609 bytes; the "One Piece — All Chapters" post, canonical `https://www.gatemanga.com/2025/08/One%20Piece%20All%20Chapters%20.html`).

**Correction to the pass-1 note.** Pass 1 described the series page as building "its chapter list with JavaScript (`href="'+link+'"` in the source)". That pattern exists in the file **exactly once, and it is not the chapter list** — it is the theme's **"اقرأ أيضاً" (Read also) inline-related-posts widget** (script #3 of 5 in the page). What it builds is up to 3 *related blog posts*, fetched at runtime from Blogger's public feed for the post's first label:

```js
var currentUrl = b.getAttribute('data-url'),
    labelNode = document.querySelector('.post-tags a'),
    label = labelNode ? labelNode.textContent.trim() : '',
    fetchUrl = label ? '/feeds/posts/summary/-/' + encodeURIComponent(label)
                     + '?alt=json&max-results=4'
                     : '/feeds/posts/summary?alt=json&max-results=4';
function renderHtml(entries, limit) {
  var html = '', count = 0;
  for (var i = 0; i < entries.length; i++) {
    var p = entries[i],
        linkObj = p.link.find(function(r){ return r.rel === 'alternate' }),
        link = linkObj ? linkObj.href : '';
    if (link === currentUrl) continue;
    …
    html += '<li>…<a href="' + link + '" aria-label="' + safeTitle + '">'
          + '<img src="' + thumb + '" …/></a>…'
          + '<a href="' + link + '">' + title + '</a>… ' + date + '…</li>';
    count++;
  }
  return { html: html, count: count };
}
fetch(fetchUrl).then(res => res.json()).then(data => { … ul.innerHTML = result.html; … })
```
(Excerpt condensed with `…`; the full minified one-line function is in `gatemanga/series.html`, script block #3.)

- **Where the built links point:** to other posts **on the same blog** — `link` is each feed entry's `rel="alternate"` URL from `/feeds/posts/summary/-/<label>?alt=json` on `www.gatemanga.com` itself. Not an external host, and not chapters.
- **The actual chapter "list" in this post is plain text, not links at all.** Under the heading «قائمة جميع فصول مانجا One Piece مترجمة», grouped by arc (`<h4>آرك … (الفصول 1126-1156…)</h4>`), the post body contains **354 static entries of the form `<div>الفصل 1: فجر الرومانسية</div>`** — chapter number + Arabic chapter title as bare `<div>` text. A full-text search confirms: **0 anchors contain chapter text** (`<a …>…الفصل…` = 0), the page's 92 anchors are only navigation, genre labels (`/search/label/…`), share buttons and other series posts; there is **no JSON array, no post-ID list, and no other embedded data structure carrying chapter URLs** (0 `["https://…` arrays; the only other large script, #4 at 49 KB, is an obfuscated anti-debug/ad script containing no `http` strings at all). The blog's numeric ID (5653727675233759237) appears only in Blogger's `dyncss` stylesheet URL and is unrelated to chapters.
- **Conclusion:** a headless parser **can** extract the chapter *numbers and titles* (354 text entries) from the static HTML alone, but there are **no chapter URLs to extract** — this "All Chapters" post carries no per-chapter links, embedded or otherwise, and no reader step exists on the page. Whatever reading/download route the site offers for individual chapters, it is not present in this post's static HTML.

---

## Method notes & limits

- All structural claims above come from the sites' own HTML: live HTTP fetches (redirect/parking/spam stubs only) and Wayback `id_` raw captures on the dates stated. Snapshot dates matter: several domains changed hands or expired *after* their last real capture, and for ShadowX the *newest* capture is a gambling page while the manga site is in the Feb 2024 captures.
- Files saved under each `<slug>/pass2/` (≤ ~400 KB per file; the two oversized Madara pages — MangaRose series/chapter — were additionally analysed in full in memory, and the report says where a count comes from the full page rather than the saved cap). MangaStorm's chapter page and 4uScans'/Vrnoin-Era-B's chapter pages could not be retrieved from any route available here; those reader steps are reported as **unknown**, not guessed.
- Jina reader-proxy: unusable for this batch (403 on every target; 429 rate-limit on the control query) — no fact in this report depends on it.
