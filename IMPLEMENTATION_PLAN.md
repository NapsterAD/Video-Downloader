# NOVA — Implementation Plan

| # | Phase                                   | Est.      | Status |
|---|-----------------------------------------|-----------|--------|
| 1 | Foundation & design system              | 2–3 days  | ✅ done — responsive M3 UI, five-route shell, labelled navigation |
| 2 | Browser engine (WebView, tabs, history) | 3–5 days  | ✅ done — WebView + tabs + history + validated download hook |
| 3 | Media detection & extraction            | 4–6 days  | ✅ done — HTML5 `<video>` JS bridge, direct/HLS/DASH classification, validation + dedupe |
| 4 | Download engine (queue, resume, retry)  | 5–8 days  | ✅ done — Room queue, OkHttp verified Range/206 resume, retry, 2-concurrent coordinator |
| 5 | Background execution & notifications    | 3–5 days  | ✅ done — dataSync foreground service, progress notification + actions, Wi-Fi gating, boot recovery |
| 6 | Library, player & settings persistence  | 4–6 days  | ✅ done — library from completed downloads, Media3 player, DataStore settings, FileProvider sharing |
| 7 | Hardening & release                     | 5-8 days  | ✅ done — regression matrix, process-kill recovery, 200% font + dark mode, FGS boot crash fixed |
| 8 | Advanced extraction (HLS/DASH)          | 4-6 days  | ✅ done — native HLS segment downloader, single-file DASH, engine routing |
| 9 | Detection depth (sniffer.js port)       | 2-3 days  | ✅ done — 3-layer JS detection, content-type guard, referer/cookies |
| 10 | Engine power (parallel, AES, muxing)    | 4-6 days  | ✅ done — parallel ranges, HLS→MP4, AES-128, segmented DASH |
| 11 | Reach (share-in, clipboard, audio)     | 2-3 days  | ✅ done — share intents, clipboard banner, background audio |
| 12 | Audio extraction & decision docs        | 1-2 days  | ✅ done — on-device audio track copy, GPL decision documented |
| 13 | UI revamp (Dribbble study)              | 2-3 days  | ✅ done — widget home, downloads dashboard, editorial library, Stitch hybrid home, device-verified at 100/200% |
| 14 | SnapTube round-2 backlog                | TBD       | 🔨 selected items shipped — batch grouping/retry and audio tiers; recycle bin, rate limit and alternate-track selection remain |
| 15 | Sniffer correctness hardening           | 1-2 days  | ✅ done — MIME-aware bridge, redirect-safe HLS, persisted HLS/DASH routing, 394 tests + debug APK green |
| 18 | Workflow integrity & privacy hardening  | 1-2 days  | ✅ done — Vault isolation/journal, non-destructive history, runtime Wi-Fi enforcement, browser play-first fixes, 470 unit + 2 device tests |
| 19 | Sniffer throughput & sustained-load     | 1 day     | ✅ done — bounded ordered HLS/DASH concurrency, streaming timeouts, renderer recovery, labelled navigation |

## Phase 1 checklist

- [x] Kotlin + Compose project, Gradle version catalog
- [x] Hilt / Room / DataStore / Navigation / Media3 dependencies configured
- [x] NOVA colors, typography (Inter), shapes, 4dp spacing, reusable components
- [x] **Three** bottom destinations per blueprint: Browser, Downloads, Library
- [x] Home shortcuts moved to the Browser new-tab page (no fourth tab)
- [x] Responsive layouts replacing absolute Figma dp-coordinate mocks
- [x] Edge-to-edge activity with system insets respected (no hidden nav bar)
- [x] Brand splash + adaptive launcher icon
- [x] MVVM ViewModels with StateFlow + Hilt for browser/downloads/library/shared state
- [x] URL scheme validation and safe download filename sanitisation
- [x] Unit tests (formatters, tokens, URL validator, ViewModels) — all green
- [x] Compose UI tests (navigation shell, dark theme, options sheet) via Robolectric
- [x] `./gradlew build` green — debug + release APK, lint, tests

## Phase 3 checklist

- [x] `MediaExtractor` / `ExtractionContext` seam + `DirectMediaExtractor`
- [x] HLS (`.m3u8`) and DASH (`.mpd`) classification alongside MP4/WebM/audio
- [x] Scoped `NovaMediaBridge` (one JSON-array method, size caps, http(s) only)
- [x] DOM `<video>` src/currentSrc/source detection on page finish
- [x] Validation, host/path/query normalisation and deduplication before FAB
- [x] `ExtractorRegistry` ready for yt-dlp adapter without UI changes
- [x] Unit tests: classifier, registry, dedupe, bridge safety, ViewModel detection
- [x] Device verification: local HTML5 fixture → FAB appears (6 observed sources)

## Phase 4 checklist

- [x] Room `downloads` table entity/DAO with full resume metadata
- [x] `DownloadRepository` / `DownloadController` seams (Room + coordinator implementations)
- [x] `ResumeValidator`: Range 206 + Content-Range offset + ETag/Last-Modified identity checks
- [x] `HttpDownloadWorker`: single connection, `.part` file, safe append vs verified restart
- [x] `DownloadCoordinator`: 2 concurrent transfers, pause/resume/cancel/retry with backoff
- [x] Startup reconciliation re-queues interrupted tasks from Room
- [x] Options sheet now enqueues a real transfer; fake progress ticker removed
- [x] Tests: state machine, Range handling, identity change, server-ignores-Range, path escape, Room DAO
- [x] Device verification: 8 MB transfer completed, pause/resume, MD5 matches source payload

## Phase 5 checklist

- [x] `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `POST_NOTIFICATIONS`, `WAKE_LOCK` permissions
- [x] DataSync foreground service with low-importance channel and progress notification
- [x] Notification actions: Pause/Resume/Retry + Cancel, routed back to the coordinator
- [x] Runtime notification permission requested when a download starts (Android 13+)
- [x] Wi-Fi-only / unmetered network gate via DataStore + ConnectivityManager
- [x] Network callback re-schedules queued work when a suitable network returns
- [x] Boot recovery receiver (best-effort, OS restrictions documented)
- [x] Tests for notification state mapping
- [x] Device: service recorded `isForeground=true`, notification posted with 2 actions, service stopped after completion

## Phase 6 checklist

- [x] Library derived from completed Room downloads (no seeded fake items)
- [x] Search, type filters, Recent/Name/Largest sorting, real storage total
- [x] File sharing via FileProvider + system chooser; delete removes file and DB row
- [x] Media3 ExoPlayer offline playback with seek/fullscreen controls
- [x] DataStore settings: Wi-Fi only, concurrency (1–3), notification toggles
- [x] Coordinator honours configured concurrency; notification respects progress toggle
- [x] Battery settings shortcut with honest "Android decides" copy
- [x] Tests for repository-backed library, filters, sorting, real file deletion
- [x] Device: library lists real downloads, player UI renders, setting persists across restart

## Phase 7 checklist

- [x] 200% font scale: filter chip rows made horizontally scrollable
- [x] Dark mode: all destination screens render
- [x] Process killed mid-transfer → Room reconcile → resume → MD5 verified
- [x] Server failure / Range ignored / identity change / path escape tests
- [x] Boot-recovery FGS crash fixed (immediate idle notification)
- [x] Release R8 rules + lint clean of errors
- [x] Full matrix recorded in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md)

## Phase 8 checklist

- [x] Pure `HlsPlaylistParser`: master variant selection by BANDWIDTH, EXTINF segments, EXT-X-MAP init segment, relative URI resolution
- [x] `HlsDownloadWorker`: manifest fetch → best variant → sequential segment download into one MPEG-TS file, live progress with bitrate-based estimate
- [x] `MpdParser` + `DashDownloadWorker`: single-file MPD representation downloaded via the verified HTTP worker; segmented DASH refused with a clear error
- [x] `DownloadCoordinator` routes by stream kind; HLS saved as `.ts` (`video/mp2t`), library badge "HLS"
- [x] Shared browser User-Agent (`HttpUserAgent`) for manifests, segments and direct downloads
- [x] Completed size records the real file size (not the progress estimate)
- [x] Tests: HLS parser (4), HLS worker via MockWebServer (3), MPD parser (3) — 75 tests total green
- [x] Device E2E: local HLS fixture → detection → FAB jump → download → `stream.ts` 8192 B, segments in order
- [x] yt-dlp runtime decision — not bundled; NewPipe/Kotlin extractors remain the supported fallback and the APK/runtime cost is avoided

## Phase 9 checklist — Detection depth

- [x] Full page-sniffer JS (`PageDetectionScript`): DOM scan + MutationObserver (400 ms debounce),
      `HTMLMediaElement.src` setter hook, `play()` hook, `<a href>` media links, Open Graph/twitter meta,
      inline JSON (`application/json`, `ld+json`, SPA bootstrap blobs), `fetch`/XHR response scanning
      with `\/`, `\uXXXX`, `&amp;` unescaping (Instagram-style escaping) — all through the unchanged,
      strict `NovaMediaBridge` (legacy URL strings plus bounded `{u,m}` response observations,
      size caps, http(s) only)
- [x] Engine requests carry the page context: `Referer` header + WebView cookies via
      `PageContextHeaders` seam (`AndroidPageContextHeaders`, Hilt-bound), referer stored per task
      (`DownloadTask.pageUrl`, Room v2 `page_url` column with real migration 1→2)
- [x] Junk content-type guard (`MediaResponseGuard`): login-wall/error HTML and JSON responses fail
      the task instead of being saved as "video"
- [x] Share-to-NOVA: `ACTION_SEND` (text/plain) + `ACTION_VIEW` (http/https) intent filters,
      singleTask relaunch, shared link routed into the browser via `NovaSharedViewModel`
- [x] Clipboard "grab it" banner on resume (foreground-only reads, Android 10+ compliant)

## Phase 10 checklist — Engine power

- [x] Muxing seam `AvMuxer` + platform `PlatformAvMuxer` (MediaExtractor/MediaMuxer, stream copy,
      no re-encode): merge, remux-to-MP4 (csd-aware, codec whitelist), audio extraction
- [x] Parallel multi-connection HTTP: `bytes=0-0` probe (206 + total + identity) → 4 parts
      (<64 MiB) / 6 parts (≥64 MiB) → per-part resumable sidecars `<name>.pN.part`, each gated by
      the same `ResumeValidator` (206, exact range start, ETag/Last-Modified identity) → concat →
      finalize; sequential path unchanged for small/unknown-size transfers; cancellation keeps
      sidecars for verified per-part resume
- [x] HLS AES-128: `EXT-X-KEY` parsing, `EXT-X-MEDIA-SEQUENCE` IV derivation, `HlsCipher`
      (javax.crypto AES/CBC), key fetched once per URL
- [x] HLS delivered as MP4: post-download `remuxToMp4` attempt; `.ts` fallback kept when codecs are
      not MP4-safe (`Result.fileName`/`mimeType` override adopted by the coordinator)
- [x] Segmented DASH: full `MpdParser` (AdaptationSet content types, SegmentTemplate
      `$RepresentationID$/$Number$/$Bandwidth$` with Period-duration counts, SegmentList),
      best video + best audio downloaded, on-device merge; video-only fallback when the MPD has no
      audio set; merge failure fails the task with an honest error

## Phase 11 checklist — Reach

- [x] Background audio: `PlaybackService` (Media3 `MediaSessionService`, audio focus,
      becoming-noisy, wake mode) + `PlayerScreen` rewritten over `MediaController` — playback and
      notification controls survive leaving the screen
- [x] Download options sheet shows container + quality + size for the selected stream
- [x] Library "Extract audio" action with busy state and one-shot result banner

## Phase 12 checklist — Audio extraction & decision docs

- [x] On-device audio extraction (stream copy of the audio track → `.m4a`) as a new library row
- [x] Extraction licensing decision documented: NewPipe is present and its audited use is covered
      by owner-supplied permission; written grants and applicable notices/source obligations remain
      release artefacts (see [docs/NEWPIPE_GPL_DECISION.md](docs/NEWPIPE_GPL_DECISION.md))
- [x] Docs refreshed: README, ARCHITECTURE, IMPLEMENTATION_PLAN, RELEASE_CHECKLIST, TEST_PLAN

## Phase 13 checklist — UI revamp (Dribbble reference study)

Study: [docs/UI_REVAMP_DIRECTION.md](docs/UI_REVAMP_DIRECTION.md) — Banking (Ronas IT),
Vogueon/Zest (Phenomenon), Learning OS, Student Portal (Ronas IT). Patterns transfer, not paint.

- [x] **Widget home** ("Learning OS" bento + Vogueon honesty): hardcoded `example.com`
      demo feed removed; Home is now real Room-backed modules — "Continue downloading"
      card (top transfer, status pill, animated progress, `+N more · N queued`),
      "Recent grabs" row (last 6 completed, tap-to-play), shortcuts and search kept;
      `HomeViewModel` projects the same repository as Downloads/Library
- [x] **NavHost wiring**: widget → Downloads queue, recent card → player route
- [x] **Downloads data-first dashboard**: hero stat card (Active · Queued · Stored with
      tabular numbers), one status-color system (`NovaStatusColor`: brand/amber/success/
      alert/neutral) across pills, glyphs, progress bars and error text
- [x] **Library editorial strip**: "N videos · M audio · Z GB" honest stat line (tracks filters)
- [x] **Tokens**: `NovaAmber` (PAUSED) + `NovaAlert` (FAILED/CANCELED); light thumb palette
      shifted to muted stone/sage/clay (dark palette unchanged)
- [x] Tests: 108/108 green through the revamp; `NovaDesignSystemTest` tokens intact
- [x] Settings theme-source refactor (manual dark branching → colorScheme) +
      downloads dead-surface removed (test moved to the real production seam) —
      polish wave `72f5d38`, integrated suite 108/108

## Phase 14 backlog — SnapTube round-2 study (remaining optional scope)

Source: [docs/SNAPTUBE_ROUND2_DECODE.md](docs/SNAPTUBE_ROUND2_DECODE.md) (what their code does) +
[docs/SNAPTUBE_ROUND2_UI_SPEC.md](docs/SNAPTUBE_ROUND2_UI_SPEC.md) (what NOVA shows).
The P1 batch path and audio labels are implemented. The table below remains the
source for optional SnapTube-parity work that has not been placed in a release.

| P | Item | Touches |
|---|---|---|
| P1 | `FailureKind` categories + per-kind primary action on failed rows | `DownloadTask`, coordinator, `FailedTaskCard`, details pills |
| P1 | Batch: one quality for the whole batch + nearest-match per item | `DownloadBatch`, `BatchCard`, sheet CTA |
| P1 | DASH/HLS audio-track selection (multi-track manifests only) | `MpdParser`, `DashDownloadWorker`, sheet |
| P2 | Recycle bin (Move to trash, 30-day purge, restore/delete-forever) | Room v7 `trashedAt`, Library menu, new Trash route |
| P2 | Download speed limit (bits/s preset ladder) | `SettingsDataStore`, `HttpDownloadWorker`, Settings sheet |
| P2 | Free-space pre-check on batch enqueue | `BatchCard`, sheet CTA |
| P2 | Persist last speed for cold-start rows | Room v6, Downloads list |
| P2 | Subtitle sidecar download + CC badge | DASH/HLS parser, Library row |
| P3 | Social-host explainer line in the grab banner | `ClipboardGrabBanner`, `LinkGrabBanner` |
| ⛔ | Overlay window player, bundled FFmpeg, ad attribution fields | refused |

## Phase 15 checklist — Sniffer correctness hardening

Goal: make a detected stream survive the complete path — page observation → candidate merge →
manifest inspection → persisted queue → correct worker — even when its URL has no extension,
redirects, or contains a signed query.

- [x] **Structured browser observations:** Fetch/XHR response `Content-Type` now crosses the
      JavaScript bridge as `{u,m}`; legacy string entries remain accepted. MIME input is bounded and
      still passes native URL validation/classification.
- [x] **Early/late player coverage:** document-start hooks report extensionless HLS.js, Shaka and
      Video.js sources; wrappers are idempotent, and small HLS/DASH manifests bypass the progressive
      media size-noise filter.
- [x] **Candidate integrity:** sniffed rows merge with extractor rows instead of replacing title,
      duration, thumbnail, paired-audio or quality metadata. A stronger response MIME can enrich an
      earlier URL-only observation.
- [x] **Navigation ownership:** WebView commit/redirect URLs update tab state and load guards.
      A per-navigation generation prevents late probes, HLS reads and deep extraction from mutating
      a reloaded page.
- [x] **Protocol-first queue routing:** Room v6 persists `AdaptiveStreamKind` (`HLS`/`DASH`). The
      coordinator chooses workers from persisted/MIME evidence rather than relying on `.m3u8` or
      `.mpd` suffixes; refreshed links must retain the same adaptive protocol.
- [x] **Signed URL + redirect safety:** query cleanup preserves original escaping, ordering,
      duplicate parameters and fragments. HLS master/media playlists resolve relative children from
      the final redirected response URL.
- [x] **Honest legacy output:** an older HLS row carrying an `.mp4` destination can route to the HLS
      worker; failed remux publishes an actual `.ts` name and `video/mp2t` MIME, never TS bytes under
      an MP4 name.
- [x] **False-positive control:** transport segments remain filtered; response MIME may prove video
      behind an image-looking URL, while a page-controlled query hint alone may not.
- [x] **Verification:** exact injected JS exercised in Node; Android `testDebugUnitTest` passed
      **394/394** with zero failures/errors/skips; `assembleDebug` passed.
- [x] **Physical-device/site matrix:** login/cookie-gated, cross-origin iframe,
      pre-roll, extensionless HLS and extensionless DASH fixtures were exercised
      on Android 13 / WebView 157. Blob-only DRM-free MSE retains its explicit
      recording fallback; DRM bypass remains out of scope.

## Phase 16 checklist — Resource Atlas integration audit

- [x] **Modern bridge with safe fallback:** `WebMessageListener` is preferred and the legacy
      `JavascriptInterface` is installed only when modern listener registration is unavailable;
      URL-only observations can be enriched once by later MIME/DOM-type evidence.
- [x] **HTML/player discovery:** `<source type>`, lazy `data-*` sources, relative/protocol-relative
      URLs, escaped JSON URLs, JSON-LD and player configs feed the same validated candidate path;
      generic HTML network fallback is cookie-aware, byte-bounded and recursion-bounded.
- [x] **Fail-closed manifest gate:** adaptive rows start `PENDING`, remain disabled until explicit
      `DOWNLOADABLE_VOD`, and all queued preflights wait behind a semaphore instead of being
      silently dropped. Browser, deep extractor, batch, single and pasted-manifest flows share it.
- [x] **Recursive HLS classification:** master playlists follow the best variant from the final
      redirected URL; live, malformed, FairPlay/session-key DRM, unsupported encryption and
      referenced external-audio groups receive distinct blocked states.
- [x] **Worker enforcement:** HLS repeats live/DRM/encryption/external-audio checks at the download
      boundary; DASH retains its dynamic/ContentProtection guard and final-redirect base handling.
- [x] **Parser hardening:** proven NOVA parsers remain authoritative; Media3 adapters are bounded
      fallbacks, resolve HLS children against the manifest base, use DASH period duration, and
      refuse unknown/huge/ranged DASH layouts that NOVA cannot safely append yet.
- [x] **Permission record:** owner-supplied authorization is recorded; written grants and applicable
      licence/source/notice artefacts remain part of release packaging.
- [x] **Verification:** exact injected JavaScript syntax checked in Node; `testDebugUnitTest` passed
      **429/429** with zero failures/errors/skips; Android lint completed with **0 errors**; debug APK
      assembled successfully.

## Phase 17 checklist — Sniffer gap closure

- [x] **Extensionless proof:** trusted DOM/player/structured-data sources are admitted only after
      bounded MIME or magic-byte verification; arbitrary HTML/JSON/API responses stay hidden.
- [x] **Request fidelity:** fetch/XHR method, bounded body and safe custom headers cross the bridge,
      survive Room v7, and reach probe, preview, preflight and HTTP/HLS/DASH workers. Replay is
      same-origin only; transport-owned headers cannot be overridden.
- [x] **Service Worker traffic:** process-wide client installs before WebView creation, applies
      ad-block policy and reports media-like worker requests into the active tab's normal pipeline.
- [x] **Structured JSON:** bounded recursive key-aware discovery covers extensionless media fields;
      URL suffix scanning remains a secondary signal and segment rows remain suppressed.
- [x] **Late players:** idempotent HLS.js/Shaka/Video.js polling now lives for the document lifetime
      and releases on `pagehide`, covering players created after a delayed user gesture.
- [x] **EasyList:** offline host fallback plus asynchronous official-list cache, network rules,
      exceptions, domain/third-party and common resource-type options; cosmetic rules are ignored.
- [x] **Blob/MSE fallback:** createObjectURL, MediaSource, SourceBuffer and byte activity are
      observed; when extraction has no direct format, explicit user-controlled MediaRecorder output
      is streamed into a completed library row.
- [x] **Recording security:** native UI must arm the exact tab/navigation for one short-lived
      session; page-only controls are ignored, session IDs are pinned, queue/file/chunk limits are
      enforced and navigation aborts the session. DRM/EME remains out of scope.
- [x] **Reference/licensing record:** owner authorization remains recorded; EasyList runtime data
      and its attribution/source obligations are added to the licence ledger.
- [x] **Verification:** exact injected JavaScript passed Node parsing; `testDebugUnitTest` passed
      **443/443** with zero failures/errors/skips; lint completed with **0 errors**; debug APK
      assembled, installed and cold-launched successfully on RMX3370.
- [x] **Physical-device matrix:** Android 13 / WebView 157 neutral fixture verified extensionless
      GET, POST body/custom header replay, structured JSON, Service Worker, cross-origin iframe,
      HLS/DASH, a player created after 16 seconds, and DRM-free MSE Record UI. The sheet showed
      8 deduplicated formats and no transport-segment rows.

## Phase 18 checklist — Workflow integrity & privacy hardening

- [x] **Vault boundary:** public completed queries exclude vaulted rows; Downloads/details and
      duplicate-open cannot bypass the credential gate. Vault uses `FLAG_SECURE`, relocks on
      background, cancels stale completion notifications and is excluded from backup/transfer.
- [x] **Crash-safe Vault moves:** per-task filesystem journals reconcile a process death between
      the file move and Room commit; failed commits roll back instead of orphaning a file.
- [x] **Ownership-safe history/delete:** Room v9 adds `visible_in_downloads`; Remove/Clear finished
      hide completed queue history without deleting the Library owner or physical file. Physical
      delete failures retain their Room owner.
- [x] **Queue reliability:** application startup owns interrupted-work recovery; Wi-Fi policy and
      setting transitions stop live workers safely and requeue with an explicit wait reason.
- [x] **Notification isolation:** retry/share PendingIntents have per-task identity; Vault moves
      clear title-bearing completion rows.
- [x] **Browser integrity:** retained Activity-context WebViews require a media gesture, aggregate
      iframe inventories, reset expired capture windows, and clear real cookies/storage/cache/tabs.
- [x] **Media workflow:** direct URLs open output options, audio extraction uses collision-safe
      names, local playback positions persist, delete releases the MediaSession file handle, and
      MSE recording cleans stale parts/orphans.
- [x] **Persistence policy:** destructive Room fallback removed; app-owned media location is stated
      honestly; backup rules exclude media/Vault/absolute-path database state.
- [x] **Verification:** production and Android-test Kotlin compile; 470-test JVM/Robolectric suite
      plus real-WebView iframe and Vault secure-window instrumentation coverage.

## Phase 19 checklist — Sniffer throughput & sustained load

- [x] **Bounded ordered segments:** HLS and DASH media segments fetch up to four
      at a time, then append in playlist order. A failed child cancels the rest
      of its batch before publication.
- [x] **Adaptive integrity:** init segments remain ordered, AES key material is
      resolved before parallel work, range lengths still fail closed, and live,
      DRM, malformed or unsupported manifests remain blocked.
- [x] **Streaming transport:** engine requests use bounded connect/read/write
      stalls with no whole-file call timeout, so long transfers enter verified
      retry rather than hanging forever.
- [x] **WebView recovery:** Android low-memory callbacks release detached
      renderers while preserving tab metadata; `onRenderProcessGone` recreates
      the active tab instead of allowing Android to terminate the app.
- [x] **Navigation clarity:** all five persistent destinations carry visible
      labels at every font scale. Large text expands the bar rather than clipping
      `Downloads` or collapsing back to icon-only navigation.
- [x] **Regression coverage:** concurrent segment concurrency/order, DASH redirect
      resolution, navigation labels/routing, and the complete JVM/Robolectric
      suite run with zero failures.

## Release strategy (locked)

1. Direct MP4 download end-to-end first.
2. Then HLS/DASH and yt-dlp extraction, advanced sites, subtitles and audio conversion.

The foundation milestone is NOT site coverage — it is: a download can start, survive
interruption, resume safely, and finish as a valid file.

## Reference projects (study only, no code copied)

- **Grabbit** (MIT) — closest sibling app (browser + sniffer + HLS downloader). Its MIT licence and
  small, focused source made it the primary *approach* reference for phases 9-10 (network sniffer,
  page sniffer, parallel ranges, remux/merge via platform muxer). Independently implemented; see
  [docs/INSPIRATION.md](docs/INSPIRATION.md) for the full comparison and what was deliberately
  NOT taken (Firebase telemetry, ETag-less resume).
- **TubeAIO / AIO-Video-Downloader** (NCUF custom licence, non-OSI) — feature inspiration only,
  zero code (licence forbids safe reuse). Studied for yt-dlp/NewPipe engine strategy, audio
  extraction, play-before-download and vault concepts.
- **XDM** (GPL-3.0-or-later) — browser detection pipeline and download manager.
- **Seal** — minimal Material You design patterns.
- **youtubedl-android** — yt-dlp wrapper (check licence obligations; not currently a dependency).
- **Media3**, **OkHttp**, **ByWebView**, **Sibi Download Manager** — API references.

Reference-derived NOVA code remains independently implemented unless a dependency is explicitly
listed. The project owner reports permission from the audited reference owners; release records
must retain those grants plus every applicable third-party licence, notice and source obligation.
