# SnapTube Sniffer — Abyss-Level Decode

Decompiled from the live APK (`com.snaptube.premium`, jadx 1.5.7, webview/ package +
`assets/js/loader.js`). Approach study only — every pattern below is re-imagined NOVA-native.

## The decoded sniffing stack (5 layers, evidence per layer)

### 1 · Injection runtime — `assets/js/loader.js` (15 KB webpack bundle)
NOT a detection script — it is the **script-loading runtime**: `app.addScript`,
`app.jsCodeInjected` (once-per-page flag), `app.beginPumpMessage`/`app.exec` (native
message pump), `window._snapTrustedPolicy` (trusted-types policy for injecting into
CSP-strict pages), Weinre debug hooks. Per-site detection scripts are injected THROUGH
it (`PluginForIndividualVideoSites` drives the per-site list).

### 2 · Native bridge "Android" — `PluginForIndividualVideoSites.java`
`webView.addJavascriptInterface(new a(), "Android")` for dailymotion/facebook/vimeo/
instagram. Bridge surface: `downloadVideo(url)` with a **100 ms same-URL dedup window**
(nanoTime delta guard), `downloadFacebookVideo(json)` carrying
`FBVideoInfo{pageUrl, src, videoId, poster}` — Facebook's in-page JSON is parsed with full
page context, `log/injectDone/hideSpinner`. The same class hard-blocks 8 ad-script hosts
(vdopia, adspruce, admoda, mobfox, adiquity, ketads, atdmt) by returning an empty
`text/javascript` response.

### 3 · Generic network extraction — `webview/c.java` (the WebViewClient)
`shouldInterceptRequest` → `k()`: when a per-site rule (`isNeedInterceptRequest(pageUrl,
requestUrl)`) marks a sub-resource URL interesting → dedup via a seen-set → build a
**PageContext with the page URL AND the request's headers** → run the full extractor
(`pi3.a(...)`) **on the sniffed URL itself** → a real `VideoInfo` (formats) posted to the
UI (handler messages 38/39/40 = fake loading / error / success). Key insight: SnapTube
does not just match URL patterns on sub-resources — it **proves** the candidate by
extracting it before showing a download button.

### 4 · DOM video tracking — `VideoStatusManagerPlugin.java`
`querySelector('video')` probes: paused-state probe + `currentTime` progress tracking
(VideoProgress callbacks, PLAYING/PAUSED/SUCCESS/FAILED states), **resume-position
restore** (`video.currentTime = <saved>` — re-entering a page resumes the embedded
video), and `simulateLongPress()`: a synthetic `dispatchTouchEvent` DOWN at screen
center held **600 ms** then UP — to pop sites' native context menus where scraping is
blocked.

### 5 · Search-side extractors — `videoextractor/impl/` (yt-dlp-equivalent)
facebook/google/instagram/tiktok/xvideos extractor packages + `InstagramVideoExtractor`
(75 KB) — used by in-app search, not the browser sniffer. This is the layer NOVA
deliberately does NOT ship (per-site scraping engines); NOVA's honest equivalent is the
browser-first detection above.

## SnapTube sniffer vs NOVA's 3-layer sniffer

| Layer | SnapTube | NOVA | Verdict |
|---|---|---|---|
| JS bridge | "Android" multi-method (downloadVideo, FB JSON, toast) | `NovaMediaBridge` — one strict `report(json-array)`, size-capped, nothing returns to the page | **NOVA safer by design**; SnapTube's 100 ms dedup is a cheap micro-win worth folding into the page JS |
| Page JS | thin runtime + remote per-site scripts | self-contained `PageDetectionScript` (DOM + src/play hooks + MutationObserver + JSON/XHR/fetch scan + `\uXXXX` unescape) | **NOVA broader generic coverage**; SnapTube leans on per-site plugins (fragile, needs server updates) |
| Network | sniffed URL → full extractor run w/ request headers | `MediaSniffer` URL heuristics (ext/itag/byte-range/mime) | SnapTube deeper — its "prove before you show" is the right instinct |
| Video state | paused probe, currentTime tracking, **position restore**, long-press sim | none (detection only) | UX gold available to NOVA's preview (see below) |
| Ad scripts | 8 hardcoded hosts → empty JS | `AdBlocker` list | parity direction |

## NOVA-native adoptables (ranked)

1. **P2 — Sniffed-candidate probe**: before a network-sniffed stream enters the sheet,
   run NOVA's own cheap validation (existing `Range: bytes=0-0` probe / content-type
   check — the engine already has both) and mark verified candidates. Truth in the UI
   goes up without shipping any extractor engine.
2. **P2 — Preview resume position**: `VideoStatusManagerPlugin`'s position-restore maps
   straight onto NOVA's new preview player: persist `currentTime` per preview URL and
   restore it on re-open. (File-side resume — first play of the downloaded file resuming
   from the preview position — is deliberately out of scope: `LibraryItem` carries no
   source URL to link the two; see `PlaybackPositions` KDoc.)
3. **P3 — 100 ms bridge dedup**: fold the same-URL time-window guard into
   `PageDetectionScript`'s post() (on top of the existing seen-set).
4. **⛔ Avoid**: per-site remote script plugins (server-config-driven scraping),
   extractor shipping for search (GPL-adjacent scope NOVA refuses), long-press
   simulation (intrusive page tampering), fake-loading toasts while extracting
   (NOVA's sheet is honest state, not theatre).
