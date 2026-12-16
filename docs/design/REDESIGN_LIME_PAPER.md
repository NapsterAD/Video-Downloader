# Lime Paper - NOVA redesign brief

**Status:** Direction approved (option B: dark default). **Phase 1 landed 2026-12-06**
(tokens + type), **Phase 2 landed 2026-12-06** (hardcoded colours onto semantic
tokens) and **Phase 3 landed 2026-12-06** (state completeness); phases 4-6 are still
planning-only and approval-gated. No layout recomposition, IA or route change has
been made.
**Source:** Draftbit `mobile-taste-skill` (`mobile-redesign-app`, `redesign-protocol`,
`review-rubric`, `tells`). Photo reference: `C:\Users\AD\Downloads\1872.jpg` (Fineed
job-portal UI kit). Sampled accent: `#CEEB48`.
**Stack adaptation:** the skill targets React Native/Expo. NOVA is Kotlin/Compose, so
the App Read, Nav Read, dials, tells, Trunk Test and phase order apply; the RN code
recipes do not.

## Starting point

- Baseline: Design **A-**, Slop **A**, 16 findings fixed, **F-010 open** (landscape
  Home keeps the URL field below the first screenful). No high-impact finding open.
- Mode: **Overhaul** of the visual language. IA, routes, content, Vault rules and
  G1-G14 behaviour stay.
- The starting palette was already close to the photo: lime `#C6F432`, light canvas
  `#F5F6F1`. The real work is type confidence, composition, surface discipline and
  using lime as a fill instead of a tint. Phase 1 has since applied the target tokens
  below.
- Dark remains the default (option B). Light and AMOLED remain complete peers.

## App Read

```text
APP READ: utility/tool (browser + media downloader) for Android users
saving video/audio from the web, calm editorial language, leaning
Compose + native chrome.
platforms: Android first-class (no iOS/web)
posture: unified-brand
```

The usage scene is one-handed, task-first: paste a link, choose a format, download,
play or keep. The design must communicate trust and file clarity, not lifestyle.

## Three dials

| Dial | Value | Reason |
|---|---:|---|
| `DESIGN_EXPRESSION` | 6 | Branded content, native navigation chrome. Photo confidence without utility-app noise. |
| `MOTION_INTENSITY` | 3 | Press feedback, sheets and progress only. No decorative entrances. |
| `VISUAL_DENSITY` | 4 | Airy photo margins, but Downloads/Library must stay scannable. |

## Nav Read

```text
NAV READ
platforms: Android
tabs (5): Home · Browser · Downloads · Library · Settings

Home        → grab link / clipboard / live transfer
Browser     → start page, tabs, history, browser settings
Downloads   → active / queued / completed, download details
Library     → list/grid, search, filters, Vault entry
Settings    → appearance, downloads, permissions, storage/privacy,
              notifications, browser settings

fullscreen: Player
sheets: download options, playlist options, duplicate dialog
deep links: download_details/{taskId}
android back: default pop; player preview clears state
max taps to any core screen: 2
```

**Audit:** PASS. Five tabs is the ceiling; labels are visible; no FAB, no nested tabs,
one header owner, explicit sheet closes and back parity.

**Documented exception:** the skill's default rule says no Settings tab. NOVA has no
profile/account surface, so Settings stays a peer destination. Navigation is **not**
restructured in this redesign. Moving Settings behind a Home header gear would be a
separate, approval-gated change with a route/deep-link diff.

## Direction: Lime Paper

NOVA should read like a printed media catalogue, not a settings panel: warm paper in
Light, graphite paper in Dark, one acid-lime flood, near-black ink on lime, hairline
structure, oversized headings, pill affordance, media-first cards.

**Signature element:** the lime grab panel on Home and Browser. A full-width lime
surface, black URL field and black circular go action. It is the one bold move on
that screen.

**Per-screen rule:** at most one bold move. If the grab panel is bold, the cards stay
neutral. If Resume is lime in Library, filters and badges stay neutral. This is the
accent budget.

**No:** gradients, glassmorphism, card stacks with shadows, tinted icon chips, badge
confetti, emoji, three-slide onboarding.

## What to take from the photo, what to refuse

| Photo element | Verdict | NOVA translation |
|---|---|---|
| Full-bleed lime splash + black wordmark | Take | Lime splash / first-run hero with the NOVA wordmark |
| Oversized left headings, tight leading | Take | 32sp hero, 28sp tab-root H1; not every screen |
| Pill inputs + lime CTA + black circular arrow | Take | URL field, grab action, onboarding CTA |
| White surfaces, hairline borders, no card shadow | Take | 1dp outline cards, 0dp elevation |
| 2-column job cards | Translate | Library 2-column media grid; Downloads stays list-first |
| Profile gradient cover (orange/blue) | Refuse | Solid obsidian Vault header; no gradient |
| Social login row | Refuse | No auth in NOVA; no brand-coloured buttons |
| Three-slide illustrated onboarding (tell #31) | Refuse | One value-first setup screen: Paste, Pick, Keep |
| 10-11sp labels | Refuse | Minimum 12sp, body 16sp, 48dp targets |
| 20-24dp radius on every control (tell #11) | Refuse | Cards 20, thumbs 16, controls 28 pill, chips 12 |
| Four-tab nav with Profile | Translate | Existing five-tab utility nav stays |
| Illustrations of people | Translate | Two-colour geometric link/file diagrams only |

The photo's strongest lesson is one accent, black ink, white paper, bold type, quiet
everything else. Its biggest trap is inconsistency across the 12 screens: different
radii, heading alignments and CTA placements. A production system needs one rule.

## Token delta (Phase 1, applied 2026-12-06)

The "before" column records the previous contract. Applied values now live in
`Color.kt`, the XML splash/launcher mirrors and [design-tokens.json](design-tokens.json).

| Token | Before | Applied | Reason |
|---|---|---|---|
| `NovaLime` / accent | `#C6F432` | `#CEEB48` | Photo-sampled, slightly softer acid lime |
| `NovaOnAccent` | `#11140A` | `#11140A` | Keep; 13.83:1 on the new lime |
| Light canvas | `#F5F6F1` | `#F7F7F3` | Warmer paper ground |
| Light surface | `#FBFBF7` | `#FFFFFF` | Photo uses clean white cards |
| Light surface high | `#ECEFE4` | `#EEEFE8` | Quieter well against white |
| Light text | `#14170F` | `#0E100C` | Near-black ink, 17.81:1 |
| Light secondary | `#5C6158` / `#6B7066` | `#64695D` | One muted ink, AA on every light neutral |
| Light outline | `#DDE1D5` | `#E1E2D8` | Hairline, one step softer |
| Light accent text | `#4D6B00` | `#4D6B00` | Keep; 5.72:1 on paper |
| Warning / error | `#F5B94A` / `#FF6B6B` | unchanged | Dark tints stay; light inks stay |
| Graphite canvas / surfaces | `#0F1113` / `#171A1D` | unchanged | Dark remains default |
| AMOLED | `#000000` / `#0A0A0A` | unchanged | Deliberate OLED choice |

Measured: lime on graphite `14.06:1`, ink on lime `13.83:1`, accent ink on paper
`5.72:1`, body ink on paper `17.81:1`, warning ink `5.52:1`, error ink `6.09:1`.
Secondary ink is `5.26:1` on paper, `4.91:1` on the well and `4.54:1` on the highest
neutral. The brief originally proposed `#6C7166`; that measured only `4.33:1` on the
well and `4.03:1` on the highest neutral, so it was darkened to `#64695D` before
landing. Lime remains a fill on light; small lime text uses `#4D6B00`. White on lime
never.

## Phase 2 delta (applied 2026-12-06)

No token values changed; only their definition site. AMOLED, player/Vault media
chrome, sheet scrim and shimmer now have named tokens in `Color.kt`, and every
`Color(0x...)` literal was removed from feature/navigation code. The player and
Vault photo viewer stay black in Light, Dark and AMOLED. `NovaTokenAuditTest`
enforces the boundary; [design-tokens.json](design-tokens.json) 1.2.1 mirrors the
new roles.

## Phase 3 delta (applied 2026-12-06)

The state audit found most screens already owned their contracted rows; the gaps
were closed rather than re-implemented. No engine/data logic changed.

- **Downloads:** a first-load shimmer waits for the first Room emission, so the
  `emptyList()` placeholder can no longer flash as "no downloads". A true zero
  state now explains the screen and offers one "Open browser" action.
- **Library:** a blank query on an empty type filter names the filter ("No videos
  yet" / "No audio yet") instead of `No results for ""`; a search miss gets an
  explicit "Clear search"; the empty states offer "Open browser".
- **Library delete:** a file the app cannot remove keeps its row and raises an
  honest failure banner instead of silently reappearing.
- **`NovaEmptyState`:** the optional action slot already promised by
  [COMPONENTS.md](COMPONENTS.md) now exists, and the component scrolls instead of
  clipping on small screens or at 200% text.
- Vault, Home, Browser, Settings and Download details already met their
  [SCREEN_STATES.md](SCREEN_STATES.md) rows. The one remaining Details gap (a file
  deleted outside the app) is explicitly deferred there to data-layer
  reconciliation, outside this visual phase.

## Type delta (Phase 1, applied 2026-12-06)

Google Sans stays. The scale was already editorial; Phase 1 tightened the display
voice and raised the accessibility floor.

| Role | Before | Applied | Change |
|---|---|---|---|
| Editorial display | 28/34, 600 | 28/31, **700** | Heavier photo-like heading, tighter leading |
| Editorial display large | 32/38, 600 | 32/36, **700** | Heavier hero, tighter leading |
| `labelSmall` | 11/16 | **12/16** | Minimum visible size |
| `microCaption` | 10/12 | **12/16**, tracking 0.4 | Readable uppercase eyebrow |
| Body large / medium | 16/24, 14/20 | unchanged | Already accessible |
| Stat metric | 24/28, 700 | unchanged, tabular figures | Align counts in dashboards |

`maxFontSizeMultiplier` stays 1.3 on custom chrome text; body text stays unbounded.

## Shape, spacing, elevation

- Grid 4/8; screen padding 20; section gap 24/32; row 72; touch 48.
- Radii: cards 20, thumbnails 16, controls 28 pill, chips 12, sheets 28 top,
  micro wells 8. Locked set `{8,12,16,20,24,28}`.
- Cards use 0dp elevation plus a 1dp outline. Shadow only for the bottom bar, sheets
  and the mini-player.
- One line-icon family, 24dp, 1.75-2dp stroke. No emoji, no tinted square chips.
- Motion 180-220ms, `FastOutSlowIn`, press scale 0.98 or ripple; no list entrance
  animations; reduced motion honoured. Haptics only for meaningful outcomes.

## Phases

Phase 1 is **done** (2026-12-06), Phase 2 is **done** (2026-12-06) and Phase 3 is
**done** (2026-12-06). Phases 4-6 remain approval-gated.

| Phase | Lever | Scope | Won't change |
|---|---|---|---|
| 1 (done) | Tokens + type/spacing | `Color.kt`, `Type.kt`, `Theme.kt`, XML mirrors; contrast tests and token mirror | Layout, IA, behaviour |
| 2 (done) | Colour onto semantic tokens | Hardcoded colours, status inks, nav/player/Vault; light and AMOLED parity | Routes, features |
| 3 (done) | State completeness | Home, Browser, Downloads, Library, Details, Vault, Settings: skeleton, empty, error, offline, refresh | Data logic |
| 4 | Press + motion layer | Ripple/scale, 180-220ms, reduced motion, haptic vocabulary | No new dependencies |
| 5 | Screen recomposition | Home, Browser, Downloads, Library, Settings, Player, Vault, Details, onboarding | No feature changes; G1-G14 preserved |
| 6 | Navigation | Skipped: audit passes | Tab order, deep links |

Risk governor: 40 fixes maximum per run; stop and report above 20% risk. A new issue
found mid-phase becomes a finding, not a detour. Each phase ends with a checkpoint,
before/after evidence and a short summary.

## Screen map

| Surface | Photo-derived move | Guard |
|---|---|---|
| Splash | 2.05s cold-start beat: full-bleed lime canvas, breathing ring with NOVA centred inside it, letter-stagger wordmark, dark ribbon with a lime arrow orb, curtain sweep, then the wordmark docks on the real Home header and cross-dissolves; the Android 12+ system splash shares the lime canvas with a transparent icon | Reduced motion skips the intro; system bars track the lime/curtain phases; no white flash |
| First-run setup | One value-first screen, three-step diagram, lime Continue, Skip | Permission prime at first download |
| Home | 32sp hero, lime grab panel, URL pill, black arrow, one live-transfer card | No stat triplet, no greeting header |
| Browser start | 52dp address pill, lime go circle, shortcuts, history by date, real empty state | Existing tabs/history/privacy |
| Browser page | Minimal top bar, neutral tab count, 48dp bottom toolbar | WebView, ad block, desktop mode, interception |
| Downloads | 28sp H1, one summary line, neutral filters, lime progress rails | Pause/resume/cancel, details, storage warning |
| Download details | Status timeline, metadata table, lime primary, outline secondary | Retry/open/share, real task state |
| Library | 28sp H1, search pill, neutral filters, 2-column media grid, Resume as the one lime signal | Search/filter/sort, Vault entry, no Ready marker |
| Player video | Obsidian stage, lime transport/seek, portrait "Now playing", queue sheet | G1-G14, landscape, PiP, subtitles, speed |
| Player audio | Clear title, bottom transport, dark glyph on lime artwork | Existing audio-only behaviour |
| Mini-player | 28dp capsule, hairline, 24dp artwork, one-line title, thin progress | Drag, dismiss, IME hiding |
| Settings root | 24sp title, grouped sections, outlined 24dp glyphs, destructive last | All routes and settings wiring |
| Appearance | Four theme tiles, lime outline/check on the selected tile, discrete 90/100/115/130% lime-rail text slider | DataStore persistence; dark default stays |
| Downloads settings | Grouped switches, folder row, Wi-Fi/concurrency controls | Every setting remains wired |
| Permissions | Line icons, neutral status chips, lime only for the needed action | Intent-time priming; Android limits |
| Storage & privacy | One big number plus thin rail, warning at 85%, Vault row, clear data last | Real totals, confirmation, Vault boundary |
| Notification settings | Grouped channel rows, native switches, real previews | No dead settings |
| Browser settings | Grouped rows, native switches, clear-data action | Search engine, cookies, ad block wiring |
| Vault | Solid obsidian header, lime unlock/add, tree rows, 24dp icons | Crypto, backup exclusion, `FLAG_SECURE` |
| Download options sheet | 28dp top corners, format tiles, lime outline on selected, sticky lime CTA, explicit X | Format/quality/subtitle/preview logic |
| Playlist sheet | Same shell, checkboxes, sticky CTA | Playlist selection and output profile |
| Duplicate dialog | Native alert, clear actions | Duplicate handling behaviour |
| Bottom nav | 28dp floating capsule, hairline; selected destination expands to a lime pill with on-accent icon + label, others icon-only | Five routes and tab-root reset |
| Top bars | 56dp, title 20-22sp, 48dp back, no duplicate in-content title | Android back parity |

## Guards

- No hardcoded hex outside theme files; token audit.
- One accent, one gray ramp, one radius scale, one icon family.
- No gradients, card shadows, tinted icon chips or emoji.
- No visible text below 12sp; 48dp targets.
- No three-slide onboarding, no greeting header, no dead settings.
- No em or en dashes in visible strings; the one `Android 8-9` range becomes
  "Android 8 and 9".
- Every data screen owns skeleton, empty, error, offline and refresh states.
- Permissions are primed at the moment of intent, never on mount.
- Dynamic Type 1.3x/1.5x/2.0x; TalkBack labels; Vault screenshots remain blocked.
- No new dependencies, no weakened tests, no silent route or token-name changes.

## Verification

1. Re-run the rubric on device after each phase; report the delta against **A- / A**.
2. Target: no high-impact finding open, Design **A**, Slop **A**, F-010 closed.
3. Trunk Test on every tab root and one deep-linked detail screen.
4. Screenshots: Dark (default), Light and AMOLED across Home, Browser, Downloads,
   Library, Settings, Player and Details; Vault XML only.
5. Device checks: keyboard, splash, scroll performance, 1.3x font scale, edge-to-edge.
   Anything not run is reported as not verified, not assumed.
6. `git diff --check`, BOM/CRLF, docs/security profiles, unit/lint/assemble.
7. No commit, tag, signing, publish or deploy without explicit authorization.

## Open decisions

1. **F-010:** fix landscape Home in Phase 5, or keep it deferred.
2. **Illustration set:** approve the two-colour geometric system, or stay text-only.
3. **Lime flood budget:** approve the lime grab panel and lime progress rail as the
   two recurring bold moves; everything else neutral.

## Next gate

Phases 1-3 have landed and this document plus [DESIGN.md](DESIGN.md) are the applied
token, type and state contract. Phase 4 (press feedback and the motion layer) needs
a separate, explicit go-ahead.
