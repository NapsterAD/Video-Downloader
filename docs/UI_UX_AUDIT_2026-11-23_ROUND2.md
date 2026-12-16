# NOVA — UI/UX Consistency + Metadata Audit (Round 2, 2026-11-23)

Follow-up to [UI_UX_AUDIT_2026-11-23.md](UI_UX_AUDIT_2026-11-23.md).
Scope this round: typography + in-app text size, pill/centering consistency,
clean copy, multi-URL metadata (title/thumbnail/size), performance and
stability.

Device: Realme RMX3370 (1080 × 2400), Android 13, light + dark, and system
font scale 1.0 / 2.0 plus the new in-app text-size stops 90–130%.

---

## 1. Typography and font-size customization

**Bundled Google Sans** was already app-wide (`Type.kt`); every Material text
style and the Neo-Luxe editorial styles use `NovaFontFamily`. No hardcoded
`FontFamily` remains except the monospace log viewer (intentional).

**New: in-app text size** (`Settings → Appearance → Text size`):
- 4 discrete stops: 90% / 100% / 115% / 130% (`SettingsDataStore.FONT_SCALE_STEPS`).
- Persisted in DataStore (`app_font_scale`), clamped to `0.9–1.3`.
- Applied in `MainActivity` as **a multiplier on the system font scale**
  (`LocalDensity.fontScale × settings.fontScale`), so accessibility settings
  are never reduced.
- A slider (local drag state, one write on release) with the real percentage.
- One line at every scale; the theme picker switches from four columns to a
  **2×2 grid above 125%** so `AMOLED` never breaks as `AMOLE / D`.
- Persistence verified across a cold restart (set 130% → force-stop → relaunch
  → still 130%, slider at the right stop).

The `AMOLED` theme label was shortened from "Pure black (AMOLED)" so all four
labels stay on one line with no ragged baseline.

## 2. Pills, centering, spacing

- `CountTab`: removed the weighted label so label + count are genuinely
  centered as a group; at >150% font the filter control stacks full-width
  (whole words, no `Activ/e`).
- `SectionHeader`: the text action drops below the title above 150% font.
- Turbocaptions shortened to `SPEED` / `ETA` (no mid-word breaks).
- Idle Downloads no longer lies: `Turbo engine ready` + `IDLE` badge instead
  of `ACTIVE / BOOSTED` at 0 B/s, and `Pause all` disappears when nothing runs.
- Every pill audited for centering: `NovaActionPill`, `NovaChip`, `NovaStatusPill`,
  `NovaGhostButton`, `SniffButton`, `VaultPapayaCta`, `HomeMetricPill`,
  `LibraryFilterChip`, theme cards, sheet CTAs — content is centered inside
  the pill; Button/TextButton default to centered M3 content.

## 3. Clean copy (no extra text)

Removed chrome that repeated the page name or said nothing:
- Home: removed the `NOVA DOWNLOADER` eyebrow (headline only + saver pill).
- Downloads: removed the "Manage your transfers" subtitle.
- Library: removed "Your media, available offline".
- Settings: removed "Make NOVA work your way".
- Vault: removed the page subtitle (the lock card already explains it).
- Player metadata: `Video · 5.3 MB` (dropped the repeated background-audio
  claim).
- Download sheet: "Queue selected" only appears for 2+ selections.

## 4. Multi-URL metadata test matrix

All tests through the in-app browser + Sniff/extraction pipeline on device.

| URL | Title | Thumbnail | Size | Verdict |
|---|---|---|---|---|
| `test-videos.co.uk/.../Big_Buck_Bunny_720_10s_1MB.mp4` | filename derived ("Big Buck Bunny 720 10s 1MB") | placeholder (no poster for a file) | **946.5 KB** exact | ✅ after filename fix |
| `soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3` | **"SoundHelix Song 1"** | music-note placeholder | **8.5 MB** exact | ✅ after redirect-safe filename fix |
| `hls-js.netlify.app/demo/` (HLS) | page title "hls.js demo" + DOM metadata chain | page poster | 5 HLS variants, **~378.2 MB / ~211.8 MB** estimates | ✅ |
| `youtube.com/watch?v=aqz-KE-bpKQ` | "Big Buck Bunny 60fps 4K - Official ..." | **real YouTube poster** | 9 formats: 1080p **245.7 MB**, 720p **143.6 MB**, audio **3.7 MB** | ✅ |
| `vimeo.com/76979871` | "The New Vimeo Player (You Know, For Videos)" | **real Vimeo poster** | HLS variants + progressive; 18 formats | ⚠️ HLS rows blocked by Vimeo (DRM/auth); UI no longer offers junk |
| `dailymotion.com/video/x2hwqn9` | — | — | — | ⚠️ site forces a login wall before playback; not an app defect |

### Bugs found and fixed by the matrix

1. **Direct-file title used the page URL** instead of the file name. Fixed in
   `BrowserViewModel.addSniffedMedia` with `MediaNames.prettyName` for
   non-manifest formats, plus `looksLikeUrlLabel()` so a www→apex redirect
   cannot disable the upgrade.
2. **842 B / 929 B "Original MP4" rows** on Vimeo — error-body byte counts
   from a `Range` probe. `MediaSizeEstimator.estimateDirect` now rejects
   non-media content types (`text/*`, JSON, HTML, XML) and sub-4 KB totals,
   and the sheet hides formats whose size is physically impossible for the
   known duration (< 2 KB/s).
3. **Selection/CTA desync after HLS expansion**: the master URL disappeared
   from the list, so "1 selected" vs 0 checked vs a hidden CTA. The sheet now
   prunes stale URLs, keeps the visible chosen row selected, follows the
   selection for the CTA, and sorts downloadable streams first.
4. **HLS labelled "MP4" in the CTA** — display label is now `HLS` / `DASH`
   while the filename container stays MP4 (merged output).
5. **Downloadable-looking junk led the list**: blocked streams are sorted
   below working ones, and the `Best` badge marks the chosen stream, not
   row 0.

## 5. Browser chrome + Sources (same-day follow-up)

- **One tab affordance.** The address bar no longer carries a second tab icon;
  the bottom toolbar's tab button (with the count badge) is the only switcher.
  The address bar now shows just the overflow menu.
- **Browser settings is browser-only.** The "Advanced → Open app settings" card
  was removed, along with the screen subtitle. App-wide preferences live in the
  Settings tab and are no longer duplicated in the browser.
- **Sources hub (new feature).** The browser now exposes the real
  extractor-backed sites:
  - a `Sources` chip row on the new-tab page (YouTube, Vimeo, Dailymotion,
    Twitch, Facebook, Instagram) with **See all**;
  - a full `Sources` bottom sheet grouped Video / Social / Audio with
    YouTube, Vimeo, Dailymotion, Twitch, Facebook, Instagram, TikTok, X,
    Reddit, SoundCloud;
  - a `Sources` entry in the browser overflow menu.
  Tapping a source opens that site in the browser, where the existing sniffer
  picks up media — no backend, no fake sources.
- The disabled grey download FAB is hidden on the new-tab page (nothing to
  detect there) so it no longer covers the Sources chips.

## 6. Download sheet revamp (final) + Home Sites alignment

**Home → Sites** was misaligned because `Dailymotion` wrapped to a second
line while its row-mates stayed at one. Fixed by:
- adaptive columns: **4 → 3 → 2** as the font scale grows (a 4-up grid cannot
  hold an 11-character label at 200% without breaking the word);
- a 9sp one-line label in grid tiles (bookmark tiles keep two lines);
- every tile is now the same height with a whole, centered label.

**Download sheet** was rebuilt as a picker, not a dashboard:
- **Hero**: poster + real video title (two lines). No duration/formats/host
  meta line.
- **Audio** section, then **Video** section, each a horizontal `LazyRow` of
  small tiles. Tile = format on top (`Classic MP3`, `1080p MP4`,
  `Adaptive HLS`), size underneath (`8.5 MB`, `~378.2 MB`, `—`).
- Selected tile: papaya border + wash + check. Blocked (DRM/live) tile:
  dimmed with a lock and not clickable.
- **One CTA**: `Download 1080p MP4 · 245.7 MB`.
- Removed: "Download video as" heading, Select all / Invert, selection count
  and total, Queue selected / batch CTA, More formats expansion, per-row
  preview buttons, and every tier hint line. Long-press a tile still opens
  the play-before-download preview (feature preserved, no icon).
- Dead strings from the old sheet were deleted from `strings.xml`; the
  single-format hint, descriptors, and format/bitrate helpers went with them.

## 7. Performance and stability

- `RemoteThumbnailLoader`: LruCache changed from 24 entries to a **16 MB
  byte budget** (`sizeOf` = w×h×4), so 24 large posters can no longer pin
  tens of MB.
- `VideoThumbnailLoader` (Library/Home frames): 40 entries → **12 MB byte
  budget**.
- Library filter counts: computed once per item list (`remember(allItems)`),
  not on every recomposition/search keystroke.
- Sheet tier lists remembered per format list.
- Player already had guarded bind (`runCatching { future.get() }`), a bind
  timeout, and `onPlayerError` → error state (verified, no change needed).
- Home `StatFs` already runs in `LaunchedEffect`, not composition.
- Rotation stress (portrait → landscape → portrait) on Downloads: no NOVA
  crash/ANR in logcat (the only logcat FATALs were from unrelated
  dual-account apps).
- Full unit suite green, including new tests for direct-media titles,
  og:title priority, stale-selection pruning, junk-size hiding, and the
  estimator's HTML-error rejection.

## 8. Notification deep study + redesign

**Sources studied**
- Android official notification guidance: channel-first importance, one-tap
  content intent, ≤3 actions that never duplicate the tap, BigTextStyle,
  `setOnlyAlertOnce` for progress updates, `setProgress`, POST_NOTIFICATIONS
  on Android 13+, and foreground-service notification requirements.
- SnapTube Premium on the same device (live download notification captured):
  a single terse row with `Download completed` + video title + poster thumbnail,
  no app-name subtitle, system-themed background, expand chevron.
- Live NOVA audit: `dumpsys notification` showed
  `AppSettings: com.nova.downloader importance=NONE` — the permission was
  denied, so **no notification could ever appear** regardless of code. The
  settings screen already exposes the permission row; this is now also
  previewable.

**Gaps found**
1. No dedicated failure notification. `failedNotifications` only filtered the
   failed task out of the ongoing progress row.
2. System `android.R.drawable` action icons (dated, inconsistent).
3. App-name subtext duplicated the notification header.
4. No `FOREGROUND_SERVICE_IMMEDIATE`, so Android 12+ could withhold the
   progress row for ~10 s after the service starts.
5. Tapping any NOVA row opened the app home, never Downloads.
6. Dark-brown `#541400` ink on orange — the same “black inside orange” problem
   reported for buttons.
7. No visual way to inspect the rows without starting a download.

**Redesign shipped**
- Progress row: video title as the title, honest `45% · 12.3 MB of 27.1 MB`
  text, real progress bar, `Pause/Resume/Retry` + `Cancel` + `Open` (custom
  monochrome vectors), no subtext, `setOnlyAlertOnce`, private visibility,
  deep-papaya `#C2410C` color, immediate FGS behavior.
- Completion row: `Download complete` title, real file name as text, size in
  the expanded line, Open + Share; auto-cancel; timestamp.
- New failure row on its own channel: `Download failed`, file name, the real
  error in the expanded line, one-tap Retry, Open; respects Quiet mode.
- Three channels (`nova_downloads`, `_done`, `_failed`), localized names and
  descriptions; finished/failed rows share a group key.
- Notification taps deep-link to Downloads, including when the activity is
  reused (`onNewIntent` → shared pending route → NavHost).
- Settings → Notifications gains a **Preview** card: `Progress` / `Done` /
  `Failed` post one real sample row for 60 seconds (disabled until the
  permission is granted).
- Completion clears that task's stale failure row; recovering tasks cancel
  their failure row.
- All three channels are now created in `NovaApplication.onCreate()`. They used
  to be created only when the download service started, so the failed channel
  did not exist on a fresh install and the `Failed` preview (or a failure
  before any download) had no channel to post into.

### Verified rendering on device (previews)

| Failed | Done | Progress |
|---|---|---|
| ![Failed row](screenshots/notification_failed.png) | ![Done row](screenshots/notification_done.png) | ![Progress row](screenshots/notification_progress.png) |

- The failure and completion rows land in the normal section. The progress row
  is `IMPORTANCE_LOW` by design, so Android files it under **Silent** — that is
  correct behaviour, not a missing notification.
- Progress row expanded on device: `Big Buck Bunny`, real progress bar,
  `45% · 105.4 MB of 234.3 MB`, `Pause / Cancel / Open`, deep-papaya accent
  `#C2410C`, no app-name subtext.
- Completion row: `Download complete`, file name, `234.3 MB · saved on this
  device`, `Open`. The `Share` action is added only when a real finished file
  URI exists, so the preview (no file) correctly shows one action.
- Failure row: `Download failed`, `Big Buck Bunny`, `Connection lost`,
  `Retry / Open`.

## 9. Adaptive scaling + orange-action pass

**Adaptive (device-verified at 200%)**
- Home: Sites grid 4 → 3 → 2 columns; Quick actions 2×2 above 150% with
  two-line labels; “Resume last” shortened to “Resume”.
- Library: vault card stacks its Unlock button below the copy; the media row
  moves size/date under the title; the section header drops the sort control
  to its own line.
- Downloads: filter tabs already stack; queued/active transfer cards hide the
  format tag, allow three title lines, and stack the percent/status lines.
- Download sheet: format tiles widen up to 1.6×; the CTA wraps to two lines at
  large text instead of `Download Classic M…`.
- Settings: theme picker 2×2 above 125%; text-size slider unchanged; switch
  rows grow with two-line subtitles.
- Notification settings: permission and preview rows wrap; Preview chips flow.
- Player: queue metadata stacks above the `READY TO PLAY` pill; Share/Rename/
  Delete become full-width stacked pills; speed chips flow to a second row.

Device captures at system font scale 2.0:

| Library + vault | Browser new tab | Download sheet |
|---|---|---|
| ![Library at 200%](screenshots/library_200.png) | ![Browser new tab at 200%](screenshots/browser_200_newtab.png) | ![Sheet at 200%](screenshots/download_sheet_200.png) |

| Player top | Player queue + actions |
|---|---|
| ![Player at 200%](screenshots/player_200.png) | ![Player queue at 200%](screenshots/player_200_queue.png) |

**Orange fill / black-content fix**
- New tokens: `NovaPapayaFill #C2410C` (action fill) and
  `NovaPapayaInk = White`; the bright `#FF5A1F` remains the accent for icons,
  dots and borders only. White on the deep fill clears WCAG AA (≈5.2:1).
- Migrated: Sniff CTA, portal button, sheet CTA, Downloads chips + count pill
  (white pill / orange numeral), play/resume/cancel beacons, Library chips +
  Unlock, Player speed/control/CTA + play circle, Vault Unlock, Background
  setup CTA, browser tab badge, browser radio, Settings switch tracks/thumbs
  and text-size slider, browser FAB.
- Switches now use white thumbs on a deep-orange track (no black knob).
- The Material theme `primary/onPrimary` now uses deep orange + white, so
  every Material control follows the same rule.

## 10. Remaining known issues (not regressions)

1. **Vimeo HLS**: Vimeo's current HLS output is blocked by the manifest
   preflight (DRM/auth). The sheet now says so honestly instead of offering a
   842 B file; adding Vimeo session-cookie replay is a separate extractor
   task.
2. **Dailymotion**: the mobile site requires login before serving video.
   The parser path can still work when the share/Sniff pipeline is used with
   a public video.
3. **Bottom nav is icon-only at 100% font** — resolved 24 Nov 2026. All five
   destinations now show a visible label. At 200% text the labels keep one
   complete line with a compact apparent size while TalkBack retains full names.
4. **Home idle card** still consumes ~240px; the Downloads hero is now
   honest but still large when idle.
5. Poster-less direct files use the branded placeholder (no frame extraction
   by design — no extra download).

## 11. Current-tree amendment (24 Nov 2026)

- Browser page content and the download FAB now reserve the 57dp bottom
  toolbar. Shortcut cards and Sources no longer continue underneath the toolbar
  in landscape or portrait.
- The current screenshots are
  `browser_toolbar_clearance_current.png`, `nav_labels_current.png` and
  `nav_labels_200_current.png`. The first two show the five labelled
  destinations at normal text. The last shows whole labels at 200%.
- Multi-video waiting state uses a gray play glyph and the accessible label
  `Play the video you want to grab`; camera remains reserved for MSE-only
  recording, and orange download remains reserved for a verified candidate.
- The Browser media FAB is drag-repositionable. Release snaps it to the nearest
  edge, stores the vertical fraction in DataStore, and restores it across a
  cold relaunch. See `browser_fab_dragged_current.png`.
- Play-first metadata keeps the selected video's title, duration, poster and
  response total. Unknown sizes now read `Size unavailable` instead of a bare
  dash.
