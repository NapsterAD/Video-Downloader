# ADR-0004 — Native Kotlin HLS/DASH; no bundled yt-dlp or FFmpeg

**Status:** Accepted
**Date:** 2026-11-22 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

Media sites expose HLS/DASH manifests and sometimes require site-specific extraction.
Bundling yt-dlp (Python) or FFmpeg would add tens of MB, native binaries and update
risk. NewPipeExtractor is already available for supported public APIs.

## Options

1. Bundle yt-dlp + Python runtime — broad site coverage, large APK, GPL/update burden.
2. Bundle FFmpeg — strong muxing, large native surface, licensing complexity.
3. Kotlin parsers/workers + NewPipeExtractor + platform Media3 muxer — smaller,
   testable, honest fallback.

## Decision

Use native Kotlin HLS/DASH parsing and workers, NewPipeExtractor behind its public
API, and the platform Media3/MediaMuxer for stream-copy remux/merge/extract. Do not
bundle yt-dlp or FFmpeg. Unsupported DRM/live/login cases fail honestly.

## Consequences

- Smaller APK and no Python/native runtime to patch.
- Some sites are unsupported; the UI must not promise universal coverage.
- Platform muxer codec support is a best-effort boundary (`.ts` fallback).
- NewPipe is GPL-3.0; notices/source obligations remain release artifacts.

## Verification

`HlsPlaylistParserTest`, `HlsDownloadWorkerTest`, `MpdParserTest`,
`DashDownloadWorkerTest`; `docs/NEWPIPE_GPL_DECISION.md`.
