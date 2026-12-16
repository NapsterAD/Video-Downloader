# NOVA — UI Audit vs Figma (2026-11-19)

Source: Figma file `NGNI8El2vrUYriXC8yJF1J` — page **NOVA · Orange**, 12 frames
(390×844). Fetched via REST API; renders in `%TEMP%\nova-figma\*.png`.

## Design tokens — MATCH ✅

| Token | Figma | App | Status |
|---|---|---|---|
| Primary | `#FC6A28` | `NovaOrange` | ✅ exact |
| Ink | `#17191F` | `NovaInk` | ✅ exact |
| Secondary ink | `#727781` | `NovaInkSecondary` | ✅ exact |
| Surface gray | `#F7F8FA` | `NovaSurfaceGray` | ✅ exact |
| Accent surface | `#FFF4EB` (storage card) | `NovaAccentSurface #FFF0E8` | ≈ 4/255 off |
| Outline | `#EEEEF0` / `#D9DDE3` | `NovaOutline #E7E9EE` | ≈ close |
| Success green | `#16806A` | hardcoded in DownloadsScreen | ✅ same value |
| Font | Inter 400/600 | Inter Regular/Medium/SemiBold/Bold | ✅ |
| Radii | cards ~20dp, buttons pill | 16/20dp, Button 16dp | ≈ buttons less round |
| Margin | 20dp | `NovaSpacing.screenMargin` 20dp | ✅ |

Typography usage: design screen titles 23–25sp @600 (app `headlineSmall` 24sp @600 ✅);
card titles 14sp **@600** (app `titleSmall` 14sp @**500** — bump weight); labels 11–12sp @400 ✅.

## Missing screens

| Figma frame | Status in app |
|---|---|
| 01 · Home / Discover videos | ❌ **not implemented** (design has 4-tab nav) |
| 08 · Background setup / Permissions | ❌ not implemented (settings has battery row instead) |
| 09 · Download details / Progress | ❌ no detail route; only inline card |
| 12 · Notification settings / Preview | ❌ not implemented |

## Per-screen diffs

### Bottom navigation (all frames)
- Design: **4 tabs** — Home, Browser, Downloads, Library. Icons: house, circle/globe, down-arrow, list. Selected = orange icon+label, **no pill indicator**.
- App: 3 tabs (Browser, Downloads, Library), `Language`/`FileDownload`/`VideoLibrary` icons, M3 `NavigationBar` default selected-pill indicator.
- Fix: add Home destination; consider `NavigationBarItemDefaults.colors(indicatorColor = Color.Transparent)`.

### 01 · Home / Discover (missing)
Layout: `NOVA` wordmark + gear (settings) → subtitle "Discover videos & music" → search pill
"Search videos or paste a link" → 4 shortcut tiles (YouTube `#FDE8DD`, Facebook `#E8E8FF`,
Instagram `#E7F6EE`, More — icon + label below, 20dp radius) → segmented tabs
"For you / Music / Trending / Shorts" (selected orange) → video cards: 16:10 pastel
thumbnail + centered orange play glyph + duration bottom-right, title @600, meta
"Studio · 04:28", 56dp orange circular download button.

### 02 · Browser
- Design: big "Browser" title + "Browse and download supported videos" subtitle, then a
  search field (magnifier left, refresh right), then content card ("CREATOR STUDIO" orange
  label, "Watch something inspiring", video card, "Video detected" orange pill), download FAB.
- App: address bar + tab-count + settings icons, WebControls row, WebView / new-tab page,
  FAB after candidate. Functional, but no title/subtitle header, no "Video detected" pill,
  "Video detected" state indicated only by FAB.

### 03 · Media detected / Download options
- Design ↔ app `DownloadOptionsContent` — **very close match** ✅ (title, subtitle, media
  card, FORMAT MP4/MP3, QUALITY 1080p/720p/480p, full-width orange CTA "Download · 86 MB").
- Diffs: design media thumbnail ~90dp pastel-orange; app 56dp `primaryContainer`.
  Section labels: design 11sp gray uppercase; app 14sp `titleSmall`.

### 04 · Downloads
- Chips: design **Active 2 / Completed / Queued** (3, with count badge). App: All / Active /
  Completed / Queued / Failed (5, no counts).
- Active card: design shows 80dp thumbnail, **68%** display-size, right-aligned
  "5.4 MB/s · 00:24 left", 8dp orange progress bar, **filled orange "Pause" pill** + plain
  "Cancel". App: 48dp icon tile, status pill, 6dp progress, small % label, `OutlinedButton`s.
- Queued/completed cards: design uses down-arrow / green check leading icons + ⋮ menu;
  app uses status pill. Functional parity, visual divergence.

### 05 · Library
- Search: design = **filled** rounded field; app = `OutlinedTextField` (outlined).
- Chips: design All/Videos/Audio only; app adds a second sort-chip row (Recent/Name/Largest).
- Missing: "RECENT FILES" all-caps section label; relative dates ("· Today / Yesterday / Monday");
  trailing ⋮ overflow menu (app shows 3 explicit icon buttons).
- Storage card: design pastel-orange `#FFF4EB` with bar ~22%; app `primaryContainer` + hardcoded
  `0.22f` progress (should reflect real usage).

### 06 · Player
- Design: "Now playing" + "Offline video", dark 16:9 video block, title, "1080p · MP4 · Offline",
  elapsed/total + orange slider, **−10 sec / Pause / +10 sec**, Share / Rename / Delete pill row.
- App `PlayerScreen`: verify against above (not fully audited).

### 07 · Settings
- Section labels: design **UPPERCASE** orange 11sp ("DOWNLOADS", "PERMISSIONS",
  "STORAGE & PRIVACY"); app 14sp title case. 
- Rows: design **no leading icons**, title+subtitle left, Switch/chevron right; app has leading
  icons on every row.
- Content: design has "Background downloads" toggle + "Clear browsing data" row; app has
  Wi-Fi only / Concurrent / Progress+Completion notifications / Battery / Download folder.
  Design also has no back arrow (full screen); app uses `NovaTopBar` with back — acceptable.

### 10 · Splash
- Structure matches ✅ (icon 124dp orange rounded square, NOVA 37sp @600, tagline, footer).
- Diffs: design progress bar sits near the bottom of the screen with **orange fill** (~35%
  shown) on a light-orange track; app renders a static gray 120dp bar inside the centered
  column. App icon tile radius 35dp vs design ~40dp (minor).

### 11 · Notifications
- Design shows system-notification cards (progress + Pause/Cancel, completed with OPEN/SHARE,
  paused with Resume/Cancel, summary "2 active transfers"). App implements notifications via
  `DownloadNotifications.kt` — verify on-device, UI not audited.

## Component-level fixes (shared)

1. **Filter chips** — design: solid orange fill + white text when selected, **no checkmark**,
   36dp height, pill radius. M3 `FilterChip` default shows checkmark + tonal container.
   → either custom chip or `FilterChipDefaults.filterChipColors` + suppress leading icon.
2. **Primary buttons** — design pills are fully rounded (~28dp radius); app uses 16dp
   (`shapes.large`). Use `CircleShape`/`RoundedCornerShape(50)`.
3. **Card title weight** — 14sp @500 → @600 to match design.
4. **Thumbnail tiles** — design uses pastel per-item colors (`#EFD7C9`, `#DCE7E9`, `#F1F2FF`, …)
   + play glyph for videos; app uses uniform `primaryContainer` + play icon.

## Priority order

1. Home tab + screen (nav 3→4, new `feature/home`) — biggest gap.
2. Downloads card redesign (big %, speed/ETA, filled pause pill, counts on chips).
3. Library polish (filled search, RECENT FILES, ⋮ menu, relative dates).
4. Settings restyle (uppercase labels, drop leading icons, add Background downloads +
   Clear browsing data).
5. Splash progress fill animation.
6. Browser header (title + subtitle above address bar), "Video detected" pill.
7. Chip / button shape + weight tokens.

## ✅ Fixed in the design-pass (2026-11-19)

| Item | Change |
|---|---|
| Home tab + screen | 4-tab nav (Home · Browser · Downloads · Library); `feature/home/HomeScreen.kt` — NOVA header, gear, search, shortcut tiles, category tabs, feed cards with orange circular download buttons; Home→Browser URL hand-off via `NovaSharedViewModel.openInBrowser` |
| Bottom nav styling | transparent selected indicator, orange icon+label, Home icon added |
| Downloads | Active (count) / Completed / Queued chips; 72dp pastel thumbnail; display-size %; live speed + ETA (smoothed from DB emissions); 8dp animated bar; filled orange Pause/Resume pill + ghost Cancel; ⋮ menu on queued/completed; animated list moves |
| Library | filled pill search field; All/Videos/Audio pills; RECENT FILES label; pastel thumbnails; ⋮ menu (Play/Share/Delete); "Today/Yesterday/Weekday" dates; storage card with real StatFs fraction |
| Settings | UPPERCASE orange section labels; rows without leading icons; DOWNLOADS / PERMISSIONS / STORAGE & PRIVACY grouping; Background downloads toggle (honoured by the coordinator — no FGS when off); Clear browsing data (cookies/cache/storage/history purge) |
| Splash | bottom-anchored 176dp progress bar with animated orange fill (~38% → 100%), footer text |
| Browser | "Browser" title + subtitle header; animated "Video detected" pill above the FAB |
| Components | `NovaChip` (solid orange, no checkmark, animated), pill-shaped `NovaPrimaryButton`, `NovaGhostButton`, `NovaSectionLabel`, `NovaThumbnail`, pastel `novaThumbTint`; card titles @600 |
| Animations | nav fade+slide, list item moves (`animateItem`), animated progress, chip colour, feed staggered entrance, FAB scale-in, library menu |
| Adaptive | content width-capped at 720dp and centred (tablets/foldables/desktop); strings externalised; RTL/font-scale safe |

Still open (by design): true cross-platform shell (WebView/Media3/Room are
Android-specific; the Compose UI layer is portable), and device-specific
notification rendering verification.

## Consistency pass 2 (2026-11-20)

Manager audit follow-up: five root causes behind the "UI still feels
inconsistent" report, all fixed. Verification: `.\gradlew.bat test` →
**106/106** (0 failures, 0 errors, 0 skipped); scoped gates NovaDesignSystemTest
2/2, NovaNavigationUiTest 2/2, DownloadOptionsUiTest 2/2,
LibraryAndBrowserViewModelTest 7/7, MediaSnifferTest 8/8.

### 1 · Title scale unified to 3 levels
Five heading treatments coexisted (custom 34sp, custom 20sp, `displaySmall`,
`headlineSmall`, `titleLarge`). The kept system:
- **Tab hero** — `displaySmall` + Bold: Home title now matches the Browser
  new-tab header (was custom `34.sp`/SemiBold with an explicit `NovaFontFamily`;
  `displaySmall` already carries Inter via NovaTypography, so the redundant
  fontFamily usage and the `sp` import were dropped).
- **Downloads/Library** — `NovaScreenTitle` (`headlineSmall`): unchanged.
- **Secondary routes** — `NovaTopBar` (`titleLarge`): unchanged;
  `BackgroundSetupScreen` step numbers (custom `20.sp`/SemiBold — the 5th
  treatment) → `titleLarge`.

### 2 · Home shortcut tiles are theme-aware
Four hardcoded light pastels (`#FBE9DD`, `#EEEDFB`, `#E7F6EE`, `#FCEADE`)
rendered identically in dark mode, with `NovaInk` (near-black) icons/labels.
Now resolved from colorScheme at composition time: YouTube →
`primaryContainer`/`onPrimaryContainer`, Facebook →
`secondaryContainer`/`onSecondaryContainer`, Instagram →
`tertiaryContainer`/`onTertiaryContainer`, More →
`surfaceContainerHigh`/`onSurface`. `NovaInk` import dropped. 78dp tile height
and `shapes.extraLarge` kept.
Note: `tertiaryContainer` is not overridden in `NovaTheme` (either scheme), so
it falls back to the M3 baseline (light pink / dark plum) — muted and legible
for the Instagram tile; override in `Theme.kt` if it should be orange-tinted
(`Theme.kt` sat outside this pass's scope).

### 3 · Thumbnail tints follow the theme
`novaThumbTint` shipped a single 9-tone light pastel palette, so every
dark-mode card glowed pastel. Added in `Color.kt`:
- `NovaThumbDarkPalette` — 9 muted night tones (dark-container band
  ≈ `#2A2E35`–`#3A3F47`), index-for-index hue-matched (warm↔warm, cool↔cool).
- `@Composable novaThumbContainer(key)` — picks the palette via
  `isSystemInDarkTheme()`, hashing `key` exactly like `novaThumbTint`
  (kept for API stability).
- All `NovaThumbnail` call sites switched: HomeScreen (`HomeFeedItem` now
  stores a `thumbKey` and resolves the tint inside `FeedCard` — no more
  precomputed light-mode `Color` in a top-level list), LibraryScreen rows,
  DownloadsScreen cards, and DownloadDetailsScreen's summary card (identical
  mechanical call). `NovaThumbnail`'s glyph default (`colorScheme.primary`)
  reads on both palettes — unchanged.

### 4 · One filter chip everywhere
HomeScreen's private `CategoryTab` (transparent text pill with its own
animation) diverged from the shared `NovaChip` used by Downloads/Library and
the download sheet. Deleted; the category row now renders `NovaChip`, keeping
the per-tab `weight(1f)` row layout.

### 5 · Hardcoded English → strings.xml (append-only, reuse-first)
- **BrowserScreen** (strings only — no closures, WebView wiring or navigation
  touched): toolbar Back/Forward/Reload/Home/Tabs/Share (new
  `browser_back/forward/reload/home/tabs` + existing `action_share`);
  TabSwitcher "History"/"Tabs"/"New tab" (reused `shortcut_history`,
  `browser_tabs`, `new_tab_title`); "No history yet" (`browser_history_empty`);
  "Close all"/"Done" (`browser_close_all`, `browser_done`); tab-card URL
  fallback and the new-tab tile (`new_tab_title`); per-tab close a11y
  (`browser_close_tab`); new-tab shortcut labels (reused `home_shortcut_*`).
- **PlayerScreen** (strings only): delete dialog (`player_delete_title`,
  `player_delete_text` + existing `action_delete`/`action_cancel`);
  Share/Delete icon a11y (existing `action_share`/`action_delete`); metadata
  kind label (existing `filter_audio`/`label_video` replacing "Audio"/"Video").
- **NovaComponents**: `NovaTopBar` back arrow → existing `settings_back`;
  `NovaDownloadFab` → new `browser_fab_download`.
- **HomeScreen** feed-card download a11y: new `action_download`.

### Deliberately left (with reasons)
- `AnimatedSplashScreen.kt` imports `NovaOrange` directly — acceptable for the
  brand splash, and the splash actually renders through
  `colorScheme.primary`/`primaryContainer`, so it is already theme-aware.
  Left untouched per instruction.
- `player_meta_offline` ("Offline") was added per the audit finding, but the
  current player metadata line has **no** "Offline" segment (it reads
  "Audio/Video · size · Audio keeps playing when you leave" — the Figma
  frame-06 "Offline" caption was never implemented). Wiring it would change
  visible content, so the resource ships unwired and the gap is flagged for a
  content decision.
- `"Media"`/`"Original"` fallbacks inside BrowserScreen's WebView
  download-listener closure: non-composable context and WebView wiring —
  explicitly out of bounds.
- Out-of-scope files still carry hardcoded dialog literals (SettingsScreen
  clear-data dialog, DownloadsScreen cancel/remove dialog, splash tagline) and
  notification strings in `engine/` — flagged for a future strings pass.
- DownloadsScreen/LibraryScreen/DownloadDetailsScreen received **only** the
  `novaThumbTint` → `novaThumbContainer` mechanical swap; titles and layout
  already consistent, untouched.

### Theme / a11y regression check
Every touched color now derives from `colorScheme`; custom `sp` sizes were
replaced with MaterialTheme typography (200% font scale stays correct); no
`start/end`-sensitive layout changed (RTL safe).

