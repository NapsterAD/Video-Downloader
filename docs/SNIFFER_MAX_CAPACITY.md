# NOVA Max-Capacity Sniffer

How NOVA catches what a WebView normally hides: the manifests, extension-less
endpoints and player-library URLs that never appear in the DOM. This document
is the synthesis of the SnapTube decode (`SNAPTUBE_SNIFFER_DECODE.md`,
`SNAPTUBE_SNIFFER_ROUND2_DECODE.md`) and an approach-level review of eleven
open-source downloaders.

It describes what is implemented, why each layer exists, what is deliberately
**not** implemented, and how the whole thing is verified without touching a
real third-party site.

---

## 1 · The problem

A modern video page rarely contains `<video src="…mp4">`. It contains one of:

| Shape | Example | Why a naive sniffer misses it |
|---|---|---|
| MSE + blob | YouTube, Instagram | `video.src` is `blob:https://…`; real bytes arrive via `SourceBuffer.appendBuffer` |
| HLS via JS | most CMS players | manifest fetched by `fetch`/XHR, URL has no media extension |
| HLS native | Safari-style pages | `<video src="master.m3u8">` only after a signed redirect |
| DASH | premium/DRM-free VOD | `.mpd` fetched by Shaka, often extension-less |
| Signed JSON API | social apps | URL lives inside a JSON body, escaped as `\u0026` / `\/` |
| Progressive MP4 | file hosts | direct URL, but behind `Referer`/`Origin` checks |
| Player in an iframe | embed hosts | the outer page never sees the inner DOM or network |

SnapTube solves this with two paths (decoded in the round-2 document): a
native `shouldInterceptRequest` that runs an extractor on every sniffed URL,
and an injected page script (`SNIFF_VIDEO`) that watches `Content-Type` and
`Content-Range`. NOVA keeps the *ideas* and rejects the *implementation
shortcuts* (§6).

---

## 2 · NOVA's eight layers

All eight run for every tab. They are independent: a page that defeats one is
still covered by the others.

### Layer 1 — Document-start page hooks

`PageDetectionScript.JS` is installed with
`WebViewCompat.addDocumentStartJavaScript(view, JS, setOf("*"))` **before**
the page's own scripts execute. This matters: a player that fetches its
manifest in an inline bootstrap script has already fired by
`onPageFinished`. Older WebView providers without
`DOCUMENT_START_SCRIPT` fall back to injection in `onPageStarted`, and the
`onPageFinished` rescan remains as the final safety net. The script is
idempotent (`window.__novaSniffer` guard) and exposes `__novaRescan` for the
late pass.

Inside the page the script installs:

- `fetch` wrapper — reads `Content-Type`, `Content-Length` and
  `Content-Range`, reports media responses, and scans JSON/text bodies.
- `XMLHttpRequest` wrappers on `open` **and** `send` — the `open` URL is
  captured because `responseURL` is empty until the response arrives, and
  `load` reads both headers and (text) body.
- `HTMLMediaElement.src` setter + `play()` — catches SPA players that assign
  `src` after mount.
- `MutationObserver` on `src`/`srcset`/`poster` — catches nodes inserted
  later, debounced to 400 ms.
- `PerformanceObserver({type:'resource', buffered:true})` plus a
  `performance.getEntriesByType('resource')` sweep — catches media a pre-roll
  ad loaded before the observer existed, or a player that bypassed
  `fetch`/XHR entirely.
- `MediaSource.addSourceBuffer`, `SourceBuffer.appendBuffer` and
  `URL.createObjectURL` — prove that the page is MSE/blob-backed and expose a
  user-triggered `captureStream`/`MediaRecorder` fallback when no recoverable
  manifest exists. Recording never starts from page input alone.

### Layer 2 — Player-library hooks

Wrapping network APIs does not catch a manifest handed to a library that
fetches through a worker. So the script wraps the three methods that always
receive the manifest URL:

| Library | Hook | Why |
|---|---|---|
| hls.js | `Hls.prototype.loadSource(url)` | the canonical HLS entry point |
| Shaka Player | `shaka.Player.prototype.load(url)` | DASH and HLS |
| Video.js | `videojs.Player.prototype.src(source)` | wraps native `src` for HLS |

Libraries load asynchronously, so `hookPlayerLibraries()` runs immediately and
is polled every second for the document lifetime (wrappers are idempotent); the
timer is released on `pagehide`.

### Layer 3 — Response classification

A URL is not the only evidence. `reportMediaResponse()` treats a response as
a candidate when **either**:

- `Content-Type` is `video/*`, `audio/*`, `application/vnd.apple.mpegurl`,
  `application/x-mpegURL`, `application/dash+xml`, `application/mp4` or
  `vnd.ms-sstr`; **or**
- `Content-Type` is `application/octet-stream` **and** the path ends in a
  known media extension.

A `Content-Range` total or `Content-Length` below **100 KB** is discarded:
that is SnapTube's own threshold, and it removes previews, poster frames and
audio sprites. A missing length is allowed, because many CDNs omit it on
`200`.

### Layer 4 — JSON and inline-data scan

`scanText()` unescapes `\/`, `\uXXXX` and `&amp;` before matching absolute
media URLs. It scans:

- `fetch`/XHR bodies whose type is JSON, text or JavaScript (8 MB cap);
- inline `application/json`, `ld+json`, `data-sjs` and
  `data-content-len` script tags.

This is the layer that recovers URLs from GraphQL responses and SPA bootstrap
blobs — the reason Instagram/Facebook/X URLs are reachable at all.

### Layer 5 — Native WebView network backup

`shouldInterceptRequest` runs for every sub-resource, including requests made
from workers and iframes the page script cannot see. For each request NOVA:

1. records the browser's real `Referer`, `Origin` and `User-Agent` in
   `BrowserRequestHeaders` (bounded LRU, 256 entries);
2. runs `MediaSniffer.sniff(url)`.

`MediaSniffer` is the classifier of record. It normalizes MIME parameters and
case, rejects transport segments, and distinguishes HLS from DASH (§3).

### Layer 6 — Service Worker backup

`ServiceWorkerController` is installed once in `Application.onCreate`, before
any WebView can activate a worker. Its process-wide client routes worker
requests to the active tab, applies the same EasyList/ad-block decision,
captures safe request headers, and reports known media URLs or media-like
`Accept` requests through the normal candidate pipeline. This covers traffic
that never reaches page `fetch`/XHR hooks or a WebViewClient callback.

### Layer 7 — Prove and preserve the request

Trusted DOM/player/structured-data URLs with no suffix do not enter the sheet
on trust alone. `CandidateProber.probeMedia` reads at most 4 KiB and requires a
media MIME or container/manifest signature (MP4/WebM/HLS/DASH/Ogg/FLAC/ID3/
WAVE/AVI). HTML, JSON, rejections and unknown bytes are dropped.

Fetch/XHR observations also carry a bounded request contract: method, up to
64 KiB body and 16 safe headers. Room v7 persists it; probe, preview,
preflight and HTTP/HLS/DASH workers replay it only to the same origin.
Transport-owned headers (`Cookie`, `Host`, `Origin`, `Referer`, `Range`,
`User-Agent`, etc.) cannot be page-overridden. HLS/DASH child resources inherit
only safe headers and always use GET.

### Layer 8 — Deep extraction and blob fallback

If the first seven layers produce nothing usable, `BrowserViewModel` escalates
to the site parsers and `NewPipeExtractor`. This is the same order SnapTube
uses: cheap observation first, extractor only on a real page URL.

For an unprotected MSE/blob player with no extractable manifest, NOVA offers a
visible **Record stream** action. Native code arms exactly one tab/navigation
for 10 seconds; only that session ID may send bounded chunks through the
bridge. A bounded channel streams them to app-private storage and publishes a
completed library row. This is a re-encoded real-time fallback, not a direct
download and not a DRM bypass.

---

## 3 · Classification rules that keep the sheet clean

The sheet is a download UI, not a packet log. Three filters do most of the
work.

### 3.1 Segments are never candidates

`MediaSniffer.isSegment()` rejects, before any extension or MIME rule:

- extensions `.ts`, `.m4s`, `.cmfv`, `.cmfa`, `.cmft`;
- paths containing `/seg-`, `/segment-`, `/seg_`, `/chunk-`, `/chunk_`,
  `/frag-`, `/frag_`, `/init-`, `init_segment`;
- `Range`/`bytestart`/`byteend` query windows;
- `.aac` files that are clearly chunks (`seg=`, `segment=`, `sq=`, `/seg`,
  `/chunk`).

A full `.aac` track is still a candidate. Without this filter an fMP4 segment
carrying `mime=video/mp4` looks exactly like a downloadable file, and one HLS
stream can add hundreds of rows.

### 3.2 HLS and DASH are different things

`Sniffed` now carries `isHls` and `isDash`. A DASH MPD is `isDash = true`,
`isHls = false`. This is not cosmetic: HLS expansion, AES-128 handling and
`HlsDownloadWorker` must never be pointed at an MPD.

Strong hints are accepted in both the path and the query:

| Format | Path | Query aliases |
|---|---|---|
| HLS | `/hls/`, `.m3u8` | `format=m3u8`, `format=hls`, `output=m3u8`, `type=m3u8`, or any `*.m3u8` value |
| DASH | `/dash/`, `.mpd` | `format=mpd`, `format=dash`, `output=mpd`, `type=mpd`, or any `*.mpd` value |

Weak words (`manifest`, `playlist`, `media/12345`) are still rejected: a URL
must prove it is media.

### 3.3 Request evidence travels with the resource

`BrowserRequestHeaders` stores only three headers — `Referer`, `Origin`,
`User-Agent` — keyed by scheme + host + path, so signed query strings still
share one entry. `AndroidPageContextHeaders` prefers the observed referer
over the reconstructed page URL, then adds cookies from `CookieManager`.

`Authorization`, `Content-Type` and bounded custom playback headers captured
from the actual fetch/XHR call may be retained for same-origin replay. Cookies
still come from the WebView cookie jar. Arbitrary transport overrides and
cross-origin credential forwarding are rejected.

---

## 4 · HLS quality expansion

A master playlist is one row ("Adaptive") until it is read. `BrowserViewModel`
now calls `HlsManifestInspector` once per master URL (2 concurrent, 64 URL
dedup cap, 60 s cache) and replaces that row with one row per variant:

```
1080p · HLS
720p  · HLS
480p  · HLS
```

`HlsVariant` carries `BANDWIDTH`, `RESOLUTION` (`width`/`height`) and
`CODECS`. Rows are sorted by height, then bandwidth. Failures are silent: if
the manifest needs a header the engine does not have, the original
downloadable row stays. The engine still selects the best variant itself
during download, so expansion is additive, never destructive.

The inspector is bounded: 512 KB body cap, 10 s call timeout, `UrlValidator`
check, cancellation cancels the OkHttp call (same `awaitResponse` contract as
the download workers).

---

## 5 · What each layer catches — and what it cannot

| Scenario | Caught by | Result |
|---|---|---|
| `<video src="movie.mp4">` | DOM scan | direct row |
| MP4 fetched by `fetch`, no extension | response headers | direct row |
| HLS master via hls.js | `loadSource` + response headers + intercept | expanded quality rows |
| HLS master in iframe | intercept (native) | expanded quality rows |
| DASH via Shaka | `Player.load` + `Content-Type` | one DASH row |
| Signed URL inside JSON | body scan | direct row |
| Media loaded before hooks | resource-timing sweep | direct row |
| Progressive MP4 behind Referer check | `BrowserRequestHeaders` | downloadable with correct headers |
| Media request uses POST/custom token header | fetch/XHR request capture + Room v7 | probe, preview and download replay the contract |
| Request originates inside Service Worker | process-wide worker client | URL/header observation + normal proof path |
| MSE + `blob:` (DRM-free) | deep extraction, then explicit recording fallback | direct format when recoverable; otherwise real-time WebM recording |
| DRM (`#EXT-X-KEY:METHOD=SAMPLE-AES`, Widevine) | **not attempted** | no row invented |
| Live HLS without `ENDLIST` | manifest parser + preflight/worker guard | shown as unavailable; no fake VOD download |

DRM is an explicit boundary. NOVA does not decrypt, does not hook EME, and
does not report a DRM stream as downloadable. `hasKey` on an inspection is
diagnostic only.

---

## 6 · External projects: adopt / adapt / avoid

Approach-level review only. **No GPL code was copied.** GPL projects were read
to understand *what* they observe, not *how* their code is written; the NOVA
implementation is independent Kotlin/JS. `NewPipeExtractor` remains a
GPL-3.0 library dependency used through its public API, as before.

| Project | License | Adopted idea | NOVA implementation |
|---|---|---|---|
| **SnapTube** (decode) | proprietary | header-based sniffing, 100 KB floor, 100 ms burst guard, `shouldInterceptRequest` backup | layers 1/3/5, `lastAt` map, native intercept |
| **Beedio** | GPL-2.0 | per-site extractor registry behind a sniffer | existing `SiteParserRegistry` + fallback order |
| **sniffWebkit** | GPL-2.0 | WebView resource interception as the primary path | layer 5 |
| **VBrowser-Android** | GPL-2.0 | request-header capture for playback | `BrowserRequestHeaders` |
| **videosniffer** | GPL-2.0 | MIME + extension classification | `MediaSniffer` |
| **IDLIX-App** | GPL-3.0 | iframe-aware scanning | same-origin iframe DOM scan |
| **FetchV** | — | browser-extension capture model | concept only; no code-level claim |
| **Media Downloader Unleashed** | — | player-library hooks | hls.js / Shaka / Video.js wrappers |
| **youtubedl-android** | — | bundled-extractor fallback | rejected; NewPipe + Kotlin parsers instead |
| **AIO-Video-Downloader** | — | README unavailable at review time | no code-level claim |
| **yt-dlp** | Unlicense | format model, manifest-first ordering | existing format sheet; no Python runtime shipped |
| **NewPipeExtractor** | GPL-3.0 | service extraction | unchanged dependency, public API only |

Two ideas were explicitly rejected:

1. **Bundling yt-dlp** (`youtubedl-android`). It adds a Python runtime,
   native libs and a second update channel for a capability NewPipe plus the
   Kotlin site parsers already cover. Revisit only if a target site regresses.
2. **Automatic MSE recording or raw `appendBuffer` dumping.** NOVA ships only
   an explicit user-controlled MediaRecorder fallback. It is same-tab,
   short-lived, bounded and disabled for anything the platform refuses to
   capture; raw fragment concatenation and DRM/EME interception remain refused.

---

## 7 · Safety posture

The page is untrusted input. Every layer assumes it is hostile.

- **Bridge is report/control only.** `NovaMediaBridge` returns nothing,
  evaluates nothing, rejects non-http(s) URLs, caps payloads at 128 KB, media
  batches at 50 URLs/2 000 chars each, and recording chunks at 70 KB encoded.
- **Same-origin request replay.** Page-observed method/body/headers are bounded
  and sanitized; credentials cannot cross origins and transport headers remain
  engine-owned.
- **Prove before fetching for UI.** An opaque URL must pass MIME/magic-byte
  verification before it appears as downloadable.
- **Recording requires native consent.** A page cannot create a file by
  emitting bridge controls; native Record must arm the exact tab/generation,
  the session ID is pinned, the channel is bounded, and navigation aborts it.
- **Bounded work.** 500 URLs per page, 12 URLs per bridge batch, 8 MB body
  scan, 64 KiB request body, 256-header LRU, 2 concurrent manifest reads,
  60 000 EasyList network rules, 30 formats per sheet and 4 GiB recording cap.
- **No DRM circumvention.** See §5.

---

## 8 · Verification

### Unit and source-contract tests (474 total, all green)

| Suite | Covers |
|---|---|
| `MediaSnifferTest` | segment rejection, MIME normalization, DASH vs HLS, query aliases, weak-hint rejection |
| `HlsPlaylistParserTest` | `RESOLUTION`/`CODECS`, variants, keys, byte ranges |
| `HlsManifestInspectorTest` | master expansion, header replay, media-playlist no-op, 404, HTML body, cache |
| `BrowserRequestHeadersTest` | retained vs dropped headers, signed-query keying, unsafe referer |
| `BrowserViewModelHlsTest` | expansion, sort order, failure keeps manifest |
| `NovaMediaBridgeTest` | bridge caps + JS source contract for page/player/MSE layers |
| `CandidateProberTest` | extensionless MIME/magic proof + POST/header replay |
| `MediaRequestReplayTest` | same-origin gate, transport-header stripping and bounds |
| `AdBlockerTest` | EasyList network rules, exceptions, domains and resource types |
| `BrowserMseRecordingSecurityTest` | native user-arm requirement + one-session recording |

The JS has no runtime on the unit-test classpath, so `NovaMediaBridgeTest`
pins source anchors (`isSegmentUrl`, `reportMediaResponse`,
`hookPlayerLibraries`, `__novaMse`, batch size). Behaviour is proven on-device
by the fixture below.

### Neutral fixture (no third-party site)

`docs/testmedia/sniffer_fixture.py` serves pages that exercise every layer with
local synthetic routes only:

| Route | Exercises |
|---|---|
| `/media?id=dom|fetch|json|iframe` → `video/mp4`, 256 KB | DOM, response-header, structured extensionless JSON and cross-origin iframe proof |
| `POST /post-media` | request body + custom playback-header replay through probe/preflight |
| `/hls/master` + `/hls/delayed` | HLS expansion and player hook created after the old 15-second cutoff |
| `/dash/manifest` | extensionless DASH classification and preflight |
| Service Worker → `/worker-only` | process-wide worker request observation |
| `/mse-only` | blob/MSE marker and explicit Record UI without a direct media URL |

Run it, point the emulator at `http://10.0.2.2:8765/` (or `adb reverse
tcp:8765 tcp:8765` and use `127.0.0.1`), and confirm the sheet shows:

- distinct proven rows for GET, POST, JSON, iframe and worker media,
- `720p · HLS` (not transport segments),
- one DASH row, not marked HLS,
- zero `.ts` rows.

Physical verification on 2026-11-23 used Android 13 / WebView 157.0.8103.50:
the sheet showed 8 deduplicated formats, POST replay returned 200, the
cross-origin iframe and Service Worker resources were range-probed, delayed
Hls.js was observed after 16 seconds, and `/mse-only` surfaced the Record bar.

### Regression gate

```
gradlew :app:testDebugUnitTest
gradlew :app:assembleDebug :app:assembleRelease :app:lintDebug
```

Lint baseline after this work: 0 errors.

---

## 9 · Files

| File | Role |
|---|---|
| `engine/extraction/NovaMediaBridge.kt` | `PageDetectionScript` — layers 1, 2, 4; bridge |
| `engine/browser/MediaSniffer.kt` | layer 5 classifier, segment filter, HLS/DASH |
| `engine/hls/HlsManifestInspector.kt` | master-playlist reader |
| `engine/hls/HlsPlaylistParser.kt` | playlist parser, `HlsVariant` metadata |
| `core/common/BrowserRequestHeaders.kt` | observed header store |
| `core/common/PageContextHeaders.kt` | header merge for the engine |
| `feature/browser/BrowserScreen.kt` | document-start install, intercept, fallback |
| `feature/browser/BrowserViewModel.kt` | expansion, budgets, probe folding |

---

## 10 · Known limits

- **MSE recording is real-time and re-encoded.** It depends on WebView support
  for `captureStream`/`MediaRecorder`, must play while recording, and is not
  equivalent to recovering the original segments.
- **Cross-origin iframes** are invisible to the page script; only the native
  intercept sees them, and only for requests the iframe itself makes.
- **Worker-internal POST bodies are not exposed by Android's
  `WebResourceRequest`.** Service Worker URLs and headers are observed, but a
  body created entirely inside a worker can only be replayed if it also becomes
  visible through a page/player path.
- **Live HLS/DASH** is rejected by preflight and repeated at the worker
  boundary. NOVA does not present an unbounded live stream as a normal VOD
  download.
- **DRM remains a hard boundary.** No EME/Widevine interception, key extraction
  or protected-stream recording is attempted.
