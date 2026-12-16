# NOVA — Feature Upgrade Roadmap & Open-Source Reference Blueprint

**Status:** Engineering Proposal (Post-Hardening Baseline)  
**Baseline Verified:**
- **Build (`assembleDebug` + `assembleRelease`):** Passing (R8 minify + resource shrinking active)
- **Unit & Multi-SDK Robolectric (`testDebugUnitTest`):** 84 suites / 711 tests / 0 failures / 0 skipped (includes API 26, 28, and 35 coverage)
- **Lint (`lintDebug`):** 0 errors
- **Device Instrumentation (`connectedDebugAndroidTest`):** 5/5 passing on `RMX3370` (Android 13)

This document maps the next high-value feature upgrades on top of NOVA's existing architecture (parallel HTTP + verified resume, split-audio HLS, DASH, NewPipe playlists + subtitles, Tink AES256-GCM-HKDF encrypted Vault + `.novabak`, Private browser mode, custom SAF download tree, and `JobScheduler` boot recovery), grouped by APK size impact, Play-policy safety, and open-source licensing.

---

## Summary Matrix

| Tier | Feature | Target Surface | Primary Reference / Source | License | APK Bloat | Play Store Viability |
|---|---|---|---|---|---|---|
| **Tier 1** | In-app Video Trimmer & Chapter Cut | `PlayerScreen`, `LibraryScreen` | [`androidx/media`](https://github.com/androidx/media) (`Transformer`) · [`nikhil-here/quicktrim-android`](https://github.com/nikhil-here/quicktrim-android) | Apache-2.0 | **~0 MB** (already in app) | High |
| **Tier 1** | SponsorBlock Auto-Skip & Cut Markers | `PlayerScreen`, `PlaybackService` | [`ajayyy/SponsorBlock`](https://github.com/ajayyy/SponsorBlock) · [`Guy-Steiff/SponsorCut`](https://github.com/Guy-Steiff/SponsorCut) | Public REST API (check upstream LICENSE) | **~0 MB** | Medium–High (metadata API toggle) |
| **Tier 1** | MP4/M4A Cover Art & Tag Writer | `DownloadCoordinator`, `Media3MediaConverter` | [`sannies/mp4parser`](https://github.com/sannies/mp4parser) · [`VinylMusicPlayer/jaudiotagger`](https://github.com/VinylMusicPlayer/jaudiotagger) | Apache-2.0 (`mp4parser`) · check upstream LICENSE (`jaudiotagger`) | **Lightweight Java deps** | High |
| **Tier 2** | DLNA / UPnP Smart TV Cast | `PlayerScreen`, `LibraryScreen` | [`jupnp/jupnp`](https://github.com/jupnp/jupnp) · [`yinnho/UPnPCast`](https://github.com/yinnho/UPnPCast) · [`4thline/cling`](https://github.com/4thline/cling) | CDDL-1.0 (`jupnp`) · check upstream LICENSE | **Small Java/Kotlin deps** | High (no GMS Cast SDK needed) |
| **Tier 2** | LocalSend Wi-Fi Peer Transfer | `LibraryScreen`, `Vault` (`.novabak`) | [`localsend/localsend`](https://github.com/localsend/localsend) | Apache-2.0 | **Minimal** (NSD + OkHttp/TLS) | High |
| **Tier 2** | Channel & Podcast RSS Watcher | `HomeScreen`, `DownloadsScreen` | [`prof18/RSS-Parser`](https://github.com/prof18/RSS-Parser) · [`AntennaPod/AntennaPod`](https://github.com/AntennaPod/AntennaPod) | Apache-2.0 (`RSS-Parser`) · check upstream LICENSE (`AntennaPod`) | **Small Kotlin dep** | High |
| **Tier 3** | Offline AI Auto-Subtitles (Whisper) | `PlayerScreen`, `LibraryScreen` | [`k2-fsa/sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) · [`ffmpegkit-maintained/whisper-demo-android`](https://github.com/ffmpegkit-maintained/whisper-demo-android) | Apache-2.0 (`sherpa-onnx`) | **On-demand model download** | Medium–High (on-demand download) |
| **Tier 3** | True MP3/Opus & Hardcoded Subtitle Burn | `DownloadOptionsSheet`, `Media3MediaConverter` | [`ffmpegkit-maintained/ffmpeg`](https://github.com/ffmpegkit-maintained/ffmpeg) | Check upstream FFmpeg build config (LGPL vs GPL) | **Heavy native libs** | Low–Medium (size + codec audit) |
| **Tier 4** | User Self-Hosted Cobalt Resolver | `LinkGrabResolver`, `SettingsScreen` | [`imputnet/cobalt`](https://github.com/imputnet/cobalt) | AGPL-3.0 (server) | **~0 MB** (REST client) | Low–Medium (bypass risks) |
| **Tier 4** | `yt-dlp` 1,000+ Sites Flavor (`full`) | `ExtractorRegistry`, `SiteParserExtractor` | [`yausername/youtubedl-android`](https://github.com/yausername/youtubedl-android) · [`JunkFood02/Seal`](https://github.com/JunkFood02/Seal) | Check upstream LICENSE (Python + FFmpeg bundle) | **Heavy native bundle** | **No** (sideload / GitHub `full` flavor only) |
| **Tier 4** | Magnet & `.torrent` Queue Engine (`full`) | `DownloadCoordinator`, `DownloadsScreen` | [`aldenml/libtorrent4j`](https://github.com/aldenml/libtorrent4j) · [`frostwire/frostwire-jlibtorrent`](https://github.com/frostwire/frostwire-jlibtorrent) · [`libretorrent/LibreTorrent`](https://github.com/libretorrent/LibreTorrent) | Check upstream LICENSE (native libtorrent) | **Native JNI `.so` per ABI** | **Low** (Play P2P scrutinization) |

---

## Tier 1 — Zero-Bloat Native Quick Wins (Recommended Next Batch)

### 1.1 In-App Video Trimmer, Clip Cut & Split
- **User Benefit:** Cut highlights directly inside NOVA after downloading (or before moving a sensitive clip to Vault), export trimmed MP4s without leaving the app, and remove dead intro/outro tails.
- **Engineering Fit in NOVA:**
  - NOVA already ships Media3 (`media3-transformer:1.10.1`, `media3-effect:1.10.1`) and `Media3MediaConverter`.
  - Use `MediaItem.Builder().setClippingConfiguration(ClippingConfiguration.Builder().setStartPositionMs(...).setEndPositionMs(...).build())` inside `Transformer` for fast hardware trim/export, outputting via `PublicMediaPublisher`.
  - Keep original untouched by default unless user explicitly chooses **Replace original**.
- **References:** [`androidx/media`](https://github.com/androidx/media) (`demos/transformer`), [`nikhil-here/quicktrim-android`](https://github.com/nikhil-here/quicktrim-android)

### 1.2 SponsorBlock Integration (Non-Destructive Player Markers & Skip)
- **User Benefit:** Automatically skip sponsor reads, intros, outros, and self-promo segments while playing YouTube videos inside `PlayerScreen` / `PlaybackService`, with timeline color markers.
- **Engineering Fit in NOVA:**
  - Pure optional HTTPS GET call (`GET /api/skipSegments?videoID=...`) gated by a toggle in Settings (off during `Private session` so zero third-party video IDs leave the device unless opted in).
  - Reuse NOVA's pinned OkHttp client (with DoH / SSRF protections intact).
- **References:** [`ajayyy/SponsorBlock`](https://github.com/ajayyy/SponsorBlock) (API docs), [`Guy-Steiff/SponsorCut`](https://github.com/Guy-Steiff/SponsorCut)

### 1.3 Real MP4/M4A Cover Art & Metadata Container Tagging
- **User Benefit:** Audio extractions (`Audio M4A`) and downloaded clips carry proper embedded cover art (`covr` atom), artist/uploader, and title tags inside the binary file container so Music apps and head-units show rich artwork.
- **Engineering Fit in NOVA:**
  - Run an optional post-completion metadata pass right after `Media3MediaConverter` / `AvMuxer.extractAudio(...)` and before `PublicMediaPublisher.publish(...)`, embedding `MediaCandidate.thumbUrl` bitmap + `pageTitle` / `uploader`.
  - Prefer [`sannies/mp4parser`](https://github.com/sannies/mp4parser) (`Apache-2.0`) for pure MP4/M4A boxes or an Android-safe `jaudiotagger` build if MP3/FLAC tagging is needed later.
- **References:** [`sannies/mp4parser`](https://github.com/sannies/mp4parser), [`VinylMusicPlayer/jaudiotagger`](https://github.com/VinylMusicPlayer/jaudiotagger)

---

## Tier 2 — Wireless Casting, Local Transfer & Automation

### 2.1 Smart TV DLNA / UPnP Casting
- **User Benefit:** Cast downloaded or vaulted (only while explicitly unlocked in RAM/local proxy) videos directly to Smart TVs on the local Wi-Fi without requiring Google Play Services Cast SDK.
- **Architecture Notes:**
  - Run a lightweight localhost/LAN `127.0.0.1` -> LAN HTTP server bound ONLY during active casting sessions, serving `Range` requests safely from `File` or `ContentResolver` (`content://`) URIs, and explicitly isolated from `EncryptedVaultRepository` unless unlocked and explicitly consented.
- **References:** [`jupnp/jupnp`](https://github.com/jupnp/jupnp) (`CDDL-1.0`), [`yinnho/UPnPCast`](https://github.com/yinnho/UPnPCast), [`4thline/cling`](https://github.com/4thline/cling)

### 2.2 LocalSend Wi-Fi Peer Transfer (Zero-Cable Phone ↔ PC / iPhone)
- **User Benefit:** Transfer large 4 GB downloaded videos or `.novabak` zero-knowledge vault backups directly over local Wi-Fi to a desktop or another phone at full LAN speed.
- **Architecture Notes:**
  - Android built-in `NsdManager` + LocalSend v2 HTTP/TLS JSON handshake with NOVA's existing OkHttp client.
  - Because `nova_backup` (`NOVABAK1`) archives are already AES-256-GCM authenticated ciphertext, sending them over LocalSend requires zero extra encryption trust boundaries.
- **References:** [`localsend/localsend`](https://github.com/localsend/localsend) (`Apache-2.0`)

### 2.3 Channel & Podcast RSS Auto-Downloader
- **User Benefit:** Subscribe to public Podcast RSS feeds or YouTube channel XML feeds (`feeds/videos.xml?channel_id=...`), automatically queuing new episodes when Wi-Fi is unmetered via `DownloadRecoveryJobService`.
- **References:** [`prof18/RSS-Parser`](https://github.com/prof18/RSS-Parser) (`Apache-2.0`), [`AntennaPod/AntennaPod`](https://github.com/AntennaPod/AntennaPod) (feed chapter/transcript structure reference)

---

## Tier 3 — On-Device AI & Pro Codec Modules

### 3.1 100% Offline AI Auto-Subtitles (Whisper via Sherpa-ONNX)
- **User Benefit:** Generate accurate `.srt` / `.vtt` caption files offline for any downloaded lecture, movie, or WhatsApp video that has no subtitle track.
- **Architecture Notes:**
  - Bundle only the lightweight native JNI runtime (or offer as Play Feature Delivery module) and let users download quantized Whisper Tiny/Base models on Wi-Fi into `noBackupFilesDir/models/`.
  - Extract 16 kHz mono PCM via Media3 `Transformer` / `MediaCodec` -> run `sherpa-onnx` offline Whisper -> output `.srt` to `MediaStore.Downloads` (`Download/Nova`) via `PublicMediaPublisher`.
- **References:** [`k2-fsa/sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) (`Apache-2.0`), [`ffmpegkit-maintained/whisper-demo-android`](https://github.com/ffmpegkit-maintained/whisper-demo-android)

### 3.2 True MP3 / Opus Encoding & Burned Subtitles (`ffmpegkit`)
- **User Benefit:** Unlocks true `.mp3`, `.opus`, custom audio bitrates, and burning `.srt`/`.ass` subtitles directly into video frames (capabilities that Android's platform `MediaMuxer` + `Media3` encoders alone cannot perform).
- **License & Size Trade-off:**
  - Keep strict separation from the core `play` product flavor unless configured with clean LGPL non-GPL codecs and compliant dynamic linking / source offer.
- **References:** [`ffmpegkit-maintained/ffmpeg`](https://github.com/ffmpegkit-maintained/ffmpeg)

---

## Tier 4 — Power User & "Full / Sideload" Build Flavor (`sideloadFull`)

Because NOVA tracks NewPipe GPL-3.0 obligations (`R-007`) and Play Store storage/downloader policy constraints (`R-002`) separately from core architecture, heavyweight engines belong behind a dedicated Gradle product flavor (`flavorDimensions += "distribution"` -> `standard` vs `full`):

1. **`yt-dlp` Full Site Coverage (`full` flavor):**
   - Integrates `youtubedl-android` behind a `MediaExtractor` implementation (`YtDlpExtractor`) gated alongside NewPipe & SiteParsers. Handles niche video hosts and QuickJS challenge scripts automatically.
   - **Trade-off:** Bundles embedded Python + FFmpeg + Aria2 native binaries, so keep it strictly inside a sideload flavor rather than Play release APKs.
   - **References:** [`yausername/youtubedl-android`](https://github.com/yausername/youtubedl-android), [`JunkFood02/Seal`](https://github.com/JunkFood02/Seal)
2. **Self-Hosted Cobalt Resolver Toggle:**
   - Optional Settings URL field where power users point NOVA at *their own* Cobalt deployment (`POST /`) as a fallback when direct extraction hits TLS/bot walls — adds **0 MB** to APK size.
   - **Reference:** [`imputnet/cobalt`](https://github.com/imputnet/cobalt) (`AGPL-3.0`)
3. **Magnet Link & `.torrent` Queue Engine (`full` flavor):**
   - Extends `DownloadCoordinator` / `NovaDatabase` with a `TORRENT` stream kind routing magnet URIs and `.torrent` documents into `libtorrent4j`, honoring NOVA's existing Wi-Fi-only toggle, custom SAF save tree, and Vault move flow.
   - **References:** [`aldenml/libtorrent4j`](https://github.com/aldenml/libtorrent4j), [`frostwire/frostwire-jlibtorrent`](https://github.com/frostwire/frostwire-jlibtorrent), [`libretorrent/LibreTorrent`](https://github.com/libretorrent/LibreTorrent)

---

## Suggested Implementation Sequence

1. **Phase A (Zero Bloat — Next Release):** Video Trimmer (`Media3 Transformer`) + SponsorBlock API opt-in + MP4/M4A Cover Art Tagging (`mp4parser`).
2. **Phase B (Connectivity & Automation):** RSS Channel/Podcast Auto-Downloader (`prof18/RSS-Parser`) + LocalSend LAN Transfer + DLNA Cast.
3. **Phase C (On-Demand AI):** Offline Whisper ONNX Subtitle Generator (`sherpa-onnx`) with downloadable model pack.
4. **Phase D (`full` Sideload Flavor Only):** `youtubedl-android` + `ffmpegkit` + optional self-hosted Cobalt endpoint + `libtorrent4j`.

---

## Acceptance Gate for Every Feature Addition

Every PR/phase must keep all gates in [`scripts/check.ps1`](../scripts/check.ps1) passing:
- `powershell -ExecutionPolicy Bypass -File .\scripts\check.ps1 -Profile full` (`assembleDebug`, `assembleRelease` R8, `lintDebug` 0 errors, full unit + Robolectric suites, security scan, docs gate)
- Connected Android hardware tests (`.\gradlew.bat connectedDebugAndroidTest`) with zero `FLAG_SECURE` leaks on Vault screens
- Third-party dependency notices & license compatibility reviewed before release
