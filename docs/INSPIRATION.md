# NOVA — Inspiration Study: Grabbit & TubeAIO (AIO-Video-Downloader)

Comparative analysis of two reference projects, what NOVA took from each, and what it
deliberately did not take. Written as the decision record for Phases 9–12.

| | [Grabbit](https://github.com/ChandraChaan/grabbit) | [TubeAIO / AIO-Video-Downloader](https://github.com/shibaFoss/AIO-Video-Downloader) |
|---|---|---|
| Nature | Android browser + media sniffer + HLS downloader — NOVA's closest sibling (SnapTube-style UX, Kotlin, WebView) | All-in-one downloader built on yt-dlp (legacy) / NewPipe (NextGen); huge community, legacy Java/View codebase |
| Licence | **MIT** — code-level reference is safe with notice retention | **NCUF** (custom, non-commercial-only, not OSI) — ideas only, **zero code** may be taken |
| What it proves | The browser-first architecture NOVA already has can reach feature parity with commercial downloaders | Site coverage at scale requires an extraction engine behind a clean seam (NOVA's `ExtractorRegistry`) |

## What NOVA took from Grabbit (MIT) → Phases 9–10

| Grabbit idea | NOVA implementation | Where |
|---|---|---|
| Three-layer media detection (DOM + network + JSON data) | Full page-sniffer JS through the unchanged strict `NovaMediaBridge` (the network layer, `MediaSniffer`, was already Grabbit-inspired in Phase 8) | `engine/extraction/PageDetectionScript` |
| XHR/fetch/inline-JSON scanning with `\uXXXX`, `\/`, `&amp;` unescaping (Instagram-style escaping) | Same unescaping order, batched 40-URL reports, 500-URL runaway cap | `engine/extraction/PageDetectionScript` |
| `rejectIfHtml` — login walls and error pages must not be saved as "video" | `MediaResponseGuard` (pure) applied in HTTP, HLS segment and DASH segment paths | `engine/downloader/MediaResponseGuard` |
| Requests carry the page's cookies, referer and UA | `PageContextHeaders` seam + `AndroidPageContextHeaders` (CookieManager), referer persisted per task (`page_url`, Room v2) | `core/common/PageContextHeaders`, workers |
| Parallel multi-connection downloads (4 parts small / 6 large, offset writes) | Per-part **resumable sidecars** validated by NOVA's existing `ResumeValidator` (206 + exact range start + ETag/Last-Modified identity) — stronger than Grabbit, which has no cross-run per-part resume | `engine/downloader/HttpDownloadWorker` |
| HLS remuxed to MP4 after download (fMP4/TS with codec whitelist + csd checks) | `PlatformAvMuxer.remuxToMp4` with automatic `.ts` fallback; coordinator adopts the worker's final name/mime | `engine/muxer/*`, `HlsDownloadWorker` |
| Video-only + audio-only DASH merged on device (no re-encode) | Same: best video + best audio representation → platform muxer merge; honest failure when merge is impossible | `engine/dash/*`, `PlatformAvMuxer.merge` |
| AES-128 HLS (key fetch + per-segment decrypt, sequence-derived IV) | `EXT-X-KEY`/`EXT-X-MEDIA-SEQUENCE` parsing + pure `HlsCipher` (javax.crypto) | `engine/hls/*` |
| Share-to-app + clipboard "grab it" banner | `ACTION_SEND`/`ACTION_VIEW` intent filters + resume-time clipboard banner | `MainActivity`, `navigation/ClipboardGrabBanner` |
| Quality picker with resolution · container · size | Options-sheet metadata line for the selected stream | `feature/download/DownloadOptionsSheet` |
| Background audio via a small Media3 session service | `PlaybackService` (MediaSessionService) + `PlayerScreen` over `MediaController` | `feature/player/*` |

**Deliberately NOT taken from Grabbit:**
- Firebase Analytics/Crashlytics — conflicts with NOVA's no-trackers stance.
- Grabbit's resume logic — it is ETag-less and per-part transfer does not survive process death;
  NOVA's verified-resume design is strictly kept on top of the borrowed parallelism.
- Image grabbing — NOVA's blueprint is a video/audio downloader.

## What NOVA took from TubeAIO/AIO (NCUF — ideas only, zero code)

- **Extraction engine strategy** (their core asset): yt-dlp via a wrapper gives 1000+ sites but
  drags in GPL/LGPL obligations; NewPipe gives YouTube at the cost of GPL-3.0. NOVA's decision:
  keep the main build dependency-free and GPL-clean; the `ExtractorRegistry`/`MediaExtractor` seam
  stays the plug-in point for an optional, separately-distributed variant build. The pending
  Phase 8 checklist item "yt-dlp adapter (license decision)" is hereby **resolved as deferred**:
  no GPL dependency enters the main APK.
- **Video→audio extraction** (`Vid2AudioConverter` concept): implemented as a stream-copy
  `AvMuxer.extractAudio` wired into the Library — matches NOVA's locked release strategy
  ("subtitles and audio conversion").
- **Play-before-download** (their `NonUriHlsDataSourceFactory` + headers): noted as a future
  enhancement for NOVA's player; the `PageContextHeaders` seam makes it straightforward.
- **Local crash-log writer** (their `CrashLogWriter`) and **private vault / scheduled downloads**:
  recorded as backlog candidates; out of the current release scope.

**Deliberately NOT taken from TubeAIO/AIO:**
- Any source code — NCUF is a non-commercial custom licence; copying would chain NOVA to
  attribution + non-commercial terms and poison future distribution.
- Torrent support, movie sections, recommendation engine — scope explosion vs NOVA's
  browser-first blueprint.
- ObjectBox / PocketBase backend / promo-ads module — NOVA's Room queue and no-backend stance are
  strengths.

## Licence ledger

| Component | Licence | Status in NOVA |
|---|---|---|
| Kotlin/Compose/Room/Media3/OkHttp | Apache-2.0 / MIT-class | Dependencies as before |
| Grabbit-derived *approaches* | MIT source | Independently implemented; attribution comments kept at each site |
| NewPipeExtractor | GPL-3.0-or-later upstream; owner-supplied permission recorded | **Dependency present** in `app/build.gradle.kts` (`libs.newpipe.extractor`). Engineering use is authorized per the project owner; written grants plus applicable source/licence/notice obligations remain a release gate. See `docs/NEWPIPE_GPL_DECISION.md`. |
| TubeAIO/AIO | NCUF (non-commercial) | Architecture reference only, no code |
| EasyList network filter data | GPL-3.0 / CC BY-SA 3.0 dual licence | Official list fetched at runtime, cached for four days; network-rule parser is independent NOVA code and cosmetic rules are ignored. Distribution must retain the selected licence/attribution obligations. |
