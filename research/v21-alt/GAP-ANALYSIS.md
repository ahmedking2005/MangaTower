# Stage 2 gap analysis — external Arabic catalogue vs MangaTower v2.0.0

Method (2026-12-01): the external project's Arabic parser catalogue was
listed by NAME + DOMAIN ONLY (its `@MangaSourceParser` annotations and
domain constants — catalogue facts). No code was read for implementation
and none was copied: every stage-2 source is re-implemented from the
live site's own HTML/API in our codebase style. The catalogue holds 64
Arabic-tagged entries.

## Classification of all 64 entries

### Covered by our original built-in set (16)
| Catalogue entry | Domain | Our coverage |
|---|---|---|
| 3Asq (ASQORG) | 3asq.org | built-in `manga3asq` |
| AzoraMoon | azoramoon.com | built-in `azora` (domain in its list) |
| LekManga | lekmanga.net | built-in `mangalek` family |
| LekMangaCom | lekmanga.com | built-in `mangalek` family (redirects into it) |
| LekMangaOrg | lekmanga.org | built-in `mangalek` family |
| Like-Manga.net | like-manga.net | built-in `mangalek` mirror |
| Manga-Leko.org | manga-leko.org | built-in `mangalek` family |
| Link-Manga.com | link-manga.com | built-in `mangalek` family (same network) |
| Manga-Lionz | manga-lionz.com | built-in `mangalek` family |
| Manga-Starz | manga-starz.com | built-in `mangalek` family (+ extension copy) |
| MangaArabic | lekmanga.net | built-in `mangalek` family (duplicate domain) |
| Manga-Spark | manga-spark.com | built-in `mangalek` family |
| MangaTime | mangatime.org | built-in `mangatime` |
| Niji Translations | niji-translations.com | built-in `nijitranslations` (catalogue tags it HENTAI-type; the site is a general catalogue, shipped by us since v1.4.3 after live verification) |
| Fl-Ares | fl-ares.com | built-in `ares` |
| MangaSwat (Normoyun) | swatscans.com | built-in `swat` (team moved to meshmanga.com; covered) |

### Covered by the bundled extension set (12)
| Catalogue entry | Domain | Our coverage |
|---|---|---|
| AreaScans + ArAreaScans | ar.kenmanga.com | extension «أريا مانجا» (same domain) |
| Hijalacom + Hijala | hijala.com | extension Hijala |
| RocksManga | rockscans.org | extension Rocks Manga (rocksmanga.com, smoke-verified WORKS in stage 1) |
| StellarSaber | stellarsaber.pro | extension StellarSaber |
| ThunderScans | lavascans.com | extension Lava Scans |
| Onma | onma.me | extension Onma |
| LonerTranslations | loner-tl.blogspot.com | extension Loner Translations |
| MangaAiLand | manga-ai-land.blogspot.com | extension Manga Ai Land |
| XsanoManga | xsano-manga.com | extension XSano Manga |
| YokaiTeam | yokai-team.blogspot.com | extension Yokai |

### Excluded — adult / BL (10)
Hentaman (hentaman.net), HentaiSlayer (hentaislayer.net), ArabToons
(arabtoons.net), Arabs Hentai (arabshentai.com), Manhatic
(manhatic.com), WebtoonEmpire (webtoonempire-bl.com), PeachBl
(peach-bl.com), ArabsDoujin (arabsdoujin.online), MangaHub.link,
YuriMoonSub (yurimoonsub.blogspot.com). All carry the catalogue's own
HENTAI content type — permanently out of this app's scope.

### Excluded — novels, not manga (2)
TeamXNovel (olympustaff.com — the novel side of Team X; its manga side
is built-in `teamx`), NovelsTown (novelstown.com).

### Also not counted
Multi-language platforms filed under the catalogue's "all" group
(BatoTo, MangaPark — global platforms, not Arabic-catalogue entries;
the adult ones there are excluded by the rule above anyway).

## THE GAP — 24 entries / 23 sites (candidates for the alternative set)

| # | Catalogue entry | Domain | Family (per catalogue) |
|---|---|---|---|
| 1 | FlixScans | flixscans.net | custom |
| 2 | MangaStorm | mangastorm.org | custom |
| 3 | 4uScans (Scans4u) | 4uscans.com | Keyoapp theme |
| 4 | ComicArab | comicarab.com | Madara |
| 5 | Hadess (CrowScans) | hadess.xyz | Madara |
| 6 | GateManga | gatemanga.com | Madara |
| 7 | Gmanga | gmanga.site | custom |
| 8 | MangaPeak | mangapeak.org | Madara |
| 9 | MangaRose | mangarose.net | Madara |
| 10 | ShadowxManga | shadowxmanga.com | Madara |
| 11 | YonaBar | yonabar.xyz | Madara |
| 12 | Olaoe | olaoe.cyou | Madara |
| 13 | MangaAtrend | mangaatrend.net | MangaReader theme |
| 14 | MangaFlame | mangaflame.org | MangaReader theme |
| 15 | MangaNoon + Manjanoon | vrnoin.site | MangaReader theme (ONE site, two catalogue entries) |
| 16 | MangaPro | promanga.pro | MangaReader theme |
| 17 | NoonScan | noonscan.com | MangaReader theme |
| 18 | PotatoManga | potatomanga.xyz | MangaReader theme |
| 19 | ScarManga | scarmanga.com | MangaReader theme |
| 20 | UmiManga | umimanga.com | MangaReader theme |
| 21 | VexManga | vortexscans.org | MangaReader theme |
| 22 | MangaSoul | manga-soul.com | Blogger (ZeistManga) |
| 23 | ManhaTok | manhatok.blogspot.com | Blogger (ZeistManga) — its extension copy was dropped in stage 1 (0 pages in smoke); the site itself is re-probed directly |

Per-site live verdicts (reachable? full chain? challenge-gated? dead?)
are in PROBE-RESULTS.md in this folder; only sites that pass the live
smoke (or are challenge-gated through our verification flow) ship in
the alternative set.

## FINAL VERDICTS (two probe passes, 2026-12-01 — see PROBE-RESULTS.md + PROBE-PASS2.md)

**The gap is ZERO. Not one of the 23 candidate sites qualifies** as
Arabic + non-adult + real + reachable today:

| Candidate | Final verdict | Evidence |
|---|---|---|
| FlixScans | DROP — English content (fails Arabic criterion); domain now serves an ad-redirect stub | pass 2 §1 |
| MangaStorm | DROP — domain NXDOMAIN (expired after Jul 2025) | pass 2 §2 |
| 4uScans | DROP — domain on the same ad-stub host now; chapters were never in server HTML (chain unverifiable even in archive) | pass 2 §3 |
| ComicArab | DROP — ADULT/HENTAI by its own title (content exclusion); DNS also dead (SERVFAIL) | pass 2 §4 |
| Hadess | DROP — ad-redirect stub, no manga content | pass 1 #5 |
| GateManga | DROP — chapter "list" is plain text with ZERO chapter URLs anywhere in the page; no reader step exists | pass 2 follow-up |
| Gmanga | DROP — domain repurposed (Japanese spam page) | pass 2 §5 |
| MangaPeak | DROP — was never a web reader (Android-app landing page); NXDOMAIN now | pass 2 §6 |
| MangaRose | DROP — real Madara site in archive (Oct 2025) but the domain TODAY serves only an ad-redirect stub on a shared traffic host; not reachable as a manga site | pass 2 §7 |
| ShadowxManga | DROP — gambling takeover (May 2024), NXDOMAIN now | pass 2 §8 |
| YonaBar | DROP — parked ("for sale") | pass 1 #11 |
| Olaoe | DROP — real Madara site in archive (Jul 2025, `/works/<slug>/`) but the domain TODAY serves only the same ad-redirect stub; not reachable as a manga site | pass 2 §12 |
| MangaAtrend | DROP — ad-click redirect | pass 1 #12 |
| MangaFlame | DROP — ad-click redirect | pass 1 #13 |
| MangaNoon/Manjanoon | DROP — NXDOMAIN (both platform eras gone) | pass 2 §9 |
| MangaPro | NOT A GAP — promanga.pro redirects to procomic.net = built-in `procomic` | pass 1 #15 |
| NoonScan | DROP — NXDOMAIN (parked Aug 2025, DNS gone) | pass 2 §10 |
| PotatoManga | DROP — parked ("Coming Soon") | pass 2 §11 |
| ScarManga | DROP — domain hijacked to a gambling site | pass 1 #18 |
| UmiManga | DROP — static Wayback-recovery DEMO, deep pages are stubs | pass 1 #19 |
| VexManga | DROP — English scanlator (fails Arabic criterion) despite a working chain | pass 1 #20 |
| MangaSoul | DROP — static Wayback-recovery DEMO | pass 1 #21 |
| ManhaTok | DROP — no chapter structure (posts embed images, no chapter index); its extension copy already failed stage-1 smoke with 0 pages | pass 1 #22 |

Consequence for v2.1.0: the alternative set ships with the full
registration machinery (the `library` field on source configs, mode
filtering, its own mode in the selector) and **zero sources** — the
honest result of the evidence, not a shortfall of effort. MangaRose
and Olaoe are the two to re-check in a future audit: both were real
Madara sites weeks ago, and if their domains ever serve the sites
again they become one-line config entries (`engine: madara`,
`library: "alt"`; Olaoe additionally needs `mangaPath: "works"`).
