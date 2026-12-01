# :extlib — host implementation of the extensions-lib 1.6 API

Coordinator-built, 2026-12-01. Module `extlib/` (Android library,
namespace `eu.kanade.tachiyomi.hostlib`), added to settings.gradle.kts;
`:extlib:assembleRelease` BUILD SUCCESSFUL.

## What it is

Extension packages link against the `eu.kanade.tachiyomi.*` API
(extensions-lib 1.6, commit 42255ee5fa) whose published artifact is
stubs-only — the host app must supply real implementations. This module
is that host implementation, written to the published binary API
(`library.api`, 421 lines) and spot-verified with javap against the
built AAR (HttpSource: protected final getNetwork, final getHeaders,
open getId/getClient/getVersionId; NetworkHelper(Context)+getClient;
SManga status constants — all matching).

## Implementations (all real, no stub bodies)

- `source/model`: SManga/SChapter as interfaces + host impls behind
  `Companion.create()` (incl. lib-1.6 `memo: JsonObject`), Page,
  MangasPage, Filter/FilterList (full sealed hierarchy), SMangaUpdate,
  UpdateStrategy.
- `source`: Source (suspend-only 1.6 surface), CatalogueSource
  (related-manga defaults per spec), ConfigurableSource, SourceFactory,
  UnmeteredSource.
- `source/online/HttpSource`: `network` resolves to the host-installed
  NetworkHelper; `id` = MD5("name/lang/versionId") first 8 bytes,
  sign bit cleared (the documented algorithm — runtime-vs-index id
  match is verified by the smoke harness); headers lazy from
  headersBuilder(); client = network.client; getImageUrl performs the
  image request and returns the final URL; setUrlWithoutDomain via
  java.net.URI path+query+fragment.
- `network`: NetworkHelper with host hook `clientProvider` (the app
  points it at MangaHttpClient's OkHttpClient → shared cookie jar +
  real-device UA apply to extension traffic); HttpException;
  Requests GET/POST builders; OkHttpExtensions Call.await/awaitSuccess
  (cancellation-aware); JavaScriptEngine delegating to a host-installed
  evaluator, throwing UnsupportedOperationException when none is
  installed (stage-1 limit — fails only calls that need JS).
- `AppInfo`: object with host-set version code/name.
- `host/ExtensionHostServices.install(context, networkHelper)`: the
  app's single wiring call — keeps a direct reference for HttpSource
  and registers NetworkHelper + application Context into Injekt.

## Injekt route (dex-verified, not assumed)

The first build attempt used JitPack (`com.github.mihonapp:injekt`)
and Gradle resolution timed out twice through the egress proxy while
curl fetched the same POM in ~1s. Ground truth was then taken from the
extension packages themselves: full `dexdump -d` disassembly shows the
only injekt calls are `InjektKt.getInjekt()`, `InjektFactory.getInstance(Type)`
and `api.FullTypeReference` — exactly injekt **1.16.1**, published on
Maven Central as `uy.kohesive.injekt:injekt-api:1.16.1` +
`injekt-core:1.16.1`. extlib depends on those; JitPack was removed
from settings.gradle.kts entirely. Registration in
ExtensionHostServices uses `Injekt.addSingleton(FullTypeReference, …)`
per the 1.16.1 javap-verified signatures.

## OkHttp

extlib pins okhttp 5.4.0 (the version extensions target). The
:backend bump 4.12.0 → 5.4.0 is handled with the backend host-logic
work and verified by its test suite.

## Note on process

A first implementation attempt by a subagent was stopped by an
automated execution-risk flag on the cloned stub tree; the coordinator
therefore wrote this module directly, implementing the public
Apache-2.0 API from its published binary signature file (see
extlib/NOTICE.md for attribution).
