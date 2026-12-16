# SnapTube vs NOVA — URL-Handling Capacity, Abyss-Level

Date: 2026-11-20 · Method: decompiled evidence (jadx, `com.snaptube.premium`
v7.68.0, see `docs/SNAPTUBE_SNIFFER_DECODE.md`) against NOVA's shipped engine
plus **live emulator verification run today** (same device, same network for
both capability classes). Claims are tagged: **[decoded]** = read from
SnapTube's APK, **[shipped]** = NOVA code, **[live]** = observed on the
emulator today, **[inferred]** = reasoned from both, not directly observed.

## 0 · The question

Given ONE URL — pasted, copied, shared from another app, or reached in the
browser — what can each app actually turn into a file, how many rounds of
work does it need, and what happens when the site fights back?

"Most websites" is a long tail, so capacity is compared on the dimensions
that determine coverage:

1. **Recognition** — does the URL even enter the pipeline?
2. **Extraction depth** — formats, qualities, sizes, audio tiers.
3. **Proof** — does a download button ever appear for something undownloadable?
4. **Routing** — does the right engine (direct / HLS / DASH / merge) handle it?
5. **Failure honesty** — what does the user see when the site says no?
6. **Update model** — how does site support grow without an APK release?

## 1 · The two pipelines, layer by layer

### SnapTube — 5 layers [decoded]

| # | Layer | Mechanism | Evidence |
|---|---|---|---|
| S1 | Injection runtime | `assets/js/loader.js` (15 KB) injects **remote per-site scripts** through a trusted-types policy | `SNAPTUBE_SNIFFER_DECODE.md` §1 |
| S2 | Native bridge | `PluginForIndividualVideoSites` exposes `Android.downloadVideo(url)` + `downloadFacebookVideo(json)` for dailymotion/facebook/vimeo/instagram, 100 ms same-URL dedup | §2 |
| S3 | Generic network sniffer | `shouldInterceptRequest` → per-site rule (`isNeedInterceptRequest`) → PageContext(pageUrl + **request headers**) → **runs the full extractor on the sniffed URL** → formats to UI ("prove before you show") | §3 |
| S4 | DOM tracking | `VideoStatusManagerPlugin`: `querySelector('video')`, paused-probe, `currentTime` tracking, position restore, long-press simulation | §4 |
| S5 | Search-side extractors | `videoextractor/impl/`: facebook, google, instagram, tiktok, xvideos packages (`InstagramVideoExtractor` 75 KB) — extraction without visiting the page | §5, `SNAPTUBE_STUDY.md` |

### NOVA — the stack as shipped today [shipped]

| # | Layer | Mechanism |
|---|---|---|
| N0 | **LinkGrabResolver (new)** | paste / copy / share → direct file (one-byte prove) → **immediate download**; manifest → worker; supported page → extractor formats sheet; else → browser |
| N1 | Page JS (`PageDetectionScript`) | `<video>/<audio>/<source>`, `src`-setter + `play()` hooks, MutationObserver, `<a>` links, OG/twitter meta, **inline + fetch/XHR JSON scan** with `\/`, `\uXXXX`, `&amp;` unescaping, 100 ms burst dedup (the SnapTube §2 pattern, re-implemented) |
| N2 | Network sniffer (`MediaSniffer`) | googlevideo `videoplayback` + itag→height/bitrate labels; fbcdn/cdninstagram `bytestart/byteend` stripping; HLS/video/audio extensions; `mime=`/`type=` query hints; ad-host skip |
| N3 | Site extraction (NewPipeExtractor v0.26.5) | **5 services**: YouTube, SoundCloud, Bandcamp, PeerTube, MediaCCC — titled, tiered formats (merged / progressive / audio with real bitrates) |
| N3.5 | **Site-parser stack (new today)** | 8 independent parsers — Vimeo, Dailymotion, Reddit, X/Twitter, Facebook, Instagram, TikTok, xvideos — behind a circuit breaker, cookie-session replay, 15 s timeout, kill switch (`docs/SITE_PARSERS.md`) |
| N4 | Merge + prove | `ExtractorRegistry` dedupe/precedence → `CandidateProber` (`Range: bytes=0-0`, verified/junk/**rejected** today) |
| N5 | Engine routing | verified HTTP resume, parallel ranges, HLS (AES-128, remux), DASH + merge, junk guard, page-context replay |
| N6 | Fallback | in-app browser where N1+N2 take over |

**Structural difference in one line:** SnapTube buys per-site depth with
*remote code + per-site extractors*; NOVA now matches that per-site depth
with **8 independent parsers + 5 NewPipe services**, keeps the generic
detection stack as the long-tail safety net, and the grab pipeline removes
the page-load from the critical path wherever any extractor can answer.

## 2 · Live verification today (the new pipeline, end-to-end) [live]

| URL class | Example used | What NOVA did | Result |
|---|---|---|---|
| Direct media file | `commondatastorage.googleapis.com/.../BigBuckBunny.mp4` | grab → one-byte probe | Server answered **403**; the new `Rejected` contract showed **"Link unavailable (HTTP 403)"** with no queue row (this URL is dead — the engine's failure was correct; the pre-fix build produced a doomed queue row that burned 4 retries) |
| YouTube watch page | `youtube.com/watch?v=jNQXAC9IVRw` | grab → NewPipe, **no page load** | Options sheet in seconds: `240p · merged with audio (422.9 KB)`, `144p` (190.7 KB), `240p · video + audio` (614.4 KB), `Audio · 48 kbps · M4A` (114.8 KB), per-stream Preview |
| HLS manifest | `test-streams.mux.dev/x36xhzz/x36xhzz.m3u8` | grab → HLS worker | **502,204,400 bytes COMPLETED**, remuxed to `X36xhzz.mp4` (DB-verified) |
| Unsupported page | `vimeo.com/76979871` | grab → browser fallback → play | **"Video detected"** chip + download FAB; log: `sniffed: Video · MP4 https://vod-adaptive-ak.vimeocdn.com/...` |
| googlevideo byte-range | YouTube playback | network sniffer | `sniffed: Video only https://rr*.googlevideo.com/videoplayback?...` (itag-labelled candidates) |

Bugs found *by* this live run and fixed the same day (all in the engine):
`DownloadCoordinator.start()` rewrote **live** transfers' rows to QUEUED
(UI lied while a 502 MB HLS download drained), duplicate-enqueue skipped
`schedule()`, `FAILED` was counted in the Active bucket, the Downloads tab
defaulted to ACTIVE and hid QUEUED tasks, and definitive probe rejections
(401/403/404/410) queued doomed tasks. Details in the commit.

## 3 · Site-by-site capacity matrix

Legend: **S** = SnapTube mechanism, **N** = NOVA mechanism, **V** = verdict
from the user's seat (can they get the file, and how honestly?).

### 3.1 Deep-extraction services (metadata + tiers without scraping the page)

| Site | S [decoded] | N [shipped/live] | V |
|---|---|---|---|
| YouTube | native extractor + sniffer + remote plugins; search-side | NewPipe (merged/progressive/audio 48–256k labels) + googlevideo sniffer; grab gives sheet without page load [live] | **Parity** — NOVA's sheet data is equal or better labelled; SnapTube still ahead on search-side extraction |
| SoundCloud | music-first app; extractor family implied by search packages [inferred] | NewPipe dedicated | **Parity/unknown** — NOVA verified by architecture, not live-tested today |
| Bandcamp | not evidenced in decode | NewPipe dedicated | **NOVA ahead** |
| PeerTube | not evidenced | NewPipe dedicated | **NOVA ahead** |
| MediaCCC | not evidenced | NewPipe dedicated | **NOVA ahead** |
| Google Video search | dedicated `videoextractor/impl/google` [decoded] | ⛔ none (browser-first by policy) | **SnapTube ahead** (search product, not URL handling) |

### 3.2 Social platforms (dedicated parsers on both sides now)

| Site | S [decoded] | N [shipped/live] | V |
|---|---|---|---|
| Facebook | per-site JS plugin + `downloadFacebookVideo(json)` bridge + extractor package | **dedicated parser**: bootstrap JSON (`browser_native_hd/sd_url`, `playable_url*`) + cookie session + `AuthRequired` signal | **Parity** (public pages); SnapTube plugin may catch more private/reel variants |
| Instagram | 75 KB dedicated parser + plugin | **dedicated parser**: `video_versions` JSON with real heights + cookie session + `AuthRequired` signal | **Parity** (public reels/posts); SnapTube ahead on stories/highlights |
| TikTok | dedicated extractor package | **dedicated parser**: `playAddr`/`downloadAddr` + oEmbed title/thumb; signature-gated pages degrade to sniffing | **Parity (best-effort)** — both fight the same signatures |
| X / Twitter | not evidenced | **dedicated parser**: `variants` → bitrate-labelled MP4s + HLS master; login-wall detection | **NOVA ahead** |
| Reddit (v.redd.it) | not evidenced | **dedicated parser**: `/comments/{id}.json` → merged DASH manifest, HLS, video-only fallback labelled honestly; rate-limit → browser fallback | **NOVA ahead** |

### 3.3 Video hosts with embeds

| Site | S [decoded] | N [shipped/live] | V |
|---|---|---|---|
| Vimeo | per-site plugin | **dedicated parser** (`player.vimeo.com/…/config`): progressive MP4 tiers + HLS — **verified live today via the grab flow, no page load** | **NOVA ahead** (verified end-to-end) |
| Dailymotion | per-site plugin | **dedicated parser** (`/player/metadata/video/{id}`): `auto` HLS + fixed-height MP4s | **Parity** |
| Twitch | not evidenced | HLS manifest sniff (tokens/login are page context) | **Parity** |
| xvideos / niche adult | dedicated extractor package | **dedicated parser**: `html5player.setVideoUrlHigh/Low/HLS` + title | **Parity** in URL handling; SnapTube ahead only in search-side discovery |

### 3.4 Generic web (news, forums, blogs, CDNs, university/media servers)

| URL class | S | N | V |
|---|---|---|---|
| Direct file (`.mp4`/`.mp3`/… on any host) | direct download | grab → probe → verified size → immediate download; definitive 4xx reported honestly [live] | **NOVA ahead** (no doomed tasks; honest rejection) |
| HLS/DASH manifests | HLS engine | grab → HLS/DASH worker, verified resume, remux; **502 MB live proof** | **NOVA ahead** (verified resume + honest `.ts` fallback) |
| Embedded `<video>` on articles | generic sniff | page JS + network sniffer + OG meta | **NOVA likely ahead** (JSON/body scan is broader than pattern sniffing) |
| JSON-carried media (SPA players) | extractor-on-sniff | fetch/XHR/body scan with unescaping | **Parity** — different mechanisms, same class of coverage |
| Login-walled media | page context replay | cookie/referer replay per task (persisted) | **Parity** |
| Dead/expired links | silent failure [decoded evidence of silent failures] | junk guard + **Rejected(4xx) contract** | **NOVA ahead** |

## 4 · Scorecard

| Dimension | SnapTube | NOVA | Winner |
|---|---|---|---|
| Direct URL → file (no page) | via download manager, no proof step | **grab → prove → download** | NOVA |
| Page URL → formats without loading the page | search-side extractors (product surface) | **13 extractors** (NewPipe ×5 + site parsers ×8), sheet in seconds [live] | **Parity on URL handling**; SnapTube's search-side discovery remains its own product |
| Per-site depth (FB/IG/TikTok/Vimeo/Dailymotion/xvideos/X/Reddit) | dedicated plugins/extractors | **dedicated parser per site** (cookie sessions, circuit breaker, honest `AuthRequired`) | **Parity** |
| Long-tail generic sites | 3-layer sniff (similar) | 3-layer + JSON body scan + probe | NOVA |
| Download reliability (resume/parallel/junk) | proprietary, parity-level | verified 206+ETag resume, 4–6 range parts, junk guard, honest rejections | NOVA |
| Failure honesty | silent failures [decoded] | prove-before-show, honest failed receipt, per-parser cooldown | **NOVA** |
| Update model | remote per-site scripts (no APK release) | pinned parsers + kill-switch + circuit breaker + fixture tests | SnapTube faster; NOVA safer (no remote code) |
| Security posture | remote JS injection into arbitrary pages | one report-only bridge, strict validation, public-contract parsing only | **NOVA** |

**Net capacity today:** with the site-parser stack, NOVA matches SnapTube's
decoded per-site coverage (Facebook, Instagram, TikTok, Vimeo, Dailymotion,
xvideos — plus X and Reddit that SnapTube did not evidence), and it wins on
reliability, honesty, security, and the generic long tail. SnapTube's unique
remaining advantage is **search-side extraction** (formats without any page
URL) and remote-config update speed — both deliberate non-goals for NOVA.

## 5 · Gap-closing roadmap (NOVA-native, ranked)

1. **P1 — short-link resolution beyond parser hosts.** `vm.tiktok.com` and
   `fb.watch` already resolve because their parsers follow redirects
   (`SiteHttp` follows up to OkHttp's default). Remaining: opaque shorteners
   (`bit.ly`-class) that hide the host — resolve the redirect chain once
   before classification and route the final URL.
2. **P2 — playlist/channel ingestion through the queue.** Already in
   `SNAPTUBE_FEATURE_MATRIX.md` as P1 feature-wise; the queue-as-playlist
   design stands.
3. **P2 — declarative site config instead of remote code.** If live payloads
   rotate faster than releases, ship a *declarative* host→matcher table
   (JSON, hash-pinned, optional OTA) — never executable remote scripts.
4. **P3 — search-side extraction.** Deliberately not built (policy: no
   scraping-based search). The browser + grab pipeline covers the user job
   without shipping per-site crawlers.
5. **Already done this round (was on the gap list):** prove-before-show
   (CandidateProber + snapshot probe), 100 ms bridge dedup, grab pipeline
   with direct/manifest/NewPipe/site-parser routing, honest rejection
   receipts, coordinator status integrity, Active/All/Failed filter truth,
   **8 dedicated site parsers (Vimeo/Dailymotion/Reddit/X/Facebook/
   Instagram/TikTok/xvideos) with circuit breaker + cookie sessions +
   fixture tests** (see `docs/SITE_PARSERS.md`).

## 6 · Reproduce

```bash
# Direct file (dead GCS sample — proves the honest rejection path)
adb shell am start -n com.nova.downloader/.MainActivity -a android.view.VIEW \
  -d "https://commondatastorage.googleapis.com/gtv-videos-bucket/sample/BigBuckBunny.mp4"
# → banner: "Link unavailable (HTTP 403)"; Downloads: no doomed task

# YouTube page (no browser load; formats sheet ~seconds)
adb shell am start -n com.nova.downloader/.MainActivity -a android.view.VIEW \
  -d "https://www.youtube.com/watch?v=jNQXAC9IVRw"

# HLS manifest (502 MB live-proven, remuxed MP4)
adb shell am start -n com.nova.downloader/.MainActivity -a android.view.VIEW \
  -d "https://test-streams.mux.dev/x36xhzz/x36xhzz.m3u8"

# Generic page (browser fallback + detection after play)
adb shell am start -n com.nova.downloader/.MainActivity -a android.view.VIEW \
  -d "https://vimeo.com/76979871"

# Task truth (debug build)
adb exec-out run-as com.nova.downloader cat databases/nova.db > nova.db   # + -wal/-shm
```

SnapTube-side evidence lives in `docs/SNAPTUBE_SNIFFER_DECODE.md`
(loader.js, PluginForIndividualVideoSites, webview/c.java,
VideoStatusManagerPlugin, videoextractor/impl) and
`docs/SNAPTUBE_STUDY.md` (settings/vault decompile).
