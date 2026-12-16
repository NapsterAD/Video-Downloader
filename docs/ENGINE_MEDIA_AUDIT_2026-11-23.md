# NOVA media-engine audit — 2026-11-23

Scope: browser observation, media classification, title attribution, HLS expansion/preflight, request replay, candidate merge, and MSE fallback. UI layout is intentionally outside this audit.

Evidence used:

- NOVA source and unit-test suite.
- Real RMX3370 integration build.
- Installed Snaptube 7.68.0 behavior as a product-level comparison only.

## Runtime pipeline

`WebView document-start hooks / request interception / service workers`
→ `NovaMediaBridge (bounded JSON contract)`
→ `MediaSniffer + CandidateProber`
→ `BrowserViewModel candidate ownership/dedupe`
→ `manifest preflight`
→ `HLS master expansion`
→ `download options / coordinator`

## Findings and status

| Priority | Finding | Engine impact | Status |
|---|---|---|---|
| P0 | The injected script resolved `og:title`, Twitter title, video title, `h1`, and `document.title`, but did not include it in bridge observations. | HLS often appeared with a raw page URL because the manifest itself has no required title. | Fixed: bounded `p` metadata now crosses the bridge. |
| P0 | A repeated HLS URL with stronger late metadata was discarded by URL dedupe. | SPA/player metadata arriving after the first manifest request could never repair the candidate title. | Fixed: format remains deduped while title enrichment is committed. |
| P0 | Media requests commonly arrive before `onPageFinished`. | Candidate creation raced ahead of the WebView title. | Covered by immediate `onReceivedTitle`, post-load media metadata, and candidate upgrade rules. |
| P1 | Redirect/trailing-slash URL differences could detach a title callback from its candidate. | Correct title was ignored even though it belonged to the same document. | Covered by tab ownership and normalized same-page matching. |
| P1 | Background WebViews can report late observations. | A hidden tab could overwrite the active tab's title/candidate. | Covered by tab id + navigation generation ownership. |
| P1 | Direct HLS manifests occasionally publish a name through `EXT-X-SESSION-DATA`. | A direct `.m3u8` open had no page DOM from which to derive a title. | Fixed for explicit title/name `DATA-ID` values. |
| P1 | Page-supplied metadata is untrusted. | Oversized/control-character titles could reach persistence and filenames. | Fixed at the bridge boundary: control stripping and 256-character cap. |
| P1 | Play-first mode discarded title and response-size metadata observed before the user pressed play. | A real played video could arm the FAB while the sheet still lacked its title and byte size. | Fixed: bounded page+URL metadata cache plus `Content-Length`/`Content-Range` and Resource Timing totals in the bridge. |
| P1 | Master expansion could bypass master-level policy checks. | DRM/session-key/alternate-audio constraints might be lost after replacing a master row with variants. | Current pipeline preflights the master before expansion. |
| P1 | Segment URLs can flood candidates. | Hundreds of `.ts`/`.m4s` rows and incorrect downloads. | Current JS and native classifier both reject transport segments. |
| P1 | HLS/DASH media segments were fetched strictly one at a time. | Long adaptive downloads left available bandwidth idle and made queue latency scale with segment count. | Fixed: up to four segments fetch concurrently, then append in playlist order. Init ordering, AES decryption, range lengths, retry and cancellation remain enforced. |
| P2 | HLS has no universally standardized video-title field. | A bare manifest without page context or useful session data cannot yield an authoritative title. | Honest fallback remains URL/filename; no fabricated title. |
| P2 | Live HLS, DRM, and required alternate-audio playlists are not supported by the current downloader. | These streams must not be presented as normal downloadable VOD. | Explicitly blocked by manifest preflight/guard. |

## Title precedence

1. Extractor-provided media title (NewPipe/site parser).
2. Live page media metadata (`og:title`, Twitter title, video attributes, `h1`).
3. HLS `EXT-X-SESSION-DATA` explicitly identified as title/name.
4. WebView document title.
5. Page URL or direct-file pretty name.

Later weak metadata never overwrites an extractor title. Reports are attributed to the active tab and navigation generation before mutation.

## Security and resource bounds

- Only safe HTTP(S) URLs cross the native boundary.
- Bridge payload, URL count, URL length, MIME length, and title length are capped.
- Request cookies and range headers are not accepted from untrusted page JSON.
- MSE recording requires an explicit native user action and a short-lived per-tab authorization.
- Manifest fetches have body, timeout, cache, and concurrency limits.

## Regression coverage

- Page metadata survives the JS/native bridge.
- Late page title upgrades an already-sniffed HLS candidate.
- Duplicate HLS observation enriches title without duplicating formats.
- Extractor title is never overwritten by document metadata.
- Background-tab and stale-page title callbacks are rejected.
- Explicit HLS session title is accepted; unrelated session data is ignored.
- Master expansion/preflight and segment rejection remain covered by existing tests.
- Device fixture: an HLS master carrying `EXT-X-SESSION-DATA` appeared as
  `NOVA Fixture HLS`, expanded to a 720p row, downloaded successfully, and the
  completed row reported the honest published `TS` container after the platform
  muxer refused the synthetic bytes.
- Device fixture: a single-media page exposed its `og:title` and exact
  `256.0 KB` response total in the options sheet. The bridge now retains the
  total instead of discarding the header after classification.

## Remaining engine work

1. Add fixture-based integration tests that execute the injected JavaScript in a real WebView, not only source-contract assertions.
2. Add downloadable fixtures for master + alternate audio when multi-rendition audio support is implemented.
3. Record title provenance (`extractor`, `page metadata`, `manifest`, `fallback`) in diagnostics so field reports are explainable without logging private page titles.

The engine HTTP client uses bounded connect/read/write stalls without a
whole-file call deadline. Browser WebViews are retained for navigation speed,
but detached renderers are evicted on Android memory pressure and replaced
after `onRenderProcessGone`.
