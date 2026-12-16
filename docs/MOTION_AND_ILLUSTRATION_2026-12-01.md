# NOVA — Motion & Illustration Pass

Date: 2026-12-01
Scope: Home, Downloads, Library, Vault, bottom navigation, shared design system
Status: implemented, unit tests + lint green, debug APK rebuilt

## 1. Thesis

NOVA is an **Operate** surface. Motion exists to explain feedback, state and
continuity — not to decorate idle screens. The pass follows the native Android
guidance from `impeccable/reference/android.md`:

- routine transitions stay in the 150–250 ms band;
- no orchestrated page-load choreography;
- exactly one authored moment: the warm capture sweep on the Home grab action;
- every animation degrades to an instant state change when the platform asks
  for reduced motion;
- illustrations are vector drawings in the existing palette, not bitmap assets
  and not a new illustration style.

The result should read as "the app noticed me", not "the app is performing".

## 2. Shared primitives

All live in
`app/src/main/java/com/nova/downloader/core/designsystem/components/NovaMotionComponents.kt`.

| Primitive | Purpose | Reduced motion |
| --- | --- | --- |
| `Modifier.novaPressScale(enabled, pressedScale)` | 0.97 press-in on cards, rows and pills without consuming the pointer event | scale stays 1.0 |
| `NovaStaggeredReveal(index)` | one-shot fade + 1/8 rise for a surface's first appearance; index capped at 6, 40 ms apart | `EnterTransition.None` |
| `Modifier.novaShimmer(active)` | moving highlight on a live progress fill only | solid fill |
| `NovaAnimatedPercent(progress, text)` | percent readout follows the bar with the same easing; `text` keeps localized formats | `snap()` |
| `NovaCaptureSweep(trigger)` | single warm band across the search well per submitted link | not drawn |
| `NovaPulseRing()` | slow papaya ring behind the Vault lock ("secure and waiting") | not drawn |
| `NovaEmptyArt(kind, width, height)` | geometric empty-state vignettes: Downloads, Library, Search, Vault, VaultOpen, Error | fades in at final value |
| `NovaEmptyNote(kind, message)` | compact illustrated note for an empty section inside a populated screen | same as art |

`NovaEmptyState` now accepts an optional `art: NovaEmptyArtKind?`; when present
it replaces the lone Material icon with the vector vignette. Existing calls
without `art` keep the icon, so screens migrate one at a time.

## 3. Screen integration

### Home

- Hero art is the `Downloads` vignette (tray + arrow) at 132 × 100 dp.
- The hero is wrapped in `NovaStaggeredReveal`; the live transfer card uses
  index 1.
- Grab submits increment `captureTick`, which plays `NovaCaptureSweep` once
  across the well.
- The well border warms to papaya on focus; the grab button and active card
  use `novaPressScale`.
- Active transfer: animated percent + shimmering progress fill.
- **Keyboard behaviour:** while the IME is visible the hero copy and art step
  aside, leaving the well centred above the keyboard. The well never leaves the
  composition, so focus survives the collapse. Submitting clears focus
  (`clearFocus(force = true)`), hides the IME immediately and again after
  120 ms (Gboard can re-show it after the search action), then the hero returns.
  Back also restores the hero because the collapse is gated on
  `WindowInsets.ime.getBottom(...) > 0`, not on focus alone.
- The compact/scroll layout decision uses
  `LocalWindowInfo.current.containerSize`, not the IME-inset content height:
  switching branches while the keyboard opens would remount the well and drop
  focus (observed and fixed during this pass).

### Downloads

- Count tabs animate container/content colours (Fast 180) and press-scale.
- Transfer cards press-scale, animate their percent, and the progress track
  animates width with a shimmer while the task is active and below 100%.
- Completed rows press-scale; empty Active/Queued notes use the compact
  illustration; an empty Completed list uses the `Library` vignette.

### Library

- Filter chips animate container/content colours and press-scale.
- The Vault pill and every `LibraryRow` press-scale.
- Empty library uses the `Library` art; a no-results search uses `Search`.

### Vault

- The lock sits inside `NovaPulseRing` (the only ambient loop in the app).
- The unlocked-empty state uses `NovaEmptyArtKind.VaultOpen` (open shackle), not
  a closed padlock.
- The papaya CTA press-scales at 0.98.

### Bottom navigation

- Selected tab: icon lifts to 1.08 and a 44 × 28 dp papaya wash pill settles
  behind it; both animate with `NovaMotion.Fast`/`Standard`.
- Unselected tabs stay flat; no bounce, no loop, no per-tab choreography.

## 4. Tokens

No new fonts, colours or bitmap assets were introduced.

- `NovaMotion.Fast` = 180 ms (chip/icon colour, press)
- `NovaMotion.Standard` = 220 ms (surface fade/expand)
- `NovaMotion.Emphasis` = 400 ms (progress, percent)
- bone canvas `#FBF9F5`, papaya `#FF5A1F`, action fill `#C2410C`
- clay well, pedestal, obsidian and night-ink tokens from `Color.kt`

## 5. Accessibility & privacy

- Existing 48 dp minimum touch targets are unchanged; `novaPressScale` adds no
  semantics and consumes no pointer events.
- `NovaEmptyArt` is a `Canvas` with no semantics: TalkBack skips it, and the
  adjacent title/subtitle still carry the message.
- Text-bearing controls keep their labels; the illustrated notes never replace
  the only textual explanation.
- All new animations honour `LocalReduceMotion` (platform "Remove animations" /
  transition scale 0). One-shot intros start at their final value; loops are not
  composed at all.
- Vault keeps `FLAG_SECURE` while open. A device `screencap` returns an empty
  file by design; this is expected, not a rendering failure.

### Focused a11y pass (2026-12-01)

The pass used the `fixing-accessibility` rules against the new surfaces and
found three state cues that were visual-only:

- **Home focus ring.** The original focused border was
  `novaPapaya().copy(alpha = 0.45f)` on the clay well, which composites to
  roughly **1.6:1** — below the 3:1 non-text contrast floor (WCAG 1.4.11).
  It now uses `novaPapayaFill()` in light (**4.5:1** on clay) and
  `novaPapaya()` in dark (**4.8:1** on night clay), at 1.5 dp. The focused
  well is visibly outlined above the keyboard in the device capture.
- **Selected filter/count chips.** The Downloads `CountTab` and the Library
  filter capsule showed selection only through the papaya fill and bold count
  pill. Both now expose `semantics { selected = selected }` so TalkBack reads
  the state instead of relying on colour.
- **Search placeholders.** The Home and Library hints are the fields' only
  visible labels; both moved from the decorative tertiary grey (≈2.6:1 on
  clay) to the AA body grey (≈4.7:1).
- **Touch targets measured on device:** Home grab 48×48 dp, Library Vault pill
  48 dp tall, filter chips and Downloads count tabs 48 dp tall, bottom-nav
  items 64 dp tall. No target regressed.
- The decorative vectors remain `Canvas` drawings with no semantics, so
  TalkBack does not stop on the hero art or the empty-state vignettes.

Not changed in this pass: the Compose `TextField` placeholder is exposed as a
child text node rather than as the edit box's formal label. A proper
`label`/`BasicTextField` treatment is a follow-up if a TalkBack pass shows the
hint is not read before the field.


## 6. Verification

- Unit tests: **56 suites / 511 tests / 0 failures / 0 errors / 0 skipped**
  after the storage and audio-track work landed.
- Debug APK **35,097,121 bytes**; release APK **9,394,630 bytes**.
- `:app:lintDebug`: **0 errors, 226 warnings, 4 hints**. The new files add no
  lint errors; the only warning in a touched screen is the pre-existing
  `ModifierParameter` on `HomeScreen`'s signature.
- Device: Realme RMX3370 (Android 13, 1080 × 2400), light and dark themes.
- Keyboard flow verified on device: tap well → hero collapses, well above IME;
  Back → hero expands; submit → IME hides (immediate + delayed fallback).
- Focused search well captured on device with the new high-contrast ring and
  body-contrast hint: `docs/screenshots/motion_2026-12-01_home_focus.png`.
- Empty states, filter chips, count tabs, nav selection and Vault pulse ring
  inspected on device. Vault screenshots are intentionally blocked by
  `FLAG_SECURE`.
- Selected-state semantics verified on device after the ADB reconnect.
  `uiautomator dump` on the Downloads screen shows the active `CountTab`
  (`Active`) exposing `checkable=true, checked=true` while `Done` and `Queued`
  stay `checked=false`; the Library screen shows the same for the `All` filter
  chip. Compose maps `selected` to the checkable/checked accessibility state,
  so TalkBack announces the current segment instead of relying on colour. The
  bottom-nav `Downloads`/`Library` items already reported `selected=true`.
- Placeholder `contentDescription` experiment stays reverted: the hint remains
  a child text node. No duplicate focus stop was observed in the post-revert
  dumps; the formal field label is still the documented follow-up.


## 7. Known limits

- Reduced-motion rendering was verified by code path, not by toggling the
  platform setting during this run. A manual pass with "Remove animations" on
  is recommended before release.
- Motion is not covered by instrumentation tests; unit tests cover parsing,
  download, vault and state logic only.
- The Vault screen cannot be captured for store screenshots while `FLAG_SECURE`
  is active; capture from a build variant that clears the flag if marketing
  shots are needed.

## 8. Files

- `core/designsystem/components/NovaMotionComponents.kt` (new)
- `core/designsystem/components/NovaEmptyState.kt`
- `feature/home/HomeScreen.kt`
- `feature/downloads/DownloadsScreen.kt`
- `feature/library/LibraryScreen.kt`
- `feature/vault/VaultScreen.kt`
- `navigation/NovaNavHost.kt`
