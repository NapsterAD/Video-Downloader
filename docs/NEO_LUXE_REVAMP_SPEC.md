# Neo-Luxe Editorial Revamp — Spec (Stitch/Dribbble kit, 2026-11-21)

Authoritative kit (read-only, already on disk):
- System: `stitch_dribbble_ui_revamp/stitch_dribbble_ui_revamp/neo_luxe_mobile_editorial/DESIGN.md`
- Screen mockups (HTML, exact layout + tokens — read fully):
  - Home → `nova_discover_home/code.html`
  - Browser/sniffer → `nova_browser_sniffer/code.html`
  - Downloads → `nova_downloads_manager/code.html`
  - Library → `nova_media_library/code.html`
- Current-app captures for "before": `179515567038*_*.png/screen.png` (720×1600)

This kit is the user's chosen direction — follow its layout and palette closely at
**pattern level** (no asset/font file copying). The shipped display type is Google
Sans; the kit's Newsreader serif is deliberately not bundled.

## Palette (Neo-Luxe Editorial)

| Role | Hex |
|---|---|
| Canvas / root | `#FBF9F5` warm bone |
| Card pedestal | `#FFFFFF` |
| Recessed well / chip field | `#F4EFEA` warm clay |
| Deep primary (accent TEXT, AA on bone/white) | `#AE3200` |
| Electric papaya (interactive FILLS, icons) | `#FF5A1F` |
| On-papaya ink (button labels) | `#541400` |
| Obsidian (inverted hero cards, active nav) | `#121316` |
| Text primary / secondary / tertiary | `#121316` / `#6D6A66` / `#9B9690` |
| Success / warning | `#178C58` / `#DE8B0E` |
| Ghost borders / dividers | `rgba(18,19,22,0.05–0.06)` |

Contrast rule: small orange TEXT uses `#AE3200`; `#FF5A1F` is reserved for fills,
icons and large glyphs. White-on-papaya is borderline — use `#541400` ink on papaya fills.

## Typography & shapes

- Screen-title/display: Google Sans (`NovaSerifDisplay` token; the historical name
  is kept for source compatibility), 28sp, weight 500.
- Body/UI: existing sans (Plus Jakarta stand-in), 13–16sp.
- Micro-caption: 10sp, weight 600, uppercase, letterSpacing 0.06em.
- Stat metrics: 15–24sp weight 700–800, single line.
- Cards 20–24dp radius with 1dp ghost border; pills `CircleShape`; inputs 16dp radius.

## Per-screen mapping (read the matching code.html first)

- **Home**: editorial display greeting/title, clay search well, white module cards with
  micro-metric pills, papaya primary FAB/CTA, generous 28dp section gaps.
- **Browser**: bone canvas, clay address bar, white shortcut/history cards, ghost dividers;
  keep WebView + verified sniffer behavior untouched.
- **Downloads**: white module cards, micro-metric stat tiles, obsidian hero card for the
  engine, pill filter chips with inline counts; keep real StatFs/Room data + dialogs.
- **Library**: display header, clay search, filter pills, ledger-style media rows with 44dp
  icon wells, vault card, storage stat tile; keep real Room data + actions.

## Crew ownership (disjoint files only)

1. Design system: `core/designsystem/**` — Neo-Luxe palette + display token + micro-caption
   + stat styles + ghost-border card helper; public signatures intact.
2. Home: `feature/home/HomeScreen.kt` (+ own `values/neo_home_strings.xml` if needed).
3. Browser: `feature/browser/BrowserScreen.kt` (+ own strings file).
4. Downloads: `feature/downloads/DownloadsScreen.kt` (+ own strings file).
5. Library: `feature/library/LibraryScreen.kt` (+ own strings file).

## Guardrails

- Working tree is clean at `9e15d59`; another collaborator may edit concurrently — never
  stash/reset/revert; minimal targeted edits only.
- No gradle, no engine/Room/ViewModel changes, no navigation changes, no new dependencies.
- New strings ONLY in the agent's own new `values/neo_<area>_strings.xml`; never the shared
  `strings.xml`.
- Preserve all real data, 48dp targets, confirm dialogs, verified behavior (sniffer
  clearing, keyboard hide, route hooks).
- Vision endpoint is currently 404 — do not attempt image review; the parent verifies via
  build/tests + a11y markers + PIL palette sampling and reports it as quantitative-only.
