# NOVA — Mobile App UI Design Review (mobile-app-ui-design, 2026-11-21)

> **Palette note (2026-12-05):** The orange/papaya palette references in this
> dated review are historical. The shipped app uses Graphite + Lime; see
> [design/DESIGN.md](design/DESIGN.md). Flow, accessibility and verification
> findings still apply.

## 1. Primary task & users

**Primary task:** “User opens NOVA to browse or paste a link, detect a downloadable
video, and save it — then play/share it — in under 60 seconds.”
**Secondary user:** the same user in a later session, scanning the library/vault to
recover or manage a saved file. No conflicting stakeholder on this screen.
**Success signal:** a completed transfer appears in Downloads/Library with a real
file path and a Play/Share action.

## 2. Flow / screens

Home (paste/sniff) → Browser (detect) → Download options sheet → Downloads (progress) →
Library (saved media) → Player (play/share/rename/delete). Settings sub-flow:
Settings / Browser settings / Notification settings / Background setup / Vault.

## 3. Platform baseline

Android + Material 3 Expressive. Bottom navigation 5 slots, 48dp targets, 8dp target
spacing, tonal surfaces with soft lift shadows rather than heavy blur, system bars
respected. No FAB where the address-bar Sniff button already owns the single primary action.

## 4. Hero value + one main action per screen

| Screen | Hero value | Single main action |
|---|---|---|
| Home | “Nothing downloading right now” / real transfer count | Sniff (paste link) |
| Browser | Detected media card | Download now |
| Downloads | Aggregate speed / Turbo card | Pause All or download button |
| Library | Downloaded file count + ready badge | Open file |
| Player | Cinematic poster + 0:00 / 1:00 | Play (single control) |

Complex data (bytes, ETA, storage, stats) is reduced to one value + a next step; the
full evidence stays one tap away in details.

## 5. States covered

- Empty: Home transfer card, browser history, vault empty state, downloads empty state —
  each names the next action.
- Loading: browser WebView progress, player spinner while controller binds.
- Error: download failure row with Retry action; sanitized source (no raw IP:port).
- Success: completed notification + download details “File saved on this device”.
- Data/progress: determinate notification progress + text %, Turbo speed, storage meter,
  filter chips with inline counts, quality badges + Ready.

## 6. Accessibility decisions (checked against `accessibility-checklist.md`)

- 48dp touch targets on nav slots, chips, action pills, icon buttons; nav content height 68dp min.
- Text contrast: `#AE3200` accent text (6.45:1 on white), `#541400` ink on papaya fills,
  near-black ink on brand orange. Brand `#FC6A28` fill is not used for small white text.
- Selection is **not colour-only**: filled icon + bold label on nav, check icon + semibold
  on shared chip (verified in `NovaChip`).
- Progress bars carry text values (%, bytes, speed), status has text labels (Completed, Ready).
- **Reduced motion:** `navigationAnimationMillis()` reads Android
  `TRANSITION_ANIMATION_SCALE`; scale 0 → all navigation/colour tweens become instant.
  Verified on-device: with animation scale 0, an immediate dump after tapping Downloads
  already shows the Downloads title and selected slot (no mid-animation frame).
- Decorative icon-only glyphs use `contentDescription = null`; actionable icons have labels.
- Dark mode uses its own tokens; dark text ink is overridden for legibility on warm dark cards.

## 7. Token sheet (names, not raw values)

- Type: **Google Sans** (bundled 400/500/600/700, SIL OFL 1.1) app-wide via
  `NovaFontFamily`; `NovaTypography` covers Material roles, `NovaSerifDisplay` is a legacy
  name that now resolves to the same Google Sans SemiBold, `NovaMicroCaptionText` (10sp
  uppercase 0.06em), `NovaStatMetricLarge/Small`.
- Roles: `novaBoneCanvas()` (canvas), `novaCardPedestal()` (white card), `novaClayWell()`
  (recessed well), `novaPapaya()` (accent fill), `novaPapayaInk()` (text on accent),
  `novaAccentText()` (AA accent text), `novaObsidian()` (inverted hero).
- Spacing: `NovaSpacing.xs/sm/md/lg/sectionGap(28)/modulePadding(20)/screenMargin(20)/bottomBarClearance(96)`.
- Shape: capsule `RoundedCornerShape(50)` for the nav; 20dp card radius; 16dp input radius.

## 8. Consistency & deliberate deviations

- Internal: same tokens, words and CTA placement across all 12 screens; sub-routes map to
  parent tabs so highlight never lies; details/sheet sanitize source identically.
- External: Android navigation/back conventions, 48dp targets, M3 role pairing.
- **Deliberate deviation:** the app keeps a System/Light/Dark appearance toggle because the
  user-supplied design kit and Figma reference require it; the skill prefers system-only
  appearance. Recorded here rather than silently breaking the design source.
- **Deliberate deviation:** five nav slots (skill says 3–5 — still within range) and a
  floating capsule rather than a docked M3 nav, per the user's reference image.

## 9. Verification plan (two channels)

Screens already captured and gated on unique a11y markers + palette fractions:
`neo_luxe_after/` (Home/Browser/Downloads/Library + nav states) and `neo_luxe_rest/`
(Settings, Browser settings, Notifications, Background setup, Vault, Player, Details).
Vision checks were narrow pass/fail per item; PIL supplied palette fractions and geometry.

**P0 (all verified on-screen):** palette tokens landed; no white band behind nav; nav solid
white capsule with filled-icon/bold-label selection and no square flash; detail routes
highlight parent tab; sanitized source in details/sheet.

**P1 (verified on-screen):** 48dp targets, filled/outline icon pairs, empty states with CTA,
progress text values, counter/row consistency in Library, poster/title/Play separation in Player.

**P2 (verified on-screen at `font_scale=2.0`):** Home, Downloads and Settings recaptured;
title/eyebrow/search hint/trending subtitle, Turbo caption, filter chips, storage text,
theme cards and nav labels are readable with no hidden meaning or overlap. Nav labels wrap
mid-word by design (zero-width break) — not clipped. Dark mode with Increase Contrast +
Reduce Transparency on a real device remains code-level/unverified.

**Not captured:** Download options sheet (needs live detected media); physical device
`ZD222LK47X`; dark theme variants. Report as not verified, not as pass.

## References used

`mobile-app-ui-design/SKILL.md`, `references/android-m3-expressive.md`,
`references/accessibility-checklist.md`, `references/visual-verification.md`,
`mobile-ui-visual-qa/SKILL.md`. Concept reference (user nav image) was measured, then
styled with NOVA tokens; pixel assets/fonts were not copied.
