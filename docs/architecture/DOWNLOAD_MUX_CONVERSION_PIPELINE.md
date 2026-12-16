# Downloading, Quality Selection, Muxing, Remuxing & Conversion Pipeline

**Scope:** Deep technical reference for NOVA's end-to-end media acquisition, extraction, quality ranking, streaming transfer, container mux/remux, codec transcoding, subtitle hard-burning, container metadata tagging, and public publishing pipeline.  
**Related:** [SYSTEM_DESIGN.md](SYSTEM_DESIGN.md) · [DATA_MODEL.md](DATA_MODEL.md) · [API_CONTRACTS.md](API_CONTRACTS.md) · [ERROR_HANDLING.md](ERROR_HANDLING.md) · [THREAT_MODEL.md](../security/THREAT_MODEL.md) · [FFMPEGKIT_LGPL_NOTICE.md](../licenses/FFMPEGKIT_LGPL_NOTICE.md)

---

## 1. End-to-End Pipeline Architecture

NOVA separates media discovery/extraction, verified byte transfer, container muxing, optional codec conversion, metadata atom injection, and public storage publishing into explicit decoupled stages backed by Room (`nova.db`, schema v15 in [NovaDatabase.kt](../../app/src/main/java/com/nova/downloader/core/database/NovaDatabase.kt)).

```mermaid
flowchart TD
  U["Browser / Link Grab / Clipboard URL"] --> V["UrlValidator (http/https only)"]
  V --> ER["ExtractorRegistry (3-Stage Waterfall)"]
  ER --> S1["Stage 1: Direct / HTML / NewPipe / SiteParsers / SpotifyMatcher"]
  S1 -->|"Empty OR (fromSiteExtractor & (MusicSite OR <2160p))"| S2["Stage 2: YtDlpExtractor (full flavor only)"]
  S1 -->|"Empty + Stage 2 Empty"| S3["Stage 3: CobaltExtractor (opt-in, non-private)"]
  S2 -->|"Empty"| S3
  ER --> OS["DownloadOptionsSheet (Rank, Quality, Bitrate, Subtitle)"]
  OS --> DC["DownloadCoordinator (Room-Backed Queue, MAX_CONCURRENT = 2)"]

  DC -->|"HLS"| HLS["HlsDownloadWorker (AES-128 + Batched Segments)"]
  DC -->|"audioUrl != null"| MRG["MergedDownloadWorker (Video + Audio HTTP)"]
  DC -->|"DASH"| DSH["DashDownloadWorker (MPD Single or Segmented)"]
  DC -->|"Progressive / Direct"| HTTP["HttpDownloadWorker (4/6 Parallel Ranges or Seq)"]

  HLS -->|"Single M3U8"| RMX["AvMuxer.remuxToMp4 -> .mp4 or .ts"]
  HLS -->|"Dual Video+Audio M3U8"| MUX["HybridAvMuxer.merge (Platform -> FFmpeg -c copy)"]
  MRG --> MUX
  DSH -->|"Segmented Video+Audio"| MUX

  HTTP --> STG["outputProfile == ORIGINAL & no burnSubtitleUrl?"]
  RMX --> STG
  MUX --> STG

  STG -->|"Yes (Fast Path)"| TAG["ContainerMetadataTagger (MP4/M4A Atoms + Artwork)"]
  STG -->|"No (SOURCE_READY in Room)"| CNV["HybridMediaConverter"]

  CNV -->|"COMPATIBLE_MP4 / EFFICIENT_MP4 / Default AUDIO_M4A"| M3["Media3MediaConverter (Media3 Transformer)"]
  CNV -->|"AUDIO_MP3 / AUDIO_OPUS / Custom Bitrate / Burn Subtitles"| FF["FfmpegMediaConverter (FFmpegKit LGPL-3.0)"]

  M3 --> TAG
  FF -->|"MP3 embeds ID3v2 + APIC directly; MP4/M4A runs tagger"| TAG
  TAG --> PUB["AndroidPublicMediaPublisher (SAF / MediaStore / Legacy)"]
```

### Key Architectural Invariants

1. **SSRF & Network Safety:** Every engine HTTP request passes `DohDns` and dual `PrivateAddressGuardInterceptor` checks (blocking private/loopback/link-local/CGNAT/reserved IPv4 & ULA IPv6 ranges unless the Settings opt-in is enabled) via [DownloadModule.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/DownloadModule.kt) and [PrivateAddressGuard.kt](../../app/src/main/java/com/nova/downloader/core/network/PrivateAddressGuard.kt).
2. **Honesty Over Fake Extensions:** Streams are tagged with honest container MIME types (`audio/opus`, `audio/webm`, `video/mp2t`, etc.). If platform/FFmpeg HLS remuxing fails, NOVA keeps an honest `.ts` (`video/mp2t`) file instead of saving MPEG-TS bytes under `.mp4`.
3. **Zero Broken Deliverables:** Merged HTTP, segmented DASH, split HLS, muxing, and codec conversion all write into hidden temporary staging/part files first and clean up temps on failure.
4. **Two-Stage Conversion Durability:** When post-processing is requested (`OutputProfile != ORIGINAL` or `burnSubtitleUrl` is non-blank), `DownloadCoordinator` checkpoints `PostProcessState.SOURCE_READY` + `conversionSourcePath` in Room so an app restart resumes conversion from the local source file without re-downloading.

---

## 2. Build Flavors & Dependency Separation

NOVA defines one product flavor dimension (`distribution`) in [app/build.gradle.kts](../../app/build.gradle.kts) with pinned versions in [gradle/libs.versions.toml](../../gradle/libs.versions.toml):

| Component | Artifact / Binding | `play` Flavor (`isDefault = true`) | `full` Flavor (`.full` suffix) | Purpose & Trade-off |
|---|---|---|---|---|
| Flavor Flag | `BuildConfig.FULL_EXTRACTION_ENABLED` | `false` | `true` | Runtime/build separation of sideload extractors |
| `yt-dlp` Gateway | `YtDlpGateway` via `FlavorExtractionModule` | `NoopYtDlpGateway` (0 MB overhead) | `RealYtDlpGateway` (`youtubedl-android:library:0.18.1`) | Bundles embedded Python + Aria2/FFmpeg runtime (`useLegacyPackaging = true` for JNI libs) in `full` only |
| Primary Extractors | `NewPipeExtractor` `v0.26.5` + `SiteParserRegistry` + `desugar_jdk_libs_nio:2.1.5` | Included | Included | Pure-JVM/OkHttp extraction + NIO desugaring for API 26–32 compatibility |
| Optional Fallback | `CobaltExtractor` | Included (0 MB APK overhead) | Included (0 MB APK overhead) | User-configured self-hosted Cobalt instance (`POST /`) |
| Native Transcoder | `dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9` | Included (LGPL-3.0 dynamic `.so`) | Included (LGPL-3.0 dynamic `.so`) | Enables `libmp3lame` (CBR + V0/V2 VBR), `libopus`, custom bitrates, HDR tone-map (`libzimg`), `libass` subtitle burning; excludes GPL libraries (`libx264`, `libx265`, `xvidcore`, `vid.stab`) per [FFMPEGKIT_LGPL_NOTICE.md](../licenses/FFMPEGKIT_LGPL_NOTICE.md) |
| Platform Transcoder | `androidx.media3:media3-transformer:1.10.1` | Included | Included | Fast hardware `MediaCodec` video/AAC exports |
| Persistence / Net | `Room 2.8.5` (schema `v15`), `OkHttp 4.12.0` | Included | Included | Queue state, music tags, resume identities, DoH + range fetches |

Flavor bindings live in [play FlavorExtractionModule.kt](../../app/src/play/java/com/nova/downloader/engine/extraction/FlavorExtractionModule.kt) and [full FlavorExtractionModule.kt](../../app/src/full/java/com/nova/downloader/engine/extraction/FlavorExtractionModule.kt).

---

## 3. Extraction Waterfall, Quality Resolution & Music-Site Handling

### 3.1 Three-Stage Waterfall (`ExtractorRegistry`)

When inspecting a detected page or pasted URL (`ExtractionContext(pageUrl, title, html, observedUrls, privateSession)`), [ExtractorRegistry.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/ExtractorRegistry.kt) executes up to three ordered stages configured by [ExtractionModule.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/ExtractionModule.kt):

1. **Stage 1 (`extractors` — primary extractors):**
   - `DirectMediaExtractor` (synchronous direct media URL classification)
   - `GenericHtmlMediaExtractor` (HTML tag/script inspection using `SiteFetcher` + `PageContextHeaders`)
   - `NewPipeServiceExtractor` (`NewPipeExtractor` `v0.26.5`, bounded by `EXTRACTION_TIMEOUT_MS = 20_000L`)
   - `SiteParserExtractor` delegating sequentially through `SiteParserRegistry`: `JioSaavnParser`, `VimeoParser`, `DailymotionParser`, `RedditParser`, `TwitterParser`, `FacebookParser`, `InstagramParser`, `TikTokParser`, `XvideosParser`, `EpornerParser`, `MindgeekParser`, `BeegParser`, `TxxxParser`, `KvsParser`, `GenericTubeParser`
   - `SpotifyMatcher` (track embed + cover art + album/year + multi-factor weighted YouTube fuzzy/duration/`- Topic` matching) alongside [SpotifyPlaylistExtractor.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/SpotifyPlaylistExtractor.kt) + `CompositePlaylistResolver` for playlist/album batching
2. **Stage 2 (`secondaryExtractors` — `YtDlpExtractor`, active in `full` flavor):**
   - `YtDlpExtractor` (`EXTRACTION_TIMEOUT_MS = 35_000L`) runs in three situations:
     - **Fallback:** Stage 1 returned zero extractable streams, OR
     - **Quality / Audio Enrichment (`shouldEnrichStage1`):** Stage 1 results came from a site extractor (`fromSiteExtractor`) AND either `MediaUrlClassifier.isMusicSite(pageUrl)` is `true` OR the highest resolved Stage 1 video height is `< 2160` (`maxVideoHeight < 2160`), OR
     - **Thin Generic Sniff:** Stage 1 produced only generic/sniffed video streams (no site metadata) and the result is clearly incomplete — unknown height, height `< 720`, or no audio track at all. Direct media URLs (`.mp4`, `.webm`, `.m4a`, …) are excluded because the URL already *is* the source and a second lookup only adds latency.
   - Why this matters: If NewPipe/site parsing only uncovered 720p/1080p or missed higher-bitrate audio on YouTube/music platforms, `full` builds automatically query `yt-dlp` to unlock **4K (2160p+)** video streams and richer audio tracks (`Opus`/`FLAC`/`AAC`). Generic pages with only a low-resolution or muted sniffed stream get a second chance to resolve the real media.
3. **Stage 3 (`fallbackExtractors` — `CobaltExtractor`, optional self-hosted resolver):**
   - [CobaltExtractor.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/CobaltExtractor.kt) (`EXTRACTION_TIMEOUT_MS = 20_000L`) runs **only when Stage 1 + Stage 2 both return empty** AND `cobaltEnabled` is turned on in Settings AND `context.privateSession == false`.
   - Dispatches `POST /` with JSON `{"url": pageUrl, "videoQuality": "max"}` and optional `Authorization: Api-Key ...` (or `Bearer ...`) header. `max` asks the instance for the best source it can resolve instead of capping every fallback at 1080p. Supports `"tunnel"`, `"redirect"`, `"stream"`, and multi-item `"picker"` responses. Never forwards private-tab URLs.

### 3.2 Merging, Deduplication & Tier Ranking

Both [NewPipeFormatMapper.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/NewPipeFormatMapper.kt) and [YtDlpFormatMapper.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/YtDlpFormatMapper.kt) map streams into homogeneous tiers before `ExtractorRegistry` deduplicates and sorts them:

- **Format Tiers & `NewPipeFormatMapper.tierWeight` Order:**
  - Weight `0`: **Tier 2 — Merged Video + Audio** (DASH/adaptive video-only stream paired with `audioUrl`, allowing 1080p/1440p/2160p/4K downloads)
  - Weight `1`: **Tier 1 — Progressive Video + Audio** (single muxed HTTP stream, typically up to 720p)
  - Weight `2`: **Adaptive Manifests** (`.m3u8` HLS / `.mpd` DASH)
  - Weight `3`: **Audio-Only** (sorted descending by `averageBitrate` / `effectiveAudioBitrate` **before** deduplicating by container suffix so the highest source bitrate per format always wins)
- **Merged Stream Codec & Pairing Policy:**
  - `NewPipeFormatMapper.codecRank`: `avc` / `h264` (`0`) < `vp9` (`1`) < `av1` (`2`) < other (`3`), preferring H.264/AVC at equal resolution for fast hardware playback/muxing while keeping VP9/AV1 1440p/4K tracks when AVC ends at 1080p (paired with Opus/AAC via `HybridAvMuxer`).
  - `primaryTrack`: prioritizes `AudioTrackType.ORIGINAL`, then `audioTrackId == null`, then the first available track ID, preserving all codecs/bitrates for that track.
  - Cross-container pairing: both NewPipe and `YtDlpFormatMapper.pairAudioForContainer` pair MP4/M4V/MOV video with M4A/AAC highest-bitrate audio first (falling back to Opus/Vorbis if needed), and pair WebM video with Opus/Vorbis first (or WebM+AAC remuxed as MP4).
- **Registry Deduplication (`canonicalMergeKey`):**
  - Site video streams share key `site-v-<tier>-<height>-<mime>` so duplicate NewPipe + yt-dlp detections of the same resolution/codec collapse cleanly.
  - Site audio streams share key `site-a-<mime>`, replacing lower-bitrate duplicates when yt-dlp supplies a higher bitrate for the same container MIME.

### 3.3 Music-Site Detection, UI Selection & 320 kbps Behavior

[MediaUrlClassifier.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/MediaUrlClassifier.kt) maintains `MUSIC_HOSTS` (`music.youtube.com`, `soundcloud.com`, `m.soundcloud.com`, `open.spotify.com`, `bandcamp.com` + `*.bandcamp.com`, `audiomack.com`, `mixcloud.com`, `music.apple.com`, `tidal.com`, `deezer.com`, `jamendo.com`, `jiosaavn.com`, `m.jiosaavn.com`, `saavn.com`, `m.saavn.com`).

Inside [DownloadOptionsSheet.kt](../../app/src/main/java/com/nova/downloader/feature/download/DownloadOptionsSheet.kt):

1. **Stream Sorting & Plausibility Filter:**
   - Streams sort by: non-blocked -> video over audio -> highest resolution -> container preference -> codec/muxed rank -> highest bitrate -> `id`.
   - `hasPlausibleSize` filters out stub/corrupt entries smaller than `MIN_PLAUSIBLE_MEDIA_BYTES = 4_096L` or below `durationSec * MIN_BYTES_PER_SECOND (2_048L)` whenever plausible candidates exist.
2. **Smart Defaults on Music Sites / Audio-Only Sources:**
   - When `isMusicSite(pageUrl)` is `true` with at least one unblocked audio stream (or when `videoStreams` is empty), NOVA automatically pre-selects the highest-bitrate audio stream instead of video.
   - The output profile stays `OutputProfile.ORIGINAL`: the selected audio stream is saved as-is, with no forced MP3 transcode and no implicit 320 kbps ceiling. `AUDIO_M4A` / `AUDIO_MP3` / `AUDIO_OPUS` remain explicit user choices; selecting one reveals the bitrate chips. Music playlists queued via `PlaylistOptionsSheet` (`NovaSharedViewModel.startPlaylistDownload`) likewise pick the highest-bitrate `audio/*` stream.
3. **Bitrate Ceiling, LAME VBR & Source Honesty:**
   - Upstream sources such as YouTube/YouTube Music/SoundCloud typically deliver ~128–160 kbps Opus/AAC or 256 kbps AAC (while JioSaavn serves up to 320 kbps M4A/AAC where hosted).
   - `AudioBitrateSection` exposes chips for `Auto`, `96`, `128`, `192`, `256`, and `320` kbps, plus LAME VBR `V2 (~190k)` (`-q:a 2`) and `V0 (~245k)` (`-q:a 0`) when `OutputProfile.AUDIO_MP3` is chosen. `Auto` keeps the copy path (matching source codec) or the profile default when re-encoding. Selecting a CBR bitrate higher than the detected source bitrate surfaces an explicit upscale note explaining that higher target bitrates add no audio detail.

---

## 4. Queue Orchestration, Transport Workers & Verified Resume

### 4.1 `DownloadCoordinator` Scheduling & Persistence

[DownloadCoordinator.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/DownloadCoordinator.kt) uses Room as the single source of truth (`nova.db` v15; `DownloadStatus`: `QUEUED`, `CONNECTING`, `DOWNLOADING`, `PAUSED`, `COMPLETED`, `FAILED`, `RETRY_WAIT`, `CANCELED`):

- **Concurrency & Policy:** `MAX_CONCURRENT = 2` active transfers maximum (`SettingsDataStore` clamps UI concurrency `1..2`). Enforces Wi-Fi-only policy (`WaitReason.WIFI_REQUIRED`) by cleanly policy-pausing running cellular transfers back to `QUEUED`.
- **Bounded Retry Ladder (`RetryBackoff`):** Automatic retries occur up to `RetryBackoff.maxAttempts = 3` times with delays `[1_000 ms, 3_000 ms, 8_000 ms]` (`WaitReason.RETRY_BACKOFF`) defined in [RetryBackoff.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/RetryBackoff.kt).
- **Pre-Conversion Staging:** When `needsConversion = outputProfile != ORIGINAL || !burnSubtitleUrl.isNullOrBlank()`, `DownloadCoordinator` downloads the original asset to hidden staging path `.$taskId.source.$sourceExtension`, commits `PostProcessState.SOURCE_READY` + `conversionSourcePath` into Room, and executes stage 2 (conversion -> metadata tagging -> public publish).

### 4.2 Worker Dispatch Matrix

`DownloadCoordinator.launchLocked` routes each task deterministically:

| Dispatch Condition | Worker Class | Transfer Strategy | Progress & Identity Behavior | Resume Policy |
|---|---|---|---|---|
| `adaptiveStreamKind == AdaptiveStreamKind.HLS` | [HlsDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/hls/HlsDownloadWorker.kt) | Parses master/media M3U8 (`HlsManifestGuard.requireSupportedVod`); fetches AES-128 keys once; downloads init + segments in bounded batches of `4` (`fetchInPlaylistOrder`); validates exact `BYTERANGE` byte length; merges split audio playlist or remuxes TS -> MP4 | Live progress against estimated bandwidth bytes; final size from output file | Restart from scratch (`.part` discarded to prevent playlist-rotation corruption) |
| `transferTask.audioUrl != null` | [MergedDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/MergedDownloadWorker.kt) | Delegates video stream (`<base>.video.tmp`) then paired audio stream (`<base>.audio.tmp`) to `HttpDownloadWorker`, then runs `muxer.merge(...)` | Combined `video + audio` denominator prevents progress bar snapping backward; video `ETag`/`Last-Modified` is the resume identity | Full verified HTTP range resume per temp stream |
| `adaptiveStreamKind == AdaptiveStreamKind.DASH` | [DashDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/dash/DashDownloadWorker.kt) | Parses MPD relative to redirected `responseUrl`; rejects `<ContentProtection` DRM and `dynamic` live manifests; delegates single-URL representations to `HttpDownloadWorker`, or fetches `SegmentTemplate`/`SegmentList` (`SEGMENT_CONCURRENCY = 4`, `3` retries @ `500 ms` backoff) + merges best video + best audio | Single-URL: exact total & resume identity; Segmented: running written sum | Single-URL: full HTTP resume; Segmented: restart from scratch |
| Direct / Progressive URL | [HttpDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/HttpDownloadWorker.kt) | Sends `"Range: bytes=0-0"` probe (`probeRangeSupport`). If server returns valid `206 bytes 0-0/<total>`, chooses **parallel range path**; otherwise `downloadSequentially` (up to `MAX_STREAM_PASSES = 40`) | Progress throttled every `250 ms`; checks `MediaResponseGuard.isJunkContentType` on every response | Strictly verified via `ResumeValidator.decide` before appending a single byte |

### 4.3 Parallel Range Downloading & Resume Integrity

- **Parallel Slice Split (`HttpDownloadWorker.downloadInRanges`):**
  - Activated when `"Range: bytes=0-0"` returns HTTP `206` with `bytes 0-0/<total>` and `total >= PARALLEL_MIN_BYTES (4 MiB)`.
  - Uses **4 concurrent slices** for `4 MiB <= total < 64 MiB`, and **6 concurrent slices** for `total >= PARALLEL_LARGE_BYTES (64 MiB)`.
  - Each slice writes to a sidecar (`<name>.p0.part` .. `.p5.part`) with `PART_ATTEMPTS = 3` retries (`500 ms * attempt` backoff) and merges sequentially into `.part` before atomic finalize.
- **Anti-Corruption Gates ([ResumeValidator.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/ResumeValidator.kt) & [MediaResponseGuard.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/MediaResponseGuard.kt)):**
  - `ResumeValidator.decide`: verifies HTTP `206`, exact `Content-Range` start (`== localBytes`), consistent total length, and non-conflicting `ETag` / `Last-Modified` identity; any mismatch triggers `Decision.Restart`. HTTP `416` only yields `Decision.Complete` when `localBytes >= expectedTotal > 0`.
  - `MediaResponseGuard.isJunkContentType`: rejects `text/html`, `application/json`, `application/xhtml+xml`, `text/javascript`, and `application/javascript` responses so login walls or expired CDN tokens never overwrite media or waste retry budgets.

---

## 5. Muxing & Remuxing Architecture (`AvMuxer`)

All stream assembly (merged video+audio, DASH segmented A/V, split HLS A/V, HLS `.ts` -> `.mp4` remux, and lossless M4A audio extraction) goes through `AvMuxer` ([AvMuxer.kt](../../app/src/main/java/com/nova/downloader/engine/muxer/AvMuxer.kt)), bound to [HybridAvMuxer.kt](../../app/src/main/java/com/nova/downloader/engine/muxer/HybridAvMuxer.kt) in `DownloadModule`:

```mermaid
flowchart LR
  C["Caller (Merged / HLS / DASH / LibraryViewModel)"] --> H["HybridAvMuxer"]
  H --> P["Stage 1: PlatformAvMuxer (MediaExtractor + MediaMuxer)"]
  P -->|"Success (0 re-encode copy)"| D["Done (MP4 or WebM)"]
  P -->|"Declined (VP9/AV1/Opus/missing csd-0/etc.)"| F["Stage 2: FFmpeg -c copy (FfmpegCommandRunner)"]
  F -->|"Success + non-empty part"| A["Atomic Move to Target"]
  F -->|"Failure / FFmpeg unavailable"| E["Delete Temp -> Return Error / Honest .ts"]
```

| Operation | Stage 1: `PlatformAvMuxer` (Zero-Copy Android SDK) | Stage 2: `HybridAvMuxer` FFmpeg Fallback (`-c copy`) | Output Container & Failure Guarantee |
|---|---|---|---|
| `merge(video, audio, out)` | Opens `video/` & `audio/` tracks via `MediaExtractor`; selects `MUXER_OUTPUT_WEBM` if MIME is `video/webm` or `audio/webm`, else `MUXER_OUTPUT_MPEG_4`; preserves `rotation-degrees`; copies samples with `2 MiB` direct `ByteBuffer` | Runs `ffmpeg -y -i <video> -i <audio> -map 0:v:0 -map 1:a:0 -c copy` + (`-movflags +faststart -f mp4` or `-f webm`) into `.<name>.<uuid>.mux.part.<ext>` and moves atomically | Handles 4K VP9/AV1+Opus or mismatched codecs transparently; deletes all temps on error |
| `remuxToMp4(in, out)` | Copies `video/avc`, `video/hevc`, `audio/mp4a-latm`, `audio/mpeg` ONLY when required `csd-0` codec config exists (skipping broken TS descriptors without crashing) | Runs `ffmpeg -y -i <in> -map 0:v:0 -map 0:a? -c copy -movflags +faststart -f mp4` | Used by `HlsDownloadWorker` to turn MPEG-TS into MP4; keeps honest `.ts` (`video/mp2t`) if both fail |
| `extractAudio(in, out)` | Extracts first `audio/` track into `MUXER_OUTPUT_MPEG_4` (`.m4a`) | Runs `ffmpeg -y -i <in> -vn -map 0:a:0 -c:a copy -movflags +faststart -f mp4` | Zero re-encode audio rip for default Library `AUDIO_M4A` extraction |

---

## 6. Post-Download Conversion & Burned Subtitles (`MediaConverter`)

Post-download format transformation is abstracted by `MediaConverter` ([MediaConverter.kt](../../app/src/main/java/com/nova/downloader/engine/conversion/MediaConverter.kt)) and dispatched by [HybridMediaConverter.kt](../../app/src/main/java/com/nova/downloader/engine/conversion/HybridMediaConverter.kt):

### 6.1 Routing Rule

`HybridMediaConverter.convert` sends the job to:

- **`FfmpegMediaConverter`** when ANY of the following hold:
  - the profile is audio-only and the native FFmpeg engine is available (`profile.isAudioOnly && ffmpeg.isSupported(profile)`). This keeps default-bitrate `AUDIO_M4A` extraction on the copy-capable path instead of Media3's unconditional AAC re-encode; Media3 remains the fallback when FFmpeg is missing.
  - `options.audioBitrateKbps != null` (custom bitrate on any transcode, including custom `.m4a`)
  - `options.subtitleFile != null` (hard-burning `.srt`, `.vtt`, `.ass`, or `.ssa` into video frames)
- **`Media3MediaConverter`** otherwise (default-bitrate `COMPATIBLE_MP4`, `EFFICIENT_MP4`, and `AUDIO_M4A` when FFmpeg is unavailable).
- If Media3 detects an HDR source (PQ `smpte2084` or HLG `arib-std-b67` transfer) for a video profile, it throws `HdrToneMapRequiredException`; `HybridMediaConverter` retries through FFmpeg so the tone-map is explicit. If FFmpeg cannot handle the profile, the exception propagates instead of silently flattening HDR to SDR.

### 6.2 `OutputProfile` & Codec Matrix

Bitrates passed via `ConversionOptions.audioBitrateKbps` preserve LAME VBR sentinels (`VBR_V0 = -1`, `VBR_V2 = -2`) via `ConversionBitrates.normalizeRequested` and clamp positive CBR targets to `64..320` kbps (`ConversionBitrates.audioKbps`). Auto defaults when `audioBitrateKbps == null` are **256 kbps** (`AUDIO_MP3`, `AUDIO_M4A`) and **160 kbps** (`AUDIO_OPUS`). Both engines share `ConversionBitrates` for resolution-scaled video targets, so a Media3 export and an FFmpeg export of the same source request the same bitrate.

| `OutputProfile` | Extension & MIME | Engine Selected | Codec / Encoder Flags | Metadata & Special Behavior |
|---|---|---|---|---|
| `ORIGINAL` | As extracted / remuxed | None (unless `burnSubtitleUrl` forces `COMPATIBLE_MP4`) | No re-encode; optional lossless HLS/merged muxing | Preserves source codecs untouched; default for music sites and audio-only sources |
| `COMPATIBLE_MP4` | `.mp4` / `video/mp4` | `Media3` (no burn/bitrate) or `FFmpeg` (with burn/bitrate, HDR source) | Media3: `"video/avc"` + `"audio/mp4a-latm"` with requested `VideoEncoderSettings`/`AudioEncoderSettings` bitrates<br>FFmpeg: `h264_mediacodec` -> fallback `mpeg4 -q:v 3`; AAC audio (`-c:a copy` when already AAC and no explicit bitrate) | Supports hard-burned captions (`-vf subtitles=...`), even-dimension enforcement (`scale=trunc(iw/2)*2:trunc(ih/2)*2,format=yuv420p`), `+faststart`; HDR sources get a `zscale`/`tonemap` chain and BT.709 tags |
| `EFFICIENT_MP4` | `.mp4` / `video/mp4` | `Media3` (no burn/bitrate) or `FFmpeg` (with burn/bitrate, HDR source) | Media3: `"video/hevc"` + `"audio/mp4a-latm"` with requested bitrates<br>FFmpeg: `hevc_mediacodec -tag:v hvc1` -> fallback `mpeg4 -q:v 3` | Resolution-scaled bitrate targets (`2160p+`: 12M/18M kbps, `1440p+`: 8M/12M, `1080p+`: 4M/6M, `<1080p`: 2.5M/4M for HEVC/H.264); HDR tone-mapped like `COMPATIBLE_MP4` |
| `AUDIO_M4A` | `.m4a` / `audio/mp4` | `FfmpegMediaConverter` when available, else `Media3MediaConverter` | FFmpeg: `-vn -c:a copy -movflags +faststart` when the source is AAC and `audioBitrateKbps == null`; otherwise `-c:a aac -b:a <kbps>k`. HLS/MPEG-TS AAC copy adds `-bsf:a aac_adtstoasc`.<br>Media3 fallback: `"audio/mp4a-latm"` with video removed (`setRemoveVideo(true)`) and requested audio bitrate | Post-tagged with ISO-BMFF `moov/udta/meta/ilst` atoms + artwork; copy path preserves the source AAC bitstream |
| `AUDIO_MP3` | `.mp3` / `audio/mpeg` | `FfmpegMediaConverter` only | `libmp3lame`, `-b:a <kbps>k` or VBR `-q:a 0` / `-q:a 2`, `-compression_level 0`, `-id3v2_version 3`, `-f mp3`; `-c:a copy` when the source is already MP3 and no bitrate was requested | Embeds `title`, `artist`, `album`, `date`, `track`, `encoder=NOVA`, and attached front cover (`-map 1:v:0 -c:v copy -disposition:v:0 attached_pic`) when artwork is available |
| `AUDIO_OPUS` | `.opus` / `audio/opus` | `FfmpegMediaConverter` only | `libopus`, `-vn`, `-b:a <kbps>k`, `-compression_level 10`, `-vbr on`, `-ar 48000`, `-f opus`; `-c:a copy` when the source is already Opus and no bitrate was requested | Vorbis tags (`title`, `artist`, `album`, `date`, `track`, `encoder=NOVA`); publisher handles OEM MediaStore `audio/opus` rejections via `audio/ogg` MIME fallback |

### 6.3 FFmpeg Subtitle Hard-Burning & Font Setup ([FfmpegMediaConverter.kt](../../app/src/main/java/com/nova/downloader/engine/conversion/FfmpegMediaConverter.kt) & [FfmpegCommandRunner.kt](../../app/src/main/java/com/nova/downloader/engine/conversion/FfmpegCommandRunner.kt))

1. **Subtitle Staging & Security:** Remote subtitles queued during download are fetched to `.$taskId.burn.<ext>` (max `5 MiB` in `DownloadCoordinator.fetchSubtitleTempFile`), then staged safely (`SUBTITLE_EXTENSIONS`: `srt`, `vtt`, `ass`, `ssa`) with all special `libavfilter` characters (`\`, `:`, `'`, `,`, `[`, `]`) escaped.
2. **Bundled Typefaces:** `AndroidFfmpegCommandRunner.ensureSubtitleFontDir` extracts `GoogleSans-Regular.ttf`, `GoogleSans-Bold.ttf`, and `Inter-Regular.ttf` into `cacheDir/nova_ffmpeg_fonts` and maps `sans-serif`, `Arial`, `Roboto`, `Google Sans`, and `Inter` via `FFmpegKitConfig.setFontDirectoryList`.
3. **Rendering Filtergraph:**
   - `.ass` / `.ssa` captions keep their styled script definitions (`subtitles='<path>':fontsdir='<fontDir>'`).
   - `.srt` / `.vtt` captions apply styled white outlined typography (`FontName=Google Sans,FontSize=20,PrimaryColour=&H00FFFFFF&,OutlineColour=&H00000000&,Outline=1,Shadow=1`).
4. **Hardware-First + LGPL-Safe Software Video Fallback:** `FfmpegMediaConverter` builds a two-plan command list: first trying `h264_mediacodec` / `hevc_mediacodec` hardware encoding for speed/battery efficiency, and automatically retrying with FFmpeg's built-in LGPL `mpeg4 -q:v 3` encoder if the device hardware codec declines unusual/small resolutions.

### 6.4 Audio Copy Path & HDR Tone-Mapping

**Audio copy.** `FfmpegCommandRunner.probeMedia` reports `audioCodec`, container, color metadata and bit depth via `MediaProbeSummary`. For audio-only profiles, `FfmpegMediaConverter` emits `-c:a copy` when the source codec matches the target container (MP3→MP3, Opus→Opus, AAC→M4A) **and** `audioBitrateKbps == null`. An explicit bitrate chip is treated as an explicit re-encode request and always selects the encoder. This removes the previous lossy-to-lossy generation for the common music-site case while keeping the requested 96–320 kbps path exact. AAC copied out of MPEG-TS/HLS is passed through `aac_adtstoasc` so the MP4 sample entry is valid.

**HDR.** `MediaProbeSummary.isHdr` is true for `color_transfer` `smpte2084` (HDR10/PQ) or `arib-std-b67` (HLG). The Media3 path refuses such a source for video profiles with `HdrToneMapRequiredException`; `HybridMediaConverter` retries through FFmpeg, which prepends:

```
zscale=t=linear:npl=100,format=gbrpf32le,zscale=p=bt709,
tonemap=tonemap=hable:desat=0,zscale=t=bt709:m=bt709:r=tv,format=yuv420p
```

and tags the output `-color_trc bt709 -colorspace bt709 -color_primaries bt709`. A plain `format=yuv420p` would otherwise flatten highlights into a washed-out SDR file with no warning. The tone-map is applied before subtitle burn-in and even-dimension scaling; subtitles remain SDR and are composited after the transform. `ffmpeg-kit-full:8.1.9` ships `libzimg`/`zscale` and `tonemap`, so the chain is available in both flavors.

---

## 7. Container Metadata Tagging & Cover Art (`IsoBmffMetadataTagger`)

Before publishing finished `.mp4`, `.m4v`, `.m4a`, or `.mov` files, `DownloadCoordinator.tagCompletedFile` and `LibraryViewModel` call [Mp4MetadataTaggingService.kt](../../app/src/main/java/com/nova/downloader/engine/media/Mp4MetadataTaggingService.kt) -> [IsoBmffMetadataTagger.kt](../../app/src/main/java/com/nova/downloader/core/media/IsoBmffMetadataTagger.kt):

- **Pure-Kotlin ISO-BMFF Box Writer:** Injects iTunes-standard `moov -> udta -> meta -> hdlr('mdir','appl') + ilst` metadata (`©nam` title, `©ART` artist, `©alb` album, `©day` release year, `trkn` track number, `©too` `"NOVA"`, and `covr` artwork typed `13` JPEG or `14` PNG) readable natively by `MediaMetadataRetriever`, Android Gallery, and desktop players.
- **Chunk Offset Relocation (`+faststart` safe):** Handles both `moov`-at-end (`MediaMuxer`/`Transformer`) and `moov`-before-`mdat` (`-movflags +faststart`) layouts by shifting every `stco`/`co64` chunk offset (and post-`moov` `moof/traf/tfhd` base offsets) by `newMoovSize - oldMoovSize`.
- **Bounded Streaming I/O:** Streams `mdat` in `64 KiB` buffers (`COPY_BUFFER_BYTES`) into a sibling temporary file and swaps atomically.
- **Cover Artwork Resolution (`resolveCoverArt`):**
  1. Fetches `thumbUrl` over NOVA's SSRF-protected `OkHttpClient` (`8_000 ms` timeout, max `4 MiB`), decodes with subsampling, scales longest edge to `MAX_DIMENSION_PX = 800`, and re-encodes JPEG at quality `88` (normalizing WebP/oversized thumbnails into JPEG).
  2. Falls back to extracting a representative sync frame (`2 s` or `duration / 3`) via `MediaMetadataRetriever` when the source is video and `thumbUrl` is unavailable.
- For `AUDIO_MP3`, `Mp4MetadataTaggingService.resolveArtworkTempFile` materializes the scaled cover image so `FfmpegMediaConverter` embeds it directly as an ID3v2 `APIC` attached picture (`attached_pic`).

---

## 8. Public Publishing & Post-Download Library Actions

### 8.1 Public Storage Publishing (`AndroidPublicMediaPublisher`)

Workers always download and convert inside app-private staging storage (required for `.part` slice files, FFmpeg `-vf`/`-c copy`, and atomic renames). Upon completion, [PublicMediaPublisher.kt](../../app/src/main/java/com/nova/downloader/core/common/PublicMediaPublisher.kt) publishes into shared storage:

1. **Custom SAF Folder (`customDownloadTreeUri`):** When configured, creates and streams directly into the user-selected SAF tree document via `DocumentsContract.createDocument`.
2. **Android 10+ Scoped Storage (`Build.VERSION_CODES.Q`):** Inserts with `IS_PENDING = 1` into `Movies/Nova` (`video/*`), `Music/Nova` (`audio/*`), `Pictures/Nova` (`image/*`), or `Downloads/Nova` (captions/docs), copies in `1 MiB` buffers, then flips `IS_PENDING = 0`. If an OEM `MediaProvider` throws `IllegalArgumentException` on `audio/opus`, NOVA transparently retries insertion with `MIME_TYPE = "audio/ogg"`.
3. **Android 8–9 Legacy Storage (`API 26–28`):** Copies to public directory under `Nova/` with collision suffixing (`Name (2).ext`) and invokes `MediaScannerConnection.scanFile`.
4. **Staging Cleanup & Honest Fallback:** The staging file is deleted only after public publish succeeds; if publishing is denied/unavailable, the task remains `COMPLETED` in app storage rather than discarding finished media.

### 8.2 Post-Download Library Conversions (`LibraryViewModel`)

Completed items in Library (excluding Vault items, which must remain sandboxed) support on-demand post-processing via [LibraryViewModel.kt](../../app/src/main/java/com/nova/downloader/feature/library/LibraryViewModel.kt):

- **`convertToAudioProfile(id, targetProfile, bitrateKbps)`:** Converts existing local files or `content://` public items (copying sources up to `MAX_SOURCE_COPY_BYTES = 2 GiB`) to `AUDIO_M4A`, `AUDIO_MP3`, or `AUDIO_OPUS` with optional bitrate selection (`96–320 kbps`), preserves metadata & cover art, publishes to `Music/Nova`, and inserts a new `COMPLETED` Library row. Default-bitrate M4A requests on local videos fast-path into lossless `extractAudioUnlocked`.
- **`burnSubtitleIntoVideo(id, subtitleUriOrPath)`:** Copies a user-picked `.srt`/`.vtt`/`.ass` caption file (`MAX_SUBTITLE_BYTES = 5 MiB`), hard-burns captions into a new `"(Subtitled)"` `COMPATIBLE_MP4` output, tags metadata + thumbnail frame, publishes to `Movies/Nova`, and records the new Library entry.

---

## 9. Core Component Reference Map

| Concern | Class / Interface | File |
|---|---|---|
| URL safety & sanitization | `UrlValidator` | [UrlValidator.kt](../../app/src/main/java/com/nova/downloader/core/common/UrlValidator.kt) |
| SSRF IP/CIDR filtering | `PrivateAddressGuard`, `PrivateAddressGuardInterceptor` | [PrivateAddressGuard.kt](../../app/src/main/java/com/nova/downloader/core/network/PrivateAddressGuard.kt) |
| Extraction waterfall & enrichment | `ExtractorRegistry`, `ExtractionModule` | [ExtractorRegistry.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/ExtractorRegistry.kt) |
| Music-host & URL classification | `MediaUrlClassifier` | [MediaUrlClassifier.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/MediaUrlClassifier.kt) |
| Stream tiering & codec ranking | `NewPipeFormatMapper`, `YtDlpFormatMapper` | [NewPipeFormatMapper.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/NewPipeFormatMapper.kt) |
| Spotify playlist & album batching | `SpotifyPlaylistExtractor`, `CompositePlaylistResolver` | [SpotifyPlaylistExtractor.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/SpotifyPlaylistExtractor.kt) |
| JioSaavn music parser | `JioSaavnParser` | [JioSaavnParser.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/site/JioSaavnParser.kt) |
| `full`-flavor `yt-dlp` extractor | `YtDlpExtractor`, `RealYtDlpGateway` | [YtDlpExtractor.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/YtDlpExtractor.kt) |
| Optional Cobalt fallback | `CobaltExtractor` | [CobaltExtractor.kt](../../app/src/main/java/com/nova/downloader/engine/extraction/CobaltExtractor.kt) |
| Quality / bitrate / subtitle picker | `DownloadOptionsSheet` | [DownloadOptionsSheet.kt](../../app/src/main/java/com/nova/downloader/feature/download/DownloadOptionsSheet.kt) |
| Queue scheduler & stage-2 checkpoint | `DownloadCoordinator`, `RetryBackoff` | [DownloadCoordinator.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/DownloadCoordinator.kt) |
| Direct / Range / Resume HTTP worker | `HttpDownloadWorker`, `ResumeValidator`, `MediaResponseGuard` | [HttpDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/HttpDownloadWorker.kt) |
| Dual-stream HTTP+audio worker | `MergedDownloadWorker` | [MergedDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/downloader/MergedDownloadWorker.kt) |
| Adaptive streaming workers | `HlsDownloadWorker`, `DashDownloadWorker` | [HlsDownloadWorker.kt](../../app/src/main/java/com/nova/downloader/engine/hls/HlsDownloadWorker.kt) |
| Stream-copy mux / remux / audio rip | `HybridAvMuxer`, `PlatformAvMuxer` | [HybridAvMuxer.kt](../../app/src/main/java/com/nova/downloader/engine/muxer/HybridAvMuxer.kt) |
| Composite codec converter & subtitles | `HybridMediaConverter`, `Media3MediaConverter`, `FfmpegMediaConverter`, `AndroidFfmpegCommandRunner` | [HybridMediaConverter.kt](../../app/src/main/java/com/nova/downloader/engine/conversion/HybridMediaConverter.kt) |
| MP4/M4A atom & cover-art writer | `Mp4MetadataTaggingService`, `IsoBmffMetadataTagger` | [Mp4MetadataTaggingService.kt](../../app/src/main/java/com/nova/downloader/engine/media/Mp4MetadataTaggingService.kt) |
| Public MediaStore / SAF publisher | `AndroidPublicMediaPublisher` | [PublicMediaPublisher.kt](../../app/src/main/java/com/nova/downloader/core/common/PublicMediaPublisher.kt) |
| Post-download Library conversions | `LibraryViewModel` | [LibraryViewModel.kt](../../app/src/main/java/com/nova/downloader/feature/library/LibraryViewModel.kt) |
