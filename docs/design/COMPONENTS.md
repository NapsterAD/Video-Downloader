# Component Contract — NOVA

Components live in `core/designsystem/components` and are consumed by feature
screens. A feature must not re-implement a shared control with hardcoded colours,
spacing or a fixed text height.

| Component | API (essentials) | Variants / states | Accessibility |
|---|---|---|---|
| `NovaActionPill` | `text`, `onClick`, `icon?`, `enabled`, `busy?` | primary, secondary, ghost; enabled/disabled/pressed | 48dp target; role=button; busy announced |
| `NovaPrimaryButton` | `text`, `onClick`, `enabled` | filled action | role=button; disabled state exposed |
| `NovaGhostButton` | `text`, `onClick` | outline/ghost | role=button |
| `NovaAddressBar` | `value`, `onValueChange`, `onSubmit`, `loading` | focused, loading, error | text-field semantics; IME action search/go |
| `NovaTopBar` | title, navigation/action slots | back, title, actions | back labelled; title as heading |
| `NovaScreenTitle` | title, subtitle? | — | heading semantics |
| `NovaBadge` | `text` | one neutral metadata style (container/quality tag) | text is not colour-only |
| `NovaStatusPill` | `text`, `tint` | queued/running/paused/failed/completed/cancelled | status label always present |
| `NovaProgressBar` | progress, `indeterminate` | determinate/indeterminate | progress semantics; throttled announcements |
| `NovaChip` | `selected`, `onClick`, label | selected/unselected | selected state exposed |
| `NovaMetricCard` | label, value, caption, icon | — | value readable as text |
| `NovaSectionHeader` | title, action? | — | heading semantics |
| `NovaEmptyState` | icon/art, title, body, action? | empty/error/no-results | one clear action |
| `NovaThumbnail` | key, image?, badge? | loaded/placeholder | content description or decorative |
| `NovaDownloadFab` | `onClick`, detected state | disabled/detected/recording; draggable | labelled; reduced-motion safe |
| `NovaSheet` | content, dismiss | loading/ready/blocked | modal semantics; back dismisses |
| `NovaDialog` | title, body, confirm/cancel | confirm/busy | focus trapped; destructive name included |
| `NovaStaggeredReveal` | content | normal/reduced motion | no content hidden when reduced |
| `NovaCaptureSweep` / `NovaPulseRing` | decorative | reduced-motion snap | decorative, not sole signal |

## Rules

1. **Tokens only.** No raw hex in feature composables; use `MaterialTheme` or the
   named `nova*` token functions.
2. **Text scales.** Text-bearing containers use `heightIn(min=…)` or wrap content;
   never a fixed height that clips at 200%.
3. **Status has a label.** A colour tint alone is insufficient; pair it with text
   or a glyph.
4. **Touch targets.** Minimum 48dp; visual size may be smaller only with a larger
   hit area.
5. **No duplicate actions.** Buttons disable while an operation is in flight.
6. **Destructive confirmation.** The dialog names the item and the consequence
   (e.g. "Delete from device", "Move to Vault").
7. **Preview catalogue.** Compose previews / Robolectric UI tests render the
   component with realistic and long content; screenshots are evidence, not the
   contract.
8. **Accent budget.** A surface spends lime on at most one primary signal; the
   selected bottom destination expands into a lime pill with on-accent content,
   status/type badges and count chips stay neutral, and on-accent content is never
   white.

## Cold-start intro

`AnimatedSplashScreen` is a screen-level motion, not a general control: the lime
canvas, letter-stagger NOVA, ribbon/orb and curtain are one 2.05 s timeline. The
Android 12+ system splash shares that lime canvas (transparent system icon) so
launch reads as one surface. NOVA holds the exact centre of the breathing ring,
then scales to the real Home header width at the dock. The wordmark is a fixed
44 dp brand mark so a 200% text scale cannot push it into the ribbon. Reduced
motion skips the intro. The intro owns status and navigation icon appearance
while it runs and restores the app theme on exit.

## Known exceptions

- The Grab FAB is intentionally draggable and snaps to an edge; its position is
  persisted. This is a deliberate interaction, not a generic component.
- The player is full-screen and hides global chrome; it still exposes system back
  and media controls.
- Thumbnail tint is derived from a stable key hash; the palette is decorative.
