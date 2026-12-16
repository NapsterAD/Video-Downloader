# SnapTube Sniffer — Round 2 Decode (why it catches what NOVA misses)

Re-decode of `com.snaptube.premium` v7.68.0 (jadx 1.5.7 dump at
`NovaTools/snaptube_decode`). The first sniffer doc
([SNAPTUBE_SNIFFER_DECODE.md](SNAPTUBE_SNIFFER_DECODE.md)) mapped the five layers. This round
answers the practical question: **which concrete signals SnapTube acts on that NOVA still
drops, and which of those NOVA can adopt without importing SnapTube's extractor/plugin model.**

Method: source reading only (decompiled Java + APK assets + `SiteInjectCode` JS bundles). No
code copied; every adoptable below is re-specified NOVA-native.

---

## 1 · The two sniffer paths that actually matter

SnapTube does not have one sniffer. It has two, and they fail in different ways.

### 1a · Native network intercept — `premium/webview/c.java`

`shouldInterceptRequest` (c.java:451) asks the active per-site extractor
(`rr4.shouldInterceptRequest`). Then, regardless of whether the request was replaced, it calls
`k()` (c.java:332). `k()` is the real sniffer:

```
k(response, request):
  if response != null: return                        // already handled
  if extractor is not a pi3 (generic web extractor): return
  url = request.url
  if isNeedInterceptRequest(pageUrl, url):           // per-site gate, default false
      if seen(url): return                           // dedup set
      seen.add(url)
      post UI "fake loading"                         // handler msg 38
      ctx = PageContext(pageUrl)
      ctx.requestUrl = url
      ctx.headers = request.getRequestHeaders()      // ← the request's real headers
      result = pi3.extract(ctx)                      // ← runs the EXTRACTOR on that URL
      if result.videoInfo: post UI result            // handler msg 40
```

Key facts:

- **Gate, not blanket scan.** `isNeedInterceptRequest` defaults to `false`
  (`o/qr4.java:16`); real overrides exist for movie/TV sites (`o/j07.java` →
  `MovieTvParseHelper.a.B`). For the generic web case it is often false — so this path is
  powerful but *selective*.
- **It proves, it doesn't guess.** The sniffed URL is fed back through the extractor
  (`pi3.a(PageContext, ...)` at pi3.java:67). A download button only appears when extraction
  returns a `VideoInfo`. NOVA has an equivalent instinct in `CandidateProber` (Range `0-0`
  probe), but NOVA proves *after* adding to the sheet; SnapTube proves *before* surfacing.
- **Request headers are carried.** `l()` copies `webResourceRequest.getRequestHeaders()` into
  the `PageContext` (c.java:362-371). NOVA's probe replays `PageContextHeaders` too — parity.

### 1b · Injected page JS — `SiteInjectCode.SNIFF_VIDEO` (extractor pluginlib)

Bundled in the APK as a per-site inject string and also surfaced through the plugin's
`getInjectionCode` path. This is the generic "sniff a video playing on any page" script. It is
narrower on extensions and **much** sharper on response headers than NOVA.

What it actually does (decompiled `sniff_video.js`, 7504 bytes):

| Signal | SnapTube SNIFF_VIDEO | NOVA `PageDetectionScript` / `MediaSniffer` |
|---|---|---|
| `<video src>` / `<audio src>` on play | yes, capture phase `play` listener; also looks inside same-origin iframe `contentDocument` | yes, `play`/`playing`/`loadedmetadata` hooks; no same-origin iframe document walk on play |
| MutationObserver for inserted video/iframe | yes (`subtree:true`, childList/attributes via module 2) then rescans videos + iframes | yes (`childList,subtree,attributes`, attributeFilter `src/srcset/poster`) |
| `<iframe src>` probe | yes — `app.testUrl(src, cb)` and reports as `web_iframe` candidate | **no** |
| fetch response **Content-Type is video** | **yes** — wraps `fetch`, inspects response `content-type` contains `video` AND (`Content-Range` total > 102400 OR `Content-Length` > 102400), then reports the request URL as `web_mp4_fetch` | **no** — scans response *body text* for URL regex, only for `json/text/javascript` content-types |
| XHR response **Content-Type is video** | **yes** — hooks `open` (stashes URL) + `send` (on `load`, checks `getResponseHeader('Content-Type')` for `video` and size > 102400) → reports `web_mp4_xhr` | **partial** — hooks `send`, reads `responseText` only when `responseType==''|'text'`, scans body for URL regex; never inspects response headers; never reports the request URL itself as media |
| Extension filter | **`.mp4` only** in `f()` (regex `\.mp4([?#].*)?$` plus includes `.mp4?/.mp4#`) | broad: `mp4,m4v,webm,mkv,mov,3gp,mp3,m4a,aac,ogg,opus,wav,flac,m3u8,mpd` |
| Response body URL scan | no (header-based instead) | yes, JSON/text/javascript, `JSON_URL` regex, `\uXXXX` + `\/` + `&amp;` unescape, 8 MB cap |
| Min-size gate | 102400 bytes for header-based hits | none (probe later may reject, but candidate enters sheet first) |
| Route-change reset | yes — `hashchange`, `popstate`, wrapped `pushState`/`replaceState`, clears after 100 ms | no explicit route reset; seen-set is per-page-inject lifetime |
| Headers attached to reported format | UA, Referer, Origin captured at report time | URL only (bridge contract); page-context headers replayed by probe/download via `PageContextHeaders` |

**The headline gap:** SnapTube treats *the response itself* as a media candidate when its
headers say "I am a video and I am not tiny". NOVA only treats *URLs that look like media* as
candidates. Extension-less CDN endpoints, signed `/media?id=...` streams, and some DASH/HLS
entry points served without a file extension fall through NOVA's JS and network sniffers unless
something else exposes a recognisable URL.

---

## 2 · Why NOVA misses what SnapTube catches (root causes)

### Gap A — JS fetch/XHR: body-scan only, no header-scan (HIGH)

`PageDetectionScript` fetch hook (lines 158-177 in NOVA): clones json/text/javascript
responses and regex-scans the **body** for media extensions. It never reads
`response.headers.get('content-type')` or `content-length`/`content-range`. It never reports
the request URL as a candidate.

`PageDetectionScript` XHR hook (lines 179-196): reads `responseText` only when
`responseType === '' || 'text'`. It never inspects `getResponseHeader('Content-Type')`, never
handles `blob`/`arraybuffer` responses, never reports the request URL itself.

SnapTube SNIFF_VIDEO does the opposite: it ignores body text and keys off
`content-type includes "video"` + size > 100 KB. That is why extension-less media endpoints show
up in SnapTube and not in NOVA.

**NOVA-native fix:** in the fetch wrapper, after getting the response, check
`ct = headers.get('content-type') || ''`; if it looks like media (`video/`, `audio/`,
`application/vnd.apple.mpegurl`, `application/x-mpegurl`, `application/dash+xml`,
`application/mp4`, `audio/mpeg`, `audio/mp4`, `application/octet-stream` only when URL has a
media-ish path — be careful not to flag every binary) and the byte size is credible
(`Content-Range` total or `Content-Length` > 100 KB, or unknown size but content-type is
unambiguously media), then `post(requestUrl, true)`. Do the same in the XHR load listener with
`getResponseHeader`. Still keep the existing body scan — body scan catches media URLs embedded
in JSON; header scan catches the response being the media.

### Gap B — XHR open URL not captured (LOW)

NOVA reads `responseURL`/body in the load handler. `responseURL` is usually enough, but
`open(method, url)` captures the *original* request URL before redirects. SnapTube stashes
`this.__sniffUrl = url` on open. Cheap to add; harmless.

### Gap C — iframe document play events (MEDIUM)

SnapTube's play handler, when the event target is an iframe, reaches into
`iframe.contentDocument.getElementsByTagName('video'/'audio')` and reports the playing element.
NOVA's hook only handles `mediaEl(el)` for the event target itself. Same-origin iframes are a
common embed pattern. Cross-origin iframes remain inaccessible (correctly).

**NOVA-native fix:** in the play/playing handler, when the target is an `IFRAME` and
`contentDocument` is accessible, scan its video/audio elements.

### Gap D — PerformanceObserver resource sweep (MEDIUM)

NOVA never looks at `performance.getEntriesByType('resource')`. SnapTube's SNIFF_VIDEO also
doesn't — but it's a cheap, NOVA-native complement that catches sub-resources loaded by browser
internals, `<video src>` set through paths we didn't hook, or players that bypass fetch/XHR.
Filter entries by name matching `MEDIA_EXT` or by `initiatorType` in
`{video,audio,fetch,xmlhttprequest,other}` with a media-ish URL.

**NOVA-native fix:** one `PerformanceObserver({type:'resource', buffered:true})` that posts any
entry whose `name` passes `MEDIA_EXT` (or the extended path-pattern check from Gap E). Cap the
observer to avoid flooding the bridge (the existing seen-set already caps at 500).

### Gap E — extension-less / manifest path patterns (MEDIUM)

`MediaSniffer.kt` recognizes extensions, `googlevideo.com/videoplayback`, fbcdn/cdninstagram
byte-range, and `mime=`/`type=` query hints. It misses URLs whose path contains
`/manifest`, `/playlist`, `/master.m3u8`-style names without the extension in the final
segment, `/hls/`, `/dash/`, `format=m3u8`, `format=mpd` — unless a mime query param is present.

SnapTube's native `isNeedInterceptRequest` is per-site and opaque (plugin); its SNIFF_VIDEO
doesn't catch these by URL either, it catches them by response Content-Type. So Gap A is the
real fix; Gap E is a cheap extra net on the Kotlin side.

**NOVA-native fix:** in `MediaSniffer.sniff`, before the extension-less fallback returns null,
check for strong path/query hints: path contains `/hls/`, `/dash/`, `/manifest`, ends with
`/playlist`, or query has `format=m3u8|mpd|mp4|webm`. Only accept when combined with a media
MIME hint, a known CDN host family, or an unambiguous extension-like token. Do not guess on
generic URLs — false positives are worse than a miss because they pollute the sheet.

### Gap F — `responseType` blind spot in XHR body scan (MEDIUM, folded into A)

NOVA: `if (this.responseType === '' || this.responseType === 'text') { scanText(this.responseText); }`
SnapTube: checks headers regardless of responseType. A blob/arraybuffer XHR carrying media is
invisible to NOVA's body scan — but Gap A's header check catches it.

### Gap G — Same-origin iframe DOM (LOW)

`scan()` queries `document.querySelectorAll('video,audio')` — main document only. Same-origin
iframes have their own document. Mutation observer is on `document.documentElement`, so
mutations inside an iframe document are not observed. Gap C covers the play event; a full iframe
scan would require walking `iframe.contentDocument` recursively with same-origin guards. Worth
doing in `scan()`/rescan, carefully.

### Gap H — MediaSource / EME (INFO, do not "fix" by sniffing DRM)

MSE blob URLs are correctly ignored. EME (`encrypted` event, `MediaKeys`) means DRM; sniffing
the segments is not useful and would be a bad UX promise. Do not report DRM media as
downloadable. NOVA already avoids this by not special-casing it; keep it that way.

---

## 3 · What SnapTube does that NOVA must NOT copy

- **Per-site remote/plugin JS injection at scale.** SiteInjectCode ships per-site bundles
  (facebook/tiktok/twitter/youtube/...). NOVA's Kotlin `SiteParserRegistry` is the maintainable
  equivalent; adding ad-hoc page JS per site is a maintenance trap and a security surface.
- **`app.testUrl` iframe probing.** Requires a privileged bridge method that fetches arbitrary
  URLs on behalf of the page. NOVA's bridge is report-only by design.
- **Extract-on-every-intercept.** SnapTube runs the extractor inside `shouldInterceptRequest`
  for gated URLs. That's expensive and couples sniffing to extraction. NOVA's probe-after-sniff
  is the right split.
- **Fake loading / error toasts** around sniffing. NOVA's sheet is honest state.

---

## 4 · NOVA-native adoption plan

| Priority | Gap | Change | Risk |
|---|---|---|---|
| **P1** | A + F | `PageDetectionScript`: on fetch response and XHR load, if `content-type` is media-ish (`video/*`, `audio/*`, `application/vnd.apple.mpegurl`, `application/x-mpegurl`, `application/dash+xml`) and size > 100 KB (`Content-Length` or `Content-Range` total), `post(requestUrl, true)`. Keep body scan. | Low — additive; seen-set + 100 ms guard already dedupe |
| **P1** | A (octet-stream guard) | Only treat `application/octet-stream` as media when the URL already matches `MEDIA_EXT` or a strong media path hint. Never flag generic binaries. | Low |
| **P2** | B | XHR `open` hook stashes `this.__novaUrl`; load handler falls back to it before `responseURL` only for header-scan (responseURL remains preferred). | Low |
| **P2** | C + G | On play inside iframe with accessible `contentDocument`, scan its media elements. In `scan()`, walk same-origin iframe documents one level deep. | Low, same-origin guard required |
| **P2** | D | `PerformanceObserver` (`resource`, buffered) posts names matching `MEDIA_EXT` / strong media path hints. | Low — observer is passive |
| **P2** | E | `MediaSniffer`: accept strong path/query manifest hints (`/hls/`, `/dash/`, `/manifest`, `format=m3u8|mpd`) only when corroborated by mime hint or known host. | Medium — false-positive risk; gate tightly |
| **P3** | — | Per-site JS hooks | **skip** — use Kotlin extractors |

---

## 5 · Verification plan

- Unit-test `PageDetectionScript` behaviour indirectly is awkward (it's a JS string). Instead
  test the Kotlin-side contract: `MediaSniffer` new patterns, and the bridge/probe path already
  covered.
- Add a small JVM test that asserts the script contains the new header-check markers (string
  anchors) — cheap regression guard.
- Manual device check: a page serving an extension-less `video/mp4` via fetch/XHR should now
  surface in NOVA; confirm the probe still drops junk/login pages.

---

## 6 · Files read

- `NovaTools/snaptube_decode/src/sources/com/snaptube/premium/webview/c.java` — intercept +
  PageContext + extract-on-sniff (lines 332-372, 451-456).
- `.../webview/PluginForIndividualVideoSites.java` — "Android" bridge, 100 ms dedup, FB JSON,
  ad-script empty response.
- `.../webview/VideoStatusManagerPlugin.java` — play/pause/currentTime/restore/long-press.
- `.../extractor/pluginlib/sites/resources/SiteInjectCode.java` — SNIFF_VIDEO, GENERAL,
  per-site bundles.
- `NovaTools/snaptube_decode/apk/assets/js/loader.js` — runtime loader, message pump.
- `NovaTools/snaptube_decode/src/sources/o/rr4.java`, `qr4.java`, `pi3.java`, `bzb.java`,
  `j07.java` — intercept gate defaults/overrides.
- NOVA: `engine/browser/MediaSniffer.kt`, `engine/extraction/PageDetectionScript.kt`,
  `engine/extraction/NovaMediaBridge.kt`, `engine/extraction/CandidateProber.kt`,
  `feature/browser/BrowserScreen.kt` (shouldInterceptRequest), `feature/browser/BrowserViewModel.kt`.
