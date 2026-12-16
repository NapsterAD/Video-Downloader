# Engine evidence (live-tested on emulator, 2026-11-20)

## Verified working (emulator, direct MP4 URL)
- Detection: "Video detected" chip + download FAB appears on media pages
- HttpDownloadWorker: real Content-Length learned from response headers, live byte progress,
  parallel ranges for large files, resume via ETag/Content-Range validation, foreground service
- Room persistence: survives restart, re-queues interrupted tasks
- Title fix (just added, compiles, live-verify in flight): DirectMediaExtractor now derives
  labels from URL filenames (MediaNames.prettyName); ExtractorRegistry title fallback improved;
  NovaSharedViewModel HEAD-probes unknown sizes so the options sheet shows "Download - 1.0 MB"

## Known gaps (the crew's mission)
1. **YouTube-class sites**: direct extractor only catches raw .mp4/.m3u8/.mpd network URLs.
   Modern sites serve formats only via their player API - needs yt-dlp-class extraction
   (library: youtubedl-android, e.g. io.github.junkfood02.youtubedl-android on Maven Central).
   This is THE gap between "toy" and "best engine".
2. **Extraction is synchronous**: MediaExtractor.extract() returns immediately - yt-dlp needs
   seconds. Architect must design an async path (deferred formats, coroutine extraction, or
   sheet-time probing) without freezing the browser.
3. HLS/DASH parsers exist (HlsPlaylistParser, MpdParser) but are untested end-to-end.
4. Merged-format downloads (DASH video+audio) need a documented strategy (yt-dlp downloader
   or ffmpeg remux - DownloadFiles already has a muxer seam).
5. Engine unit test coverage is thin beyond MediaExtractionTest/NovaMediaBridgeTest.

## Non-negotiables
- Existing green tests stay green; add tests for every new engine component.
- Foreground-service download behavior, network policy, resume validation: keep and improve.
- Kotlin, no Python on device; yt-dlp only via the youtubedl-android binaries.
