# UI Consistency Fix Spec — 7-screen redesign (2026-11-21)

Evidence: `C:\Users\AD\Desktop\NOVA_UI_Screenshots\audit_20261121\inconsistency\_small\`
(home.jpg, browser.jpg, library.jpg; downloads capture was blocked by emulator gesture drift —
use code review for the Downloads card note below).

## P0 — cross-screen consistency (fix all)

1. **Warm canvas everywhere.** Library has a warm peach canvas; Home and Browser are
   white/cool gray. All four screens must paint the same root background using the existing
   `novaWarmCanvas()` token (`core/designsystem/Color.kt`: light `#FFF7F0`, dark `#1C1815`).
2. **One card-surface family.** Library mixes warm peach (vault) with cool blue-gray
   (search/media/storage); Home uses flat cool-gray cards + one white trending card. Add one
   shared warm card surface/color helper in `core/designsystem/**` and use it for every card
   on all screens; keep the dark Turbo card explicitly dark in both themes.
3. **One chip/badge language.** Library: `All 2` is a real orange chip while `Videos 2`,
   `Audio 0` are bare text. Home: `7 Day Saver` / `Suggested portal` are peach pills but
   `70%` / `0 Live` are bare orange text; portal labels wrap ("You/Tube", "Tik/Tok",
   "Face/book"). Use `NovaBadge` / `NovaChip` consistently, single-line labels, selected vs
   unselected states with identical shape/padding.
4. **One type scale + casing.** "Shortcuts" vs "RECENT HISTORY", very heavy black headings vs
   small gray labels. Use MaterialTheme.typography with one heading style and one casing rule
   for section titles; warm ink instead of near-black where the design calls for it.

## P1 — per-screen polish

5. **Home:** portal row labels single-line; even vertical rhythm; bottom nav must not cover
   the Curated Trending title/CTA (increase scroll bottom inset).
6. **Browser:** remove the competing second oversized orange NOVA hero OR make it the single
   brand voice; warm the address bar and bottom browser toolbar to match the canvas; even
   spacing so the empty gap below Recent History is not excessive.
7. **Library:** complete unselected chip containers; unify search/media/storage card fills;
   even gaps between search → chips → vault → media → storage; keep quality badge + Ready.
8. **Downloads:** dark Turbo Engine card must stay dark in light theme (currently
   `surfaceContainerHighest` resolves to light gray) — use the shared warm-dark card token.

## Guardrails
- Each agent owns ONLY its assigned file(s) + its existing `values/design_*_strings.xml`.
  Design-system agent owns ONLY `core/designsystem/**`. No `strings.xml`, no gradle, no
  engine/Room, no navigation changes, no new dependencies, no new routes.
- Keep public composable signatures, 48dp touch targets, real Room/engine data, and all
  previously verified behavior (detection clearing, keyboard hide, confirm dialogs).
- Do NOT run gradle; parent builds and verifies. Apply edits early.
- Verification: rebuild + tests, fresh screenshots per screen, downscale to ~400px, vision
  re-check the exact defect list above.
