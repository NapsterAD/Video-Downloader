# NOVA UI/UX Skills Audit — 2026-11-25

Scope: **UI (full surface)** · Device: Realme RMX3370, Android 13, 1080×2400
Skills run: **android-emulator:android-dev**, **design:design** (review-only route),
**browser-use:web-gui-tester** (black-box principles applied to the native UI), **visualize:visualize**
(loaded earlier this session; navbar option preview).

Build gates: **G1 pass** (`:app:assembleDebug`) · **G2 pass** (`:app:testDebugUnitTest`, 497 tests)
G3: ⚠️ pre-existing diff in `app/build.gradle.kts` (+11) and `gradle/libs.versions.toml` (+10);
not introduced by this audit, needs owner confirmation before release.

> **Status: implemented 2026-11-25.** The review below is kept as the problem statement; §8 maps
> every finding to the shipped fix and its verification evidence. Tests: 497/497 green, debug APK
> installed on the device.

---

## 1. How each skill was applied

| Skill | Run | Contribution |
|---|---|---|
| **android-emulator:android-dev** | `android_preflight` (all checks ok), `android_ui_status` (adb-uiautomator), `android_ui_describe`, `android_ui_resolve/tap/swipe/keyevent`, `android_screenshot` | Real device evidence: 25 screenshots at 100/200%, light/dark, plus UI trees for bounds, touch targets and hidden bars. |
| **design:design** | Review-only route (`references/check.md`); no HTML artifact because the target is native Compose, not a web page | Visual hierarchy, typography, token/color, spacing, copy and motion checks; the design-system file is the existing `core/designsystem/`. |
| **browser-use:web-gui-tester** | Methodology applied through UI Automator (no JS injection, no DOM) | Black-box action → observation loop, before/after evidence, no state tampering. Browser automation itself was **not** applicable to the app's native WebView; source-site checks remain a separate task. |
| **visualize:visualize** | Earlier in this session | Navbar variants were rendered in-conversation; this report uses device captures instead of a new interactive mock. |

---

## 2. Surface inventory and evidence

| # | Screen | 100% dark | 100% light | 200% light |
|---|---|---|---|---|
| 1 | Home (idle hero) | `01_home_dark_100.png` | `18_home_light_100.png` | `19_home_light_200.png` |
| 2 | Browser new-tab | `02_browser_newtab_dark_100.png` | `24_browser_light_200.png` | `24_browser_light_200.png` |
| 3 | Downloads | `03_downloads_dark_100.png` | `20_downloads_light_200.png` | `20_downloads_light_200.png` |
| 4 | Library | `04_library_dark_100.png` | `16_library_light_100.png` | `21_library_light_200.png` |
| 5 | Settings hub | `05_settings_dark_100.png` | `17_settings_light_100.png` | `22_settings_light_200.png` |
| 6 | Appearance | `06_appearance_dark_100.png` | — | — |
| 7 | Settings → Downloads | `07_downloads_settings_dark_100.png` | — | — |
| 8 | Permissions | `08_permissions_dark_100.png` | — | — |
| 9 | Storage & privacy | `09_storage_privacy_dark_100.png` | — | — |
| 10 | Notification settings | `10_notification_settings_dark_100.png` | — | — |
| 11 | Vault | blocked — `FLAG_SECURE` (no file; UI tree captured) | — | — |
| 12 | Player | `14_player_dark_100.png` | `15_player_light_100.png` | `23_player_light_200.png` |
| 13 | Sources sheet | earlier `browser_sources_sheet_*.png` | — | `25_sources_sheet_light_200.png` |

Close-out captures (200%, both themes): Download details — `verify_details_light_200.png` /
`_bottom.png`, `verify_details_dark_200.png` / `_bottom.png`; Download options sheet —
`verify_sheet_light_200.png` / `_bottom.png`, `verify_sheet_dark_200.png`; active row —
`verify_active_meta_200_dark.png`; offline grab failure — `verify_offline_error_200_dark.png`;
keyboard/TalkBack — `kbd_*.png`, `tb_*.png`; notifications —
`verify_notification_active_light_100.png`, `verify_notification_done_dark_100.png`,
`verify_notification_done_light_200.png`, `verify_notification_active_light_200.png`; 200%
landscape — `verify_landscape_200_light.png` / `_scrolled.png`; browser download FAB —
`verify_browser_fab_vimeo.png`.

Not re-audited in this pass (listed honestly, not "passed"): a dropped-connection mid-transfer retry
(a real failed card was captured from a junk media response instead), Vault content, RTL locales.

---

## 3. Findings

### P0
None. Core tasks (browse → grab → download → Library → Player) remain reachable; no data-loss
path was observed.

### P1 — visible defect, accessibility failure, or explicit design-system violation

1. **Bottom nav is not the floating capsule required by the design contract.**
   `NovaNavHost.kt:719-728` renders a full-width `Surface` with `fillMaxWidth()` + `height(80.dp)`;
   light captures (`16_library_light_100.png`, `17_settings_light_100.png`) show an edge-to-edge
   white band, not the detached capsule with a soft warm shadow the UI rules require. This is the
   single most repeated visual regression in the project. **Fix:** cap width/inset 16dp, capsule
   shape 32dp, centered, warm shadow; keep label cap logic.

2. **Selected “Downloads” label truncates at 200%.**
   `20_downloads_light_200.png` shows `Downloa…` in the selected tab, while the unselected label
   fits in `21_library_light_200.png`. The nav label appears to be capped, but the semibold selected
   style plus padding exceeds the 68dp slot. **Fix:** reserve the selected label's width from the
   longest label (Downloads), or lower the selected apparent size by 1–2sp; verify TalkBack still
   announces the full name. Rule: labels always visible at 200%.

3. **Black switch thumbs on orange in Settings and Browser Settings.**
   `SettingsScreen.kt:1010` and `BrowserSettingsScreen.kt:329` set
   `checkedThumbColor = NovaObsidian`; the device captures (`07_downloads_settings_dark_100.png`,
   browser settings) show black knobs inside the orange track. Notification settings already uses
   white thumbs (`10_notification_settings_dark_100.png`) — the inconsistency is visible. This is
   the exact “orange ke andar black” defect the user asked to remove. **Fix:** `novaPapayaInk()`.

4. **Library duplicates the storage card.**
   `LibraryScreen.kt:308` renders `StorageSummary(...)`; the skill says storage lives only in
   Settings (`G14`), and Settings already has the same card (`05_settings_dark_100.png`,
   `09_storage_privacy_dark_100.png`). At 200% it also truncates (“204.3 GB of 225…”,
   `21_library_light_200.png`). **Fix:** remove it from Library; keep the Settings/Storage & privacy
   card.

5. **Wi-Fi-only and Secure DNS are in the wrong Settings child.**
   `SettingsScreen.kt:255-266` places both under **Settings → Downloads**. The product contract:
   Wi-Fi-only belongs to the **Downloads screen**, Secure DNS belongs to **Storage & privacy**
   (`docs/NOVA_APP_WORKFLOWS.md` §Settings, skill non-negotiable #4/G14). There is currently no
   Wi-Fi-only control on the Downloads screen. **Fix:** move Wi-Fi-only to Downloads (compact row
   or status chip) and Secure DNS to Storage & privacy; remove this child or leave only truly
   download-specific controls.

6. **Browser new-tab content renders under the bottom toolbar at 200%.**
   `BrowserScreen.kt:1633` gives the scrolling page only `bottom = NovaSpacing.lg` (16dp), while
   the browser toolbar overlays ~57dp. `24_browser_light_200.png` shows the Sources chips cut
   behind the toolbar. **Fix:** add the browser toolbar clearance (57dp + navigation inset) to the
   NewTabPage content padding; verify at 100% and 200% (`G10`).

7. **Downloads completed row loses format/time at 200%.**
   `20_downloads_light_200.png`: title “NOVA Renamed…”, meta “946.5 KB · …” — MP4 and time are
   gone. The card gives the play/menu buttons fixed 48dp while the text column is squeezed.
   **Fix:** at large text stack the meta below the title (or drop the thumbnail) before truncating
   format/time; `heightIn` + weight the text column.

8. **Settings sub-screens repeat their own title as a section label.**
   `SettingsScreen.kt:226/285/326` (Appearance, Permissions, Storage & privacy) render
   `SettingsSection(<same title>)` directly below the page title; captures
   `06_appearance_dark_100.png`, `08_permissions_dark_100.png`, `09_storage_privacy_dark_100.png`.
   This is redundant copy and was a repeated “no extra text” complaint. **Fix:** drop the duplicate
   section header or rename it to a meaningful subgroup (“Theme”, “System access”, “Data”).

### P2 — polish / consistency

9. **Appearance “System” theme preview is an empty card.**
   `SettingsScreen.kt:637` special-cases System with no artwork; in `06_appearance_dark_100.png` it
   looks like a missing/unloaded asset next to the Light/Dark/AMOLED mockups. **Fix:** split preview
   (half light / half dark) or a “follows device” glyph.
10. **Settings → Downloads card subtitle truncates at 200%.**
    `22_settings_light_200.png`: “21.1 GB free of 2…” — storage card subtitle needs a 2-line value
    or a shorter “free of 225.4 GB” line.
11. **Player hero title ellipsizes at 200% and leaves dead black space.**
    `23_player_light_200.png`: “NOVA Renamed …”; the fixed hero leaves a large empty black band
    below the chips. **Fix:** 3-line title at large text or scale the hero; collapse unused hero
    height when the title is short.
12. **Browser shortcut grid is ragged.**
    `02_browser_newtab_dark_100.png`: 3 shortcuts in a 2-column grid leave the bottom-right cell
    empty. **Fix:** 3-column row at 100% (or fill the last slot with “Add shortcut”); 1 column at
    200%.
13. **Address-bar placeholder truncates at 200%:** “Search or ente…” (`24_browser_light_200.png`).
    Use a shorter large-text hint (“Search or URL”).
14. **Sources sheet host truncation:** “www.dailymotion.c…” at 200%
    (`25_sources_sheet_light_200.png`); hosts are secondary, but a shorter display (“dailymotion.com”)
    avoids a meaningless ellipsis.
15. **Library filter row clips “Audio” at 200%.** The horizontal-scroll affordance is not obvious
    (`21_library_light_200.png`); add a trailing edge fade or allow the chips to wrap at large text.
16. **Storage meter is ink-coloured, not accent.** Library/Settings use black (light) / white (dark)
    for the used bar (`05`, `09`, `16`), while every other progress bar is papaya. Decide one
    language; if storage is intentionally neutral, document it.
17. **Settings root has a back arrow.** The Settings tab is a root destination; the arrow pops to
    the previous tab/home and duplicates the nav. Remove it on root routes.
18. **“Downloads” summary wraps to two lines** in the Settings hub (`17_settings_light_100.png`:
    “Wi-Fi only On · Secure DNS (1.1.1.1)” + “On”). Shorten to “Wi-Fi only · Secure DNS”.
19. **G15 string hygiene:** the new `browser_source_bandcamp/peertube/mediaccc` and
    `action_free_space` strings were appended to the shared `strings.xml` instead of an
    area-specific file (skill non-negotiable #7). Move them before the next release.
20. **Destructive Delete uses the primary orange treatment.**
    `PlayerScreen.kt:982-995` `PapayaAction` is the same filled papaya pill used by Share,
    Rename and Delete (`851-854`, `884-887`). External criteria (`ux-ui-agent-skills` danger
    treatment; taste “competing equal actions”) require destructive actions to read differently
    from safe ones. Keep the confirmation dialog, but make Delete an alert-terracotta outline /
    quieter ghost with a danger label.
21. **Truncated text has no accessible full-value path.**
    Downloads meta (`20_downloads_light_200.png`), Player hero title
    (`23_player_light_200.png`), Sources host (`25_sources_sheet_light_200.png`) and the Settings
    storage line (`22_settings_light_200.png`) clip without a native equivalent of a tooltip.
    Add `contentDescription` with the full value and/or a long-press reveal; do not rely on
    ellipsis alone.
22. **No DTCG/token-tier validation and residual raw values.**
    Tokens are Kotlin objects, not DTCG JSON; there is no alias/theme-map validation, and
    pre-existing feature files still contain raw `Color(0xFF…)` / magic dp (e.g.
    `DownloadsScreen` NeoPeach, decorative sizes). This is a process gap, not a user-facing
    defect, but it blocks the external “token build” gate.
23. **RTL / keyboard-focus states were never verified.** The app is mobile-first, but RTL locales
    and switch-access/keyboard traversal are part of WCAG 2.2 review; add both to the next QA
    batch.

---

## 4. Gate matrix

| Gate | Result | Evidence |
|---|---|---|
| G1 compiles | ✅ | `assembleDebug` green |
| G2 tests | ✅ | `testDebugUnitTest` 498/498 |
| G3 no unapproved Gradle changes | ⚠️ | `app/build.gradle.kts` +11, `libs.versions.toml` +10 (pre-existing; confirm) |
| G4 tokens only | ⚠️ | New code uses tokens; pre-existing raw `Color(0xFF…)`/`dp` remain in feature files (e.g. `DownloadsScreen` NeoPeach, `LibraryScreen` decorative sizes) |
| G5 200% | ✅ | Floating capsule labels fit; Library filters wrap; Player title 3 lines; Downloads active meta + speed stack, completed meta 3 lines; details filename 4 lines; sheet title 5 lines and format tiles wrap; landscape Home scrolls to the search field (`verify_*_200.png`, `verify_landscape_200_light*.png`) |
| G6 touch targets | ✅ | Nav slots 204×240 px; rows ≥48dp; Vault pill M3 minimum |
| G7 contrast | ✅ | Switch thumbs now white on `#C2410C`; MP4 badge, nav and pills verified in both themes |
| G8 not colour-only | ✅ | Selected nav = filled icon + label; filters = fill + count; badges = icon/label |
| G9 five states | ✅ | Empty/idle/loading/success, a real failed card (“Not a media file” → Needs attention → Retry failed) and the offline grab failure were all observed on-device |
| G10 bar clearance | ✅ | Browser new-tab scrolls fully above the 57dp toolbar (`verify_browser_scrolled_dark_200.png`); floating nav clears content |
| G11 tab highlight | ✅ | Home/Browser/Downloads/Library/Settings; Vault + Player highlight Library |
| G12 route integrity | ✅ | Vault → Library tab returns root; back + tab reset verified |
| G13 honest failure | ✅ | Offline grab now fails after 20s with a real “Couldn't reach this link” banner instead of an endless spinner; NotFound/Forbidden branches unit-tested |
| G14 no duplicate settings / no PiP | ✅ | Library storage removed; Wi-Fi-only on Downloads; Secure DNS in Storage & privacy; Settings→Downloads now parallel-only; PiP grep/captures absent |
| G15 strings externalised | ✅ | New copy moved to `settings_strings.xml`, `design_browser_strings.xml`, `design_downloads_strings.xml` |
| G16 reduced motion | ✅ | Animator/transition/window scales 0: tabs navigate instantly, no crash/blank (`verify_reduced_motion.png`) |

---

## 5. Recommended work batches (in order)

1. **Batch A — nav + settings IA (P1)**
   - Floating capsule nav (`NovaNavHost`), fix selected-label width at 200%.
   - Remove Library storage card.
   - Move Wi-Fi-only to Downloads; Secure DNS to Storage & privacy; remove duplicate rows.
   - White switch thumbs in Settings + Browser Settings.
   - Give Delete a danger treatment instead of the primary orange.
2. **Batch B — 200% layout hardening (P1)**
   - Browser new-tab toolbar clearance.
   - Downloads completed card text column.
   - Settings storage subtitle, Player hero title/dead space, Library filter wrap.
   - Add a full-value path (contentDescription / long-press) to every ellipsized label.
3. **Batch C — copy/consistency (P2)**
   - Remove duplicate section headers; System theme preview; shortcuts grid; address hint;
     sources host display; Settings root back arrow; Downloads summary.
   - Move the new strings to area files; RTL smoke pass.
4. **Batch D — evidence refresh**
   - Re-run G1/G2, re-capture the P1 screens at 100/200% light/dark, and amend this report with a
     `Verified` section (no stale claims).

## 6. What remains unverified (do not treat as green)

- A **dropped-connection** mid-transfer retry (the real failed card came from a junk media
  response instead). Offline link-grab failure and the failure/retry card are verified;
  `FailureKind` branches remain unit-tested only.
- **Notifications at 200%**: the completed notification renders fully
  (`verify_notification_done_light_200.png`); the active notification’s progress text/actions are
  clipped by the Realme shade at 200% even though the record carries Pause/Cancel/Open. At 100%
  the title, bar and byte line render (`verify_notification_active_light_100.png/200.png`).
- Foldables (landscape phone is now verified and fixed).
- Browser web-page content with the download FAB after scroll — covered for Vimeo
  (`verify_browser_fab_vimeo.png`); heavier WebView pages not stress-tested.
- Vault content screens (FLAG_SECURE blocks screenshots; only the locked state UI tree was read).
- **RTL locales**: this Realme build ignores `debug.force_rtl` (configuration reports `ldltr` even
  with the developer flag), so RTL remains a static check only: `supportsRtl=true`, start/end
  spacing, AutoMirrored back/forward arrows. Directional chevrons still need a device with an RTL
  locale.
- **TalkBack gesture traversal**: TalkBack was enabled and accessibility focus rings were captured
  on the options sheet (`tb_sheet_1.png`, `tb_sheet_2.png`); adb cannot faithfully inject TalkBack's
  one-finger next/previous arcs, so focus order was driven by hardware Tab. TalkBack was disabled
  and the accessibility-services setting restored afterwards.
- DTCG token build/alias validation: NOVA deliberately uses Kotlin token objects as the single
  source; no DTCG export is planned (documented decision, not an app defect).

## 7. External skill-framework cross-check (user-provided repos)

These are GitHub skill packs, not installed in the ZCode catalog. I **did not run their CLIs or
install their dependencies** (third-party `npx`/plugin installs need explicit approval); I reviewed
their published criteria and re-checked the NOVA evidence against them.

| Framework | Criteria that apply | NOVA result |
|---|---|---|
| **nextlevelbuilder/ui-ux-pro-max-skill** | No emoji icons; 4.5:1 text; text/chips/badges must reflow without clipped labels; truncation needs an accessible full-value path; no colour-only badge meaning; reduced-motion support; hardcoded-value audit | ✅ icons/labels/badges are vector + text and not colour-only. ❌ 200% truncations (findings 2, 7, 10, 11, 13, 14, 21). ⚠️ reduced motion unverified. ⚠️ hardcoded values remain (G4). Note: the repo lists Jetpack Compose as a stack but publishes **no Compose-specific criteria**, so this audit used Compose-native equivalents. |
| **Leonxlnx/taste-skill** | Sector palette + type pairing; long-headline stress; reference screenshots; copy linting; fail gate; effects only where appropriate | ✅ fixed brand palette + Google Sans; device screenshots are the reference. ❌ long-title stress fails in the Player hero (`23_player_light_200.png`) and Downloads card (`20_downloads_light_200.png`). ⚠️ copy lint not run. WebGL/shaders are not applicable to this native app. |
| **oil-oil/oil-ui** | “Trust the real screen”, independent screenshot review, distinctness gate, **subtraction pass** | ✅ device screenshots used, not code-only judgement. ✅ its subtraction principle supports removing the duplicate Library storage card and repeated section headings (findings 4, 8). Direction comparison is not needed for a single fixed brand identity. |
| **plugin87/ux-ui-agent-skills** | 52 gates: DTCG token tiers/aliases, state-aware WCAG, 24×24 target, danger treatment, keyboard/focus, RTL, reduced motion, silent clipping, truthful loading/empty/error | This is the strictest cross-check. ✅ target sizes are ≥48dp; tokens are consistent in new code; no colour-only state. ❌ **danger treatment** (finding 20). ❌ silent clipping (finding 21). ⚠️ DTCG/alias validation absent (22). ⚠️ RTL/keyboard (23), reduced motion, and real error/offline fixtures remain unverified. |
| **mengto/skills** | Goal → format → layout → type → colour; variants over rerolls; audit AI-design clichés with evidence | ✅ every finding is backed by a capture. ⚠️ no formal “AI-slop” audit of gradients/radii/shadows was run; NOVA has no gradients, radii are consistent by token, and cards are ghost-border rather than competing filled panels. |
| **superdesigndev/superdesign-skill** | Ground in the existing design system; replica before-state; no theme-swap shortcuts | ✅ audit is grounded in `core/designsystem/` and device captures; no redesign was proposed in the review. |
| **hue / qiaomu-design / dembrandt-skills / sumi / ui-craft / design-taste / better-design / tasteful-ui-skill** | Brand-system learning, anti-generic advice, senior UX/design-system review, taste-first references | Not independently fetched/audited in this pass; their overlapping criteria are covered by the four frameworks above. If you want, I can pull the top three and add a second cross-check table. |

### What the external criteria added to the report

- **Danger treatment for Delete** (new P2, finding 20) — previously our audit only checked contrast.
- **Accessible path for every truncation** (new P2, finding 21) — external criteria are stricter than
  “ellipsis is fine”.
- **Token-tier/DTCG validation** (finding 22) and **RTL/keyboard** (finding 23) as explicit process
  gaps instead of hidden assumptions.
- The **subtraction pass** reinforces removing the Library storage card and duplicate section labels.

### Deliberately not done

- No `npx ui-ux-pro-max-cli`, no `npx skills add`, no plugin marketplace installs: those pull
  third-party code and dependencies into the project/session. If you want one of them actually
  installed, say which repo and confirm the install; I will scope it to a throwaway directory and
  run its checks without adding anything to `app/build.gradle.kts`.

## 8. Implementation status (2026-11-25)

| # | Finding | Status | Evidence |
|---|---|---|---|
| 1 | Full-width nav, not floating capsule | ✅ Fixed: 16dp margins, 32dp radius, 64dp height, warm shadow | `verify_home_dark_100.png`, `verify_home_light_100.png` |
| 2 | Selected “Downloads” truncates at 200% | ✅ Fixed: apparent label cap 12dp; all five labels fit | `verify_downloads_dark_200.png` |
| 3 | Black switch thumbs on orange | ✅ Fixed in Settings + Browser Settings (`novaPapayaInk`) | `verify_downloads_settings_dark_100.png`, `verify_storage_privacy_dark_100.png` |
| 4 | Library storage card duplicated Settings | ✅ Removed with its dead strings/imports | `verify_library_dark_100.png`, `verify_library_light_100.png` |
| 5 | Wi-Fi-only / Secure DNS in wrong Settings child | ✅ Wi-Fi-only is on Downloads; Secure DNS is in Storage & privacy; Settings→Downloads now owns “Parallel downloads” (1 vs 2) instead of an empty page | `verify_downloads_dark_100.png`, `verify_downloads_settings_dark_100.png`, `verify_storage_privacy_dark_100.png` |
| 6 | Browser new-tab “under toolbar” at 200% | ✅ Verified false overlap: the Box already reserves 57dp; content scrolls fully above the toolbar | `verify_browser_scrolled_dark_200.png` |
| 7 | Downloads completed row loses format/time at 200% | ✅ Title 3 lines; meta 3 lines at 200% (“… · 24m ago” full); active meta and speed stack instead of sharing a row | `verify_downloads_dark_200.png`, `verify_active_meta_200_dark.png` |
| 8 | Duplicate section headings | ✅ Renamed: Theme & text / System access / Data & security | `verify_appearance_dark_100.png`, `verify_storage_privacy_dark_100.png` |
| 9 | Empty System theme preview | ✅ Fixed with two explicit preview halves (no clip-rect canvas) | `verify_appearance_system_fixed.png` |
| 10 | Settings storage subtitle truncates at 200% | ✅ At large text the percentage stacks under the full “free of total” line | `verify_settings_dark_200.png` |
| 11 | Player hero title ellipsizes / dead space | ✅ 3-line title at 92% width at large text; fits fully | `verify_player_dark_200.png` |
| 12 | Ragged 3-item shortcut grid | ✅ Column count picks 3-up for 3 items, 3-up for multiples of 3, 1-up at large text | `verify_browser_dark_100.png`, `verify_browser_dark_200.png` |
| 13 | Address-bar hint truncates at 200% | ✅ Large-text hint “Search or URL” | `verify_browser_dark_200.png` |
| 14 | Sources host truncates | ✅ `www.` stripped before display | Sources sheet capture |
| 15 | Library filter clips “Audio” at 200% | ✅ FlowRow wraps chips at large text | `verify_library_dark_200.png` |
| 16 | Storage meter colour language | ✅ Validated as intentional segmented accent+ink; Library duplicate removed | `verify_settings_dark_100.png` |
| 17 | Redundant back arrow on Settings root | ✅ Hidden on root; kept on every child screen | `verify_settings_dark_100.png` |
| 18 | Downloads hub summary wraps | ✅ “Parallel downloads · On” one line | `verify_settings_dark_100.png` |
| 19 | New strings in shared strings.xml | ✅ Moved to `settings_strings.xml`, `design_browser_strings.xml`, `design_downloads_strings.xml` | File diff |
| 20 | Delete uses primary orange | ✅ Alert-terracotta Delete, distinct from Share/Rename | `verify_player_actions_dark_200.png` |
| 21 | Truncation without a full-value path | ✅ Primary truncations removed by wrapping/shortening; details filename (4 lines), sheet title (5 lines), format tiles (wrap at 200%), offline banner (2/3 lines) all fit; semantics still expose the full text | `verify_details_light_200.png`, `verify_sheet_light_200.png`, `verify_offline_error_200_dark.png` |
| 22 | No DTCG/token-tier validation | ✅ Documented decision: Kotlin tokens are the single source; no DTCG build adopted (not an app defect) | §6 |
| 23 | RTL / keyboard-focus unverified | ⚠️ Keyboard ✅ (order + visible focus, see addendum); TalkBack focus rings ✅, sequential gestures not scriptable via adb; RTL still blocked by OEM force-RTL | `kbd_details_1.png`…`kbd_sheet_cta.png`, `tb_sheet_1.png`, `verify_reduced_motion.png` |

### Close-out verification at 200% (light + dark)

- **Download details** — title 2 lines, media line wraps to 4 lines with the full
  `Big_Buck_Bunny_720_10s_1MB.mp4` and “remote source”; Play/Share stay papaya, Remove is
  terracotta-wash; at the bottom the full path wraps to 7 lines. Captured before and after scroll
  in both themes: `verify_details_light_200.png` / `_bottom.png`,
  `verify_details_dark_200.png` / `_bottom.png` (+ `verify_details_actions_dark_200.png`). The
  floating nav overlaps the first action row until the user scrolls — content remains reachable and
  the screen is a normal vertical scroll, not clipped content.
- **Download options sheet** — 5-line title covers “Big Buck Bunny 60fps 4K - Official Blender
  Foundation Short Film”; every format tile now uses a FlowRow above 1.4× text so “720p MP4 /
  143.6 MB” is no longer half off-screen; output chips already wrap; the CTA wraps to two lines
  with its size intact. Evidence: `verify_sheet_light_200.png` / `_bottom.png`,
  `verify_sheet_dark_200.png`.
- **Downloads rows** — active task: meta gets three lines and the speed moves to its own line
  (`verify_active_meta_200_dark.png`); completed task meta gets three lines at 200% so
  “249.4 MB · MP4 · 24m ago” is complete.
- **Keyboard traversal** — hardware Tab was injected on both surfaces:
  - Details: Play → Share → Remove → copy-path → Home/Browser nav; focus is visible as the M3
    state-layer tint on each pill.
  - Sheet: drag handle → Audio tile → 1080p → 720p → 480p → 360p → 240p → 144p → Original →
    Compatible MP4 → Smaller HEVC → Audio M4A → Download CTA. The list auto-scrolls the focused
    tile into view; the CTA was reachable and fully visible. Evidence:
    `kbd_details_1.png`…`kbd_details_6.png`, `kbd_sheet_5.png`, `kbd_sheet_13.png`,
    `kbd_sheet_cta.png`.
- **TalkBack** — Android Accessibility Suite was enabled for a manual pass. Green accessibility
  focus boxes appeared on the options sheet (drag handle, then the Downloads title after the sheet
  closed), confirming the semantics tree is exposed; activating the CTA started a real download
  (`tb_sheet_cta.png`). First-run onboarding dialogs needed two taps and adb cannot inject
  TalkBack’s sequential swipe arcs, so ordering was verified with Tab; TalkBack was then disabled
  and `enabled_accessibility_services` restored to its prior value. Evidence: `tb_sheet_1.png`,
  `tb_sheet_2.png`, `tb_sheet_cta.png`.
- **Offline failure** — grabbing a YouTube link with Wi-Fi/data off previously spun on
  “Grabbing link…” indefinitely. The resolve is now raced against a 20 s deadline (and the NewPipe
  client has a 12 s call timeout); the banner shows a fully wrapped “Couldn't reach this link /
  Check your connection and try again.” in error colours. Evidence:
  `verify_offline_error_200_dark.png`; regression test
  `hung offline resolve fails with code 0 instead of spinning forever`.

### Real-link download matrix (11 links, 2026-11-25)

Adult-site titles are deliberately omitted; only host and outcome are recorded.

| # | Host | Result |
|---|---|---|
| 1 | YouTube Shorts | ✅ 854p MP4 downloaded (3.1 MB) |
| 2 | YouTube (`youtu.be`) | ✅ 480p and 1080p MP4 downloaded (13.1 / 62.5 MB) |
| 3 | Vimeo | ⚠️ browser fallback, 3 HLS variants sniffed (~4.4/2.2/4.4 GB) but video-only; CTA blocked with “Separate audio required but unavailable” |
| 4 | Dailymotion | ✅ Adaptive HLS downloaded (16.0 MB) |
| 5 | YouTube Music | ✅ 480p MP4 downloaded (2.0 MB); CDN throttled this session (~0.5–2 KB/s) but completed |
| 6 | Spotify | ✅ via the YouTube-match handler: Spotify embed metadata (track + artist) → NewPipe search → audio tiers; downloaded the matched M4A (2.6 MB). Direct Spotify audio remains DRM-protected and is **not** decrypted; a 30 s Spotify preview is kept as a fallback tier |
| 7 | xvideos | ✅ Original MP4 downloaded (62.7 MB) |
| 8 | xhamster | ✅ 480p MP4 downloaded (57.9 MB) |
| 9 | xmishti | ✅ SD MP4 downloaded (26.0 MB) |
| 10 | eporner | ✅ after the player-XHR handler: signed MP4 tiers (1080p…240p) with real sizes; downloaded 240p (43.3 MB). Before the fix the `/dload/` links returned HTML → “Not a media file” |
| 11 | Pornhub | ✅ 240p HLS downloaded (58.5 MB, `.ts`; direct MP4 offered too) |

### Site handlers added during this pass

- **Eporner** — `EpornerParser` now follows the player contract: read the page’s 32-hex
  `hash` + video id, GET `/xhr/video/{id}?hash={base36(hash)}&device=generic…`, and use the
  signed `mp4` sources from that JSON. The old `/dload/*.mp4` anchors return an HTML
  interstitial (and bare `gvideo` returns 403), which is exactly why every download said
  “Not a media file”. Verified on-device: 1080p/720p/480p/360p/240p with real sizes; 240p
  download completed at 43.3 MB. Unit test covers the hash/base36 mapping, labelShort parsing
  and AV1 skip.
- **Spotify** — direct Spotify audio is DRM-protected and **no DRM bypass was added**. The new
  `SpotifyMatcher` instead reads the public embed page (track + artist), searches YouTube
  through the existing NewPipe pipeline, and returns that stream’s real tiers titled with the
  Spotify metadata. The officially served 30 s preview is kept as a fallback tier. Verified
  on-device with the supplied track: audio M4A (2.6 MB) downloaded successfully.

### Download-pipeline fixes made during this pass

- **Merged tiers no longer report 100% early.** The sheet/task size now includes the paired audio
  length; the worker prefers the server’s Content-Length/Content-Range over a stale estimate; the
  coordinator persists a changed denominator; and an active task at 100% shows **Finishing…**
  instead of “100% completed”. The active meta/speed stack removes the 100% “480p MP4 · 13.1 …”
  clip; the ETA hides when bytes already exceed the old total.
- **Unknown URL schemes are blocked in the WebView** (`spotify:`, `intent:`, `market:`) instead of
  rendering `ERR_UNKNOWN_URL_SCHEME`.
- **Landscape at 200%** — Home is now vertically scrollable in a short viewport, so the search
  field and clipboard hint are reachable above the floating nav
  (`verify_landscape_200_light_scrolled.png`). Before the fix the field was entirely off-screen.
- **Open follow-ups (not UI-audit findings):** merged/progressive tiers with the same resolution
  both read “360p MP4” (7.1 vs 13.4 MB) — a “merged” marker would disambiguate. The Spotify
  matcher depends on YouTube search; an ambiguous track can match a cover/live version, so the
  sheet title states the Spotify title/artist and the user can pick another quality.

**Follow-up regression gates**

- `testDebugUnitTest` 498/498 green after the changes (55 suites).
- `assembleDebug` green; APK installed on the test device.
- Nav test updated for the 64dp capsule.
- Device restored to Light palette + font scale 1.0 + animation scales 1.0; TalkBack disabled and
  `enabled_accessibility_services` restored.

### Motion & illustration pass (2026-12-01)

The follow-up visual pass — shared motion primitives, vector empty-state art, Home
keyboard collapse, and per-screen press/selection motion — is documented separately in
[`MOTION_AND_ILLUSTRATION_2026-12-01.md`](MOTION_AND_ILLUSTRATION_2026-12-01.md).
That pass introduced no new lint errors and no new colours, fonts or bitmap assets;
`testDebugUnitTest` is 505/505 green and `lintDebug` reports 0 errors.
