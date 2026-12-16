# Manifest Preflight / WebView Fixture Corpus

Local deterministic fixtures for the P0/P1 sniffer+manifest roadmap. These fixtures should be used by JVM/Robolectric/MockWebServer tests before device/manual checks.

## Coverage status (automated unless noted)

## WebView/JS bridge fixtures

| Fixture | Expected signal | Expected NOVA behavior | Status |
|---|---|---|---|
| `<video><source src="/stream?id=1" type="video/mp4"></video>` | DOM declared type, extensionless URL | `NovaMediaBridge` reports `t`; `MediaSniffer` accepts as direct video candidate | Automated: `NovaMediaBridgeTest`, `MediaSnifferTest` |
| `<video><source src="/master?id=1" type="application/x-mpegurl"></source></video>` | Declared HLS type | Classify as HLS manifest, run preflight | Automated: `MediaSnifferTest`, preflight tests |
| lazy wrapper with `data-video-src="../media/clip.mp4"` | relative data attribute | resolve against page URL and report one direct candidate | Automated: `GenericHtmlMediaExtractorTest`; JS anchor in `NovaMediaBridgeTest` |
| same-origin iframe with `<video src>` | iframe DOM scan | `PageDetectionScript.scanIframes`/same-origin scan reports candidate | Verified: real-WebView iframe instrumentation plus device matrix |
| delayed/pre-roll fetch then manifest | fetch/XHR/PerformanceObserver | candidate appears after rescan/resource observer | Verified on device with delayed player and manifest fixture |
| `blob:` MSE playback | `MediaSource.addSourceBuffer` marker | set MSE marker/diagnostic; no fake downloadable blob candidate | Verified on device, including explicit Record UI |
| signed redirect manifest -> segments | final response URL differs | resolve relative segment URLs against final manifest URL | Automated: `DashDownloadWorkerTest` redirected MPD; `HlsManifestInspectorTest` redirected master |

## Manifest preflight fixtures

| Fixture | State | Status |
|---|---|---|
| HLS VOD with `#EXT-X-ENDLIST` | `DOWNLOADABLE_VOD` | Automated: `ManifestPreflightInspectorTest` |
| redirected HLS master -> relative VOD variant | `DOWNLOADABLE_VOD` | Automated: `ManifestPreflightInspectorTest` |
| HLS master -> media playlist without `ENDLIST` | `LIVE_STREAM` | Automated: `ManifestPreflightInspectorTest` |
| header-only `#EXTM3U` | `MALFORMED` | Automated: `ManifestPreflightInspectorTest` |
| HLS media playlist without `ENDLIST` and no VOD marker | `LIVE_STREAM` | Automated: `ManifestPreflightInspectorTest` |
| HLS `#EXT-X-KEY:METHOD=SAMPLE-AES,...` | `UNSUPPORTED_ENCRYPTION` | Automated: `ManifestPreflightInspectorTest` |
| HLS key/session-key with FairPlay/SKD/keyformat DRM signal | `DRM_PROTECTED` | Automated: `ManifestPreflightInspectorTest` |
| HLS body missing `#EXTM3U` | `MALFORMED` | Automated: `ManifestPreflightInspectorTest` |
| DASH `<MPD ...>` VOD | `DOWNLOADABLE_VOD` | Automated: `ManifestPreflightInspectorTest` |
| DASH `<MPD type="dynamic" ...>` | `LIVE_STREAM` | Automated: `ManifestPreflightInspectorTest` |
| DASH `minimumUpdatePeriod` | `LIVE_STREAM` | Automated: `ManifestPreflightInspectorTest` |
| DASH `<ContentProtection ...>` | `DRM_PROTECTED` | Automated: `ManifestPreflightInspectorTest` |
| malformed DASH body | `MALFORMED` | Automated: `ManifestPreflightInspectorTest` |
| static DASH with no downloadable representation | `MALFORMED` | Automated: `ManifestPreflightInspectorTest` |

## Download worker fixtures

| Fixture | Expected behavior | Status |
|---|---|---|
| redirected MPD with relative BaseURL/segments | segment fetches use final manifest URL directory | Automated: `DashDownloadWorkerTest` |
| protected DASH manifest reaches worker | fail early with clear protected-stream error | Automated: `DashDownloadWorkerTest` |
| live DASH manifest reaches worker | fail early with clear live-stream error | Automated: `DashDownloadWorkerTest` |
| unsupported HLS key method | fail early with clear unsupported-encryption error | Automated: `HlsDownloadWorkerTest` |
| live HLS media playlist reaches worker | fail before fetching/publishing segments | Automated: `HlsDownloadWorkerTest` |
| HLS FairPlay session key reaches worker | fail before fetching the variant | Automated: `HlsDownloadWorkerTest` |

## Debug-only diagnostics

- `WebView.setWebContentsDebuggingEnabled(true)` only in debug builds. (`BrowserScreen`, debug-gated)
- Log WebView provider package/version once in debug. (`BrowserScreen`, debug-gated)
- Log WebMessage origin/main-frame in debug only; do not log payloads containing sensitive URLs/tokens in release logs. (`BrowserScreen`, debug-gated)

## Release-record items

- **Device verification:** Android 13 / WebView 157 has exercised the fixture
  matrix on the RMX3370 target.
- **Permission artefacts:** owner authorization is recorded; written grants and
  applicable third-party licence/source/notice files must be attached to the
  release record (see `docs/NEWPIPE_GPL_DECISION.md`).
