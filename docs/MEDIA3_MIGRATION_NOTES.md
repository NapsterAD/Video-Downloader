# Media3 Parser Migration Notes

## Boundary

Adopt Media3 parser/model capabilities only. **Do not replace** NOVA's Room queue, coordinator, download engine, resume/identity model, or foreground/download notification behavior.

## Current state

- Dependencies present: `media3-exoplayer`, `media3-ui`, `media3-session`.
- Missing parser artifacts: `media3-exoplayer-hls`, `media3-exoplayer-dash` (not added in this batch to avoid dependency/build churn without JDK-verified compile).
- Current parsers: `engine/hls/HlsPlaylistParser.kt`, `engine/dash/MpdParser.kt` (hand-written, regex/subset).
- Current downloaders: `HlsDownloadWorker`, `DashDownloadWorker` own transport, retries, temp-file semantics, muxing.

## Target design

1. **Adapters, not rewrites**
   - `HlsManifestAdapter` wraps Media3 `HlsPlaylistParser` and maps to NOVA internal model (`HlsPlaylist`, variants, keys, init/range, live/protection signals).
   - `DashManifestAdapter` wraps Media3 `DashManifestParser` and maps to NOVA internal model (`MpdRepresentation`, segments, content protection, dynamic/live signals).

2. **Preflight first**
   - Use adapters/inspection for preflight classification before enqueue: DRM protected, unsupported encryption, live, malformed, downloadable VOD.
   - Preflight must never enqueue DRM/protected content.

3. **Worker boundary**
   - Workers continue to download through OkHttp + NOVA resume/identity rules.
   - Workers may consume adapter output, but keep existing path safety, junk-response guards, temp-file cleanup, muxing, and Room updates.

4. **Rollout**
   - Add feature flag/internal toggle for adapter path.
   - Keep current parsers as fallback until fixture corpus proves parity.
   - Remove old parser only after green unit/fixture/regression coverage.

## Fixtures required before migration

- VOD HLS master/media, AES-128, SAMPLE-AES, missing ENDLIST/live, EXT-X-MAP/BYTERANGE.
- VOD DASH SegmentTemplate/List/BaseURL, ContentProtection, dynamic/minimumUpdatePeriod, relative BaseURL redirect.
- Extensionless `<source type>`, delayed manifest fetch, signed redirect, same-origin iframe.