# SnapTube APK — Round-2 Decode (engine, queue & player surfaces)

Decompiled from `com.snaptube.premium` (jadx 1.5.7, 25.8k classes, 6 dex) — the same
dump studied in [SNAPTUBE_STUDY.md](SNAPTUBE_STUDY.md), [SNAPTUBE_FEATURE_MATRIX.md](SNAPTUBE_FEATURE_MATRIX.md)
and [SNAPTUBE_SNIFFER_DECODE.md](SNAPTUBE_SNIFFER_DECODE.md). **That round covered detection,
settings, vault and the sniffer. This round covers the parts nobody had opened yet: the
task database, the batch/playlist flow, the speed limiter, the recycle bin, subtitle/audio-track
selection, and the floating-window player.**

Method: source reading only. No code copied; every mechanism below is a re-design note.
Nothing here ships SnapTube code — the value is in the *shapes* they arrived at.

> **UI-level companion:** [SNAPTUBE_ROUND2_UI_SPEC.md](SNAPTUBE_ROUND2_UI_SPEC.md) turns every
> item below into screen-by-screen UI (component, copy, states, build order). Read it before
> implementing any of these.

---

## 1 · Task database (`taskManager/datasets/TaskInfo.java`, 1500+ lines)

The whole download engine is one SQLite table. Column list is the interesting part — it shows
what they found necessary after years of production failures:

| Column | Why it exists | NOVA today |
|---|---|---|
| `status` (TEXT enum) | `RUNNING/PENDING/ERROR/PAUSED/FINISH/DELETED/WARNING` | `DownloadStatus` ✅ (NOVA adds `RETRY_WAIT`, SnapTube has no backoff state) |
| `FailReason` enum (−1 … −108) | Distinguishes **extraction** failures from **transfer** failures: `EXTRACT_TIMEOUT`, `EXTRACT_UNPLAYABLE`, `EXTRACT_LOGIN_REQUIRED`, `EXTRACT_LIVE_STREAM_OFFLINE`, `EXTRACT_HTTP_UNAUTHORIZED`, `EXTRACT_SIGN_IN_EXPIRED` vs `DOWNLOAD_NO_SPACE`, `DOWNLOAD_403`, `DOWNLOAD_CONVERT` | 🟡 NOVA has `errorCode` = `"ERROR"`/`"RETRY"` only; the *category* is lost |
| `has_auto_retry` / `has_manual_retry` (separate ints) | Remembers whether the last failure was retried automatically or by the user, so the row can offer the right next action | ❌ NOVA has one `retryCount` |
| `task_fail_times` | Lifetime failure count, survives retry resets | 🟡 `retryCount` resets on manual retry |
| `start_times` | How many times the task was *started* (not finished) — detects start-loops | ❌ |
| `download_speed` (persisted) | Last measured speed is stored so the list renders instantly after a cold start | ❌ NOVA recomputes from a live tracker |
| `runningDescription` | Free-text phase string ("Merging audio…") shown while working | 🟡 NOVA's `WaitReason` covers only two phases |
| `requestUrl` **and** `referer` as columns | The referer is a first-class field, not an extra | ✅ `pageUrl` |
| `finalFormatTag` | The format actually produced vs the one requested (HLS → MP4 remux) | ✅ `Result.fileName/mimeType` (better: never a mismatched row) |
| `identity` | Resource identity string for resume validity | ✅ ETag/Last-Modified pair (stronger) |
| `md5` | Post-download integrity proof | ❌ |
| `visible` / `unread` | Row visibility + "new" badge | ❌ |
| `lock` / `lockTime` | Row locked so a batch operation can't touch it | ❌ |
| `plugin_message` (TEXT) | Raw extractor message kept for support | 🟡 `error` |
| `content_type2`, `category`, `ad_pos_name` | Ad attribution on download rows | ⛔ NOVA never |

**Adopt (ranked)**

1. **P1 — Split the error into `FailReason`-style categories.** NOVA's row already shows a
   friendly message, but the *engine* throws `HTTP 403` and a login wall into the same bucket.
   A small `FailureKind { NETWORK, AUTH, EXPIRED_LINK, NO_SPACE, NOT_MEDIA, CONVERT }` on
   `DownloadTask` lets the UI offer the right action: AUTH → "Open page and sign in",
   EXPIRED_LINK → **Refresh link** (already built), NO_SPACE → "Free up storage".
   This is a natural extension of the `waitReason` column added in the previous round.
2. **P2 — Persist `lastSpeed`.** One `Long` column; the Downloads list then shows a real number
   on the first frame after a cold start instead of `0 B/s` until the next sample.
3. **P2 — `startTimes` counter.** Cheap guard against a start/error loop that `retryCount`
   misses (a task retried by the user resets the counter).
4. **⛔ Avoid** `ad_pos_name`, `plugin_message` verbatim, `visible/unread` (NOVA has no feed).

---

## 2 · Batch / playlist download (`dialog/BatchDownloadFormatFragment.java` + `utils/BatchDownloadUtil.java`)

This is the flow NOVA's new batch card only half-covers. What they actually do:

1. **Format is chosen once, then applied to N items.** The sheet lists *formats*
   (`BatchDownloadFormatFragment`), not videos. Picking `720p MP4` queues that rendition for
   every item in the playlist. `BatchDownloadUtil.a(VideoSource, Format)` then matches the
   closest available rendition per item — **two-pass**: first the minimum
   `abs(quality − candidate.quality)` across all formats, then (preferred) the same distance
   restricted to the **same mime type**, falling back to the mime-agnostic winner. The chosen
   format inherits the requested `size` so the sheet's estimate stays consistent.
2. **Size pre-check before queueing**: `f3(size)` is literally `size < freeSpaceRemaining`,
   evaluated while *rendering* each row (`"≈" + size` when it fits, otherwise
   `no_enough_space_with_size`) and again on tap — the row itself tells the truth before the
   user commits, and the tap opens a storage dialog (`gc7.b(...)`) instead of queueing tasks
   that will all fail.
3. **Dedup by `alias`** (`BatchDownloadUtil.j`): the same underlying stream often appears twice
   under different tags; only the first is kept. NOVA dedups by normalised URL — equivalent idea.
4. **Category rows**: `k(list, isAudio)` injects a synthetic `category_audio` / `category_video`
   row at index 0 so the list groups itself.
5. **A hard batch-size cap** (`I = 10 × unit`, `reached_the_limit` string) — they refuse
   oversized playlists outright rather than melting the queue.

**Adopt (ranked)**

1. **P1 — "One quality for the whole batch" selector.** NOVA's batch card reports progress but
   each queued item keeps its own format. A per-batch format choice + nearest-match fallback is
   the feature people actually expect from a playlist grab. Fits `DownloadBatch` (add a
   `selectedQuality` and a matcher mirroring `BatchDownloadUtil.a`).
2. **P2 — Free-space pre-check on batch enqueue.** NOVA already reads `StatFs` on Home. Before
   enqueuing N tasks, compare the summed known sizes against free space and warn honestly
   (exclude unknown sizes rather than assuming zero).
3. **P2 — Batch cap with an honest reason.** A visible "limit reached" beats an unbounded queue
   that starves the scheduler.

---

## 3 · Speed limiter (`dialog/AdjustSpeedLimit.java`)

A SeekBar over ten fixed presets: `128K, 512K, 1M, 2M, 5M, 10M, 20M, 50M, 100M, UNLIMITED`,
stored as **bits per second** (note: bits, not bytes — `128K` = 131072 bps). The dialog is a
single vertical SeekBar with a live label, persisted through their Config.

NOVA equivalent: a token-bucket / pacing wrapper around the OkHttp response stream. It belongs
next to `settings.concurrency` and applies per-task; the engine's `progress` callback is the
natural place to sleep when over budget.

**Adopt:** P2 — `Settings → Download speed limit` with the same preset ladder, applied inside
`HttpDownloadWorker`'s read loop. Honest copy required: the limit is app-wide, not per-task,
and Android may still throttle further.

---

## 4 · Recycle bin (`premium/reyclerbin/fragment/RecycleBinFragment.java`)

Deleted downloads are **not** deleted. The row moves to a recycle-bin fragment with:
- multi-select (`e3(boolean mode)` + `A3(int size)` count),
- per-item **Delete for good** and **Download again** (`button_delete_rocord`,
  `button_download_again`),
- restore back into the library.

NOVA's `repository.delete()` removes both the file and the Room row immediately — irreversible.

**Adopt:** P2 — a `trashedAt: Long?` on `DownloadTask` (no new table). `delete()` sets it and
moves the file into `filesDir/trash`; the Library filters trashed rows out; a Recycle Bin screen
lists them with Restore / Delete forever / Download again. Auto-purge after N days keeps it
bounded. This is genuinely user-protective and cheap — it reuses the Vault move mechanics.

---

## 5 · Subtitle + audio-track choice (`plugin/extension/chooseformat/`)

A single **Language** screen with two rows — **Subtitles (CC)** and **Audio track** — each
opening its own picker; each shows `Finding…` / `Unavailable` / `Off` states, and a
`reached_the_limit` guard for too many selected languages. Values are per-download settings.

NOVA today: the DASH worker picks *the best* audio track silently; subtitles aren't handled at
all.

**Adopt (ranked)**

1. **P1 — Audio-track selection for DASH/HLS.** The MPD parser already reads `AdaptationSet`
   metadata; exposing "Audio: English / Hindi / Original" when more than one audio set exists is
   a real win for multi-language content. Selecting the track = choosing which `Representation`
   `DashDownloadWorker` downloads.
2. **P2 — Subtitle download.** If a manifest carries a subtitle track (or the parser sees
   `.vtt`/`.srt`), offer it as a sidecar file saved next to the media. Clearly mark it as an
   extra file, not a media item.
3. **⛔ Avoid** the "Finding…" spinner state — NOVA shows formats only after the parser has them.

---

## 6 · Muxing pipeline (`taskManager/FfmpegTaskScheduler.java`, `M4a2Mp3Task.java`)

They ship FFmpeg and schedule merge/convert jobs on a serial queue with their own retry states.
`CombinTask` = merge video+audio; `M4a2Mp3Task` = the MP3 conversion tier.

NOVA: `PlatformAvMuxer` does stream-copy merge/remux via MediaExtractor/MediaMuxer — no FFmpeg,
no GPL, no 20 MB binary. **NOVA is ahead here** (smaller APK, no licence obligation), and
SnapTube's own `DOWNLOAD_CONVERT` failure code is evidence their conversion step breaks in
production.

**Verdict: no adopt.** The one takeaway is procedural: conversion is a *distinct failure
category* — which feeds §1's `FailureKind.CONVERT`.

---

## 7 · Social paste-with-guide (`home/social/SocialPasteDownloadFragment.java`)

When the clipboard holds a social link they don't just offer a grab — they open a small sheet
carrying the detected URL, a **"How to download"** button (`paste_to_download` /
`how_to_download_button_click`, launching `guide/social/SocialGuideFragment`), and the download
action. The guide exists because the common failure on those sites is *the user not knowing the
link must come from the post*, not the app being broken.

NOVA's clipboard banner offers the grab and nothing else; a failed resolve lands in the browser
with no explanation of why.

**Adopt:** P3 — when `LinkGrabResolver` returns `Outcome.Browser` for a **known social host**
(instagram/x/tiktok/facebook, all already in the site-parser allowlist), the banner can say one
honest line: *"This site hides its video until the page loads — open it and NOVA will detect it."*
No new screen, no guide flow, same `strings.xml` budget. Template: `ClipboardGrabBanner.kt`.

---

## 8 · What this round did NOT find (and that is the point)

No private APIs, no DRM circumvention, no signature forging — their extraction is
(yet another) page-scraping engine. Everything worth taking is **product shape**: state
modelling, batch ergonomics, and user-protective delete.

---

## Revised priority list (supersedes the matrix's shortlist)

| P | Item | Source | Estimated surface |
|---|---|---|---|
| **P1** | `FailureKind` categories + action routing | TaskInfo `FailReason` | `DownloadTask`, coordinator, row copy |
| **P1** | Batch: one quality for all, nearest-match per item | `BatchDownloadUtil.a` | `DownloadBatch`, batch card |
| **P1** | Audio-track selection for DASH/HLS | `LanguageChoiceFragment` | MPD parser, DASH worker, sheet |
| **P2** | Recycle bin (trash instead of delete) | `RecycleBinFragment` | Room v6 column, Library, new screen |
| **P2** | Speed limit presets (bits/s ladder) | `AdjustSpeedLimit` | SettingsDataStore, HTTP worker |
| **P2** | Free-space pre-check on batch enqueue | `f3(size)` guard | batch card |
| **P2** | Persist last speed for cold-start rows | `download_speed` column | Room v6, Downloads list |
| **P2** | Subtitle sidecar download | `SubtitleChoiceFragment` | DASH/HLS parser + library badge |
| **P3** | Honest social-host explainer in the grab banner | `SocialPasteDownloadFragment` | `ClipboardGrabBanner`, strings |
| **⛔** | Overlay window player, FFmpeg, ad attribution | — | refused |

## Legal / hygiene note

Source reading only; no SnapTube code, strings, drawables or resources were copied. The APK dump
lives outside the repo (`NovaTools/snaptube_decode`) and is not a build input. Every item above
is re-specified in NOVA terms with its own data model — the same clean-room discipline as the
earlier rounds.
