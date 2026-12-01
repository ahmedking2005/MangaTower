# Keiyoushi Arabic extension smoke test — MangaTower v2.0 Stage 1

Date: 2026-12-01 (Africa/Cairo). Harness: standalone JVM (JDK 21) in this folder — extlib sources compiled in, each extension JAR loaded via URLClassLoader (parent = harness), `keiyoushi.source.Generated` instantiated, Arabic sources only, live chain popular → getMangaUpdate(details+chapters) → getPageList, 60 s per-call timeout, sequential, browser UA + in-memory cookie jar, egress via the build-env proxy.

## Summary

- Tested: **50** extension packages (42 `ar.*` SAFE + 8 `all.*` SAFE), all 50 JARs downloaded from their index `jarUrl` (0 missing/404).
- **WORKS: 30** · **CHALLENGE: 9** · **PARTIAL: 8** · **FAIL: 3**
- Source-id validation: **50/50 MATCH** — runtime id == index id for every source; the host's MD5 id generation in `HttpSource` is correct.
- Recommended BUNDLE (WORKS + CHALLENGE): **39** · DROP: **11**

## Host-contract findings (matter for the real app too)

1. The Keiyoushi runtime validates the host OkHttp client by interceptor class name: `UncaughtExceptionInterceptor`, `CloudflareInterceptor` and `UserAgentInterceptor` MUST be present; `BrotliInterceptor`/`IgnoreGzipInterceptor` must NOT be. The harness ships named pass-through/UA implementations (Cloudflare one is a stub — no WebView on JVM — so gated sites honestly surface as CHALLENGE).
2. Extensions resolve host services through Injekt: `NetworkHelper`, `kotlinx.serialization.json.Json`, `android.app.Application` and `Context` must be registered, and the Application must serve a working `getSharedPreferences` (in-memory here) plus cache/files dirs.
3. Host must ship OkHttp brotli + zstd modules and `kotlinx-serialization-json-okio` — extensions link them.
4. Extensions are built against kotlinx-coroutines **1.11.0**: with 1.10.2, MangaMillion died with `NoSuchMethodError runBlockingK$default`. Harness final runs use 1.11.0 (extlib itself was compiled against 1.10.2 and is forward-compatible). **The app should bump coroutines to 1.11.0.**
5. Extensions may hop to `Dispatchers.Main` (Dilar) and use `android.util.Base64` / `android.os.SystemClock` — trivial on Android, shadowed on JVM here. Dilar's reader additionally instantiates an Android **WebView** (verification path) — untestable on JVM, consistent with its known verification-gated status.

## Per-extension results

| Package | Source | Index id | Runtime id | Id | Popular | Chapters | Pages | Verdict | Detail |
|---|---|---|---|---|---|---|---|---|---|
| eu.kanade.tachiyomi.extension.all.dragonballmultiverse | Dragon Ball Multiverse | 3744905183009204736 | 3744905183009204736 | MATCH | 26 | — | — | **PARTIAL** | popular ok (26); mangaUpdate: java.net.SocketException: Socket closed [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was PARTIAL: chapters ok (118); pageList: java.net.SocketException: Socket closed] |
| eu.kanade.tachiyomi.extension.all.fastestmanga | Fastest Manga | 8174656475860495815 | 8174656475860495815 | MATCH | 10 | 99 | 28 | **WORKS** | full chain ok; first manga='How to Get My Husband on My Side'; firstPage imageUrl=true url=true |
| eu.kanade.tachiyomi.extension.all.mangaclub | Manga Club | 224439213405552464 | 224439213405552464 | MATCH | 20 | 55 | 11 | **WORKS** | full chain ok; first manga='101st Confession AR'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.all.mangamillion | Manga Million | 8929911308540155494 | 8929911308540155494 | MATCH | — | — | — | **FAIL** | popular: SocketTimeoutException: Read timed out (30s) [pass3 with kotlinx-coroutines 1.11.0: pass1's NoSuchMethodError runBlockingK ABI error is gone, so the extension now runs; its site did not respond in time] |
| eu.kanade.tachiyomi.extension.all.mangamulti | Manga Multi | 4120878138151019796 | 4120878138151019796 | MATCH | 20 | 79 | 55 | **WORKS** | full chain ok; first manga='Akame ga Kill AR'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.all.namicomi | NamiComi | 7830959603474646022 | 7830959603474646022 | MATCH | 11 | 1 | 32 | **WORKS** | full chain ok; first manga='The Years of Hell'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.all.thelibraryofohara | The Library of Ohara | 8205252065972088770 | 8205252065972088770 | MATCH | — | — | — | **FAIL** | popular: java.lang.NullPointerException:  |
| eu.kanade.tachiyomi.extension.all.yskcomics | YSK Comics | 9170389107417152397 | 9170389107417152397 | MATCH | 8 | 3 | 55 | **WORKS** | full chain ok; first manga='باتمان: ثلاثة جوكرات (2020)'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.alkhariqun | Alkhariqun | 7404661068058856786 | 7404661068058856786 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.anyonemanga | Anyone Manga | 2056490261402651047 | 2056490261402651047 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.areamanga | أريا مانجا | 8112280317896333809 | 8112280317896333809 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.ariatoon | AriaToon | 8156789703798131884 | 8156789703798131884 | MATCH | 20 | 8 | 12 | **WORKS** | full chain ok; first manga='زنوبيا'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.azora | Azora | 2482399499047903203 | 2482399499047903203 | MATCH | 17 | 342 | 8 | **WORKS** | full chain ok; first manga='Nano machine'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.comicsgate | ComicsGate | 8305275160230214656 | 8305275160230214656 | MATCH | 20 | 1 | 26 | **WORKS** | full chain ok; first manga='داني: العدد الثالث!'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.comicverse | Comic Verse | 7487319247633385575 | 7487319247633385575 | MATCH | 9 | 146 | 61 | **WORKS** | full chain ok; first manga='INVINCIBLE'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.despairmanga | Despair Manga | 886527590434722171 | 886527590434722171 | MATCH | 24 | 217 | 29 | **WORKS** | full chain ok; first manga='الزهرة العطرة تتفتح بكرامة'; firstPage imageUrl=true url=false [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was FAIL: popular: java.net.SocketException: Socket closed] |
| eu.kanade.tachiyomi.extension.ar.detectiveconanar | شبكة كونان العربية | 5702082694566979718 | 5702082694566979718 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was FAIL: popular: java.net.SocketException: Socket closed] |
| eu.kanade.tachiyomi.extension.ar.dilar | Dilar | 7634600808243438399 | 7634600808243438399 | MATCH | 10 | 253 | — | **PARTIAL** | chapters ok (253); pageList requires android.webkit.WebView (keiyoushi WebView verification path: android.view.View.<init> Stub! on JVM) — reader is WebView-gated, cannot complete on a plain JVM [pass2 after harness fixes; pass1 was PARTIAL: Main dispatcher missing] |
| eu.kanade.tachiyomi.extension.ar.eshadow | EShadow | 8617573161604126293 | 8617573161604126293 | MATCH | 7 | 0 | — | **PARTIAL** | popular ok (7); mangaUpdate returned 0 chapters |
| eu.kanade.tachiyomi.extension.ar.hijala | Hijala | 917436262447415426 | 917436262447415426 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.hizomanga | Hizo Manga | 4177563748162518441 | 4177563748162518441 | MATCH | 25 | 81 | 3 | **WORKS** | full chain ok; first manga='Your Eternal Lies'; firstPage imageUrl=true url=true |
| eu.kanade.tachiyomi.extension.ar.kawiimanga | Kawii Manga | 5037404094705788694 | 5037404094705788694 | MATCH | 20 | 38 | 36 | **WORKS** | full chain ok; first manga='I Only Need the Duke's Child'; firstPage imageUrl=true url=false [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was PARTIAL: chapters ok (38); pageList: java.lang.RuntimeException: Stub!] |
| eu.kanade.tachiyomi.extension.ar.lavascans | Lava Scans | 3209001028102012989 | 3209001028102012989 | MATCH | 32 | 378 | 9 | **WORKS** | full chain ok; first manga='Logging 10.000 Years into the Future'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.lonertranslations | Loner Translations | 323105186892383931 | 323105186892383931 | MATCH | 3 | 98 | 69 | **WORKS** | full chain ok; first manga='My Dearest Self With Malice Aforethought'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.manga3asq | مانجا العاشق | 1073624495230267708 | 1073624495230267708 | MATCH | 21 | 574 | 17 | **WORKS** | full chain ok; first manga='One Piece'; firstPage imageUrl=true url=true |
| eu.kanade.tachiyomi.extension.ar.mangaailand | Manga Ai Land | 7109397520501699498 | 7109397520501699498 | MATCH | 6 | 134 | 23 | **WORKS** | full chain ok; first manga='Juujika no Rokunin'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.mangacloud | MangaCloud | 1630897072449336068 | 1630897072449336068 | MATCH | — | — | — | **FAIL** | popular: kotlinx.serialization.MissingFieldException: Fields [booleanValue, integerValue, doubleValue, timestampValue, bytesValue, referenceValue, geoPointValue, arrayValue, mapValue] are required for type with serial name 'keiyoushi.firestore.Value', but they were missing |
| eu.kanade.tachiyomi.extension.ar.mangadar | MangaDar | 3975276517041363504 | 3975276517041363504 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.mangalek | مانجا ليك | 918460697583900080 | 918460697583900080 | MATCH | 25 | — | — | **PARTIAL** | popular ok (25); mangaUpdate: eu.kanade.tachiyomi.network.HttpException: HTTP error 400 |
| eu.kanade.tachiyomi.extension.ar.mangalink | مانجا لينك | 3568795724496898351 | 3568795724496898351 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was FAIL: popular: java.net.SocketException: Socket closed] |
| eu.kanade.tachiyomi.extension.ar.mangalionz | MangaLionz | 2589550143244611118 | 2589550143244611118 | MATCH | 0 | — | — | **PARTIAL** | popular returned 0 mangas (hasNext=false) |
| eu.kanade.tachiyomi.extension.ar.mangaorigin | Manga Origin | 4359631801518093704 | 4359631801518093704 | MATCH | 25 | 4 | 33 | **WORKS** | full chain ok; first manga='Mizutamari Ni Ukabu Shima'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.mangaspark | MangaSpark | 2436176998646301840 | 2436176998646301840 | MATCH | 0 | — | — | **PARTIAL** | popular returned 0 mangas (hasNext=false) |
| eu.kanade.tachiyomi.extension.ar.mangastarz | Manga Starz | 6058166507489091982 | 6058166507489091982 | MATCH | 25 | 257 | 2 | **WORKS** | full chain ok; first manga='Otherworldly Evil Monarch'; firstPage imageUrl=true url=true |
| eu.kanade.tachiyomi.extension.ar.mangaswat | MangaSwat | 7657007209499352344 | 7657007209499352344 | MATCH | 100 | 193 | 19 | **WORKS** | full chain ok; first manga='Revenge of the Iron-Blooded Sword Hound'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.mangatales | Manga Tales | 5218550345649535189 | 5218550345649535189 | MATCH | 50 | 30 | 15 | **WORKS** | full chain ok; first manga='Black Death'; firstPage imageUrl=true url=false [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was FAIL: popular: java.lang.RuntimeException: Stub!] |
| eu.kanade.tachiyomi.extension.ar.mangatek | MangaTek | 1011491016492324749 | 1011491016492324749 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.mangatik | MangaTik | 7080835850401649994 | 7080835850401649994 | MATCH | 24 | 115 | 18 | **WORKS** | full chain ok; first manga='little princess mint'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.mangatime | MangaTime | 215553151312092548 | 215553151312092548 | MATCH | 24 | 379 | 11 | **WORKS** | full chain ok; first manga='Blue Lock'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.manhatok | Manhatok | 743599002989616408 | 743599002989616408 | MATCH | 8 | 28 | 0 | **PARTIAL** | chapters ok (28); pageList returned 0 pages |
| eu.kanade.tachiyomi.extension.ar.murim | Murim | 4966914277555229831 | 4966914277555229831 | MATCH | 20 | 2 | 0 | **PARTIAL** | chapters ok (2); pageList returned 0 pages |
| eu.kanade.tachiyomi.extension.ar.nijitranslations | Niji Translations | 2102294221965772686 | 2102294221965772686 | MATCH | 25 | 189 | 6 | **WORKS** | full chain ok; first manga='Mage & Demon Queen'; firstPage imageUrl=true url=true |
| eu.kanade.tachiyomi.extension.ar.oduto | Oduto | 1862668423724227387 | 1862668423724227387 | MATCH | 1 | 25 | 44 | **WORKS** | full chain ok; first manga='BORUTO: Two Blue Vortex'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.onma | مانجا اون لاين | 335499577904379512 | 335499577904379512 | MATCH | 18 | 971 | 16 | **WORKS** | full chain ok; first manga='One Piece'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.reuomanga | REUO MANGA | 1743225368606160379 | 1743225368606160379 | MATCH | 20 | 91 | 3 | **WORKS** | full chain ok; first manga='Charlotte Has Five Disciples'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.rocksmanga | Rocks Manga | 3301038340499911137 | 3301038340499911137 | MATCH | 24 | 201 | 21 | **WORKS** | full chain ok; first manga='Juujika no Rokunin'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.stellarsaber | StellarSaber | 2142158598125421915 | 2142158598125421915 | MATCH | — | — | — | **CHALLENGE** | popular: challenge (HTTP 403) |
| eu.kanade.tachiyomi.extension.ar.teamx | Team X | 4110737012647435874 | 4110737012647435874 | MATCH | 10 | 15 | 30 | **WORKS** | full chain ok; first manga='fast break'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.xsanomanga | XSano Manga | 6170348197605244575 | 6170348197605244575 | MATCH | 8 | 217 | 20 | **WORKS** | full chain ok; first manga='BE BLUES'; firstPage imageUrl=true url=false |
| eu.kanade.tachiyomi.extension.ar.yokai | Yokai | 4337506350787725909 | 4337506350787725909 | MATCH | 4 | 124 | 20 | **WORKS** | full chain ok; first manga='Hunter X Hunter - Digital Colored'; firstPage imageUrl=true url=false |

## Recommended BUNDLE (WORKS + CHALLENGE = loadable; challenge-gated acceptable per MangaDar precedent)

- `eu.kanade.tachiyomi.extension.all.fastestmanga` — Fastest Manga (WORKS)
- `eu.kanade.tachiyomi.extension.all.mangaclub` — Manga Club (WORKS)
- `eu.kanade.tachiyomi.extension.all.mangamulti` — Manga Multi (WORKS)
- `eu.kanade.tachiyomi.extension.all.namicomi` — NamiComi (WORKS)
- `eu.kanade.tachiyomi.extension.all.yskcomics` — YSK Comics (WORKS)
- `eu.kanade.tachiyomi.extension.ar.alkhariqun` — Alkhariqun (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.anyonemanga` — Anyone Manga (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.areamanga` — أريا مانجا (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.ariatoon` — AriaToon (WORKS)
- `eu.kanade.tachiyomi.extension.ar.azora` — Azora (WORKS)
- `eu.kanade.tachiyomi.extension.ar.comicsgate` — ComicsGate (WORKS)
- `eu.kanade.tachiyomi.extension.ar.comicverse` — Comic Verse (WORKS)
- `eu.kanade.tachiyomi.extension.ar.despairmanga` — Despair Manga (WORKS)
- `eu.kanade.tachiyomi.extension.ar.detectiveconanar` — شبكة كونان العربية (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.hijala` — Hijala (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.hizomanga` — Hizo Manga (WORKS)
- `eu.kanade.tachiyomi.extension.ar.kawiimanga` — Kawii Manga (WORKS)
- `eu.kanade.tachiyomi.extension.ar.lavascans` — Lava Scans (WORKS)
- `eu.kanade.tachiyomi.extension.ar.lonertranslations` — Loner Translations (WORKS)
- `eu.kanade.tachiyomi.extension.ar.manga3asq` — مانجا العاشق (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangaailand` — Manga Ai Land (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangadar` — MangaDar (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.mangalink` — مانجا لينك (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.mangaorigin` — Manga Origin (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangastarz` — Manga Starz (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangaswat` — MangaSwat (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangatales` — Manga Tales (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangatek` — MangaTek (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.mangatik` — MangaTik (WORKS)
- `eu.kanade.tachiyomi.extension.ar.mangatime` — MangaTime (WORKS)
- `eu.kanade.tachiyomi.extension.ar.nijitranslations` — Niji Translations (WORKS)
- `eu.kanade.tachiyomi.extension.ar.oduto` — Oduto (WORKS)
- `eu.kanade.tachiyomi.extension.ar.onma` — مانجا اون لاين (WORKS)
- `eu.kanade.tachiyomi.extension.ar.reuomanga` — REUO MANGA (WORKS)
- `eu.kanade.tachiyomi.extension.ar.rocksmanga` — Rocks Manga (WORKS)
- `eu.kanade.tachiyomi.extension.ar.stellarsaber` — StellarSaber (CHALLENGE)
- `eu.kanade.tachiyomi.extension.ar.teamx` — Team X (WORKS)
- `eu.kanade.tachiyomi.extension.ar.xsanomanga` — XSano Manga (WORKS)
- `eu.kanade.tachiyomi.extension.ar.yokai` — Yokai (WORKS)

## DROP list (with reasons)

- `eu.kanade.tachiyomi.extension.all.dragonballmultiverse` — Dragon Ball Multiverse — **PARTIAL**: popular ok (26); mangaUpdate: java.net.SocketException: Socket closed [pass2 after harness fixes (Main dispatcher + Base64 shadows); pass1 was PARTIAL: chapters ok (118); pageList: java.net.SocketException: Socket closed]
- `eu.kanade.tachiyomi.extension.all.mangamillion` — Manga Million — **FAIL**: popular: SocketTimeoutException: Read timed out (30s) [pass3 with kotlinx-coroutines 1.11.0: pass1's NoSuchMethodError runBlockingK ABI error is gone, so the extension now runs; its site did not respond in time]
- `eu.kanade.tachiyomi.extension.all.thelibraryofohara` — The Library of Ohara — **FAIL**: popular: java.lang.NullPointerException: 
- `eu.kanade.tachiyomi.extension.ar.dilar` — Dilar — **PARTIAL**: chapters ok (253); pageList requires android.webkit.WebView (keiyoushi WebView verification path: android.view.View.<init> Stub! on JVM) — reader is WebView-gated, cannot complete on a plain JVM [pass2 after harness fixes; pass1 was PARTIAL: Main dispatcher missing]
- `eu.kanade.tachiyomi.extension.ar.eshadow` — EShadow — **PARTIAL**: popular ok (7); mangaUpdate returned 0 chapters
- `eu.kanade.tachiyomi.extension.ar.mangacloud` — MangaCloud — **FAIL**: popular: kotlinx.serialization.MissingFieldException: Fields [booleanValue, integerValue, doubleValue, timestampValue, bytesValue, referenceValue, geoPointValue, arrayValue, mapValue] are required for type with serial name 'keiyoushi.firestore.Value', but they were missing
- `eu.kanade.tachiyomi.extension.ar.mangalek` — مانجا ليك — **PARTIAL**: popular ok (25); mangaUpdate: eu.kanade.tachiyomi.network.HttpException: HTTP error 400
- `eu.kanade.tachiyomi.extension.ar.mangalionz` — MangaLionz — **PARTIAL**: popular returned 0 mangas (hasNext=false)
- `eu.kanade.tachiyomi.extension.ar.mangaspark` — MangaSpark — **PARTIAL**: popular returned 0 mangas (hasNext=false)
- `eu.kanade.tachiyomi.extension.ar.manhatok` — Manhatok — **PARTIAL**: chapters ok (28); pageList returned 0 pages
- `eu.kanade.tachiyomi.extension.ar.murim` — Murim — **PARTIAL**: chapters ok (2); pageList returned 0 pages

Notes: PARTIAL sources that reached chapters (Dilar — WebView-gated reader; KawiiManga was fixed to WORKS by the Base64 shadow) may still work on-device where a real WebView exists; they are dropped from the *verified* bundle because the full chain could not be proven here. MangaLek reaches popular (25) but its details/chapters call returns HTTP 400 from the site — retest on-device before final exclusion. Empty popular lists (MangaLionz, MangaSpark) and 0-chapter/0-page results (EShadow, Manhatok, Murim) are treated as not working, not as WORKS.

Raw data: `results.json` (merged final; `results-pass1.json` is the untouched first full pass, `results-pass2-rerun.json` / `results-pass3-mangamillion.json` the targeted re-runs after harness fixes). Harness: `src/main/kotlin/smoke/Main.kt`, run via `./gradlew run` with `run-env.sh` sourced.
