# NOVA — UI/UX Design Audit (2026-11-23)

**Reviewer lens:** senior product designer + Android UI engineer (10 years),
not a code-only pass.
**Device:** Realme RMX3370, 1080 × 2400 @ ~2.75x, Android 13, English.
**Build:** working tree of 2026-11-23 (post "round 2" sniffer work), installed
as `app-debug.apk` and walked screen by screen.
**Reference:** Snaptube Premium (same device) — video detail, format sheet,
bottom navigation.
**Themes checked:** Light (primary walkthrough) and Dark (Settings, Vault,
Player). AMOLED preview inspected in Settings.

Scope: every screen reachable from the five tabs, plus overlays
(tab switcher/history/bookmarks, shortcut editor, download sheet, dialogs)
and the sub-screens (details, player, browser settings, notification
settings, background setup, vault).

Severity: **P0** broken · **P1** significant · **P2** polish.

---

## 1. Executive summary

NOVA already reads as a focused, premium downloader: warm bone canvas,
papaya accent, editorial titles, ghost-border cards, honest progress data.
The visual language is more coherent than Snaptube's, which is ad-heavy and
utilitarian. The remaining gaps are **space economy** and **state truthfulness**
rather than style.

| Area | Before | After this pass |
|---|---|---|
| Browser chrome | 2-line page title + 2-line hero above shortcuts | Address bar is the header; shortcuts start at the top |
| Downloads filter | "Complete / d" wrapped to 2 lines | Single-line segmented control; 2 lines only at ≥115% font |
| Media found | Gray FAB only (stale build) | Gray → papaya crossfade + two-bounce hop + scale pop |
| HLS title | Raw URL / page title | Page title + `og:title` / `<video title>` / `h1` fallback chain |
| Download sheet | "Selected size · ~378.2…" clipped | Full-width selection summary on its own row |
| Player speed | 5th chip clipped off-screen | Label row + wrapping chips (all 5 visible) |
| Vault | "VAULT LOCKED / Vault locked" duplicate | Eyebrow now carries "Encrypted · AES-256" |

Overall: **7.8 → 8.4 / 10** for visual craft; **7.0 → 7.8 / 10** for
interaction economy. The biggest remaining upside is the bottom navigation
(icon-only at normal font) and idle-state honesty on Home/Downloads.

---

## 2. Fixes shipped in this pass

### 2.1 Browser: no title, more browsing space — P1
- Removed the `Browser / Browse and download supported videos` header that
  consumed ~90dp above the address bar (`BrowserScreen.kt`, route content).
- Removed the two-line "Browse any site — NOVA will detect downloadable
  media." hero from the new-tab page. The copy now lives inside the
  empty-shortcuts card, where it is onboarding rather than chrome.
- Result on device: the address field is the first element; Shortcuts begins
  ~56dp higher. First screenful now shows the full shortcuts grid.

### 2.2 Downloads filter wraps to two lines — P0 (visual)
`CountTab` hard-coded `maxLines = 2` with `weight(1f)` and 8dp side padding,
so `Completed` rendered as `Complete` / `d` on a 1080px phone.
`DownloadsScreen.kt:524` now:
- single line + no soft wrap at normal font scale, two lines only when
  `fontScale > 1.15`;
- 4dp chip padding, 2dp gap, 5dp count-pill padding;
- count pill keeps `tnum` and one line.

### 2.3 FAB: gray → papaya + jump — P1
`BrowserScreen.kt:827` (existing intent, now completed):
- color `#D4D7DA` → `#FF5A1F` with a 220ms crossfade;
- two-bounce vertical hop (−18dp / −8dp) fused with a 0.86 → 1.08 → 1.0
  scale pop, 470ms total;
- shadow 2dp → 12dp, icon ink flips to the AA-safe on-papaya ink.
Verified on device: gray on the new-tab page, papaya on an HLS page.

### 2.4 HLS title missing — P1
Two independent causes fixed:
1. **URL drift.** `setPageTitle` demanded strict URL equality with the tab,
   while WebView reports the committed URL (redirects, trailing slash,
   fragment). Title callbacks for HLS pages were silently dropped.
   Attribution is now per tab and `samePage()` normalizes trailing slash,
   fragment and case.
2. **No names in manifests.** An HLS manifest carries no title. A new
   `__novaMediaTitle()` DOM read (og:title → twitter:title → `video[title]`
   → `video[aria-label]` → `h1` → `document.title`) feeds
   `BrowserViewModel.setMediaTitle`, which upgrades a URL/page-title label
   but never overwrites an extractor-provided name.
Verified on the hls.js demo: sheet header shows `hls.js demo` instead of
`hls-js.netlify.app/demo/`.

### 2.5 Download sheet selection summary clipped — P1
`Select all / Invert / 1 selected / Selected size · ~378.2…` shared one row;
the total always lost. Summary moved to its own full-width block
(`DownloadOptionsSheet.kt:286`). The batch CTA is now tonal clay instead of
obsidian, so the papaya "Download …" button is the single primary action.

### 2.6 Player speed row clipped — P1
`PLAYBACK_SPEED` label and five chips shared one row; the `2×` chip was cut.
Label now sits on its own line and the chips use `FlowRow`
(`PlayerScreen.kt:713`), so all five fit at 100% and wrap at 200%.

### 2.7 Player metadata line — P2
`Video · 5.3 MB · Audio keeps playing when you leave` collapsed to
`…` and repeated the "Listen in background" control below it. Now
`Video · 5.3 MB`.

### 2.8 Library vault card subtitle — P2
`0 hidden files · AES-256 p…` now wraps to two lines instead of ellipsizing
(`LibraryScreen.kt:500`).

### 2.9 Vault lock card duplication — P2
`VAULT LOCKED` + `Vault locked` + page title `Vault` said the same thing three
times. Eyebrow now reads `ENCRYPTED · AES-256`.

---

## 3. Page-by-page audit

### 3.1 Home — 7.5 / 10
**Works:** strong editorial hierarchy, one obvious action (Sniff), honest
active-download card, trending chips, dark-mode warm canvas.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| H-1 | P1 | Idle "Nothing downloading right now" card occupies ~240px of the first screen — the most valuable real estate shows an absence. | Collapse it to a one-line row (`No active transfers · Paste a link`) or merge it into the headline area; keep the big card for an actual task. |
| H-2 | P2 | `NOVA DOWNLOADER` eyebrow + `Discover & Grab` + `7 DAY SAVER` compete; the saver pill is unexplained. | Add a tap target / tooltip explaining the 7-day retention, or rename to `AUTO-CLEAN 7D`. |
| H-3 | P2 | Suggested-portal cards use a flat gray play rectangle when no poster exists; it reads as a broken image. | Use a branded poster fallback (gradient + icon) like Snaptube's artwork tiles. |
| H-4 | P2 | URL/query are duplicated into three surfaces (paste well, Sniff, trending). | Consider a single "paste → preview" flow; keep trending separate. |

### 3.2 Browser — 8.0 / 10 (after fix)
**Works:** address bar as the only header, real WebView, compact chrome,
contextual FAB, one media affordance, load line does not shift layout.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| B-1 | ✅ fixed | Page title + 2-line hero consumed browsing height. | Removed. |
| B-2 | P1 | Bottom toolbar is six icon-only actions (back, forward, reload, home, tabs, share) with 36–40dp glyphs; disabled back/forward are barely distinguishable from enabled on bone. | Raise contrast of disabled state; consider merging reload into the address bar and keeping 4 actions. |
| B-3 | P1 | A single tab badge floats on the tab icon and is the only count in the UI; TalkBack announces the icon but not "1 tab". | Add `stateDescription`/`contentDescription` with the count. |
| B-4 | P2 | No reading-mode / desktop toggle in the visible chrome (buried in ⋮). Fine for v1, but Snaptube surfaces "download page video" earlier. | Keep ⋮; add a hint chip on first detection. |
| B-5 | P2 | FAB sits 12dp above the web content and can overlap player controls at the bottom-right. | Auto-hide on scroll-down, reveal on scroll-up (standard player pattern). |

### 3.3 Downloads — 7.5 / 10
**Works:** honest "TURBO ENGINE ACTIVE" card with real concurrency, real
aggregate speed, disk truth, clear buckets, progress tracks.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| D-1 | ✅ fixed | `Completed` filter wrapped to `Complete` / `d`. | Single line. |
| D-2 | P1 | Idle screen still shouts **TURBO ENGINE ACTIVE · BOOSTED · 0 B/s** while nothing runs. This is a truthfulness problem, not just polish. | When `runningTasks.isEmpty()`, render an idle variant: "Engine ready · 2 parallel slots", neutral badge, no BOOSTED claim. |
| D-3 | P1 | Two stacked CTAs in the sheet (see 3.4) is mirrored by "Pause all" shown when 0 active. | Hide Pause all when nothing is running. |
| D-4 | P2 | Disk card is cut by the floating nav; only the top is visible on first load. It is below the fold but looks clipped. | Already scrollable; add bottom content padding (exists) and consider moving disk to a settings row. |
| D-5 | P2 | Page header `Downloads + Manage your transfers` is 2 lines of chrome above a filter row that already says what the page is. | Optional: collapse subtitle when a filter is selected, or drop it entirely (matches the Browser decision). |

### 3.4 Download options sheet — 7.5 / 10 (after fix)
**Works:** SnapTube-style media strip, quality tiers, per-row size, estimate
honesty, section grouping, selection summary, two CTAs for batch vs single.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| S-1 | ✅ fixed | Selected-size line clipped. | Full-width summary. |
| S-2 | P1 | `Queue selected · 1` (now tonal) and `Download 1080p MP4` still both appear with one selected. | Show batch CTA only when ≥2 streams are selected; with one, the papaya CTA is the action. |
| S-3 | P1 | No poster image on generic HLS pages — the strip shows a play placeholder. Snaptube shows the video's artwork. | Add a metadata pass for `og:image` / `poster`; until then, derive a color field from the page host. |
| S-4 | P2 | `More formats` is a bare text row without the `All >` affordance Snaptube uses. | Add a trailing chevron and a count. |
| S-5 | P2 | `Best` and `1080p` chips stack to two rows on every row, making rows ~84dp tall. | Merge into one chip (`Best · 1080p`) when space allows. |

### 3.5 Library — 8.0 / 10
**Works:** search, chips with real counts, sort, ready status, encrypted-files
card, storage truth, list rhythm.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| L-1 | ✅ fixed | Vault subtitle truncated. | 2 lines. |
| L-2 | P1 | Duplicate downloads are indistinguishable (two identical "Big buck bunny" rows, same size/date). | Show source host or download time; or de-dupe on title+size with a "2 copies" badge. |
| L-3 | P2 | `Downloaded Media` section title + `just now` + `Recent` control come after the vault card; the eye lands on the black vault card first. | Consider a compact "recent" hero row above the vault card. |
| L-4 | P2 | Filter chip labels use sentence case but count pills use `tnum`; at 200% the row wraps to two lines (acceptable) but the black vault card does not. | Fine; verify 200% with the vault card. |

### 3.6 Player — 8.0 / 10 (after fix)
**Works:** one video surface, clear title/status chips, seek, speed, background
audio and download queue. Snaptube's player is busier with ads.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| P-1 | ✅ fixed | `2×` speed chip clipped. | Wrap. |
| P-2 | ✅ fixed | Metadata line repeated the background-audio claim. | Two fragments. |
| P-3 | P1 | Title overlay sits on the poster with a hard cut at the card bottom; long titles can collide with the `VIDEO`/`OFFLINE` chips. | Reserve two title lines and a gradient scrim, or move the title below the poster as in the details screen. |
| P-4 | P2 | Big papaya play button overlaps the poster corner permanently (not only while paused). | Show it only when paused/initial; use a translucent control layer while playing. |
| P-5 | P2 | Speed changes apply immediately but there is no "1×" reset affordance beyond the chip row. | Long-press the speed label to reset, or keep 1× pinned first. |

### 3.7 Settings — 8.5 / 10
**Works:** clear sections, real switches, theme previews, DNS/Wi-Fi controls,
no dead rows. Best-in-app information architecture.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| T-1 | P2 | `System` theme preview is an empty white card — it does not show "follows system". | Split preview diagonally light/dark, or show a small sun/moon pair. |
| T-2 | P2 | `Pure black (AMOLED)` wraps to two lines while the other three labels are one line, so the label baseline is ragged. | Shorten to `AMOLED` and explain in the row subtitle, or top-align all labels. |
| T-3 | P2 | Section label `VERSIONS` (visible while scrolling) is generic; the rows are Notifications / Battery / Setup. | Rename the section to `SYSTEM` or `NOTIFICATIONS & RELIABILITY`. |

### 3.8 Vault — 7.5 / 10
**Works:** one job, one CTA, biometric copy, encryption claim, dark card
contrast.
**Findings**
| # | Severity | Finding | Recommendation |
|---|---|---|---|
| V-1 | ✅ fixed | Triple "Vault locked" copy. | Eyebrow = `Encrypted · AES-256`. |
| V-2 | P1 | ~35% of the screen above the card is empty; the locked state shows no value beyond the lock. | Add three compact reassurance rows under the CTA: "Hidden from gallery", "AES-256 at rest", "Biometric unlock", or move the card up under the header. |
| V-3 | P2 | The page header is three lines (`PRIVATE SPACE` / `Vault` / subtitle) and the card repeats the concept. | Drop the subtitle when locked. |

### 3.9 Browser settings / Notification settings / Background setup
Code-reviewed; not all walked on device this pass.
- Consistent Neo-Luxe cards; all switches persist.
- **P1 (carried from 2026-11-22 audit):** POST_NOTIFICATIONS status is not
  shown on Notification settings, so toggles can be silently dead on Android
  13+. Add a permission row with a system-settings deep link.
- **P2:** background-setup and notification screens still use a 48dp end
  spacer in one place instead of `NovaSpacing.bottomBarClearance`.

### 3.10 Tab switcher / history / bookmarks / shortcut editor
**Works:** real favicons, per-tab close, history list, bookmark overlay, pin
editing (rename/move/remove), 48dp targets.
**Findings**
- **P2:** tab switcher header uses three text actions (`History`, `New tab`,
  title) with mixed weights; `New tab` reads as a label, not a button.
  Give it a `+` icon and papaya text.
- **P2:** closing the last tab instantly creates a fresh blank tab (correct),
  but there is no confirmation for "Close all".
- **P2:** shortcut tile icon is only a brand glyph; no site name fallback when
  the favicon is missing (uses a link icon). Fine.

### 3.11 Clipboard banner / splash
- Clipboard banner is one line with a clear action; it can cover the browser
  bottom toolbar — verify it dismisses on scroll.
- Splash is on-brand but adds a full second before Home on a cold start;
  consider shortening to <500ms or reusing the system splash API.

---

## 4. Cross-cutting findings

### 4.1 Space economy (the theme of this pass)
The app's default pattern is **eyebrow + display title + subtitle** on every
top-level page (Home, Browser before this pass, Downloads, Library, Settings,
Vault). It is beautiful once, but on a 2400px phone it costs 90–140dp before
content. Browser already gave it up; Downloads/Library/Settings/Vault should
follow for their inner tabs or use a compact 1-line title.

### 4.2 Bottom navigation — P1 recommendation
At normal font the bar is **icon-only**. Five custom icons, one of which
(`Public` for Browser) is not a browser glyph, force memorisation; Snaptube
shows icon + label for its three tabs. Recommendation: show a 10–11sp label
under every icon at all font scales (the capsule already reserves 80dp), and
keep the two-line behaviour only at ≥150%. Also announce the tab count in the
Downloads/Browser badge.

### 4.3 State truthfulness — P1
- Idle Downloads shouts `ACTIVE / BOOSTED` (D-2).
- Home's idle card is a large "nothing" (H-1).
- Completed rows say "Open" but route to details, not playback (carried from
  the previous audit).
- Unknown sizes still print `0 B` in two places.

### 4.4 Contrast and dark mode
- Dark mode is genuinely good: warm canvas, papaya on dark ink, muted
  secondary text still ≥4.5:1. No stock-M3 pink leaked in the screens walked.
- Remaining contrast risk: disabled browser toolbar icons and the `System`
  theme preview border on bone. Both are low-emphasis by design but should
  clear 3:1 for a non-text UI component.

### 4.5 Motion
- Navigation, FAB detection, and pull-to-refresh respect the system animation
  scale. The FAB hop/pop and its colour crossfade now read
  `TRANSITION_ANIMATION_SCALE` and snap when it is 0, matching the nav host's
  reduced-motion gate.

### 4.6 Typography & iconography
- Google Sans app-wide is consistent; `NovaSerifDisplay` actually renders sans
  (existing token mismatch) so "editorial" titles are not serif. Decide:
  bundle a serif or rename the token.
- Icon weights are mixed (rounded filled in nav, outlined in toolbars). Pick
  one family per surface.

### 4.7 200% font scale (device-verified)
At system font scale 2.0 the Downloads screen exposed three hard failures:
- filter labels broke **mid-word** (`Activ/e`, `Queu/ed`) — fixed by stacking
  the three tabs full-width above 150%;
- section headers broke mid-word (`Downloadi/ng now`) — fixed by dropping the
  text action under the title above 150%;
- turbo captions truncated (`AGGREG/ATE SPE…`) — fixed by shortening to
  `SPEED` / `ETA`.
`TURBO ENGINE ACTIVE` intentionally wraps to three whole words; it stays
readable. Remaining screens to audit at 200%: Home hero, Library header,
Settings theme picker (the AMOLED label already reserves two lines).

---

## 5. Snaptube comparison (same device)

| Dimension | Snaptube Premium | NOVA |
|---|---|---|
| Visual craft | Utilitarian dark, heavy ad slots | Warm editorial, cohesive tokens |
| First screen | Video content immediately | Editorial header + empty state |
| Detect → action | Full-screen video detail with a yellow Download CTA | Contextual FAB + bottom sheet |
| Format sheet | `Download video as` + grouped Music/Video + sizes + one CTA | Equivalent, more explicit selection, but two CTAs |
| Title quality | Video title from its own extractor | Page title + OG/video metadata; extractor when supported |
| Ads / trust | Ads and promos | None |
| Navigation | 3 labeled tabs | 5 icon-only tabs |

**Adopt:** always-labeled navigation; poster/artwork in the media strip;
single primary CTA in the sheet; a content-first first screen.
**Do not copy:** ad interstitials, auto-play promos, dark-only palette.

---

## 6. Prioritised roadmap

**P0 (this pass, done)**
1. Downloads filter wrap.
2. Browser title/hero removal.
3. FAB color + jump.
4. HLS title attribution + metadata read.
5. Sheet summary clipping.
6. Player speed clipping.

**P1 (next)**
1. Idle variants for the Downloads engine card and Home empty card.
2. Single primary CTA in the download sheet (batch only for ≥2).
3. Bottom nav labels at normal font + count announcements.
4. Vault locked-state value rows.
5. Notification permission status row.
6. Poster/og:image in the media strip.

**P2 (polish)**
1. `System` theme preview split.
2. Settings section rename (`VERSIONS` → `SYSTEM`).
3. Player title scrim / poster layout.
4. Shortcut tile fallback styling.
5. FAB reduced-motion gate.
6. `NovaSerifDisplay` decision (bundle serif or rename).

---

## 7. Verification log

- `:app:testDebugUnitTest` — new tests cover trailing-slash title upgrade,
  background-tab isolation, stale-page rejection, OG title priority, and
  extractor-title preservation.
- Device walkthrough: Home, Browser (new tab + HLS page + orange FAB +
  sheet), Downloads, Library, Player, Settings (light/dark), Vault.
- Accessibility pass at system font scale 2.0: Downloads filter, section
  headers and turbo captions verified after the fixes above.
- Screenshots captured at 1080 × 2400; no layout overflow observed after the
  fixes above except the intentional horizontal chip rows.
