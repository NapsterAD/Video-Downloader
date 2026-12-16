# NOVA — Test Plan

## Automated (current tree — 606/606 green)

Latest fresh run (2026-12-03): **69 suites / 606 tests / 0 failures / 0 errors /
0 skipped**; lint **0 errors / 204 warnings / 4 hints**; device 2/2 on RMX3370
(API 33). Raw evidence:
[docs/quality/TEST_REPORT.md](docs/quality/TEST_REPORT.md) and
`build/reports/harness/`. Requirement mapping:
[docs/quality/TRACEABILITY.md](docs/quality/TRACEABILITY.md).

Run with:

```bash
.\gradlew.bat build     # includes testDebugUnitTest + lint + release assembly
.\gradlew.bat test      # debug unit + Compose UI tests
```

Deterministic harness (writes evidence and returns a meaningful exit code):

```powershell
.\scripts\check.ps1 -Profile fast    # debug build + lint + unit + secret scan
.\scripts\check.ps1 -Profile full    # + release build + docs/task contracts
.\scripts\verify.ps1                 # full + device instrumentation (if attached)
```

| Test class                       | Covers                                                      |
|----------------------------------|-------------------------------------------------------------|
| `NovaFormattersTest`             | bytes / speed / ETA formatting                               |
| `NovaDesignSystemTest`           | approved orange token, 4dp spacing grid                      |
| `UrlValidatorTest`               | scheme blocking, search resolution, filename traversal guard |
| `DownloadsViewModelTest`         | enqueue/concurrency, pause/resume/cancel, completion, filters |
| `LibraryAndBrowserViewModelTest` | browser tabs/history/safety; library filters, sorting, delete |
| `NovaNavigationUiTest`           | 5-destination labelled navigation, route isolation, dark theme |
| `DownloadOptionsUiTest`          | options content rendering + format/quality selection result  |
| `MediaExtractionTest`            | MP4/HLS/DASH classification, normalisation, dedupe, registry |
| `MediaSnifferTest`               | network-sniffer heuristics (googlevideo/fbcdn/mime hints)     |
| `NovaMediaBridgeTest`            | JSON parsing, scheme filtering, payload/count caps (contract unchanged through the full sniffer) |
| `ResumeValidatorTest`            | 206/Content-Range, identity mismatch, 416, 200 fallback       |
| `HttpDownloadWorkerTest`         | MockWebServer: fresh, verified resume, range ignored, identity change, path escape, **junk content types, page-context headers, parallel ranges, per-part resume, complete-sidecar skip, identity-change wipe** |
| `HlsPlaylistParserTest`          | master/media playlists, init segment, **EXT-X-KEY, media sequence, METHOD=NONE** |
| `HlsDownloadWorkerTest`          | bounded concurrent fetches with playlist-order output, failure paths, AES-128 decrypt, MP4 remux with `.ts` fallback, junk guard, headers |
| `MpdParserTest`                  | single-file selection, **SegmentTemplate ($RepresentationID$/$Number$), SegmentList, mimeType-derived types** |
| `DashDownloadWorkerTest`         | segmented DASH: bounded ordered media fetches, video+audio merge, video-only rename, merge failure, junk segment |
| `DownloadDaoTest`                | Room persistence of resume metadata, pending/finished queries |
| `DownloadNotificationStateTest`  | notification text/progress, pause/resume/retry action mapping |

Compose UI tests use Robolectric 4.18.1 at SDK 35 with `isIncludeAndroidResources = true`.
Release-variant unit tests are disabled: R8 removes the synthetic `ComponentActivity`
Robolectric launches, so debug variant is the single source of test truth.

## Coverage by phase (historical)

The phases below are implemented; this records where the current coverage came from.

- Phase 3: local HTTP server fixtures for `<video>`, HLS and DASH manifests; dedupe tests.
- Phase 4: state transitions, retry/backoff, Range/206/ETag resume validation,
  interrupted-transfer reconciliation.
- Phase 5: notification actions, foreground-service start/stop, permission-denied paths.
- Phase 6: Room migrations, Media3 playback, public-storage publishing.
- Phase 7: device regression matrix (API 33).
- Phase 9: page-sniffer contract kept strict (`NovaMediaBridgeTest` unchanged), junk
  content-type guard, Referer/cookie header passthrough (`HttpDownloadWorkerTest`).
- Phase 10: parallel-range downloads + per-part verified resume, AES-128 HLS
  (`HlsPlaylistParserTest`, `HlsDownloadWorkerTest`, `HlsCipher`), remux-to-MP4
  with `.ts` fallback, segmented DASH parse + merge (`MpdParserTest`,
  `DashDownloadWorkerTest`).
- Phase 11: options-sheet metadata, library extract-audio action surface, share-in
  and clipboard routing (`DownloadOptionsUiTest`, `NovaNavigationUiTest`,
  `LibraryAndBrowserViewModelTest`).
- Phase 12: audio extraction flow (`FakeAvMuxer` doubles in `DownloadTestDoubles`).
- B1: Vault crypto/envelope/journal, move/restore/delete, secure-window instrumentation.

## Current gaps (honest)

- No dedicated DataStore persistence test (`FR-SET-001`).
- Conversion publish/restart is unit-tested at profile level only (`FR-DL-007`).
- API 26–28 storage and Vault paths are not hardware-verified (`NFR-COMPAT-001`).
- No approved startup/frame/battery budgets or measurement (`NFR-PERF-001`).
- Real-site extraction is fixture-tested; sites drift and are not a universal claim.
- Device instrumentation requires an attached device; absence is `not_run`, not a pass.

## Release regression matrix (from product blueprint)

| Scenario                    | Expected                                    |
|-----------------------------|---------------------------------------------|
| Screen locked mid-download  | Continues where permitted, else recovers    |
| Internet disconnects        | Pause/retry without corrupting the file     |
| App process killed          | Queue persists, reconciled on restart       |
| Server ignores Range        | Safe restart, not corrupt append            |
| Signed URL expires          | Clear error or refreshed metadata           |
| Storage fills up            | Graceful failure + warning                  |
| Notification denied (13+)   | Download + UI remain coherent               |
| User cancels                | Work stops, temp files cleaned              |
| Multiple media detected     | Deduplicated, correctly labelled options    |
| Font scale 200%             | Text and controls usable                    |
| Dark mode                   | All surfaces and icons legible              |

Target devices: Android 10 → latest, special attention to Android 13–16 permission
and background-execution differences.

Phase 7 device results are recorded in [RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md).
