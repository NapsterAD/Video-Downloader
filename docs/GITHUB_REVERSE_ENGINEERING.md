# P1 Features — GitHub Reverse Engineering Study

Sources reverse-engineered for the three P1 features from the SnapTube gap matrix
(docs/SNAPTUBE_FEATURE_MATRIX.md). **All three repos are GPL-3.0** — approaches and
state-machine shapes are extracted, no code is copied (NOVA's standing licence policy,
see docs/INSPIRATION.md). NOVA-native implementations replace every GPL dependency with
what NOVA's own engine already provides.

## 1 · Playlist / Batch download

### Seal (`JunkFood02/Seal`, GPL-3) — `app/src/main/java/com/junkfood/seal/Downloader.kt`
Extracted pattern:
- A single download function handles one item and playlist items through the same path:
  `downloadVideo(playlistIndex, playlistUrl, videoInfo, preferences)`.
- Batch = `downloadVideoInPlaylistByIndexList(url, indexList, playlistItemList)` — a
  **selected-index list** drives a loop; state publishes `DownloadingPlaylist(currentItem,
  itemCount)`; the notification is updated per item ("3/12") rather than per download.
- A pre-download **selection screen** lists playlist entries; one-click "download all"
  maps to the full index list.
- Persistent `PLAYLIST` preference + toggle in download settings.

### YTDLnis (`deniscerri/ytdlnis`, GPL-3) — docs/guides/playlists
Extracted pattern:
- Selection screen: tap-to-toggle, select range, invert, reverse, then Download.
- The **Multiple Download Card**: every item listed, each editable individually, or
  bulk-edit type/format/path/container for ALL items from one toolbar.
- **Format filtering** (All / Suggested / Smallest per resolution) for common-format choice.
- If items are still loading, offer "continue processing in background, start after".

### yt-dlp — playlist mechanics (CLI semantics)
- `--playlist-items 1:3,7,-5::2` — index selection syntax; `--lazy-playlist` — process
  entries **as they arrive** rather than after full enumeration; `--no-flat-playlist`.
- Output metadata carries `playlist_count`, `playlist_index` — filenames get positions.

### NOVA-native design (no yt-dlp, browser-first)
NOVA cannot enumerate a remote playlist without playing it, and refuses to scrape
behind pages. The honest equivalent of "lazy-playlist" is **batch over what the app has
actually observed**: the three-layer detector already accumulates every media item a
page exposes (multiple embedded videos on feeds/channels/playlist pages). Therefore:
- The options sheet gains a **stream selection list** (checkbox per detected stream,
  select-all/invert — the YTDLnis interaction), with a **"Queue selected (N)"** batch CTA.
- Batch enqueue = loop the existing `DownloadController.enqueue` per selected stream —
  the coordinator already dedups same-URL tasks, so a double-tap is harmless.
- Queue depth is the natural "3/12" progress (NOVA's queue UI already shows counts);
  no new state machine is needed — the Room queue *is* the playlist state.
- Future lazy growth: as the user keeps browsing/playing, newly detected items can be
  appended to an open batch session (deferred; v1 = one page's detections).

## 2 · Audio bitrate tiers

### Seal / YTDLnis (both GPL-3)
Extracted pattern:
- Format lists surface `abr` (audio bitrate) + `asr`/codec; UI groups **Audio | Video**,
  offers "Suggested" (best-per-tier) and quality-tier rows with sizes (the same tier
  language SnapTube uses: "Fast/Classic + bitrate + size").
- yt-dlp output fields: `abr`, `acodec`, `filesize`; format sorting by preference.

### NOVA-native design
NOVA's detectors already hold the bits, they just don't label them yet:
- `MediaSniffer` knows googlevideo audio **itags** (139/140/141/256/258… → 48/128/256 kbps)
  — add an itag→abr map so audio candidates label themselves "Audio · 128K · AAC".
- `MpdParser` parses audio representation **bandwidth** — surface `~kbps` (bandwidth/1000)
  into the stream label for DASH audio.
- `MediaFormat` labels then feed the sheet's **Audio section** (bitrate-tiered rows),
  matching the SnapTube tier design already documented. No re-encode: NOVA offers the
  source's own audio formats (the honest version of SnapTube's 70K/128K/320K tiers).

## 3 · Play-before-download (preview)

### Seal (GPL-3) — `DownloadPage.kt` + preferences
Extracted pattern:
- `DISABLE_PREVIEW` preference (preview ON by default) — the card plays the video inline
  before download; cookies flow into the player for private videos.

### AIO/TubeAIO (NCUF — ideas only, zero code)
- `NonUriHlsDataSourceFactory` + `YoutubeHttpDataSource`: a custom Media3 `DataSource`
  that attaches the page's headers so hostile CDNs serve the stream to the player too.

### NOVA-native design
- New `NovaHttpDataSource`: a Media3 `DataSource` over the app's OkHttp client that
  attaches `HttpUserAgent.BROWSER` + `PageContextHeaders` (Referer + cookies) per
  stream URL — the exact header replay the download engine already uses.
- The options sheet gets a **Preview** action per stream: it sets a preview request in
  the shared VM (`url + title + referer`), routes to the player, and `PlayerScreen`
  builds its `MediaController` media item from the stream URL through the new
  DataSource factory instead of a local file.
- Player already handles background audio; preview items simply have no file path,
  so "Extract audio"/delete actions are hidden for previews.

## Engine-level patterns (what the reverse engineering means INSIDE the engine)

NOVA's engine today (verified at `8a204b2`): 3-layer detection → `ExtractorRegistry`
(validate/normalise/dedupe/sort) → Room-persistent queue with a 2-concurrent coordinator
(retry 1s/3s/8s + deadline, mutex admission), verified sequential resume (206 + ETag
identity) plus parallel 4–6-range transfers with per-part sidecars, junk-content guard,
`PageContextHeaders` replay, HLS (best variant, AES-128, MP4 remux with `.ts` fallback),
segmented DASH with on-device merge, platform stream-copy muxer, and the
integrity set from the review round: never-publish-short-files, EXT-X-BYTERANGE
exact-length, unique destination per task.

| Source pattern (engine semantics) | NOVA engine status | Action |
|---|---|---|
| yt-dlp `--concurrent-fragments` · Grabbit "4 segments at a time, stitched in order" | ❌ HLS/DASH segments are fetched strictly sequentially (`HlsDownloadWorker` `forEachIndexed`) — verified | **P1 engine upgrade**: bounded 3-4 segments in flight, ordered write via a bounded reorder buffer; keeps integrity discipline (per-segment junk guard + exact-length checks stay) |
| Seal `Downloader` in-memory `StateFlow` state machine (FetchingInfo → Downloading) | ✅ NOVA's queue is Room-persistent — survives process kill (Seal's does not) | NOVA ahead — keep |
| Seal/YTDLnis `MAX_CONCURRENCY` configurable | ✅ concurrency 1-2 setting + mutex admission | Parity |
| yt-dlp download-archive · YTDLnis duplicate checking (3 modes) | ✅ `findDuplicate()` checks completed and paused rows; the sheet offers **Open existing / Download again / Keep**, and an explicit *Download again* publishes a second file (`Sample 5s (1).mp4`, device-verified) instead of overwriting | Parity — pending dedup plus a user-visible completed-duplicate choice |
| yt-dlp `--socket-timeout` · YTDLnis socket-timeout/limit-rate/buffer knobs | ❌ engine uses OkHttp defaults; no explicit streaming-tuned timeouts | **P2**: explicit connect/read timeouts on the download client; **P3**: optional rate limit |
| Seal/YTDLnis aria2c external downloader | ⛔ refused — no bundled binaries; NOVA APK is 4.96 MB vs their 30-50 MB+ (Python + yt-dlp + ffmpeg bundled) | Policy win — document |
| Seal playlist notification "i/N" per item | 🟡 batch round surfaces queue counts in the hero | P2 polish: batch index in the foreground notification |
| yt-dlp format sorting (`-f`) | ✅ `ExtractorRegistry.sortWeight` | Parity |
| NewPipe codec ranking (Grabbit's GPL dep) | 🟡 itag labels + (this round) itag→abr bitrate labels; no GPL dependency | Partial by policy |
| YTDLnis "Observe sources" (auto-download new uploads) | ❌ | **P3 policy call**: background re-scraping vs NOVA's browser-first honesty — decide before building |
| YTDLnis `.txt` link-list ingestion | ❌ | P3: needs per-page detection to stay honest |

### What this round already lands at engine level

- **Batch = the queue itself**: `startBatchDownload(formats)` loops the existing
  coordinator enqueue — Room persistence is the playlist state machine; duplicate URLs
  deduped for free (pending).
- **One header-replay contract everywhere**: `NovaHttpDataSource` makes *playback* use the
  same `PageContextHeaders` the *download engine* already replays — preview and download
  now share one truth for Referer/cookies/UA.
- **Honest quality data upstream**: `MediaSniffer` itag→abr labels + MPD audio bandwidth
  surface real bitrates into the sheet's audio tiers — the engine, not the UI, owns truth.

### Engine gap shortlist (ranked, NOVA-native)

1. **P1 — concurrent segment fetching** (HLS + DASH segment loops): 3-4 in flight,
   bounded reorder buffer, ordered single-stream write; integrity checks per segment stay.
2. **P2 — explicit streaming-tuned OkHttp timeouts** on the download client.
3. **P2 — batch "i/N" in the foreground notification.**
4. **P3 — rate limit, observe-sources (policy), link-list ingestion.**

## Crew assignment (this round)

| Role | Owns |
|---|---|
| Manager | shared-VM seams (`startBatchDownload`, preview state), NavHost wiring, docs |
| Developer | `NovaHttpDataSource` (direct at PlaybackService per user direction) + itag→abr / MPD bandwidth labels + engine-level notes |
| Designer | Options sheet: selection list (checkboxes, select-all), Audio/Video tier groups, Preview action, strings |
| Tester | Gate: suite ×2, build, audit, DEPLOYMENT READY verdict |

Every pattern above is re-implemented from NOVA's own engine; GPL sources informed the
*shape* (index-list batching, selection interactions, abr tiers, cookie-bearing player)
only, consistent with how Grabbit's MIT approaches were absorbed in phases 9-12.
