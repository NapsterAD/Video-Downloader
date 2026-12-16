# NOVA — Architecture

MVVM + pragmatic Clean Architecture. Kotlin-first, Compose-first, browser-first.

## Layers

```
Presentation   Compose UI · ViewModels (StateFlow) · 5-destination navigation
Domain         Models · URL validation · candidate and download rules
Engine         Multi-layer sniffer · extractors · HLS/DASH · conversion · verified transfers
Platform       Room · DataStore · app-owned storage · foreground service · notifications
```

## Current layout — single `:app` module, feature packages

Feature packages mirror planned Gradle modules; splitting into `:core`, `:feature:*`
and `:engine` happens only when the codebase justifies it (blueprint guidance:
avoid premature module ceremony).

| Package                     | Responsibility                                      |
|-----------------------------|-----------------------------------------------------|
| `core.designsystem`         | Brand tokens, Google Sans theme, shapes, reusable M3 components |
| `core.common`               | URL validation, byte/speed/ETA formatters           |
| `core.model`                | Domain models: media, downloads, library            |
| `navigation`                | 5-destination NavHost, labelled bottom bar, shared hand-off |
| `feature.browser`           | WebView, tabs, history, download listener           |
| `feature.download`          | Download options bottom sheet                       |
| `feature.downloads`         | Queue UI + `DownloadsViewModel`                     |
| `feature.library`           | Offline files UI + `LibraryViewModel`               |
| `feature.player`            | Media3 controller, background playback, preview |
| `feature.library`           | Room-backed library, sort/filter, sharing          |
| `feature.settings`          | DataStore-backed settings + battery shortcut       |
| `core.datastore` / `core.network` | Settings persistence, network policy         |
| `engine`                    | Sniffing, extraction, manifests, download, conversion, muxing |

## Key decisions

- **KSP over kapt** for Hilt + Room: faster, Kotlin 2.2-native.
- **Compose BOM 2026.06.01** pinned: newest line compatible with Kotlin 2.2 / KSP 2.2.21.
- **Responsive Compose over Figma absolute coordinates**: the previous 390×844
  `FBox`/`FText` mocks broke on other sizes, 200% font scale and dark mode. They are
  removed; all screens now use constraints, weights, lazy lists and theme colors.
- **Five destinations** (Home, Browser, Downloads, Library, Settings). The fixed
  route table and visible labels keep Library and its child routes distinct from
  the adjacent Settings slot.
- **StateFlow ViewModels** are the seam: the in-memory queues are replaced by
  Room-backed repositories in later phases without changing screen contracts.
- **Direct media first**, then native HLS/DASH and site extractors. A bundled
  Python yt-dlp runtime is deliberately excluded because the Kotlin parsers and
  NewPipe API extractor cover the supported route set with a much smaller APK.
- **Security**: only http(s) navigable; `javascript:`, `file:`, `data:` rejected;
  filenames sanitised; no JS bridge exposing native functionality.

## Media detection contract

`NovaMediaBridge` accepts a bounded JSON contract from the untrusted page. It
rejects unsafe schemes and oversized payloads and forwards no native
capability. Detection is deliberately multi-layered:

1. `PageDetectionScript` installs before page code and hooks live DOM,
   `fetch`, XHR, media-source assignment, HLS.js/Shaka/Video.js,
   `MediaSource`/`SourceBuffer`, resource timing, structured data and JSON
   bodies.
2. `shouldInterceptRequest` captures WebView requests and their safe request
   headers.
3. The process-wide service-worker client covers worker-owned traffic.
4. Same-origin and cross-origin iframe inventories identify multi-player pages.
5. Generic HTML and site extractors provide page/API fallback.
6. `CandidateProber` proves extensionless URLs with MIME and magic bytes.
7. HLS/DASH preflight rejects live, malformed, DRM or unsupported layouts.
8. `DownloadListener` catches explicit browser downloads.

`DirectMediaExtractor` classifies observations and `ExtractorRegistry`
validates, normalises and deduplicates them before a `MediaCandidate` reaches
the UI. A URL is only a candidate until request/body evidence proves it. The
download boundary repeats junk-content and manifest-policy checks.

Pages with multiple media elements switch to play-first selection. Passive feed
URLs are cleared, a native prompt asks the user to play one item, and a
20-second capture window accepts only that playback's observations.

## Download engine (Phase 4, extended in Phases 9–10)

State machine: `QUEUED → CONNECTING → DOWNLOADING → COMPLETED`, with
`PAUSED`, `FAILED → RETRY_WAIT`, `CANCELED`.

**Junk guard:** a response whose Content-Type is a document (HTML/JSON) fails
the task (`MediaResponseGuard`) — login walls and expired links are never
saved as media.

**Request context:** every engine request replays the detecting page's Referer,
the browser cookies for the media host (`PageContextHeaders`), and the bounded
same-origin fetch/XHR method, body and safe headers (`MediaRequestReplay`).

**Direct transfers (`HttpDownloadWorker`)** come in two modes:

- *Sequential, verified resume*: the file is written to `<name>.part` and only
  appended after `ResumeValidator` accepts a `206` whose `Content-Range` starts
  at the exact local length and whose ETag/Last-Modified matches the stored
  identity. If the server ignores Range, returns `200`, changes identity or
  gives an invalid range, the partial is discarded and the transfer restarts
  from zero. `416` with a complete local file is treated as completion.
- *Parallel ranges* (fresh transfers ≥4 MiB): a `bytes=0-0` probe proves Range
  support and reveals total + identity; the transfer splits into 4 parts
  (<64 MiB) or 6 parts, each streamed into its own resumable sidecar
  `<name>.pN.part` gated by the same `ResumeValidator`. Cancellation keeps the
  sidecars, so a restart resumes every part exactly where it stopped. Parts
  concatenate into the final file only when all identities verify.

**HLS (`HlsDownloadWorker`)**: best-variant selection, redirect-safe child URL
resolution, VOD/DRM/encryption preflight, init segment, and up to four media
segments fetched concurrently. Fetched batches are appended in playlist order;
AES-128 segments are decrypted before write. The completed stream is remuxed
to MP4 when safe and otherwise published honestly as MPEG-TS.

**DASH (`DashDownloadWorker`)**: single-file representations go through the
verified HTTP worker; segmented MPDs are fully parsed (SegmentTemplate with
`$RepresentationID$/$Number$/$Bandwidth$`, SegmentList, Period-derived counts).
Media segments use the same bounded ordered fetcher as HLS. The best video and
audio representations are merged on-device with stream copy. No audio set →
video-only MP4; a failed merge fails the task honestly.

Destination paths are confined to the app's Movies directory.

`DownloadCoordinator` holds a persistent Room queue, runs at most 2 transfers,
retries with 1s/3s/8s backoff, adopts workers' late deliverable upgrades
(HLS remuxed `.ts`→`.mp4`), and re-queues interrupted tasks on startup.
The shared OkHttp transport uses bounded connect/read/write stalls without a
whole-file call deadline, so long downloads remain resumable.

**Phase 5 background execution:** `DownloadForegroundService` is a `dataSync`
foreground service that mirrors the Room queue into a progress notification with
Pause/Resume/Retry and Cancel actions. It starts when a transfer launches and
stops itself when no pending work remains. Wi-Fi-only is enforced by
`NetworkMonitor` + DataStore before scheduling, and a network callback
re-schedules queued work when a suitable network returns.

**OS limits (not bypassed):** Android 15+ restricts `dataSync` foreground-service
runtime (six hours in a rolling 24-hour window) and Android 16 adds job quotas.
Battery-optimisation exemption is never silently granted. Boot recovery is
best-effort because Android 12+ restricts starting foreground services from the
background; Room state + safe resume remain the real recovery path.

## Background execution constraint

Foreground service with progress notification, but Android 15+ `dataSync` services
have a six-hour rolling-24-hour runtime limit and Android 16 adds job quotas.
Therefore persistence + reconciliation is the primary reliability mechanism, not
"keep the process alive". Battery-optimisation exemption is user-approved only.

## Library, player & settings (Phase 6, extended in Phases 11–12)

The library is a projection of `DownloadRepository.observeCompleted()` — no
second source of truth. Deleting an item removes both the file and the Room row.
Sharing uses a `FileProvider` content URI (never a raw file path). "Extract
audio" stream-copies a video's audio track into a standalone `.m4a` that becomes
a new library row (`AvMuxer.extractAudio`).

The player runs over a `MediaController` bound to `PlaybackService`, a Media3
`MediaSessionService`: audio keeps playing with notification controls after the
screen is left.

The Browser retains WebViews across tab switches for speed. Android memory
pressure releases detached renderers while keeping tab metadata, and
`onRenderProcessGone` replaces a dead renderer without terminating NOVA.

Settings live in DataStore and are read by the coordinator (concurrency) and the
service (notification detail). Battery optimisation is opened in system settings
only when the user taps the row — NOVA never self-grants an exemption.

## External references

XDM (GPL-3.0-or-later), Seal, YTDLnis, Super Video Downloader, youtubedl-android,
ByWebView and Sibi Download Manager are studied as design/API references only.
Grabbit (MIT) is the closest sibling app and informed the Phase 9–10 detection
and engine approaches (independently implemented, attribution kept at each
site); TubeAIO/AIO (custom NCUF licence) is feature inspiration only with zero
code reuse. No GPL source has been copied; licence obligations are checked
before any dependency is added — see [docs/INSPIRATION.md](docs/INSPIRATION.md).
