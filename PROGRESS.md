# Progress — NOVA

**Updated:** 2026-12-16
**Verified revision:** `78c01203e091776636612421d80228a84e0ade8f` + uncommitted B1
Vault/UI and Lime Paper Phase 5 work (the tree is intentionally dirty; do not
reset or stash it).
**Current focus:** Lime Paper Phase 5 (screen recomposition) is applied and gated,
awaiting owner approval before any commit, tag, signing, publish or deploy.
Phases 1-3 remain verified. Release remains gated by the owner decisions on
signing, the `MANAGE_EXTERNAL_STORAGE` policy and GPL notices (R-001, R-002,
R-007).

## UI and UX review (2026-12-16)

The [audit and requirement mapping](docs/design/UI_UX_AUDIT_2026-12-16.md)
and [four design proposals](docs/design/NOVA_CONCEPT_2026-12-16.svg) cover
the working tree on `78c0120`. No application, test or protected file changes.
First recommended review covers locked multi-file moves, public restore
confirmation and pending original cleanup (FR-VLT-001/002/003, FR-LIB-002).
The proposals await approval.

- Fast baseline `20261216-105112-fast` passed debug assembly and secret scan
  but failed on ambiguous lint and unit task names. Explicit Full and Play
  debug tasks passed, each with 793 tests, none skipped, and 0 lint errors,
  267 warnings and 6 hints.
- Reviewed 13 Phase 5 device frames and checked the Full APK hash against
  the capture record. No attached hardware. The temporary API 37 emulator
  could not install the debug APK in three attempts and was closed.
  Fresh runtime, accessibility and tablet verification remain open.

## Lime Paper Phase 5 (2026-12-07)

Owner approved the Phase 5 slices ("karo"), which authorises implementation only.
The tree is not committed, staged or pushed.

**5A - identity.** Home now leads with one full lime grab panel, black URL well
and black go circle with a lime arrow; the hero copy collapses while typing or
while a transfer is active. Browser shows a 40dp lime go circle inside the
address well while a non-blank query is edited; the utility cluster steps aside
and IME Go plus the circle share one `commit()` path. Splash now uses the
approved kinetic intro (lime canvas, letter-stagger wordmark, ribbon/orb,
curtain and Home-header dock); the studio chrome is not imported.

**5B - lime dosage.** Downloads section actions are ink, completed rows no longer
repeat lime check badges (errors keep a badge), and completed thumbnail fallbacks
are neutral. Library defaults to the 2-column grid, sort is ink, thumbnail
fallbacks are neutral and Resume remains the single lime row signal. Browser
"Add shortcut", "See all" and Tabs history/new-tab/done are ink. Player queue
artwork wells are neutral, with lime reserved for the selected row.

**5C - finish.** Settings drill-downs use the outlined 24dp icon family. The
bottom dock keeps its 64dp height and 28dp shape but is outline-only, flat with a
1dp hairline and 2dp shadow; the selected destination expands into a lime pill
with an on-accent icon and label, while the other four stay icon-only. The
selected fill comes from `novaPapayaFill()` so it stays lime in every theme, and
the 12sp label floor keeps all five destinations visible at 200% text.
Appearance's text-size control is a discrete 90/100/115/130% lime rail
with an on-accent capsule thumb, white hairline, step ticks and endpoint size
cues. Display leading tightened to 28/31 and 32/36 in `Type.kt`, `DESIGN.md`,
`design-tokens.json` and the redesign brief; no colour token values changed.

Evidence (dirty tree on `78c0120`):

- `testFullDebugUnitTest`: 97 suites / 793 tests / 0 failures / 0 errors.
- `lintFullDebug`: 0 errors / 267 warnings / 6 hints. The two splash lint errors
  (API-29 `isNavigationBarContrastEnforced` restore guard, sheen indentation)
  were fixed; no new warnings.
- Docs gate: PASS (`20261207-030001-docs`). Security gate: PASS, 485 files /
  0 hits (`20261207-030001-security`).
- Full debug APK `131,086,004` bytes, SHA-256
  `465208C69DF15D904D67B7D6748F6AE804816CB6265972F0696234837B2039F0`
  (final splash + pill-nav build plus the lime launch theme; settings eyebrow
  removal included).
- Splash: the approved Splash Studio v2 motion only (lime canvas + breathing
  ring, letter-stagger NOVA, dark ribbon with lime arrow orb, curtain + sheen,
  wordmark docks on the real Home header, cross-dissolve; 2.05 s). NOVA now holds
  the exact centre of the 148dp breathing ring (previously 0.46h, visibly above
  the circle) and still docks to the real Home header. Device-checked at 100%
  and 200% Light after the centring fix, plus 100% Dark/AMOLED and 200% Dark/AMOLED
  before it: the fixed 44 dp wordmark clears the ribbon at 200%, system icons
  follow lime/curtain/theme phases, and reduced motion skips the intro. The
  Android 12+ system splash now shares the lime canvas (lime background,
  transparent splash icon, dark status/nav icons), so cold start shows one lime
  surface instead of a graphite/icon screen followed by the intro.
- Pill nav: selected destination is one lime pill with on-accent icon + label,
  other four icon-only, 12sp label floor; device-checked at 100% and 200% in
  Light/Dark/AMOLED (selected pill fits beside four slots).
- Device (RMX3370 the test device), 100% text: Light - Home, Library, Downloads,
  Browser, Settings, Appearance; Dark - the same plus Browser typing/Tabs and
  Player; AMOLED - Home, Settings, Appearance. At 200% text: Home, Library,
  Downloads, Settings, Appearance and Player. The media-heavy Player/Vault stage
  stays dark in every theme.
- 200% adaptations are deliberate: Downloads filters stack below 150% width,
  Library drops to one grid column, and the Appearance tile grid wraps 2x2.
- Not device-verified: Downloads true-zero and Library blank/filter-empty states
  need destructive data clearing; delete-failure, offline/error, tablet and the
  Vault photo viewer remain covered by unit/Compose tests or XML only. The fast
  gate still fails on pre-existing ambiguous flavored task names.
- Screenshot bundle: `build/reports/harness/20261207-phase5-redesign/`.
- No commit, tag, signing, publish or deploy.

## Lime Paper Phase 3 (2026-12-06)

The state audit found most contracted states already implemented; the real gaps
were closed without touching data logic, routes or features.

- **Downloads:** the first Room emission now gates the queue, so the initial
  `emptyList()` can no longer flash "no downloads". A true zero state explains the
  screen and offers one "Open browser" action.
- **Library:** a blank query on an empty type filter names the filter ("No videos
  yet" / "No audio yet") instead of `No results for ""`; a search miss keeps the
  query but offers "Clear search"; both empty states offer "Open browser".
- **Library delete:** a file the app cannot remove keeps its row and raises
  `library_delete_failed`; a batch reports once. Previously the row silently
  reappeared.
- **`NovaEmptyState`:** the action slot promised by `COMPONENTS.md` now exists and
  the component scrolls rather than clipping on small screens or at 200% text.

Evidence (dirty tree on `78c0120`):

- `testFullDebugUnitTest`: 97 suites / 793 tests / 0 failures / 0 errors.
- `lintFullDebug`: 0 errors / 264 warnings. Docs gate: PASS
  (`20261206-153018-docs`). Security gate: PASS, 485 files / 0 hits
  (`20261206-153024-security`).
- Full debug APK `131,085,588` bytes, SHA-256
  `9AF18611A29979AC0783FFC524880AC5FEF2EBC90E12CA5475FFD1F8D7C7423C`.
- Device (RMX3370): Library search miss for "zzz" shows
  `No results for "zzz"` with the ghost "Clear search" action; tapping it clears
  the query and restores the 6-video/4-audio list. Screenshot:
  `build/reports/harness/20261206-phase3-states/library-search-empty.png`.
- Not device-verified: the Downloads zero state and the Library library/filter zero
  states need the installed data cleared (destructive), so they are covered by
  `DownloadsScreenStateTest`, `LibraryScreenStateTest` and `LibraryEmptyStateTest`.
  Details' external-deletion case stays deferred in `SCREEN_STATES.md` to
  data-layer reconciliation, outside this visual phase.

## Lime Paper Phase 2 (2026-12-06)

Hardcoded colours moved onto semantic tokens without changing a rendered value.
The player and Vault photo viewer keep a deliberate dark stage in every theme.

- New tokens in `Color.kt`: AMOLED canvas/surface/well/wash/obsidian; media
  stage/ink/glass/border/track/divider; player sheet/muted/error; sheet scrim;
  shimmer highlight.
- Replaced literals in `Theme.kt`, `SettingsScreen.kt` (AMOLED preview),
  `PlayerChrome.kt`, `PlayerScreen.kt`, `VaultScreen.kt`, `DownloadOptionsSheet.kt`,
  `PlaylistOptionsSheet.kt`, `BrowserScreen.kt`, `DownloadDetailsScreen.kt`,
  `BackgroundSetupScreen.kt` and `NovaMotionComponents.kt`.
- `NovaTokenAuditTest` fails the build if a `Color(0x...)` literal appears outside
  `core/designsystem`; `NovaDesignSystemTest` asserts AMOLED and media-stage
  contrast (white on black, lime on black, on-accent on lime).
- Mirrors synced: `FigmaKit.kt`, `design-tokens.json` 1.2.1, `DESIGN.md`.

Evidence (dirty tree on `78c0120`):

- `testFullDebugUnitTest`: 94 suites / 784 tests / 0 failures.
- `lintFullDebug`: 0 errors / 266 warnings. Docs gate: PASS
  (`20261206-150841-docs`). Security gate: PASS, 482 files / 0 hits
  (`20261206-151007-security`).
- Full debug APK `131,082,624` bytes, SHA-256
  `C8D084E09758948E5AE190CC1117058DB6356C7972690314B92726F5D8ED08FA`.
- Device (RMX3370): Light canvas `#F7F7F3`, Dark `#0F1113`, AMOLED `#000000`,
  AMOLED card `#0A0A0A`, well `#141414`, wash `#1A2010`; player stage `#000000`
  in Light and Dark; download sheet scrim `#767674` over the Light canvas and
  `#0B0C0E` over a Dark card (black 52%). Screenshots:
  `build/reports/harness/20261206-phase2-tokens/`.
- Not device-verified: the Vault photo viewer (vault unset on this install; the
  screen is FLAG_SECURE, XML-only). Its stage tokens are invariant and covered by
  the unit test. Final device state: Dark, 100% text.

## Lime Paper Phase 1 (2026-12-06)

Option B is applied: the photo-derived "Lime Paper" tokens and type scale, with
**dark still default**. Brief and applied delta: `docs/design/REDESIGN_LIME_PAPER.md`.

- Lime `#CEEB48`; light canvas `#F7F7F3`, white cards, well `#EEEFE8`.
- Light ink `#0E100C`; one muted ink `#64695D` (AA on paper, well and highest
  neutral); outline `#E1E2D8`.
- Editorial display 28/32sp now weight 700; `labelSmall` and the uppercase
  micro-caption are both 12sp.
- XML splash/launcher colour mirrors, Figma mirror and `design-tokens.json` updated.
- Device pass (RMX3370, Android 13) surfaced three type-scale regressions, all fixed:
  the Downloads stat label "ACTIVE TASKS" became "ACTIVE"; navigation labels now
  hold a 12sp apparent floor (10sp at default scale before); Library stacks its
  section header and row stat column above 120% text (150% before) so "Downloaded
  Media" and the resume-time chip stop clipping at 1.3x.
- No IA, route, Vault or G1-G14 behaviour changed. Phases 3-6 remain approval-gated.
  The 2026-12-05 section below stays a historical snapshot.

Evidence (dirty tree on `78c0120`):

- `testFullDebugUnitTest`: 93 suites / 781 tests / 0 failures.
- `lintFullDebug`: 0 errors / 266 warnings / 6 hints.
- Security gate: PASS (481 files / 0 hits). Docs gate: PASS. Note:
  `check.ps1 -Profile fast` currently fails on the flavored `lintDebug` /
  `testDebugUnitTest` task names (pre-existing script ambiguity); the
  full-variant tasks above are the evidence.
- Full debug APK `131,082,624` bytes, SHA-256
  `7D856EDF412992603BAA47C74AD90C209CD04771F05AA90F4F775140B5CEC4E4`.
- Screenshots: `build/reports/harness/20261206-lime-paper-phase1/` — Light, Dark and
  AMOLED at default scale; canvas pixels sampled Light `#F7F7F3`, Dark `#0F1113`,
  AMOLED `#000000`. The 1.3x pass drove the fixes above; the fixed Library,
  Downloads and Home were re-shot at 1.3x and pass (resume chip and section title
  whole, nav labels fit). Device returned to Dark at 100% text.

## Graphite + Lime revamp (2026-12-05)

> Snapshot: the gates and APK hash in this section are the 2026-12-05 build. The
> final 2026-12-06 artifact and gates are in "Draftbit review fix slices" below.

The owner-selected **Graphite + Lime** palette is applied across the shipped UI.
Dark is the default; Light and AMOLED remain selectable. Lime is an action/signal
fill with on-accent ink (`#11140A`/`#14170F`), never white text. Small lime
text/icons on the light canvas use `#4D6B00` (5.66:1). The G1–G14 behavior and
the B1 Vault tree are unchanged. No commit, tag, signing, publish or deploy was
performed.

| Gate | Result |
|---|---|
| `:app:compileFullDebugKotlin` | PASS |
| `:app:testFullDebugUnitTest` | PASS — 92 suites / 776 tests / 0 failures / 0 errors / 0 skipped |
| `:app:lintFullDebug` | PASS — 0 errors / 265 warnings / 6 hints |
| `:app:assembleFullDebug` | PASS — 131,082,664 bytes, SHA-256 `2CAA372480C04A9AE338598AE28491B15C3BADDA206ED34A130BB22F560525E7` |
| `scripts/check.ps1 -Profile docs` | PASS — `build/reports/harness/20261205-234900-docs/` |
| `scripts/check.ps1 -Profile security` | PASS — 477 files / 0 hits (`build/reports/harness/20261205-233443-security/`) |
| `scripts/check.ps1 -Profile fast` | PARTIAL — pre-existing flavored `lintDebug`/`testDebugUnitTest` ambiguity; flavored equivalents above are authoritative |

Device evidence (RMX3370, `build/reports/harness/20261205-ui-lime-verify/`):

- **Dark:** Home, Downloads (stat strip, Active/Queued/Done, completed ledger),
  Library (list and filter pills), full player, Settings and Appearance render
  graphite surfaces with lime actions and on-accent ink.
- **Light:** Home, Downloads, the player and download details render the light
  canvas with `#4D6B00` small text/icons; lime fills keep dark ink. The player,
  Vault PIN card and details hero stay obsidian and use raw `NovaPapaya` so the
  accent remains 14.8:1 instead of the ~3.1:1 deep lime on graphite. No
  white-on-lime or lime-on-light small text was observed.
- **Appearance:** System / Light / Dark / AMOLED are present, Dark is selected and
  persists across relaunch; unknown stored values fall back to Dark.
- **Vault:** `FLAG_SECURE` blocks screenshots, so the obsidian Vault surfaces are
  covered by code review and unit tests only.

Contract and tests: `docs/design/DESIGN.md`, `docs/design/design-tokens.json`;
`NovaDesignSystemTest` asserts the lime identity and the WCAG pairs;
`SettingsDataStoreTest` asserts the Dark default. Legacy token names
(`NovaPapaya*`, `NovaOrange*`, `NovaWarm*`, `NovaNight*`) are retained as aliases
so the revamp stays source-compatible.

## Draftbit review fix slices (2026-12-06)

The three approved slices are applied across the uncommitted tree: player cluster,
color/state budget and browser/surface polish. Review findings F-001–F-009 and
F-011–F-017 are resolved; F-010 (landscape Home keeps the URL field below the fold)
is deferred as the next design task. The palette, G1–G14 behavior, Vault tree and
app data are unchanged. No commit, tag, signing, publish or deploy was performed.

| Gate | Result |
|---|---|
| `:app:testFullDebugUnitTest` | PASS — 93 suites / 781 tests / 0 failures / 0 errors / 0 skipped |
| `:app:lintFullDebug` | PASS — 0 errors / 266 warnings / 6 hints |
| `:app:assembleFullDebug` | PASS — 131,082,628 bytes, SHA-256 `BAC18CF8D43CEC534345D447DD0FDC4DF7E74E437D08354A2CE487ECE18E63CD` |
| `scripts/check.ps1 -Profile docs` | PASS — `build/reports/harness/20261206-131244-docs/` |
| `scripts/check.ps1 -Profile security` | PASS — 480 files / 0 hits (`build/reports/harness/20261206-131244-security/`) |

Device evidence (RMX3370, `build/reports/harness/20261206-ui-fix-slices/`):

- `13-library-dark-final.png`, `14-library-light-final.png`: neutral filter well
  and type badges, no Ready marker, and Resume as the one lime row signal.
- `15-downloads-light-final.png`: a completed-only queue has no "Downloading now 0"
  header; the filter and per-row play are neutral; the Wi-Fi chip has a chevron.
- `16-settings-light-final.png`: flat row glyphs; "91% used" renders in warning amber.
- `17-browser-light-final.png`: "Search or enter URL" fits; Sources shows only
  Vimeo/Dailymotion/Twitch because YouTube/Facebook/Instagram are pinned; empty
  history is a real empty state; the tab count is neutral.
- `18-player-audio-final.png`: the audio title is clear, transport sits in the
  bottom cluster above seek, and the artwork glyph is dark ink on lime.
- `19-player-video-portrait-final.png`: the header reads "Now playing" and the full
  title appears once in the info panel.
- Final APK package `com.nova.downloader.full`, installed MD5
  `20B10BDE50F63330DE82441018E37503`.

Tests added: `PlayerControlsOverlayTest` audio/portrait-header cases (2) and
`BrowserSourceHostTest` host normalization (3). The legacy storage copy assertion
was updated to the new sentence punctuation. Shots 13–19 are tied to the final APK,
installed after the Library filter neutralization.

## UI/UX gap-fix sequence (2026-12-05)

The G1–G14 sequence from `build/reports/harness/20261205-ui-gap-analysis/GAP_ANALYSIS.md`
is implemented in the uncommitted tree. Display type stays Google Sans (the
`NovaSerifDisplay` token name is retained for source compatibility; no serif font is
bundled). No commit, tag, signing, publish or deploy was performed.

| Gate | Result |
|---|---|
| `:app:compileFullDebugKotlin` | PASS |
| `:app:testFullDebugUnitTest` | PASS — 92 suites / 771 tests / 0 failures / 0 errors / 0 skipped |
| `:app:lintFullDebug` | PASS — 0 errors / 264 warnings / 6 hints |
| `:app:assembleFullDebug` | PASS — 131,082,612 bytes |
| `scripts/check.ps1 -Profile docs` | PASS — canonical docs, links and task contracts valid |
| `scripts/check.ps1 -Profile security` | PASS — 477 files / 0 hits |
| `scripts/check.ps1 -Profile fast` | PARTIAL — build-debug and secret scan pass; `lintDebug`/`testDebugUnitTest` remain ambiguous with the `play`/`full` flavors. Pre-existing harness gap; the flavored equivalents above were run directly. Evidence `build/reports/harness/20261205-073512-fast/`. |

Device evidence (RMX3370, `build/reports/harness/20261205-ui-gap-verify/`):

- **G2:** Home hero and Library/Downloads titles render in the Google Sans display token.
- **G3:** at 1600 dp both Library and Downloads reach their designed split panes (list +
  inspector), which the previous 720 dp host cap made unreachable.
- **G4:** Downloads shows the real three-metric strip: AVAILABLE 19.1 GB / ACTIVE TASKS 0 /
  STORED 41.2 MB.
- **G5:** Library shows `5 videos · 4 audio files · 41.2 MB` and the real `Resume at 1:03`
  chip from a saved playback position.
- **G7:** the full player's queue button opens the queue sheet (9 rows; current row marked
  "Now playing" with a check).
- **G8:** an upward drag on the mini-player reopens the full player; the X stops playback
  and dismisses it.
- **G9:** the browser start page hides the page toolbar; the address bar carries the tab
  switcher with its count badge.
- **G10:** the grid overflow sits in the title row, not on the artwork; artist (when
  present) and the green Ready marker are shown.
- **G14:** Downloads orders the filters Active / Queued / Done.
- **G1, G11, G12, G13:** covered by code review, compile and unit tests. No active transfer
  was started for G1, the dynamic halo (G11) is not distinguishable in a still, haptics
  (G12) cannot be captured in a screenshot, and G13 is visible only as the absence of the
  stop dot/gap in the scrubber and mini-player.


## Upgrade-plan slice (2026-12-04)

Owner-selected plan items **#1 audio copy / Original music default**, **#4 Cobalt max
quality**, **#6 Media3 bitrate + HDR handling** and **#3 yt-dlp enrichment for thin
Stage 1 results** are implemented in the uncommitted tree. No commit, tag, signing,
publish or deploy was performed.

| Gate | Result |
|---|---|
| `:app:testPlayDebugUnitTest` | PASS — 88 suites / 752 tests / 0 failures / 0 errors |
| `:app:testFullDebugUnitTest` | PASS — 88 suites / 752 tests / 0 failures / 0 errors |
| `:app:lintPlayDebug` | PASS — 0 errors / 263 warnings / 6 hints |
| `:app:lintFullDebug` | PASS — 0 errors / 263 warnings / 6 hints |
| `:app:assemblePlayDebug` | PASS — 102.73 MB, SHA-256 `B330E28FCF44480A2E74EDB3FCF7CE60E24A88CC78A16811E3FAF6A5A7E66616` |
| `:app:assembleFullDebug` | PASS — 124.89 MB, SHA-256 `9A39F1113932D9E603876D39886247CBF00017CA106F0B733D0AC6DC9E4E5E1A` |
| `scripts/check.ps1 -Profile docs` | PASS — canonical docs, links and task contracts valid (`build/reports/harness/20261204-145131-docs/`) |
| `scripts/check.ps1 -Profile security` | PASS — 467 files scanned / 0 hits (`build/reports/harness/20261204-145108-security/`) |
| `scripts/check.ps1 -Profile fast` | PARTIAL — build-debug and secret scan pass; `lintDebug`/`testDebugUnitTest` are ambiguous with the `play`/`full` flavors. Pre-existing harness gap; `scripts/` is protected, so it was not edited. |

Note: `app/build/outputs/apk/debug/app-debug.apk` and `app/build/outputs/apk/release/app-release.apk` are stale pre-flavor artifacts; the flavor-specific `play`/`full` APKs above are authoritative.

Behaviour changes:

- **Music default:** music-site/audio-only links still preselect the highest-bitrate audio
  stream, but the output profile stays `ORIGINAL`. The forced MP3 320 transcode and the
  `userCustomizedOutput` workaround were removed.
- **Audio copy:** default-bitrate `AUDIO_M4A`/`AUDIO_MP3`/`AUDIO_OPUS` use `-c:a copy` when the
  source codec matches; an explicit bitrate always re-encodes. AAC copied from MPEG-TS/HLS
  adds `aac_adtstoasc`. Audio-only profiles route to FFmpeg when native FFmpeg is available,
  with Media3 as the M4A fallback.
- **Cobalt:** the fallback payload now asks for `"videoQuality": "max"` instead of `"1080"`.
- **Media3 bitrate/HDR:** `DefaultEncoderFactory` requests the same `ConversionBitrates` targets
  as FFmpeg. Media3 refuses HDR video sources with `HdrToneMapRequiredException`; the hybrid
  converter retries through FFmpeg's `zscale`/`tonemap` chain and BT.709 output tags.
- **yt-dlp enrichment:** generic Stage 1 sniffs are enriched when height is unknown, below
  720p, or the result has no audio; direct media URLs are skipped.
- **Docs:** `docs/architecture/DOWNLOAD_MUX_CONVERSION_PIPELINE.md` sections 3.1, 3.3, 6.1,
  6.2 and the new 6.4 describe the copy path, HDR policy and enrichment heuristic.

Device instrumentation was not re-run for this slice (the USB link is intermittent); the last
recorded device pass remains `verify-20261203-065432`. The new behaviour is covered by unit
tests and both debug APKs build cleanly.

## Where the project stands

The product is functionally complete for the supported local-media journeys: browser,
multi-layer detection, durable verified-resume downloads, HLS/DASH, MediaStore publish,
library/player, settings and the B1 encrypted Vault. The remaining work is release
engineering (production key, Play policy, GPL notices), API 26–28 verification, performance
budgets, and committing the uncommitted B1 tree in reviewed slices.

## Fresh evidence (2026-12-03)

| Gate | Result |
|---|---|
| `scripts/check.ps1 -Profile full` (player scrubber revision) | PASS — build (debug + release), static 0 errors / 223 warnings / 6 hints, unit 74 suites / 633 tests / 0 failures / 0 errors / 0 skipped, security 424 files / 0 hits, docs valid |
| Player redesign (RMX3370) | PASS — portrait stage + info panel, options sheet (0.75×, Fill, Loop On persisted), landscape chrome, aspect Fill→Zoom→Fit, lock/unlock, PiP entered (`mode=pinned`) and exited, volume rail 8→30 |
| Player immersive fix (RMX3370) | PASS — player route bypasses the 720 dp reading cap; landscape fills 2400×1080 with no bone strips; portrait keeps the status bar over the top scrim while the nav bar stays transient; landscape hides both bars; rotation re-applies the policy and exit restores all bars |
| Player scrubber skin (RMX3370) | PASS — slim 4/6 dp rail, `#FF5A1F` played gradient, white capsule thumb and press bloom; the first slim build collapsed the touch slot to 24 dp, now `SeekBar` is 144 px = **48 dp** in portrait (`[114,440][966,584]`) and landscape (`[229,768][2279,912]`); tap seek `0:02`, drag `0:03`, landscape `0:04`; evidence in `build/reports/harness/20261203-player-seekbar/` |
| Debug APK (player scrubber revision) | 34.05 MB, SHA-256 `7A48567A7831E46D54D8D44D0C57615AED5279E2E721FF956670FB70F41F3EDB` |
| Release APK (player scrubber revision) | 9.15 MB, SHA-256 `D67ADA6D9215A1B37A0360D599553BC98445211D76E4246450271C31B0FDE961` (debug-signed — not distributable) |
| Encrypted Vault playback (device) | NOT RUN — test phone has no secure screen lock, so encrypted Vault setup is refused; decrypting data source and lock clearing are unit-tested |
| `scripts/verify.ps1 -RequireDevice` (preceding revision) | PASS — full gate plus device 2/2 on RMX3370; 69 suites / 606 tests in the last recorded full+device run |
| Signing gate | Expected fail — release is signed with the public Android debug key (R-001) |

Detailed record: `docs/quality/TEST_REPORT.md`. Raw logs:
`build/reports/harness/20261203-111927-full/` (player scrubber full gate),
`build/reports/harness/20261203-103534-full/` (player immersive full gate),
`build/reports/harness/20261203-102026-fast/` (fast gate),
`build/reports/harness/20261203-player-immersive/` (fullscreen/inset device evidence),
`build/reports/harness/20261203-player-design/` (device design evidence),
`build/reports/harness/20261203-player-seekbar/` (scrubber skin + 48 dp evidence) and
`build/reports/harness/verify-20261203-065432/` (last full+device run).

## Completed in this task

- Canonical docs under `docs/product`, `docs/design`, `docs/architecture` (+ ADRs),
  `docs/security`, `docs/quality`, `docs/operations`.
- Root `AGENTS.md`, `SECURITY.md`, `CHANGELOG.md`, `PROGRESS.md`.
- Harness: `harness/quality-gates.yaml`, `harness/task-schema.json`, policies,
  OpenCode adapter, dependency-free task validator.
- Task registry `tasks/backlog.json` and active contract `NOVA-100.json`.
- Deterministic scripts `scripts/bootstrap.ps1`, `check.ps1`, `verify.ps1`.
- CI workflows for fast gate, security and release (release correctly blocks on debug
  signing).
- Traceability and risk registers tied to the current tree.
- SSRF/private-address guard with Settings opt-in, negative tests and DNS filtering.
- Vault recovery verify/regenerate through `VaultAdmin` and the unlocked Vault UI.
- DataStore persistence, conversion-restart and Room migration-matrix tests.
- Full-screen Media3 player rebuilt to the supplied artboards: edge-to-edge
  surface, autoplay, auto-hiding lime/glass chrome, portrait stage with
  title/meta and Up next, landscape transport, ±10 s, slim branded scrubber
  (48 dp touch target), double-tap seek, speed (0.5×–2×), Fit/Fill/Zoom,
  embedded subtitle/audio tracks, loop,
  audio-only, rotate, PiP, lock, brightness/volume rails, keep-screen-on,
  resume, and vault-private chrome (no share/rename/delete) with
  `showAdvancedActions` opt-in.
- Player fullscreen fix: the player route bypasses the 720 dp reading measure.
  Portrait keeps the status bar over the top scrim with the nav bar transient;
  landscape hides both bars. Immersive mode re-applies on focus/rotation and the
  window bar state is restored on exit.
- Vault playback: seekable Tink decrypting `DataSource` behind `nova-vault://`,
  vault registration/cleanup in `PlayerViewModel`, and service stop on vault lock.
- `LibraryItem.inVault` so legacy `PLAIN_V1` vault rows keep private playback.
- Player tests: 24 in the player slice — `PlayerControlsOverlayTest` (10),
  `PlayerPortraitInfoTest` (3), `PlayerQueueTest` (6), `PlaybackOptionsSheetTest`
  (1), `PlayerSeekMathTest` (4), plus `VaultDataSourceTest` (10) and the vault
  privacy hand-off test.
- Final device verification on the attached RMX3370 and a live player hierarchy
  pass on a real 5 s MP4, including the redesign walkthrough in
  `build/reports/harness/20261203-player-design/` and the fullscreen/inset
  before-after capture in `build/reports/harness/20261203-player-immersive/`.

## In progress

- Reviewing the additive docs/harness/code diff before any commit decision.
- Keeping the new device evidence (`build/reports/harness/20261203-player-design/`,
  `build/reports/harness/20261203-player-immersive/` and
  `build/reports/harness/20261203-player-seekbar/`) alongside the unit report;
  Vault playback still needs a secure-lock device.
- Fresh Neo-Luxe screenshot pass (main screens, queued downloads, player and
  options states, dark/AMOLED) indexed in
  `build/reports/harness/20261204-ui-screens/README.md`; Vault screens are
  FLAG_SECURE, so only UI hierarchy dumps were captured there.

## Blocked / owner decisions

| Item | Blocker |
|---|---|
| Production release | Debug signing (R-001); `MANAGE_EXTERNAL_STORAGE` policy (R-002); GPL notices (R-007) |
| Commit B1 Vault tree | Explicit owner authorization; split into coherent slices (R-009 / NOVA-017) |
| API 26–28 claim | No hardware/emulator verification (R-005 / NOVA-012) |
| Performance claim | No approved budgets or measurement (R-008 / NOVA-013) |
| Vault export/restore | Not shipped; tracked as NOVA-018 |

## Next safe action

1. Review the new docs/harness/code diff; keep the B1 Vault tree untouched.
2. Obtain a separate go-ahead for Lime Paper Phase 4 (press feedback and the motion
   layer). Phases 5-6 remain separately gated.
3. Obtain owner decisions for R-001/R-002/R-007 and authorize the first coherent B1
   commit (NOVA-017) before any release work.
4. Plan the API 26-28 matrix (NOVA-012) and performance budgets (NOVA-013).

## Workspace warning

The tree contains extensive uncommitted B1 Vault and UI changes. They are user work:
do not reset, stash, rebase, force-push, or commit them without explicit instruction.
New framework artifacts are additive.
