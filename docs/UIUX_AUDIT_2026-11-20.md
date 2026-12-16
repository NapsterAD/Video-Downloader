# NOVA — UI/UX + Engine Audit (2026-11-20)

Audited the app **as built and running**: fresh debug install on the emulator
(`Medium_Phone_API_37.0`), every screen driven via UI automation, structure
captured from accessibility dumps (text, bounds, touch targets) and visuals
analysed from pixel-grid layout maps of live screenshots. A parallel
code-level pass covered all Compose screens and the design system. Findings
below are evidence-backed, each with its source.

## Headline results

1. **The engine's biggest UX gap was routing**: every link — pasted, copied,
   or shared from another app — had to load in the WebView before anything
   could download. Fixed today with the **link-grab pipeline** (below); the
   browser is now the *fallback*, not the requirement.
2. Design-system health is genuinely good — token layer used consistently,
   empty states covered, no hardcoded `Color.White/Black` screens. The real
   defects were **flow-level**: a dead Share button, a filter with no way
   back, forced-theme colors that ignored the in-app theme, and a settings
   row that promised more than the engine delivers.
3. Touch targets are the widest systematic gap after today's fixes: chips
   (40dp), find-bar buttons (40dp), tab-close (28dp) and several text-only
   actions still sit below 48dp — backlog below.

## Emulator walkthrough findings

| # | Finding | Evidence | Severity |
|---|---|---|---|
| W1 | Home idle screen is ~40% empty (content ends y≈1145; dead band y≈1200–2072 of 2400px) | pixel-grid map of Home screenshot | P2 |
| W2 | Concurrency setting displayed "3 simultaneous downloads" while `DownloadCoordinator.MAX_CONCURRENT = 2` silently caps it — a settings lie | Settings dump + `SettingsDataStore.coerceIn(1,3)` vs `DownloadCoordinator.kt:49-51` | **P1 → fixed** |
| W3 | Library shows a completed **0 B** "HLS fixture" row from an old QA run — zero-byte completed items render like real media | Library dump (row "HLS · 0 B · Yesterday") | P2 (data honesty) |
| W4 | Browser toolbar + global bottom bar stack ≈ 340px of chrome at the bottom | Browser dump (toolbar y≈2003, nav y≈2148) | P3 (deliberate, noted) |
| W5 | All primary touch targets on Home/Downloads ≥48dp ✓; one sub-48dp clickable is a peeking rail card (acceptable) | clickable bounds dump | pass |

Strings cross-verified on-device: the "Browse any site — NOVA…" hint renders
its em-dash correctly (earlier suspicion was a console-encoding artefact).

## The link-grab pipeline (engine, new today)

`LinkGrabResolver` (`engine/extraction/LinkGrabResolver.kt`) turns any raw
text into one of three outcomes — no WebView involved:

| Input | Route | Outcome |
|---|---|---|
| Direct media URL (`.mp4`, `.m4a`, …) | one-byte prove via `CandidateProber` (the sheet's existing probe) | **Immediate download** — verified size on the CTA-equivalent; junk answers (login wall) fall back to the browser |
| HLS/DASH manifest (`.m3u8`, `.mpd`) | enqueue directly; workers parse at transfer time | **Immediate download**, no probe |
| Supported page URL (YouTube, SoundCloud, …) | `ExtractorRegistry.extractAsync` → NewPipe, no page loaded | **Formats sheet** with real titled tiers |
| Anything else | — | **Browser fallback** (sniffers take over there) |

Entry points wired: Home address bar (`onGrabLink`), clipboard banner (CTA is
now **Download**, not Open), `ACTION_SEND`/`ACTION_VIEW` share-in
(`MainActivity.routeIncomingLink`). Feedback is the new `LinkGrabBanner`
("Grabbing link…" → "Download started · View"), design-system consistent
with the clipboard banner. The options sheet moved from the Browser
destination to the navigation level so a grab from any surface shows the
same sheet.

Tests: `LinkGrabResolverTest` (8 routing cases), `NovaSharedViewModelGrabTest`
(7 hand-off cases incl. re-entry guard and audio→MP3).

## P1 fixes applied today

| Fix | File(s) |
|---|---|
| Dead browser Share button → shares the page via system chooser | `BrowserScreen.kt` (toolbar call site) |
| Downloads filters: added **All** (escape hatch) + **Failed** (was unreachable) chips | `DownloadsScreen.kt` |
| Forced Light/Dark now drives `novaAmber()`/`novaThumbContainer()` via `LocalNovaDarkTheme` instead of the system flag | `Theme.kt`, `Color.kt` |
| Details screen no longer calls CANCELED "Failed" / RETRY_WAIT "Queued" — delegates to the shared `NovaStatusLabel`/`NovaStatusColor`; progress bar unified to `NovaProgressBar` (was an 8dp off-system clone) | `DownloadDetailsScreen.kt` |
| Concurrency setting capped to the engine's real max (2) | `SettingsDataStore.kt` |
| Hardcoded-English clear-data dialog → proper string resources | `SettingsScreen.kt`, `strings.xml` |
| Unlabeled tab counter and bookmarks back arrow → labeled | `BrowserScreen.kt` |
| Browser Home button no longer spawns a new empty tab per tap | `BrowserScreen.kt` |

## Backlog (prioritised, not yet done)

**P2 — next batch**
1. Sub-48dp touch targets: `NovaChip` minHeight 40dp; find-bar prev/next 40dp;
   tab-close 28dp; text-only actions in TabSwitcher (`BrowserScreen.kt:719-874`).
2. Library search/filter miss shows the generic "Your library is empty"
   instead of a no-match state (`LibraryScreen.kt:189`).
3. Library/Details destructive actions without confirmation dialogs
   (`LibraryScreen.kt:320`, `DownloadDetailsScreen.kt:207`).
4. `NovaAlert` has no dark-variant; status-pill 12% alpha background is near
   invisible on dark surfaces (`Color.kt:48`, `NovaComponents.kt:272`).
5. System back doesn't walk WebView history (`BrowserScreen.kt:191`); the
   BackHandler covers overlays only.
6. WebView `canGoBack`/`canGoForward` read non-snapshot state during
   composition (`BrowserScreen.kt:481`).
7. Zero-byte completed files should not list as media (engine-side guard or
   Library filtering) — see walkthrough W3.
8. Find-in-page from the NTP swallows one back press invisibly
   (`BrowserScreen.kt:311` + BackHandler).
9. Completed download's details screen is a dead end — add Play/Open.

**P3 — polish queue**
10. RETRY offered for completed/canceled tasks in the Downloads overflow
    (`DownloadsScreen.kt:392`).
11. `RoundedCornerShape(50)` percent-overload accident; BOM in
    `DownloadsScreen.kt`; ~18 dead string resources; unused imports.
12. Hardcoded "·" joins vs `download_meta_join`; hardcoded percent/minute
    formats (i18n).
13. NTP hero typography off-system (`displaySmall` vs `NovaScreenTitle`).
14. `NovaGhostButton` unclipped ripple; heading semantics inconsistent.
15. Error banners auto-dismiss after 4s like successes (`LibraryScreen.kt:330`).

## Verification

- Full unit suite green on Temurin 21 (`:app:testDebugUnitTest`):
  **259 tests, 0 failures** — including `LinkGrabResolverTest` (routing incl.
  honest rejection) and `NovaSharedViewModelGrabTest` (hand-off, banner
  states, re-entry guard).
- On-device walkthrough of the paste → download flow (VIEW intents):
  - direct MP4: dead GCS link → **"Link unavailable (HTTP 403)"** receipt,
    no doomed queue row; live HLS `.m3u8` → **502,204,400 bytes COMPLETED**,
    remuxed MP4 (DB-verified);
  - YouTube watch URL → options sheet directly (240p/144p merged, audio
    48 kbps), no page load;
  - Vimeo page → browser fallback → play → "Video detected" + FAB
    (`videocdn` sniffed).
- Downloads after the fixes: default **All** filter, `X36xhzz` completed
  (Adaptive MP4 · 478.9 MB) listed, failed task under Failed (no longer
  counted as Active).
- Note for future sessions: Android Studio's current JBR is **Java 25**, which
  this project's Kotlin toolchain cannot parse (`JavaVersion.parse` fails).
  Use `C:/Users/AD/NovaTools/jdk-21` for Gradle.

## Download sheet redesign (user-reported: "no thumbnail, too much text")

The options sheet now leads with the media, not boilerplate:

- **Poster hero** — the real page thumbnail (platform-only remote loader:
  one bounded OkHttp fetch → sampled BitmapFactory decode → 24-entry
  LruCache; instant tinted placeholder while loading / on failure), a
  duration badge, the real media title (extractor title precedence fixed:
  "Me at the zoo", never a raw URL), and one quiet meta line
  (`0:19 · 4 formats · www.youtube.com`).
- **Organized stream rows** — quality badge tile (`240p`, `M4A`), one short
  role label (`Video + audio`, `HLS stream`, `DASH manifest`, audio tier
  keeps its bitrate label), size right-aligned, quiet Preview action.
  The duplicated metadata line ("MP4 · 240p · MP4 · merged…") is gone.
- **Removed the FORMAT/QUALITY chip pair** — they were decoration that could
  disagree with the picked stream (an MP3 chip on an MP4 stream would have
  saved mp4 bytes with a `.mp3` name). `startDownload` now derives the
  container from the stream's mime and records the stream's own quality.
- Single-stream sheet = hero + one size CTA (no list, no batch); multi-stream
  keeps the select-all/invert batch toolbar and per-row preview.

Verified live: xmishti grab → hero with real og:image (pixel-verified photo,
not placeholder) + title + `1 format · www.xmishti.com` + `Download · 21.5 MB`;
YouTube grab → "Me at the zoo", duration badge, `VIDEO · 3` rows
(240p/144p/240p `Video + audio`, sizes right-aligned), `AUDIO · 1`
(`M4A` badge, `Audio · 48 kbps · M4A`), batch + primary CTA.

## Engine bugs found live and fixed in this round

1. `DownloadCoordinator.start()` rewrote **actively running** transfers to
   `QUEUED` every time the Downloads tab opened — the row lied while the
   worker kept draining (a 502 MB HLS file was "Queued" in the DB during a
   live download). Now only tasks not running in this process are requeued.
2. Duplicate enqueue returned the existing task **without** calling
   `schedule()` — a stale QUEUED task could never be picked up by re-grabbing.
3. `FAILED` counted inside the "Active" bucket (hero + filter).
4. Downloads defaulted to the ACTIVE filter, hiding QUEUED tasks.
5. Definitive probe rejections (401/403/404/410) enqueued doomed tasks —
   now an honest "Link unavailable (HTTP n)" receipt
   (`CandidateProber.ProbeResult.Rejected`).
