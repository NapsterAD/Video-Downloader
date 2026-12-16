# UI Revamp Spec (v1.0 — produced by crew ui_designer)


**Scope:** premium/modern refresh of the existing Swiggy-inspired minimal Material 3 identity. Brand orange `#FC6A28` is retained as the hero color; this spec adds the missing depth — an elevation tone ramp, gradient pairs, AA-safe text tokens, pressed states, motion language, and per-file change lists an engineer can implement without interpretation.

**Repo root:** `C:/Users/AD/Desktop/Android_video_downloader`
All file paths below are relative to `app/src/main/java/com/nova/downloader/`.

---

## 1. Color tokens

### 1.1 Core brand tokens — `core/designsystem/Color.kt`

| Token | Hex | Role | Notes |
|---|---|---|---|
| `NovaOrange` | `#FC6A28` | Brand orange | **Graphic use only** (fills ≥48dp, icons 24dp+, gradients, progress). White-on-this = 2.90:1 → never use for small text or as text color. |
| `NovaOrangeDeep` | `#B84A12` | **Small orange text** (light) | 5.22:1 on white, 4.69:1 on `#FFF0E8` — the AA orange for <18sp labels, nav active tint, link text. **Keep.** |
| `NovaOrangeStrong` | `#A63F0D` | Orange text on warm surfaces (AA-strong) | 5.66:1 on `#FFF0E8`. Use where 4.5 margin is required (e.g. chip labels over Dawn gradient headers). |
| `NovaOrangeDark` | `#FF8A50` | Small orange text (dark) | 7.98:1 on `#101317`, 7.55:1 on `#16191E`. |
| `NovaWhite` | `#FFFFFF` | Background / surfaces (light) | — |
| `NovaInk` | `#17191F` | Primary text | 16.4:1 on white. |
| `NovaInkSecondary` | `#727781` | **Decorative** secondary (icons, placeholders, ≥18sp meta) | 4.50:1 on white — borderline; do **not** use for <18sp text. |
| `NovaInk600` *(new)* | `#6B7280` | **Small secondary text** (light) | 4.84:1 on white, 4.55:1 on `#F7F8FA`. Replaces `NovaInkSecondary` for all `bodySmall`/`labelMedium` text. |
| `NovaWarmInk` *(new)* | `#6E6157` | Small secondary text **on warm/accent surfaces** (`#FFF0E8`, Dawn gradient) | 5.38:1 on `#FFF0E8`. (`NovaInk600` fails there at 4.35:1.) |
| `NovaAccentSurface` | `#FFF0E8` | Accent container (light) | — |
| `NovaSurfaceGray` | `#F7F8FA` | Secondary surface | — |
| `NovaOutline` | `#E7E9EE` | Hairline borders (light) | — |
| `NovaSuccess` | `#16806A` | Success text/icons | 4.85:1 on white — AA-safe as small text. |
| `NovaError` *(new)* | `#C62828` | Error text/icons (light) | 5.62:1 on white. |
| `NovaErrorContainer` *(new)* | `#FCEBE9` | Error banner fill (light) | pair with `NovaError` text (7.7:1). |
| `NovaErrorDark` *(new)* | `#FFB4AB` | Error text/icons (dark) | 10.4:1 on `#16191E`. |

### 1.2 Surface elevation tone ramp (light) — `core/designsystem/Theme.kt`

Flat-minimal, tonal (no drop shadows below level 3; shadows use `#17191F` at 4–8% only).

| Level | Token | Hex (light) | Usage |
|---|---|---|---|
| 0 | `background` / `surface` | `#FFFFFF` | Screen canvas |
| 1 | `surfaceContainerLow` | `#FCFCFD` | Nested rows inside cards |
| 2 | `surfaceContainer` | `#F7F8FA` | Cards at rest, chips unselected, address bar fill |
| 3 | `surfaceContainerHigh` | `#F1F2F5` | Pressed card, hover affordances, queue glyphs |
| 4 | `surfaceContainerHighest` | `#E7E9EE` | Progress tracks, dividers, disabled fills |
| — | `outlineVariant` | `#E7E9EE` | 1dp hairline card borders |

### 1.3 Surface elevation tone ramp (dark) — supersedes current `NovaDarkColors`

| Level | Token | Hex (dark) | Delta vs current |
|---|---|---|---|
| −1 | `surfaceContainerLowest` | `#0B0E11` | new (sheet scrim origin) |
| 0 | `background` | `#101317` | unchanged |
| 1 | `surface` | `#16191E` | unchanged |
| 2 | `surfaceContainer` | `#1B2026` | new step between surface & variant |
| 3 | `surfaceContainerHigh` | `#232830` | replaces `#23272E`/`#2C313A` split |
| 4 | `surfaceContainerHighest` | `#2A2F37` | replaces `#333842` |
| — | `outlineVariant` | `#3A3F47` | unchanged |
| — | `primaryContainer` | `#4A2410` | lightened from `#5C2610` (nav pill separation; `#FF8A50` text on it = 5.81:1) |
| — | `onPrimaryContainer` | `#FFD9C4` *(new)* | 10.9:1 on `#4A2410` |

Verified dark text pairs: `#F2F3F5` on `#101317` = 16.8:1 · `#B9BEC7` on `#16191E` = 9.4:1 · `#FF8A50` on `#16191E` = 7.6:1.

### 1.4 Gradient pairs — add `NovaGradients` object to `Color.kt` (brush factories)

| Name | Stops | Angle | Usage |
|---|---|---|---|
| **Sunset** | `#FC6A28` → `#E1571A` | 135° (TL→BR) | Primary CTA fills, FAB, progress fill, selected format card edge. White label on dark stop = 3.76:1 → CTA labels must be ≥16sp/600 (large-text tier); strict-AA CTA variant = solid `#C24E10` (white = 4.78:1). |
| **SunsetDark** | `#FF8A50` → `#F06A2E` | 135° | Dark-theme CTA fills. |
| **Dawn** | `#FFF0E8` → `#FFE0CC` | 180° (top→bottom) | Card headers, settings hero, empty-state blobs, storage summary background. |
| **DawnDark** | `#241812` → `#2E1E15` | 180° | Dark equivalents. |
| **Scrim** | `#17191F` 0% → `#17191F` 60% | 270° (bottom-up) | Over thumbnail/duration areas in `FeedCard` and player surface. |
| **Glow** | radial `#FC6A28` @ 24% → transparent | — | FAB halo, active download card top edge, nav pill ambient. |

```kotlin
object NovaGradients {
    val Sunset = Brush.linearGradient(listOf(Color(0xFFFC6A28), Color(0xFFE1571A)),
        start = Offset.Zero, end = Offset.Infinite)
    val Dawn = Brush.verticalGradient(listOf(Color(0xFFFFF0E8), Color(0xFFFFE0CC)))
    fun Scrim() = Brush.verticalGradient(listOf(Color.Transparent, Color(0x9917191F)))
}
```

### 1.5 Contrast ledger (measured, WCAG 2.1)

| Foreground | Background | Ratio | Verdict |
|---|---|---|---|
| `#17191F` | `#FFFFFF` | 16.4:1 | AAA |
| `#6B7280` | `#FFFFFF` | 4.84:1 | AA small |
| `#6B7280` | `#F7F8FA` | 4.55:1 | AA small |
| `#B84A12` | `#FFFFFF` | 5.22:1 | AA small |
| `#B84A12` | `#FFF0E8` | 4.69:1 | AA small |
| `#A63F0D` | `#FFF0E8` | 5.66:1 | AA small (strong) |
| `#6E6157` | `#FFF0E8` | 5.38:1 | AA small |
| `#16806A` | `#FFFFFF` | 4.85:1 | AA small |
| `#C62828` | `#FFFFFF` | 5.62:1 | AA small |
| `#FFFFFF` | `#C24E10` | 4.78:1 | AA small (strict CTA) |
| `#FF8A50` | `#101317` | 7.98:1 | AAA |
| `#B9BEC7` | `#16191E` | 9.45:1 | AAA |
| `#FC6A28` | `#FFFFFF` | 2.90:1 | ❌ graphic fills/icons only, never text |

---

## 2. Typography — `core/designsystem/Type.kt`

Inter (existing `inter_regular/medium/semibold/bold`), Android fallback Roboto. All sizes exact.

| Role | M3 slot | Weight | Size / line (sp) | Tracking (sp) | Usage |
|---|---|---|---|---|---|
| Display | `displaySmall` | Bold 700 | 36 / 44 | −0.5 | Splash wordmark |
| Headline L | *(new)* `headlineMedium` | SemiBold 600 | 28 / 36 | −0.3 | Downloads summary hero |
| Headline S | `headlineSmall` | SemiBold 600 | 24 / 32 | −0.25 | Screen titles (`NovaScreenTitle`) |
| Title 1 | `titleLarge` | SemiBold 600 | 22 / 28 | −0.2 | Player title, top-bar titles |
| Title 2 | `titleMedium` | SemiBold 600 | 16 / 24 | −0.1 | Card titles, sheet media title |
| Title 3 | `titleSmall` | SemiBold 600 | 14 / 20 | −0.05 | Row titles |
| Body L | `bodyLarge` | Regular 400 | 16 / 24 | 0 | Dialog body |
| Body M | `bodyMedium` | Regular 400 | 14 / 20 | +0.1 | Subtitles, banners |
| Body S | `bodySmall` | Regular 400 | 12 / 16 | +0.2 | Metadata lines (color: `NovaInk600`) |
| Label L | `labelLarge` | Medium 500 | 14 / 20 | +0.1 | Buttons/chips — **CTA override: 16sp/600** |
| Label M | `labelMedium` | Medium 500 | 12 / 16 | +0.2 | Duration pills, badges |
| Label S | `labelSmall` | Medium 500 | 11 / 16 | +0.5 | Bottom nav labels, section labels (uppercase) |
| Stat L *(new)* | ext. `NovaStatLarge` | Bold 700 | 32 / 38 | −0.5 | Download %, tabular figures (`fontFeatureSettings = "tnum"`) |
| Stat S *(new)* | ext. `NovaStatSmall` | SemiBold 600 | 20 / 24 | −0.25 | Speed/ETA, storage numbers, tabular |

Add to `Type.kt`:
```kotlin
val NovaStatLarge = TextStyle(NovaFontFamily, FontWeight.Bold, 32.sp, 38.sp,
    fontFeatureSettings = "tnum")
val NovaStatSmall = TextStyle(NovaFontFamily, FontWeight.SemiBold, 20.sp, 24.sp,
    fontFeatureSettings = "tnum")
```

---

## 3. Spacing & radii — `core/designsystem/Spacing.kt`, `Shape.kt`

4dp grid (all values are grid multiples; 1dp/2dp reserved for strokes).

| Token | dp | Usage |
|---|---|---|
| `NovaSpacing.xs` | 4 | Icon–label gaps, hairline padding |
| `NovaSpacing.sm` | 8 | Chip vertical padding, inner card gaps |
| `NovaSpacing.md` | 12 | Card inner padding (compact rows), list gaps |
| `NovaSpacing.lg` | 16 | Card inner padding (standard), sheet content padding |
| `NovaSpacing.screenMargin` | 20 | Screen horizontal margin (unchanged) |
| `NovaSpacing.xl` | 24 | Section gaps |
| `NovaSpacing.xxl` *(new)* | 32 | Sheet handle→content, empty-state canvas padding |
| `NovaSpacing.xxxl` *(new)* | 40 | Hero blocks |
| `NovaSpacing.touch` *(new)* | 48 | Minimum touch target |
| `NovaSpacing.listEnd` *(new)* | 88 | LazyColumn bottom clearance above nav bar |

**Radii** — update `Shape.kt`:

| Token | dp | Usage |
|---|---|---|
| `extraSmall` | 8 | Badges, menus |
| `small` | 12 | Snackbars, inner chips |
| `medium` | 16 | Small cards, banner |
| `large` | **20** *(was 24)* | **Standard card radius** (DownloadCard, LibraryRow, FeedCard, settings cards, format cards) |
| `extraLarge` | 28 | Hero cards, bottom-nav bar, sheet corners (sheet top-only = 32 via `RoundedCornerShape(topStart=32.dp, topEnd=32.dp)`) |
| Pill | `CircleShape` | Buttons, chips, address bar focus ring, FAB |

Border strokes: hairline `1.dp` (`outlineVariant`), emphasis `2.dp` (`NovaOrange` at 40–100% alpha), focus ring `2.dp`.

---

## 4. Component specs

### 4.1 Cards — new `NovaCard` in `components/NovaComponents.kt`
- Fill: light `#FFFFFF` on `#F7F8FA` screens (i.e. `surfaceContainerLow`), dark `#16191E`; radius 20dp; **1dp border `outlineVariant`**; no resting shadow (dark theme: border `#3A3F47`).
- Pressed: `scale 0.98` + fill → `surfaceContainerHigh` for 120ms.
- **Gradient header variant** (`NovaCard(header = true)`): 88dp top region filled with Dawn (light) / DawnDark (dark); content sits on white below; header text uses `NovaInk`/`NovaWarmInk` only.
- Optional **active edge**: 3dp leading edge in Sunset for in-progress items.

### 4.2 Buttons — `NovaComponents.kt` / `NovaActionPill.kt`
- **`NovaPrimaryButton`**: height 52dp, pill, fill = Sunset brush (SunsetDark in dark), label **16sp/600 white**, pressed = scale 0.97 (spring) + `#B84A12` 12% overlay; disabled = `surfaceContainerHighest` + `NovaInk600` at 38%; focus ring 2dp `NovaOrange`. AA-strict variant parameter: `strict: Boolean = false` → solid `#C24E10`.
- **`NovaGhostButton`**: unchanged shape; add pressed 8% `NovaInk` overlay.
- **`NovaActionPill`**: 40dp height pill; filled = Sunset + white 14sp/600; tonal (`filled=false`) = `primaryContainer` + `NovaOrangeDeep` 14sp/600; pressed scale 0.96; icon 16dp leading with 4dp gap.

### 4.3 Chips — `NovaChip` rewrite in `NovaComponents.kt`
- Min height 40dp, pill; unselected: fill `surfaceContainer`, text `NovaInk600` 14sp/500, **1dp border `outlineVariant`**.
- **Selected (tonal, AA-safe — replaces solid orange):** fill `NovaAccentSurface` (dark `#4A2410`), **1.5dp border `#FC6A28` @ 45%**, text `NovaOrangeDeep` (dark `#FF8A50`) 14sp/600.
- Color animation: `tween(180)` (keep); new: selected icon-label gap grows 4→8dp via `animateDpAsState`.

### 4.4 Progress bars — pattern for `DownloadsScreen.kt` / `LibraryScreen.kt`
- Determinate: height **6dp**, rounded caps, `gapSize = 0.dp`; fill = **Sunset brush**; track `surfaceContainerHighest`; animation `tween(400, easing = LinearOutSlowInEasing)`; add top 20% white sheen line (1dp) inside fill.
- Indeterminate: 1200ms cycle, FastOutSlowInEasing, 40% trail fade.
- Storage summary keeps 8dp height, same tokens.

### 4.5 Bottom nav + active pill — `navigation/NovaNavHost.kt` → `NovaBottomBar`
- Bar: floating, `widthIn(max = 460.dp)`, height 68dp, radius 28dp, fill `surface`, 1dp border `outlineVariant`, shadowElevation 8dp (keep).
- **Active pill:** width = slot − 12dp, full height minus 12dp padding, radius 22dp, fill `primaryContainer` (`#FFF0E8` / `#4A2410`), 1dp border `#FC6A28` @ 24% (light only), **Glow halo** 24% behind.
- Pill glide: **`spring(dampingRatio = 0.85f, stiffness = 380f)`** (replaces `tween(240)`) — ~450ms settle, ≤4% overshoot.
- Active icon+label: `NovaOrangeDeep` / `NovaOrangeDark`, icon 22dp → **scale 1.08** with `spring(dampingRatio = 0.6f, stiffness = 500f)`; unselected `NovaInk600` / `NovaNightInkSecondary`, scale 1.0. Label color keeps `tween(180)`.
- No ripple on items (keep current `indication = null`).

### 4.6 Empty states — rewrite `components/NovaEmptyState.kt`
API: `NovaEmptyState(variant: NovaIllustration, title: String, body: String, cta: (@Composable () -> Unit)? = null)`. Canvas 160×120dp, centered; **Dawn blob** behind (112dp, radius 44dp); illustrations drawn with 2dp strokes (`NovaOutline` light / `#3A3F47` dark), brand orange only as the single focal glyph:
- **Downloads — “First drop”:** white download card 64dp (radius 20, 1dp border) centered on blob; 28dp Sunset circular badge at its bottom-right with 16dp white down-arrow; three 2dp dotted motion arcs rising off the badge.
- **Library — “Empty shelf”:** two stacked 56×40dp rounded cards (fill `surfaceContainer`, 1dp border), rotated −3° and +2°, offset 8dp; a 20dp orange play triangle floats over the top card’s left third at 80% alpha.
- **Browser new tab — “Open web”:** 72dp circle outline 2dp; a 40dp white address pill (1dp border) overlapping its lower third with a 6dp orange cursor dot at its right end.
- **Player missing file — “Reel”:** 64dp rounded rect (radius 16) with 2dp dashed outline and a `NovaError` diagonal slash; a 40%-alpha orange play triangle behind.
- Typography: title `titleMedium`/`NovaInk`, body `bodyMedium`/`NovaInk600`, max width 240dp, centered; optional CTA = `NovaGhostButton` 16dp below.

### 4.7 Thumbnail — `NovaThumbnail` in `NovaComponents.kt`
Keep `novaThumbContainer(key)`; add 24% Dawn overlay + 1dp inner border `#FFFFFF` 8% (light) / `#000000` 20% (dark); play glyph 40% of tile size, tint `NovaOrangeDeep` (light) / `NovaOrangeDark` (dark).

### 4.8 Address/search field — `components/NovaAddressBar.kt`
- Height 56dp; **radius 24dp** (replaces `CircleShape`); fill `surfaceContainer`; **2dp border `outlineVariant`** at rest.
- Focused: border 2dp `NovaOrange`, fill `#FFF8F4` (dark `#241812`), optional leading search icon tint → `NovaOrangeDeep`.
- Placeholder/body text: `bodyMedium` 14sp; cursor `NovaOrange`; trailing slot 48dp targets.

### 4.9 Top bar & dialogs
- `NovaTopBar`: height 64dp, back icon 48dp with 20dp-radius ripple circle, title `titleLarge`, transparent background (no border).
- All `AlertDialog`s: `shape = RoundedCornerShape(24.dp)`, title `titleMedium`, body `bodyMedium`/`NovaInk600`, confirm text `NovaOrangeDeep` 14sp/600, destructive confirm `NovaError`.

---

## 5. Motion — new `core/designsystem/NovaMotion.kt`

| Token | Value |
|---|---|
| `DurationInstant` | 120ms (press, small fades) |
| `DurationShort` | 180ms (chip color, icon color) |
| `DurationMedium` | 280ms (nav, banner) |
| `DurationLong` | 320ms (sheet, hero) |
| `EmphasizedDecelerate` | `CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)` (enters) |
| `EmphasizedAccelerate` | `CubicBezierEasing(0.3f, 0f, 0.8f, 0.15f)` (exits) |
| `EmphasizedStandard` | `CubicBezierEasing(0.4f, 0f, 0.2f, 1f)` (= FastOutSlowIn) |
| `NavSpringPill` | `spring(dampingRatio = 0.85f, stiffness = 380f)` |
| `NavSpringIcon` | `spring(dampingRatio = 0.6f, stiffness = 500f)` |
| `PressSpring` | `spring(dampingRatio = 1f, stiffness = 700f)` → scale 0.96–0.98 |
| `ProgressTween` | `tween(400, easing = LinearOutSlowInEasing)` |

**Screen transitions** (`NovaNavHost.kt`): keep directional `slideIntoContainer`; enter `tween(280, EmphasizedDecelerate)` (was 240); pop exit `tween(260, EmphasizedAccelerate)`; entering page adds `fadeIn(tween(140))`; keep `KeepUntilTransitionsFinished` on exit.

**Bottom sheet** (`DownloadOptionsSheet`): enter `slideInVertically { it } + fadeIn`, `tween(320, EmphasizedDecelerate)`; scrim `#17191F` 0→32% `tween(240)`; exit `tween(260, EmphasizedAccelerate)`; grab handle grows 24→32dp on grab with `PressSpring`.

**Progress / animated numbers:** progress uses `ProgressTween`; percent & speed text are **tabular** and swap instantly (no tween) — motion lives in the bar only.

**List item placement:** `Modifier.animateItem()` + `fadeIn(tween(180))` + `slideInVertically { it / 10 }`.

**FAB detection entrance:** `scaleIn(NavSpringIcon) + fadeIn(tween(180))`; pulse Glow halo every 2s while a candidate is active.

---

## 6. Per-screen change list

### 6.1 Home — `feature/home/HomeScreen.kt`
1. **HomeScreen: hero search field gets 2dp border and 24dp radius** — `item(key = "search")` inherits the upgraded `NovaAddressBar` (§4.8). *(NovaAddressBar.kt)*
2. **Header spacing:** `contentPadding top 8→16dp`; settings icon button gets 24dp radius + 2dp `outlineVariant` border (currently unbounded filled circle). *(HomeScreen.kt header item)*
3. **ShortcutTile tonal rewrite:** height 78→84dp, radius 28→20dp, explicit AA pairs — PRIMARY `#FFF0E8`/`#B84A12`, SECONDARY `#EDF1F7`/`#3E4C66`, TERTIARY `#E9F7F0`/`#136A52`, SURFACE `#F1F2F5`/`#3D434D`; icon in 40dp inner circle at 12% overlay; pressed scale 0.96. *(HomeScreen.kt `ShortcutTile`)*
4. **Category chip row:** remove `Modifier.weight(1f)` per chip → `horizontalScroll(rememberScrollState())`; chips per §4.3. *(HomeScreen.kt `item(key = "categories")`)*
5. **FeedCard premium pass:** radius `extraLarge`→20dp (`MaterialTheme.shapes.large`), 1dp `outlineVariant` border; thumbnail region gets Scrim gradient bottom-up + duration pill restyled (fill `#FFFFFF` @ 88%, 1dp border, radius 8, `labelMedium` 12sp); download circle 44→40dp, Sunset fill, pressed scale 0.94. *(HomeScreen.kt `FeedCard`)*
6. **List rhythm:** card gap `md`→`lg` (12→16dp); bottom padding → `NovaSpacing.listEnd`. *(HomeScreen.kt LazyColumn)*

### 6.2 Browser — `feature/browser/BrowserScreen.kt`
1. **Address bar adopts §4.8 spec** (2dp border, 24dp radius, focus state). *(BrowserScreen.kt top Row; NovaAddressBar.kt)*
2. **FAB normalized to blueprint 48dp, icon-only, Sunset gradient** (currently 56dp) + detection entrance §5 + 8dp Glow halo. *(NovaComponents.kt `NovaDownloadFab`; BrowserScreen.kt fab placement)*
3. **Tab count pill:** tab-count `Text` gets 24dp tonal container (`primaryContainer`, `labelMedium` `NovaOrangeDeep`) with pressed scale. *(BrowserScreen.kt address-bar trailing)*
4. **New-tab shortcut grid:** tiles get Dawn gradient headers + §6.1.3 tonal pairs. *(BrowserScreen.kt new-tab composables)*
5. **Tabs/history sheets:** tab cards 20dp radius + 1dp border; active tab gets 2dp `NovaOrange` border + 8% Glow. *(BrowserScreen.kt tab sheet)*
6. **Find-in-page bar:** 24dp radius pill, 2dp border, white fill, `bodyMedium` input. *(BrowserScreen.kt find panel)*
7. **Menu dropdown:** `RoundedCornerShape(12dp)`, item icons 20dp in `NovaInk600`, checkmark `NovaOrangeDeep`. *(BrowserScreen.kt DropdownMenu)*

### 6.3 Downloads — `feature/downloads/DownloadsScreen.kt`
1. **Hero stat row:** inside active filter, show `NovaStatLarge` 32sp tabular percent of the top task with `NovaStatSmall` speed/ETA at end cap; fades out when list empty. *(DownloadsScreen.kt above chip row)*
2. **Filter chips:** per §4.3 (tonal selected), keep horizontal scroll. *(DownloadsScreen.kt chip row)*
3. **DownloadCard:** radius 24→20dp + 1dp border; in-progress cards get 3dp Sunset leading edge. *(DownloadsScreen.kt `DownloadCard`)*
4. **StatusGlyph tinted containers:** QUEUED → `#FFF0E8` bg + `#B84A12` icon; COMPLETED → `#E9F7F0` + `NovaSuccess`; FAILED → `NovaErrorContainer` + `NovaError` (replaces universal `surfaceContainerHighest`). *(DownloadsScreen.kt `StatusGlyph`)*
5. **AnimatedProgress:** 6dp, Sunset brush fill, track `surfaceContainerHighest` (§4.4). *(DownloadsScreen.kt `AnimatedProgress`)*
6. **Percent typography:** add `NovaStatSmall` percent right-aligned above progress. *(DownloadsScreen.kt card body)*
7. **Dialogs:** 24dp radius, error-tinted cancel, per §4.9. *(DownloadsScreen.kt two `AlertDialog`s)*
8. **Empty state → v2 “First drop”** illustration with “Open Browser” ghost CTA. *(DownloadsScreen.kt `NovaEmptyState` call; NovaEmptyState.kt)*

### 6.4 Library — `feature/library/LibraryScreen.kt`
1. **Search field replaced with `NovaAddressBar`** (no trailing) → matches Home/Browser: 56dp, 24dp radius, 2dp border. *(LibraryScreen.kt search TextField → NovaAddressBar)*
2. **LibraryRow:** radius 20dp + 1dp border; thumbnail 60dp/r16 per §4.7; pressed scale 0.98. *(LibraryScreen.kt `LibraryRow`)*
3. **Metadata color:** `bodySmall` color → `NovaInk600` (was `onSurfaceVariant` 4.5-borderline). *(LibraryScreen.kt meta Text)*
4. **ExtractionStatusBanner:** success = `primaryContainer` + `NovaOrangeDeep` text; failure = `NovaErrorContainer` + `NovaError`; enter/exit = `expandVertically + fadeIn` `tween(240)`. *(LibraryScreen.kt `ExtractionStatusBanner`)*
5. **StorageSummary → gradient header card:** Dawn/DawnDark fill, 20dp radius, 1dp border, `NovaStatSmall` for bytes, 8dp Sunset progress. *(LibraryScreen.kt `StorageSummary`)*
6. **Empty state → v2 “Empty shelf”.** *(LibraryScreen.kt; NovaEmptyState.kt)*

### 6.5 Player — `feature/player/PlayerScreen.kt`
1. **Video surface aspect-locked:** fixed `height(240.dp)` → `fillMaxWidth().aspectRatio(16f/9f)`, radius 20dp, 1dp border, fill `#000000` during playback (loader state keeps `surfaceContainerHighest`). *(PlayerScreen.kt video `Surface`)*
2. **Time rail:** below video, 4dp determinate rail (Sunset) + `labelMedium` tabular “cur / dur” row 12sp. *(PlayerScreen.kt new composable)*
3. **Top bar actions:** Share/Delete become 40dp tonal icon buttons (`primaryContainer`, `NovaOrangeDeep` icons) instead of bare icons. *(PlayerScreen.kt `NovaTopBar` actions)*
4. **Metadata chips:** type/size/background-audio line → three 32dp-high tonal chips (§4.3 unselected style). *(PlayerScreen.kt metadata Text)*
5. **Missing-file state → v2 “Reel” illustration** + ghost CTA “Back to Library”. *(PlayerScreen.kt; NovaEmptyState.kt)*
6. **Delete dialog:** 24dp radius, destructive `NovaError` confirm. *(PlayerScreen.kt `AlertDialog`)*

### 6.6 Settings — `feature/settings/SettingsScreen.kt`
1. **Hero card:** 88dp Dawn gradient header with 56dp NOVA mark + `titleMedium` “NOVA” + `labelMedium` version, 20dp radius, 1dp border. *(SettingsScreen.kt header)*
2. **Section cards:** 20dp radius + 1dp border; each setting row min-height 56dp, leading icon in 40dp `primaryContainer` circle (`NovaOrangeDeep` icon). *(SettingsScreen.kt rows)*
3. **Replace hard-coded surface colors** (current `NovaAccentSurface`/`NovaNightSurfaceVariant` usage at ~line 313) with `colorScheme.primaryContainer`/`onPrimaryContainer`. *(SettingsScreen.kt)*
4. **Radio rows:** 20dp outer ring 2dp `outlineVariant`; selected → 2dp `NovaOrange` ring + 8dp dot `NovaOrangeDeep`; label `bodyLarge`, support text `NovaInk600`. *(SettingsScreen.kt)*
5. **All `bodySmall` support text → `NovaInk600`.** *(SettingsScreen.kt)*
6. **`NovaSectionLabel`:** letterSpacing 0.8→1.2sp, color `NovaInk600` (accent variant `NovaOrangeDeep`). *(NovaComponents.kt `NovaSectionLabel`)*

### 6.7 DownloadOptionsSheet — `feature/download/DownloadOptionsSheet.kt`
1. **Grab handle:** 32×4dp pill `outlineVariant`, 16dp top inset, grows on grab per §5. *(DownloadOptionsSheet.kt header)*
2. **Media header:** thumbnail 64→72dp (§4.7), title `titleMedium` 16sp, source line `NovaInk600`, **Dawn gradient header band** behind. *(DownloadOptionsSheet.kt)*
3. **Quality chips:** §4.3 tonal selected (AA: `#B84A12` on `#FFF0E8`). *(DownloadOptionsSheet.kt `NovaChip` usages)*
4. **Format cards:** 20dp radius + 1dp border; selected → **2dp `NovaOrange` border + top-right 20dp check badge in Sunset**; size line `NovaInk600`. *(DownloadOptionsSheet.kt format rows)*
5. **Primary CTA:** 52dp Sunset pill, 16sp/600 label, strict variant available; sits above `navigationBarsPadding + imePadding` with 16dp sheet padding. *(DownloadOptionsSheet.kt CTA; NovaComponents.kt)*
6. **Sheet motion per §5** (320/260 emphasized curves + scrim). *(DownloadOptionsSheet.kt wrapper)*
7. **Snackbar:** radius 16dp, fill `inverseSurface` keep, action label `NovaOrangeDark`. *(DownloadOptionsSheet.kt Snackbar host)*

### 6.8 Navigation shell — `navigation/NovaNavHost.kt`
1. **`NavigationAnimationMillis` 240 → 280** + curve swap to `EmphasizedDecelerate`/`EmphasizedAccelerate`; entering page fades in 140ms. *(NovaNavHost.kt NavHost transitions)*
2. **`NovaBottomBar` pill spring + icon scale per §4.5/§5** (replaces `tween(240)`); pill border + Glow. *(NovaNavHost.kt `NovaBottomBar`)*
3. **Clipboard grab banner:** 20dp radius, 1dp border, Dawn fill, `NovaOrangeDeep` action, `tween(240)` enter/exit slide-down. *(navigation/ClipboardGrabBanner.kt)*

---

## 7. Design-system file change index

| File | Changes |
|---|---|
| `core/designsystem/Color.kt` | Add `NovaInk600`, `NovaWarmInk`, `NovaOrangeStrong`, `NovaError(±Container/Dark)`, `NovaGradients` |
| `core/designsystem/Theme.kt` | Rewire surface ramp (§1.2/§1.3), dark `primaryContainer #4A2410`, `onPrimaryContainer #FFD9C4` |
| `core/designsystem/Type.kt` | Tracking values, `headlineMedium`, `NovaStatLarge/Small` |
| `core/designsystem/Spacing.kt` | Add `xxl/xxxl/touch/listEnd` |
| `core/designsystem/Shape.kt` | `large` 24→20dp; document pill/sheet radii |
| `core/designsystem/NovaMotion.kt` | **New file** — motion tokens (§5) |
| `components/NovaComponents.kt` | `NovaCard`, button pressed states, `NovaChip` tonal, `NovaDownloadFab` 48dp, `NovaThumbnail` overlay, `NovaSectionLabel` |
| `components/NovaAddressBar.kt` | 24dp radius, borders, focus state, size params |
| `components/NovaEmptyState.kt` | Full v2 rewrite with illustration variants |
| `components/NovaActionPill.kt` | 40dp pill, tonal/filled variants, pressed scale |

## 8. Implementation order & QA checklist
1. Tokens (`Color.kt`, `Spacing.kt`, `Shape.kt`, `Type.kt`, `NovaMotion.kt`) → 2. `Theme.kt` ramp → 3. Components (`NovaComponents/AddressBar/EmptyState/ActionPill`) → 4. `NovaNavHost.kt` bar+transitions → 5. Screens in order: DownloadOptionsSheet → Downloads → Library → Home → Browser → Player → Settings.
6. QA: run `NovaDesignSystemTest.kt` (extend with contrast assertions from §1.5); verify dark mode on `surfaceContainer` new steps; confirm every `bodySmall` uses `NovaInk600`; confirm no white text <16sp sits on `#FC6A28`; measure pill settle ≤450ms on a mid-tier device.
------
