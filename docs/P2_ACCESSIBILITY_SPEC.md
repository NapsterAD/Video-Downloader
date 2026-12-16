# P2 Accessibility — 200% text scaling + dark/high-contrast (crew spec)

Source: `docs/MOBILE_APP_UI_DESIGN_REVIEW.md` P2 section, rules from
`mobile-app-ui-design/references/accessibility-checklist.md`.

**Goal:** no clipping/overlap at 200% font scale; dark mode legible with Increase Contrast
and Reduce Transparency; selection/status never colour-only (already largely done — protect it).

## Rules for every agent

- Convert **text-bearing** fixed `height(x.dp)` → `heightIn(min = x.dp)` or
  `wrapContentHeight()`. Leave decorative dividers/wells (1/2/4/6/8/10dp) alone.
- Any Row holding a label + value: give the text column `weight(1f)`, keep `maxLines=1`
  where appropriate with `TextOverflow.Ellipsis`, never let two texts overlap.
- Keep 48dp touch targets, 8dp spacing, real DataStore/Room data, confirm dialogs and all
  verified behavior. No new deps, no gradle, no ViewModel/nav/engine changes.
- New strings ONLY in a new `values/p2_<area>_strings.xml`; never shared `strings.xml`.
- Working tree clean at `915d4ae`; a collaborator may edit concurrently — no stash/reset/revert.

## Ownership

1. `core/designsystem/components/**` — shared components with fixed heights:
   `NovaActionPill.kt` (44dp), `NovaAddressBar.kt` (56dp), `NovaComponents.kt`
   (64dp/52dp/52dp). Add `heightIn(min=...)` + ellipsis-safe text; keep 48dp targets.
2. `feature/home/HomeScreen.kt` (56dp tile) + `feature/library/LibraryScreen.kt` —
   scale-safe metric tiles, ledger rows, search/chips, portal labels.
3. `feature/downloads/DownloadsScreen.kt` + `feature/downloads/DownloadDetailsScreen.kt`
   + `feature/download/DownloadOptionsSheet.kt` — scale-safe stat tiles, path card,
   format rows, action pills.
4. `feature/browser/BrowserScreen.kt` (56dp) + `feature/browser/BrowserSettingsScreen.kt`
   + `feature/settings/NotificationSettingsScreen.kt` — address bar, shortcut/history
   cards, switch rows, note card.
5. `feature/settings/SettingsScreen.kt` (78dp) + `feature/settings/BackgroundSetupScreen.kt`
   + `feature/vault/VaultScreen.kt` + `feature/player/PlayerScreen.kt` — theme preview cards,
   setup checklist, vault hero, player hero/queue (keep poster/title/Play separation).

## Parent verification gate

Build + tests → install → set `font_scale=2.0`, capture key screens, vision pass/fail for
clipping/overlap → set `font_scale=1.0`; dark theme + increase contrast/reduce transparency
checks on emulator, then restore settings. Report any physical-device-only item as
"not verified on-screen".
