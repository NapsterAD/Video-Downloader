# Design Contract — NOVA

**Status:** Lime Paper, matching the shipped Graphite + Lime / Material 3 implementation.
Phase 1 (tokens + type) landed 2026-12-06; later phases in the redesign brief are
still pending. Dark is the default theme; Light and AMOLED remain selectable in Settings.
**Canonical token source:** `app/src/main/java/com/nova/downloader/core/designsystem/`
(Color.kt, Spacing.kt, Shape.kt, Type.kt, Motion.kt) plus
`docs/design/design-tokens.json` as the documentation mirror. Code wins on conflict.

> **Applied direction (2026-12-06):** "Lime Paper", dark-default, recorded in
> [REDESIGN_LIME_PAPER.md](REDESIGN_LIME_PAPER.md). Phase 1 token and type values are
> now the contract; screen recomposition and state work remain approval-gated phases.

## Visual direction

Graphite and lime, editorial and quiet. A graphite canvas and surfaces, one
electric lime accent used as a fill, and dark ink on that fill. Light mode swaps
to a warm paper canvas, white cards and sage wells, with the same lime action fill
and a deeper lime ink for small text. The UI is a downloader, not a media feed:
Home has one job (grab a link), Library is a ledger/grid, Downloads is a status
dashboard.

## Principles

1. **One accent, used for action and signal.** Lime is a fill, not body text.
   Small lime copy/icons use `NovaAccentText` (`#4D6B00` on light, lime on dark);
   content on a lime fill always uses `NovaOnAccent` (`#11140A`), never white.
   Spend it once per surface: a primary CTA, the live transfer rail or the current
   media state. The selected bottom destination expands into a lime pill with an
   on-accent icon and label; the other four stay icon-only. Per-row utility
   actions and format tags stay neutral, and count badges never borrow the accent.
2. **Neutral surfaces, not tinted slabs.** Graphite canvas + graphite cards +
   raised wells; light mode uses paper canvas + white cards + sage wells.
3. **Status is not colour-only.** Every state has a label/glyph as well as a tint.
4. **Content is width-capped (≤720dp)** and centred on tablets/foldables; the phone
   layout is unchanged. The player is the exception: video owns the full window in
   every orientation.
5. **Text scales.** No fixed-height text rows; use `heightIn`/`wrapContentHeight`
   and ellipsis.
6. **Motion is optional.** Respect the system animator duration scale and the
   in-app reduced-motion setting; no essential information is motion-only.
7. **Destructive actions confirm.** Delete, Vault move/restore and clear-history
   are explicit.

## Tokens

### Colour (light / dark)

| Semantic | Light | Dark (default) |
|---|---|---|
| Canvas | `#F7F7F3` | `#0F1113` (AMOLED `#000000`) |
| Card | `#FFFFFF` | `#171A1D` (AMOLED `#0A0A0A`) |
| Well | `#EEEFE8` | `#20242A` (AMOLED `#141414`) |
| Primary action fill | `#CEEB48` lime | `#CEEB48` lime |
| Content on the fill | `#11140A` | `#11140A` |
| Accent text/icons | `#4D6B00` | `#CEEB48` |
| Ink | `#0E100C` | `#EDEFF1` |
| Secondary ink | `#64695D` | `#A3AAB3` |
| Tertiary (decorative only) | `#7C8277` | `#A3AAB3` |
| Outline / ghost border | `#E1E2D8` | `#2C3138` |
| Success | lime fill; `#4D6B00` text | lime |
| Warning | `#F5B94A` fill; `#8A5A00` text | `#F5B94A` |
| Error | `#FF6B6B` fill; `#B3261E` text | `#FF6B6B` |
| Obsidian hero | `#0F1113` | `#20242A` |

Contrast (measured): lime on `#0F1113` 14.06:1; lime on `#171A1D` 12.98:1;
`#11140A` on lime 13.83:1; `#4D6B00` on `#F7F7F3` 5.72:1; `#0E100C` on lime
14.21:1; `#B3261E` on `#F7F7F3` 6.09:1; `#8A5A00` on `#F7F7F3` 5.52:1; `#64695D`
on `#F7F7F3` 5.26:1, on `#EEEFE8` 4.91:1 and on `#E5E8DC` 4.54:1. Small text and
thin progress rails use the theme-aware ink helpers (`novaAccentText`,
`novaStatusInk`, `novaErrorInk`, `novaAmber`), never a raw status fill on a light
surface; raw lime is reserved for fills on graphite. Any new pair needs a measured
contrast check (AA 4.5:1 body, 3:1 large and UI boundaries).

### Media stage (theme-invariant)

The player and the Vault photo viewer keep a black stage in Light, Dark and
AMOLED: `NovaMediaStage #000000`, `NovaMediaInk #FFFFFF`, chrome
`NovaMediaGlass` / `NovaMediaTrack` / `NovaMediaDivider`, player sheet
`#171A1D`, muted ink `#8E959D`, error `#FF6B6B`. These are semantic tokens, so
Light parity never repaints video or private photos. Other shared surfaces:
`NovaScrim` (sheet dim, black 52%) and `NovaShimmerHighlight` (skeleton
highlight, white 22%). AMOLED maps canvas `#000000`, card `#0A0A0A`, well
`#141414`, wash `#1A2010`, obsidian `#121212`.

### Spacing (4dp grid)

`xs 4`, `sm 8`, `md 12`, `lg 16`, `screenMargin 20`, `xl 24`, `sectionGap 28`,
`modulePadding 20`, `bottomBarClearance 96`.

### Shape

Locked set: `extraSmall 8`, `small 12`, `medium 16`, `card 20` (kit default,
`NovaCardShape`), `large 24`, `extraLarge 28` (dp). 14/18/22/32dp radii are
retired. A 4dp radius is allowed only for micro favicon/tick wells; 0dp only for
edge-to-edge sheet corners. New cards use `NovaCardShape` or `MaterialTheme.shapes`
rather than a literal.

### Type

Google Sans (SIL OFL 1.1, bundled 400/500/600/700). Editorial display roles are
28sp/31 and 32sp/36 at weight 700 with tight tracking; no serif font is bundled.
Material 3 body/label scale, with a 12sp visible minimum (`labelSmall` is 12/16 and
the uppercase micro-caption is 12/16 at 0.4sp tracking). All user-facing strings
live in `strings.xml`; use `sp`, not `dp`, for text.

### Motion

Fast/medium durations from `NovaMotion`; reduced-motion aware specs. The Grab FAB
jump is suppressed when animations are reduced.

## Component contract

| Component | Purpose | Required states |
|---|---|---|
| `NovaActionPill` | Primary/secondary action | enabled, disabled, pressed, busy |
| `NovaAddressBar` | Browser address/search | focused, loading, error |
| `NovaBadge` | Neutral type/quality metadata tag | single neutral style, max one per row |
| `NovaEmptyState` | No-content explanation | icon, title, body, action |
| `NovaProgress` | Transfer progress | determinate, indeterminate, paused, failed |
| `NovaSeekBar` | Player scrub/seek | idle, pressed, dragged (48 dp hit area) |
| `NovaBottomBar` | Five destinations | selected (expanded pill), unselected (icon-only), 200% label |
| `NovaSheet` | Download options | loading, ready, blocked, error |
| `NovaDialog` | Destructive confirmation | confirm, cancel, busy |

The player scrubber (`NovaSeekBar`) is a 4 dp rail (6 dp while active) with a
lime played gradient, a dark on-accent capsule thumb with a white hairline ring
(5×24 dp; 5×28 dp active), a soft lime bloom under the played segment, and a
48 dp touch slot. It keeps the stock Slider drag, keyboard and accessibility
semantics.

Cold start is one branded beat (`AnimatedSplashScreen`, 2.05 s): the lime canvas
and breathing ring, letter-stagger NOVA centred in the ring, the dark ribbon with
its lime arrow orb, then a full-bleed curtain that dissolves into Home while the
wordmark lands on the real Home header. The Android 12+ system splash uses the
same lime background with a transparent icon, so the OS launch window reads as
the start of the same splash rather than a separate screen. Touches are swallowed
during the intro; system icon appearance (status and navigation) follows the lime
and curtain phases, and the nav bar is transparent only for the intro. Reduced
motion goes straight to Home.

Component APIs, slots and accessibility semantics are described in
`docs/design/COMPONENTS.md`.

## Screen contract

See `docs/design/SCREEN_INVENTORY.md` and `SCREEN_STATES.md`. Every screen must
define: purpose, entry/exit, data, actions, loading/empty/error/offline states,
back behaviour, accessibility and responsive rules. End-to-end user/engine/Vault
flows are maintained once in `docs/NOVA_APP_WORKFLOWS.md`; this design set links to
them instead of duplicating a `flows/` tree.

## Accessibility

- 48dp minimum touch target; visible focus for keyboard/switch access.
- Content descriptions for icon-only actions; progress announced without spamming.
- 200% font scale: no clipping/overlap; chip rows scroll horizontally.
- Dark mode and forced light/dark stay truthful (read the app theme, not only the
  system flag).
- Reduced motion honoured.
- Destructive actions confirm and name the item.

## Localisation

All user-facing strings in resources; no concatenated sentences; `start/end`
insets; RTL supported by the manifest. Date/size formats use locale-aware helpers
where available. Long text ellipsizes rather than pushing controls off-screen.

## What is not a design source

Screenshots are evidence, not specification. Figma exports and Stitch references
inform direction; rendered Compose at 100%/200%, light/dark is the acceptance
surface.
