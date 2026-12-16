# Site Parsers — Enterprise Stack (2026-11-20)

Eight independent, NOVA-native site parsers behind one pluggable framework.
**Clean-room implementations of each site's public page contract** (the JSON
/ HTML shapes their web players ship) — not ports of SnapTube's or anyone
else's code. When a site changes its payload a parser degrades to
`Unsupported` and the generic sniffing layers stay in charge; extraction rot
is expected and contained.

## Architecture

```
URL ──► SiteParserExtractor (MediaExtractor, name="site")
          │  settings.siteParsersEnabled?  (kill switch)
          │  registry.parserFor(url)       (first match, circuit breaker gate)
          │  PageContextHeaders            (WebView cookies → session replay)
          │  withTimeout(15 s)
          ▼
        SiteParser.parse(url, session)
          │  SiteHttp.get(...)  (browser UA, redirects, 12 s call timeout,
          │                      3 MB body cap, one retry on 5xx/IO)
          ▼
        SiteParseResult.Media(title, formats[], duration, thumb)
        SiteParseResult.AuthRequired  (login/age/geo wall — browser path owns it)
        SiteParseResult.Unsupported   (no payload — sniffers own it)
```

| Piece | File | Contract |
|---|---|---|
| Parser interface + models | `engine/extraction/site/SiteParser.kt` | `matches(url)`, `parse(url, session)` |
| HTTP seam | `SiteParser.kt` + `SiteHttp.kt` | `SiteFetcher.get → SiteFetchResult(body, finalUrl, status)` |
| Dispatcher + circuit breaker | `SiteParserRegistry.kt` | 3 consecutive failures → 10 min cooldown; success resets |
| MediaExtractor bridge | `SiteParserExtractor.kt` | merges into `ExtractorRegistry` (browser deep extraction + link grab) |
| Session replay | `PageContextHeaders` | WebView cookies for the page host → `Cookie` header |
| Kill switch | `SettingsDataStore.siteParsersEnabled` | default on; `setSiteParsersEnabled(false)` disables the stack |

The extractor is registered in `ExtractorRegistry` next to `DirectMediaExtractor`
and `NewPipeServiceExtractor`, so **both** entry paths get it automatically:
the browser's async deep extraction and the `LinkGrabResolver` paste/share flow.

## Parsers

| Parser | URL shapes | Public contract parsed | Formats |
|---|---|---|---|
| `vimeo` | `vimeo.com/{id}`, `/video/{id}` | `player.vimeo.com/video/{id}/config` JSON | progressive MP4s (height-labelled) + HLS master |
| `dailymotion` | `dailymotion.com/video/{id}`, `dai.ly/{id}` | `/player/metadata/video/{id}` JSON | `auto` HLS + fixed-height MP4s (240/380/480/720/1080) |
| `reddit` | `reddit.com/…/comments/{id}`, (v.redd.it) | `/comments/{id}.json` listing | merged DASH manifest first (audio included), HLS, video-only fallback |
| `twitter` | `x.com|twitter.com/{user}/status/{id}` | page `"variants":[…]` JSON | MP4 renditions (bitrate-labelled) + HLS master |
| `facebook` | `facebook.com/watch|videos|reel`, `fb.watch` | bootstrap JSON: `browser_native_hd/sd_url`, `playable_url*` | HD + SD MP4 |
| `instagram` | `instagram.com/(reel|reels|p|tv)/{code}` | bootstrap `"video_versions":[…]` | MP4 versions (height-labelled) + duration/thumb |
| `tiktok` | `tiktok.com/@{user}/video/{id}`, `vm.tiktok.com` | page `playAddr`/`downloadAddr` + oEmbed title/thumb | Play + Download MP4 |
| `xvideos` | `xvideos.com/video{id}/…` | `html5player.setVideoUrlHigh/Low/HLS` | High/Low MP4 + HLS |

### Auth walls

Parsers replay the **WebView session cookies** the user established in the
in-app browser (`PageContextHeaders` → `Cookie` header). When the site still
insists on sign-in, `AuthRequired` is returned: the download sheet keeps the
sniffed candidates and the user can log in inside the browser. `AuthRequired`
does **not** tick the circuit breaker — the parser worked, the site gated it.

### Reddit audio note

v.redd.it serves video and audio as separate DASH tracks. The parser prefers
`dash_url` (merged manifest — `DashDownloadWorker` downloads both and merges
on device) and labels the bare `fallback_url` as **video only**, so the sheet
never promises audio it would not deliver.

## Tests

`app/src/test/java/com/nova/downloader/SiteParsersTest.kt` — fixture-driven,
plain JUnit (no network, no Robolectric, no JSON library):

- one payload fixture per parser asserting title/qualities/URLs;
- auth-wall fixtures (Facebook/Twitter) → `AuthRequired`;
- TikTok without a play address → `Unsupported` (honest fallback);
- registry dispatch (only the owning parser matches);
- circuit breaker: 3 failures → parser skipped without network; success resets.

Suite: **273/273 green** (14 site-parser tests).

## Live verification (emulator, 2026-11-20)

| URL | Result |
|---|---|
| `vimeo.com/76979871` (share-in) | `NovaSite: parser vimeo ok: 1 formats in 2082ms` → the download sheet opened **directly** with the HLS format — no browser page load |
| `dailymotion.com/video/…` | Emulator DNS cannot resolve `dailymotion.com` (`ERR_NAME_NOT_RESOLVED`); parser returned `Unsupported` and the flow fell back to the browser — the honest degradation path |
| `tiktok.com`, `xvideos.com` | Same DNS-level block on this network; fixture tests cover the parse logic |
| `x.com`, `reddit.com`, `facebook.com`, `instagram.com` | DNS resolves; parsing covered by fixtures (Reddit returns 403 to this network's IP — `Unsupported` + browser fallback, correctly) |

## Android ICU regex note (important for future parser work)

Unit tests run on the desktop JVM, but the app runs Android's **ICU regex
engine**, which is stricter: a bare `}` (e.g. `\{[^{}]+\}`) is a syntax error
on-device even though the JVM accepts it. All parser patterns therefore:

- escape closing brackets (`\]`, `\}`) or wrap them in a character class
  (`[{][^{}]+[}]`);
- avoid the JVM-only `[^]]` idiom (use `[^\]]`);
- are constructed once at parser init, so a bad pattern crashes at startup —
  the fixture suite runs on the JVM, so **live smoke-test a new parser on the
  emulator before shipping**.

## Adult tube-site coverage (2026-11-20)

Requested handlers for eporner / pornhub / xvideos / xmishti plus the wider
Wikimedia "Pornographic websites" category were analysed page-by-page by
**public player contract only** (no content is reproduced or stored; parser
code is content-agnostic HTML/JSON extraction).

### Dedicated parsers

| Parser | Sites | Contract | Formats |
|---|---|---|---|
| `eporner` | eporner.com | `data-vid`, JSON-LD `contentUrl`, `/dload/{id}/{q}/*-{q}p.mp4` | Original MP4 + fixed tiers 240–1080 (AV1 variants skipped) |
| `mindgeek` | pornhub.com/.org, redtube.com, youporn.com, thumbzilla.com | flashvars `mediaDefinitions[]` (`format` hls/mp4, `quality`, `videoUrl`) | HLS masters per quality + signed MP4 renditions |
| `kvs` | xmishti.com + allowlist (porntrex.com, txxx.com, hclips.com, upornia.com, vjav.com) | KVS `video_url` / `video_alt` + `*_text` labels + `video_title` | SD + HD MP4 with honest labels |
| `xvideos` | xvideos.com | `html5player.setVideoUrlHigh/Low/HLS` + **stale-slug canonical recovery** | High/Low MP4 + HLS |
| `generic-tube` | xhamster.com, spankbang.com, beeg.com, hqporner.com, porn.com, porntube.com, keezmovies.com, pornone.com, pornhat.com, hdzog.com, anysex.com, sexvid.xxx | OG video meta, `<source>` tags, JSON-carried `.mp4`/`.m3u8` URLs | MP4 (height-labelled when the URL carries it) + HLS; junk (thumbs/previews/trailers/sprites) filtered; the one-byte probe still proves before download |

### Deliberate exclusions (never handled)

- ⛔ **Child sexual abuse material** and any related category — never parsed,
  never listed.
- ⛔ Sites known for **non-consensual / coerced content** — never parsed.
- ⛔ **Subscription studios** (Brazzers, Reality Kings, Men.com, Kink.com,
  Bangbros, Vixen, Elegant Angel, …): the free pages expose only trailers and
  the media itself is paywalled — no handler is shipped for credential-bypass
  scenarios.
- ⛔ **Live camming / creator platforms** (Chaturbate, Stripchat, CAM4,
  LiveJasmin, MyFreeCams, Bongacams, Fansly, OnlyFans): live streams or
  paywalled posts, not downloadable files.
- ⛔ **Defunct services** (Xtube, StileProject).

### Metadata & size before download (2026-11-20 round)

The sheet must never show a wrong number. Every handler now feeds:

| Item | Source |
|---|---|
| **Title** | extractor/`og:title` with full entity decoding (`&#039;`, `\uXXXX`, `\/`), site suffix trimmed; Vimeo reads the `"video"` object, never error labels |
| **Duration** | Mindgeek `"videoDuration"`/ISO, Eporner/KVS/Generic ISO-8601 (`PT0H20M0S`) or `og:video:duration`, Vimeo config, Reddit listing, Instagram `video_duration` |
| **Thumbnail** | `og:image` / `poster_url` / Vimeo `thumbnail_url` (sheet hero, pixel-verified) |
| **Size** | `MediaSizeEstimator` (`engine/extraction/MediaSizeEstimator.kt`): HLS → variant `BANDWIDTH` × playlist `#EXTINF` duration (exact when every segment carries `#EXT-X-BYTERANGE`); DASH → MPD duration × `Representation@bandwidth`; direct files → `Range: bytes=0-0` total. Estimates render with **`~`** (`MediaFormat.isEstimate`) |
| **Container** | `DownloadFormats.containerFor(mime)` — `audio/mp4` → **M4A**, `audio/mpeg` → MP3, WebM/MKV/MOV mapped; the old FORMAT chip could save mp4 bytes as `.mp3` |
| **Conversion** | HLS → `.ts` remuxed to MP4 (adopted on completion), DASH → on-device merge, extract-audio stream-copy |

Live proof:
- **Pornhub**: card previously showed the HLS master's own **250 B**; now
  `1080p ~254.4 MB`, `720p ~151.6 MB`, `480p ~97.0 MB`, `240p ~50.2 MB`
  (`18:01` duration badge, real title with `&#039;` decoded, best quality
  highlighted, CTA `Download · ~254.4 MB`).
- **Vimeo HLS**: `869 B` → **`~22.6 MB`** (`1:02`), title fixed from the
  config's error label to the real `"video"` title.
- **xmishti**: exact `21.5 MB` (range probe) with `3:57` duration.
- **Parse cost**: whole-body unescaping was chained over ~7 regex passes per
  page; on Android's ICU engine a 1 MB Mindgeek page took **92 s**. A
  single-pass decoder brought the same parse to **~2 s**.

### Validation (2026-11-20)

| Site | Method | Result |
|---|---|---|
| eporner | real page payload (host-fetched) | **6 formats** — 240p/360p/480p/720p/1080p MP4 + Original |
| pornhub | real page payload | **4 HLS renditions** — 1080p/720p/480p/240p (nested `segmentFormats` objects handled by the balanced-brace scanner) |
| xvideos | real canonical page | **2 formats** — High + HLS (page exposes the same SD file under both High/Low; dedupe keeps one) |
| xmishti | **live on-device** (VIEW intent) | download sheet opened directly: `parser kvs ok: 1 formats in 2090ms`, SD MP4 · 21.5 MB |
| redtube / youporn | payload contract check | same MindGeek `mediaDefinitions` family as Pornhub |
| xhamster / spankbang / beeg / … | contract check + generic fallback | DNS-blocked on the test network; generic parser allowlisted + fixture-tested |

Fixture suite: **20 site-parser tests; 279 tests total, 0 failures**.

### Legal note

Handlers only parse pages the user can already open in the in-app browser and
never bypass a paywall. Downloading is the user's responsibility: personal use,
local law and each site's terms apply. The engine's junk guard and the
`CandidateProber` still gate every transfer.

## Maintenance playbook (when a parser breaks)

1. `adb logcat -s NovaSite` shows `parser <id> ok: N formats in Xms` or the failure.
2. Capture the new page payload (`curl -A "<mobile UA>" <url> > fixture.html`).
3. Update the parser's regex block + fixture test; keep the old fixture when
   the site serves multiple payload generations.
4. If the site is permanently hostile (signature-gated playback), the
   `Unsupported` path already routes users to the browser sniffing flow —
   no release is required to "turn it off"; the circuit breaker cools a
   persistently failing parser automatically.

## Security & policy

- Parsers fetch **public pages only**, with the user's own session cookies;
  no login bypass, no signature forging, no DRM circumvention.
- Returned URLs pass the same `isSafeUrl` (http/https) gate as the rest of
  the engine; the one-byte `CandidateProber` still proves media before a
  download starts in the grab flow.
- No remote code: parser logic ships in the APK (SnapTube's remote-script
  injection is deliberately not replicated).
