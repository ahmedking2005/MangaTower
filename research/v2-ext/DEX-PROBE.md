# Dex probe — coordinator, 2026-12-01

Probed with build-tools 36.0.0 `dexdump` on downloaded APKs in `apks/`.

## Entry class shape (CRITICAL for the runtime loader)

- Every APK declares manifest meta-data `tachiyomi.extension.class = keiyoushi.source.Generated`.
- For single-source extensions (checked: `tachiyomi-ar.azora-v1.6.75.apk`),
  `keiyoushi.source.Generated` is **the Source class itself**: `public final`,
  superclass is an obfuscated in-APK class chain (`Lr0;` → `Le1;` → …) that
  implements `eu.kanade.tachiyomi.source.ConfigurableSource` and ultimately
  extends our `eu.kanade.tachiyomi.source.online.HttpSource`. It has a public
  no-arg constructor and overrides like `getBaseUrl()`.
- Loader rule: instantiate `keiyoushi.source.Generated`; if the instance is a
  `eu.kanade.tachiyomi.source.Source` → it is the (single) source; else if it
  is a `SourceFactory` → call `createSources()`. Handle BOTH. Multi-source
  `all.*` APKs still need their Generated shape verified at integration time.

## External references (what the host MUST provide via parent classloader)

Azora APK: 152 external type refs total. Host-provided surface actually used:
- `okhttp3.*` (10 packages) + `okio`
- `eu.kanade.tachiyomi.source.{ConfigurableSource, online.HttpSource}` +
  `eu.kanade.tachiyomi.source.model.{FilterList, MangasPage, Page, SChapter, SManga}`
- `kotlinx.serialization.{json, encoding}` (+ descriptors/internal in mangalek)
- `uy.kohesive.injekt.api.FullTypeReference` (Injekt API is genuinely linked)
- `org.jsoup.nodes.*` (mangalek; host ships jsoup 1.18.3 via :backend)
- kotlin stdlib / coroutines internals, `android.app.*`
Everything else is obfuscated single-letter packages bundled INSIDE the APK
(the extensions are largely self-contained). No RxJava anywhere.

## Implication

Parent-first DexClassLoader with the app classloader as parent gives the
extensions our OkHttp (5.4.0 after the bump), our extlib API classes, jsoup,
kotlinx-serialization and Injekt — i.e. our cookie jar + real-device UA apply
to extension traffic as long as HttpSource.network resolves to the
host-registered NetworkHelper whose client is MangaHttpClient's client.
