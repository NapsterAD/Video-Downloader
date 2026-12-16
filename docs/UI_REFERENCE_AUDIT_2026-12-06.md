# NOVA UI/UX reference audit — Graphite + Lime

**Date:** 2026-12-06
**Revision audited:** `78c0120` (dirty working tree: 415 pre-existing changed entries plus this report; G1–G14 and the Graphite + Lime layer are uncommitted)
**Build:** `full` debug, `com.nova.downloader.full`, installed over the existing app
**Device:** Realme RMX3370, 1080×2400 @ 480 dpi; tablet pass at a 1600 dp-wide window
**Screenshot set:** `build/reports/harness/20261206-ui-reference-audit/` — fresh PNGs and UI hierarchy dumps
**Benchmark set:** `meliwat/awesome-ios-design-md` Compose guides for Dropbox, Plex, Telegram, WhatsApp, Reddit, Pinterest and TikTok, downloaded to `C:\Users\AD\AppData\Local\Temp\opencode\nova-design-refs-20261206\`

> Analysis only. No code, resources, Gradle files, Vault data or navigation were changed.
> No commit, tag, signing, publish or deploy was performed.

---

## 1. Method and scope

This pass re-tests the current Graphite + Lime build against the benchmark guides. It does **not** re-litigate the 2026-12-05 Neo-Luxe findings: G1–G14 are implemented in the working tree and were re-checked in `PROGRESS.md:67-88`. The old report remains useful only as a regression baseline.

What was actually exercised:

- Phone at 100% font, dark and light.
- Phone at 200% system font (`font_scale=2.0`), dark and light.
- Tablet-width window at 1600 dp, light, including the Library and Downloads split panes.
- Player portrait, player landscape with chrome, landscape queue sheet, download options sheet, download details, completed-row overflow menu, and a real app-owned download (`Mov bbb.mp4`).

What was not:

- **Vault screens** remain un-capturable because of `FLAG_SECURE`; reviewed from code and UI hierarchy only.
- **No live transfer** was started, so live progress/ETA visuals were not re-captured. The G1/G4 evidence in `PROGRESS.md` and the prior transfer capture remain the reference.
- **Library thumbnails for adb-pushed fixtures** are a fixture limitation: the captures are consistent with scoped-storage access, not proof of a product bug for NOVA-owned downloads. An app-owned download does render a real frame (see §7).
- adb dropped the device intermittently; failed captures were retried.

Severity follows the prior audit so the two reports can be compared:

| Label | Meaning |
| --- | --- |
| **P1** | Visible broken data, a core design-identity miss, or a broken responsive path. Fix next. |
| **P2** | Spec/benchmark drift that weakens clarity, hierarchy or a signature interaction. |
| **P3** | Polish that improves feel or consistency without changing the task. |
| **S / M / L** | Small (one file, reuse existing data), Medium (2–3 files or a new read path), Large (new schema/screen). |

Every file/line citation was re-checked against the working tree on 2026-12-06. Benchmark line ranges were checked against the downloaded guides. Findings that could not be reproduced from source or captures were dropped.

---

## 2. Executive summary

The current build is coherent. The Graphite + Lime system reads as one product: a graphite/bone canvas, a single lime action fill with on-accent ink, quiet ghost cards, real inline counts, 48 dp targets, a floating dock, and a player that owns the full window. The G1–G14 fixes hold up in the fresh captures. **No P1 regressions were found.**

The remaining gaps cluster in five places:

1. **Tablet composition, not tablet reachability.** G3 correctly made the 840 dp split panes reachable by letting Downloads and Library fill the window (`PROGRESS.md:70-71`), but at 1600 dp the dashboards now run edge-to-edge. `DESIGN.md:25` still says content is capped at ≤720 dp with only the player exempt. The Library header, the list measure and the floating dock all stretch to the window edges.
2. **200% filter discipline.** Downloads replaces its one-line segmented control with three full-width stacked chips (`DownloadsScreen.kt:685, 700-726`), which contradicts `DESIGN.md:119` ("chip rows scroll horizontally") and pushes the list below the fold. Library wraps instead of scrolling; that is the better of the two large-text adaptations, but the two screens no longer behave the same way.
3. **Empty-state noise.** The default Downloads tab always renders a "Downloading now 0" header even when there is no active task (`DownloadsScreen.kt:343-365`), so the first thing a returning user sees is a section that says nothing.
4. **Completed-row hierarchy.** A finished row offers three ways to play: the row itself, a decorative play glyph in the thumbnail, and a large lime play beacon (`DownloadsScreen.kt:1475-1489, 1549-1564`). Dropbox's file row uses one leading icon and one trailing overflow; Plex's On Deck tile uses one center scrim. NOVA's row is louder than the benchmark and less clear about which control is primary.
5. **Two small text/layout misses.** The Browser address hint truncates at both 100% ("Search or enter web…") and 200% ("Search or …"), and the completed-row metadata can end a line on a dangling "·".

**Counts:** 0 × P1, 5 × P2, 4 × P3. All fixes are S or M and reuse existing components/data. The player "Next" contrast item from the working notes was re-tested and is **not** a defect (§7).

---

## 3. What already matches the benchmark

| Pattern | NOVA evidence |
| --- | --- |
| One accent used as a fill, on-accent ink, status not colour-only | `Color.kt` / `novaPapayaFill()` / `novaPapayaInk()`; `DESIGN.md:31-44`; Downloads and Library captures |
| Real data in the dashboard strip | `DownloadsScreen.kt:220-224`; `11-downloads-active-dark.png` — AVAILABLE / ACTIVE TASKS / STORED |
| Library summary + resume chips | `LibraryScreen.kt:345-366`, resume chip block; `06-library-list-dark.png` |
| Filter order Active / Queued / Done | `DownloadsScreen.kt:728-750`; `11-downloads-active-dark.png` |
| Browser start page hides the dead page toolbar | `BrowserScreen.kt:511-516`; `05-browser-start-dark.png` |
| Player glass transport, 4/6 dp seek rail, queue sheet | `PlayerChrome.kt:1877-1902`, `2101-2199`; `08-player-portrait-dark.png`, `09-player-landscape-controls-dark.png`, `31/32` |
| Options sheet with output-profile helper and "No re-encode" | `DownloadOptionsSheet.kt:448-465`; `24-options-dark-200.png` |
| Download details layout | `DownloadDetailsScreen.kt:378-434`; `15-download-details-dark.png` |
| Tablet split panes are reachable | `DownloadsScreen.kt:250-257`, `LibraryScreen.kt:572-575`; `27/28-tablet-*.png` |
| 48 dp targets and large-text wrapping on primary actions | `DownloadsScreen.kt:1550-1580`; `NovaNavHost.kt:942-948`; 200% captures |

---

## 4. Benchmark map

Only interaction and layout patterns are borrowed; NOVA keeps its palette, type and voice.

| Benchmark | Pattern worth borrowing | NOVA today | Verdict |
| --- | --- | --- | --- |
| **Dropbox** | File row at 60 dp with one leading icon, two-line text and one trailing overflow (`dropbox.md:218-289`); 3 dp upload bar (`292-335`); 3-column square photo grid (`377-413`); nav with a tinted indicator (`415-449`) | Completed row has three play cues; transfer cards already show a real progress ledger; Library grid is 2-column | **Closest miss is the row affordance.** The grid density is appropriate for video, not photos. |
| **Plex** | On Deck tile with one center scrim and a 3 dp bottom progress line (`plex.md:184-231`); nav active is tint-only, no pill (`306, 336`) | Resume chips in Library; progress rails on transfers; lime wash behind the active dock item | **Close.** The wash is a brand choice, not a defect. |
| **Telegram** | 76 dp chat row, 54 dp avatar, name/preview, trailing timestamp + unread (`telegram.md:516-569`); transparent nav indicator (`602`) | Library rows use a 48 dp thumbnail, title/meta and one trailing overflow | **Partial.** NOVA is denser and has no unread concept; the grammar is the same. |
| **WhatsApp** | Chat list row with a status ring (`whatsapp.md:279-347`); transparent nav indicator (`487-493`) | Success/error badge on the thumbnail; title + metadata + trailing action | **Close.** |
| **Reddit** | Flat 16 dp post card, no shadow, title up to 3 lines, action row (`reddit.md:255-349`); transparent nav indicator (`529-535`) | Ghost cards, 2–3-line titles, action row | **Close.** |
| **Pinterest** | Masonry keeps native aspect, 8 dp gaps, 2-line titles (`pinterest.md:371-419`); icon-only nav (`421-478`) | 2-column grid with a fixed aspect and 8 dp gaps; labeled nav | **Deliberate deviation.** Labels are an accessibility gain; video does not need masonry. |
| **TikTok** | 48 dp action rail, icon shadow, abbreviated counts (`tiktok.md:257-337`); 2/4 dp scrubber (`402-416`); transparent-over-feed nav (`526-580`) | Glass transport, 4/6 dp seek rail, full-bleed video | **Close.** NOVA has no feed, so the rail and feed nav do not apply. |

The benchmark set is consistent on two points: **one primary action per row** and **one-line control strips**. NOVA's remaining gaps are mostly where those two rules meet the completed row and the 200% filter row.

---

## 5. Findings

### P2 — fix next

---

#### R1 — Tablet dashboards are full-bleed; the reading measure is gone

**Severity:** P2 · **Effort:** S (one host modifier + doc line) · **Design decision required**

**Evidence:**
- `DESIGN.md:25`: "Content is width-capped (≤720 dp) and centred on tablets/foldables; the phone layout is unchanged. The player is the exception."
- `NovaNavHost.kt:344-358`: Downloads and Library are added to `fullBleedRoute` so the 840 dp split panes can open; only the player is documented as an exception.
- `LibraryScreen.kt:334-344`: the Library title and Vault pill are the two ends of a full-width row. At 1600 dp they sit ~1500 px apart (`27-tablet-library-light.png`).
- `LibraryScreen.kt:701-724`: the split is `weight(1.15f)` / `weight(0.85f)` across the full window, with no max width.
- `DownloadsScreen.kt:250-257`: the two-pane threshold is real, but the surrounding column still fills the window.
- `26/27/28-tablet-*.png`: the dock spans the full 1600 dp while the Home content column is correctly capped and centred.

**Benchmark:** The downloaded guides are phone-first and do not specify a tablet measure, but their row grammar assumes a readable line length; Dropbox's 60 dp file row and Plex's poster tile are composed around a single column, not a 1600 dp span (`dropbox.md:218-289`, `plex.md:184-231`). A 1600 dp row is not a reading measure.

**Gap:** G3 fixed the dead split panes by removing the cap for the two dashboards. That was the right call for reachability, but it overcorrected the composition: at 1600 dp the header, the list measure and the dock all read as stretched. This is the next refinement of G3, not a reason to remove the split.

**Smallest fix:** keep the 840 dp threshold, but cap the two dashboard routes at a composed width, e.g. `Modifier.widthIn(max = 1200.dp).fillMaxSize()` in the `fullBleedRoute` branch at `NovaNavHost.kt:355-358`; keep the player full-bleed. Then update `DESIGN.md:25` to name the split-pane dashboard exception (≤1200 dp) so code and contract agree. A 1200 dp cap still leaves ~690 dp for the list and ~510 dp for the inspector at 1600 dp.

**Risk:** low. Layout-only; the split threshold stays reachable. Verify at 840 dp, 1200 dp and 1600 dp before landing.

---

#### R2 — At 200%, Downloads replaces the one-line filter with three stacked full-width chips

**Severity:** P2 · **Effort:** S/M · **Contract conflict**

**Evidence:**
- `DownloadsScreen.kt:685`: `val stacked = LocalDensity.current.fontScale > 1.5f`.
- `DownloadsScreen.kt:700-726`: the stacked branch renders three `fillMaxWidth()` `CountTab`s in a `Column`.
- `DESIGN.md:119`: "200% font scale: no clipping/overlap; chip rows scroll horizontally."
- `60-downloads-light-200.png` and `20-downloads-dark-200.png`: Active / Queued / Done become three full-width rows; "Downloading now" and "Recently completed" are pushed well below the fold.
- The same capture shows the selected label and count reading as "Active0" because the 2 dp gap at `DownloadsScreen.kt:808` is too tight at 32 sp.

**Benchmark:** The benchmark's control strips — Dropbox/Plex bottom nav, Telegram/WhatsApp search rows — stay on one line; none replaces a horizontal strip with a vertical stack (`dropbox.md:415-449`, `plex.md:306-336`, `telegram.md:516-569`, `whatsapp.md:279-347`).

**Gap:** the stacked layout keeps every word whole, which is why it was chosen, but it changes the control's shape and costs a screenful of vertical space. It is also the only 200% control in the app that abandons the horizontal-scroll contract. Library wraps to two rows (`LibraryScreen.kt:441-456`) — a smaller, more predictable adaptation.

**Smallest fix:** replace the stacked `Column` with a `Row` inside `horizontalScroll(rememberScrollState())`; give each chip `widthIn(min = 120.dp)` instead of `weight(1f)` so the row can overflow. Keep the 48 dp height and the inline count. If product prefers all chips visible without scrolling, amend `DESIGN.md:119` to permit wrapping for ≤4 chips and align Library and Downloads on the same rule; do not leave them with two different behaviors.

**Risk:** low. The chip selection/haptic logic is unchanged. Re-test at 200% with the longest label ("Queued") and the largest count.

---

#### R3 — "Downloading now 0" renders as an empty section on the default tab

**Severity:** P2 · **Effort:** S

**Evidence:**
- `DownloadsScreen.kt:343-365`: the `SectionHeader` for `downloads_downloading_now` is emitted unconditionally in the Active branch.
- `DownloadsScreen.kt:385`: the actual active-task list is guarded by `if (activeTasks.isNotEmpty())`, so the header can exist with no rows under it.
- `11-downloads-active-dark.png`: "Downloading now 0" sits above "Recently completed" with nothing between them.
- `28-tablet-downloads-light.png`: the same empty header appears in the tablet list pane.
- `60-downloads-light-200.png`: at 200% the empty header consumes a full section before the completed rows.

**Benchmark:** Dropbox and Plex never render a section header with no content; the section either has rows or the screen uses an empty state (`dropbox.md:338-375`, `plex.md:184-231`). A zero count is useful in a stat strip, not as a section title.

**Gap:** the default Downloads screen looks like it failed to load a transfer. The stat strip already says "ACTIVE TASKS 0"; repeating it as a section header adds noise and scroll distance.

**Smallest fix:** move the header inside the existing `if (activeTasks.isNotEmpty())` at `DownloadsScreen.kt:385` (or wrap it in `if (activeTasks.isNotEmpty())` at 343). Keep the separate "Needs attention" label and failed cards independent. The stat strip remains the place where zero is reported.

**Risk:** low. One conditional; the pause-all/resume-all action only appears when there is a running or paused task, so it remains reachable.

---

#### R4 — A completed row has three competing play affordances

**Severity:** P2 · **Effort:** S

**Evidence:**
- `DownloadsScreen.kt:1475-1489`: the whole row is `clickable(onClick = onPlay)`, and the 48 dp `NovaThumbnail` uses its default `PlayArrow` glyph.
- `NovaComponents.kt:316-340`: `NovaThumbnail` defaults to `Icons.Rounded.PlayArrow`; the completed row does not override it.
- `DownloadsScreen.kt:1549-1564`: a second, large lime `IconButton` with `Icons.Rounded.PlayArrow`.
- `11-downloads-active-dark.png` and `28-tablet-downloads-light.png`: each completed row shows the thumbnail play glyph, the lime beacon, and the row-tap target. On the tablet, the right inspector adds an additional "Play" pill.
- `36/37-library-after-app-download.png`: the Library card shows a real frame for the same app-owned file, so the thumbnail is capable of carrying content instead of a play glyph.

**Benchmark:** Dropbox's file row is one leading file-kind icon, two lines of text and one trailing overflow (`dropbox.md:218-289`). Plex's On Deck tile is one full-tile target with one center play scrim and a bottom progress line (`plex.md:184-231`). Neither repeats the play verb three times.

**Gap:** the eye cannot tell whether the thumbnail, the row or the beacon is the primary target. The lime beacon is the strongest element in the list, so it wins visually even though the row is the larger target.

**Smallest fix:** pass a neutral media glyph to the completed row's `NovaThumbnail` (`icon = Icons.Rounded.Movie`, or `Icons.Rounded.AudioFile` for audio) and keep the row tap + the lime beacon. That removes the decorative third cue with a one-argument change. If the owner wants Dropbox's single-trailing-action grammar, remove the beacon at `1549-1564` instead and keep the row tap + overflow; do not keep all three.

**Risk:** low. The row tap and beacon both call the same `onPlay`; no behavior changes.

---

#### R5 — Browser address hint truncates at 100% and 200%

**Severity:** P2 · **Effort:** S (string-only)

**Evidence:**
- `strings.xml:24`: `address_hint` = "Search or enter website".
- `design_browser_strings.xml:12`: `address_hint_large` = "Search or URL".
- `BrowserScreen.kt:462-468`: the field switches to the large string only above 1.5× font scale.
- `05-browser-start-dark.png`: at 100% the hint renders "Search or enter web…" — the last word is already cut.
- `59-browser-light-200.png`: at 200% it renders "Search or …" — the large string still does not fit because the trailing tab badge and overflow consume the field width.
- The field has no visible label; the hint is the only statement of what it accepts.

**Benchmark:** Telegram and WhatsApp use short, complete placeholders in their search fields ("Search", "Search or start new chat") (`telegram.md:516-569`, `whatsapp.md:279-347`). A truncated placeholder is worse than a shorter complete one.

**Gap:** the first screen of the Browser looks unfinished, and the truncation gets worse as the user increases text size — the opposite of the accessibility intent.

**Smallest fix:** shorten the strings rather than fight the layout: `address_hint` = "Search or URL" and `address_hint_large` = "Search". This is a two-line resource change, keeps the tab badge and overflow, and fits at both scales. If the owner prefers the longer wording at 100%, move the overflow into the tab switcher menu to free ~48 dp; that is an M, not an S.

**Risk:** low. String-only; no behavior change.

---

### P3 — polish

---

#### R6 — The Wi-Fi chip is a one-way status label, not a control

**Severity:** P3 · **Effort:** S

**Evidence:**
- `DownloadsScreen.kt:225-228`: the chip is rendered only when `wifiOnly` is true.
- `DownloadsScreen.kt:544-572`: the chip is a `Surface(onClick = onOpenSettings)` with a Wi-Fi icon and the label "Wi-Fi only"; it has no On/Off state and no switch.
- `SettingsScreen.kt:328-329`: the real setting is a labeled row with a description.
- `11-downloads-active-dark.png`: the chip is present and reads as a status; when the setting is off, the chip disappears entirely.

**Benchmark:** The set consistently keeps a label and its state in one row — Telegram's chat row pairs name with timestamp/unread, WhatsApp's pairs name with preview/status (`telegram.md:516-569`, `whatsapp.md:279-347`). A status chip that vanishes when off is not wrong, but it hides the constraint exactly when the user might need to change it.

**Gap:** a user who disabled Wi-Fi-only has no reminder on the Downloads screen that mobile data may be used. A user who sees the chip cannot tell whether tapping it turns the mode on or opens Settings.

**Smallest fix:** always render the chip, with an explicit state ("Wi-Fi only · On" / "Wi-Fi only · Off") and keep the tap-through to Settings. If a toggle is preferred, make the chip a `Switch` row and keep the gear as a secondary affordance. Do not leave the current ambiguous middle state.

**Risk:** low. The setting already exists; this is presentation only.

---

#### R7 — Completed metadata can end a line on a dangling "·"

**Severity:** P3 · **Effort:** S

**Evidence:**
- `DownloadsScreen.kt:1519-1547`: the metadata is built by nesting `download_meta_join` twice (bytes · container, then the result · relative time).
- `strings.xml:422`: `download_meta_join` = `%1$s · %2$s` with ordinary spaces.
- `11-downloads-active-dark.png`: "10.5 MB · MP4 ·" ends the first line and "Yesterday" starts the next.

**Benchmark:** Dropbox's file row and Telegram's chat row keep metadata in a single trailing segment; they do not leave a separator at the line end (`dropbox.md:218-289`, `telegram.md:516-569`).

**Gap:** the dangling separator reads as a missing value, especially at 200% where the line wraps more often.

**Smallest fix:** bind the separator to the following segment with a non-breaking space: `%1$s ·&#160;%2$s`. The line can then break before the separator, not after it, so "· Yesterday" moves together instead of leaving a dot at the end. If the owner wants the whole metadata line to stay breakable without a leading dot, render the segments in a `FlowRow` with the separator as a sibling; that is an M, not an S.

**Risk:** low. One string resource; no code change.

---

#### R8 — Browser shortcuts collapse to one column at 200%, leaving half the width empty

**Severity:** P3 · **Effort:** S/M

**Evidence:**
- `BrowserScreen.kt:1698-1701`: `largeText -> 1` column; the normal path uses 2 or 3.
- `BrowserScreen.kt:1635-1647`: at large text "Add shortcut" moves under the "Shortcuts" title.
- `59-browser-light-200.png`: three shortcut cards stack in a single left column; the right half of the screen is empty, and the three shortcuts alone fill most of the first screen.

**Benchmark:** Dropbox's photo grid keeps 3 columns with square tiles (`dropbox.md:377-413`); Pinterest keeps 2 columns with an 8 dp gap (`pinterest.md:371-419`). Neither collapses to one column just because text is large; they adjust the tile, not the column count.

**Gap:** the start page's primary content becomes a long single-file list. The one-column rule avoids label truncation, but it over-corrects: the cards are half-width and the labels are short.

**Smallest fix:** use 2 columns at large text (`largeText -> 2`) and allow the label to wrap to 2 lines with ellipsis; if "Instagram" still truncates at 200%, switch the large-text shortcut to a full-width horizontal row (icon left, label right) instead of a square card. Keep "Add shortcut" on the title row when it fits; otherwise keep the current stacked action.

**Risk:** low/medium. Verify the longest label ("Instagram") and the 48 dp target at 200% before landing.

---

#### R9 — The tablet dock spans the full window

**Severity:** P3 · **Effort:** S

**Evidence:**
- `NovaNavHost.kt:837-848`: the dock's `Box` is `fillMaxWidth()` and the `Surface` is `fillMaxWidth()`; there is no max width or centering.
- `26/27/28-tablet-*.png`: the capsule runs from edge to edge at 1600 dp; the five items are ~320 dp apart, while the Home content column is capped and centred.
- `NovaNavHost.kt:942-948`: the labels are capped at 12 sp apparent at large text, so the dock's items stay small inside a very wide capsule.

**Benchmark:** Dropbox and Plex keep their bottom bars visually attached to the content column, not the window edge (`dropbox.md:415-449`, `plex.md:306-336`). A 1600 dp dock stops reading as a floating capsule.

**Gap:** the dock is the strongest repeated element on every screen, and on tablet it is the widest thing on screen — wider than the content it controls.

**Smallest fix:** give the dock `Modifier.widthIn(max = 600.dp).fillMaxWidth()` and center it in the existing `Box` (`contentAlignment = Alignment.Center`). The phone layout is unchanged; the tablet dock becomes a centered capsule under the content.

**Risk:** low. Layout-only; verify the 5 labels and the gesture inset at 600 dp.

---

## 6. Brand decisions, not defects

These were checked against the benchmark and are deliberately different. No change is recommended unless the owner wants strict parity.

| Decision | NOVA | Benchmark | Verdict |
| --- | --- | --- | --- |
| Active-tab lime wash | `NovaNavHost.kt:915-926` — a lime wash settles behind the selected icon | Plex, Telegram, Reddit and Pinterest use `indicatorColor = Color.Transparent`; Dropbox uses a `BlueTint` indicator (`plex.md:306,336`, `telegram.md:602`, `reddit.md:529-535`, `pinterest.md:460,478`, `dropbox.md:444`) | Keep. Dropbox proves a tinted indicator is within the set; the wash is part of NOVA's identity. |
| Labeled dock | Icon + label at every scale, label capped at 12 sp apparent at 200% (`NovaNavHost.kt:942-948`) | Pinterest is icon-only (`pinterest.md:421-478`); the others label their tabs | Keep. Labels are an accessibility gain; the cap keeps "Downloads" legible. |
| Home has no recent rail | The grab surface is the content (`SCREEN_STATES.md:12`) | Dropbox Recent files, Plex On Deck, WhatsApp chats, Reddit/Pinterest/TikTok feeds | Keep. If product later adds recents, the Dropbox Recent file card (`dropbox.md:338-375`) is the closest pattern. |
| Full-bleed player | Player bypasses the reading measure (`SCREEN_STATES.md:84`) | Plex and TikTok are full-bleed | Keep. Correct for video. |
| PiP offered for video | `INTERACTIONS.md:56-57`, `SCREEN_STATES.md:92`, FR-PLY-001 | Not a benchmark requirement | Keep. It is an intentional, documented feature. |

---

## 7. Verified non-issues and false positives

These were specifically re-tested because the working notes or the prior audit flagged them. They should not be re-opened without new evidence.

1. **Player landscape "Next" contrast — not a defect.** The earlier note said the next control had no dark scrim. Pixel sampling of `09-player-landscape-controls-dark.png` (2400×1080) shows the interior of the forward and next controls at RGB ~85–102 against bright video at ~178; both are inside the same `PlayerTransportButton` glass circle (`PlayerChrome.kt:569-580`, `1877-1902`). The next glyph is a triangle+bar, so the circle is less obvious than the circular rewind/forward arrows, but the scrim and border are present. No change needed.
2. **PiP is intentional.** `INTERACTIONS.md:56-57` and `SCREEN_STATES.md:92` document video-only PiP on Android 8+, never for Vault or audio-only. The player's PiP control is not a benchmark violation.
3. **Queue access works.** The top-bar queue icon opens `PlayerQueueSheet`; captures `31-player-landscape-queue-check.png` and `32-player-queue-sheet-landscape.png` show the sheet with the current row marked. The earlier failed tap hit "Next item".
4. **"All 9" is not black-on-black.** The selected Library chip is lime `198,244,50` with ink `17,20,10`; the contrast is ~14:1. The 200% capture `61-library-light-200.png` confirms it.
5. **Settings 200% dock overlap is viewport overlap, not clipping.** `SettingsScreen.kt:984` applies `bottomBarClearance`; the list scrolls above the floating dock. The second card is partly behind the dock only because the list is at the top, not because content is unreachable.
6. **Home's empty lower half is the documented launcher state.** `SCREEN_STATES.md:12`: "No active transfer card; the grab surface is the content." The benchmark home screens are content feeds; NOVA is a downloader. Do not add a recent rail without a product decision.
7. **Library thumbnails for adb-pushed fixtures are a fixture limitation.** The app-owned download `Mov bbb.mp4` renders a real frame in `36/37-library-after-app-download.png`; the adb-pushed `Holddemo`/`Queuedemo` fixtures show glyphs, which is consistent with the app not being able to read those files directly under scoped storage. `VideoThumbnailLoader.kt:75` samples frame 0 and `81-84` falls back to `ThumbnailUtils`; a MediaStore `content://` fallback would improve externally added files, but the capture does not prove a bug for NOVA-owned downloads. This is a P3 resilience opportunity, not a confirmed finding.
8. **Downloads "Clear all" stacking at 200% is a deliberate adaptation.** `DownloadsScreen.kt:838-860` stacks the action under the title rather than clipping it. The action remains reachable at 48 dp; no overlap. The same is true of the Library section header at `LibraryScreen.kt:757-784`. Both are acceptable large-text behavior; only Downloads' filter row (R2) changes the control's shape enough to warrant a fix.
9. **Options sheet at 200% is usable.** The confirm button remains visible at `[132,1987][948,2196]`; no clipping or overlap. The helper line and "No re-encode" are present (`DownloadOptionsSheet.kt:448-465`).
10. **Vault screens are un-capturable by design.** `FLAG_SECURE` blocks screenshots; the audit used code and UI hierarchy only. This is a privacy feature, not a UI defect.

---

## 8. 200% and tablet evidence

### 200% phone

| Surface | Capture | Result |
| --- | --- | --- |
| Home | `18-home-dark-200.png`, `58-home-light-200.png` | Hero and body wrap cleanly; input and CTA reachable; dock labels fit. No finding. |
| Browser | `19-browser-start-dark-200.png`, `59-browser-light-200.png` | Address hint truncates (R5); shortcuts 1-column (R8). |
| Downloads | `20-downloads-dark-200.png`, `60-downloads-light-200.png` | Filter chips stack (R2); empty "Downloading now" (R3); "Active0" tight gap. |
| Library | `21-library-list-dark-200.png`, `61-library-light-200.png` | Stats wrap acceptably; Vault pill becomes icon-only with a content description (`LibraryScreen.kt:944-975`); section header stacks controls. No clipping. |
| Player portrait | `23-player-portrait-dark-200.png` | Title/meta and quick actions remain reachable; no clipping. |
| Options | `24-options-dark-200.png` | Confirm button visible; no clipping. |
| Settings | `22-settings-light-200.png` | Storage card and list scroll above the dock; no unreachable content. |

### Tablet (1600 dp, light)

| Surface | Capture | Result |
| --- | --- | --- |
| Home | `26-tablet-home-light.png` | 720 dp content column is capped and centred; dock is full-width (R9). |
| Library | `27-tablet-library-light.png` | Split panes work; header and list run edge-to-edge (R1); inspector is readable but the composition is left-heavy. |
| Downloads | `28-tablet-downloads-light.png` | Split panes work; empty "Downloading now" (R3); completed rows repeat the play cues (R4); dock full-width (R9). |

The tablet pass confirms the G3 fix: both dashboards reach the 840 dp split. The next step is composition, not reachability.

---

## 9. Recommended order

1. **R3** — remove the empty "Downloading now" header. Smallest change, biggest first-screen payoff.
2. **R5** — shorten the two address hints. String-only; removes a visible truncation at both scales.
3. **R4** — replace the completed-row thumbnail's default play glyph with a neutral media glyph. One argument; removes the third play cue.
4. **R2** — restore a horizontally scrollable filter row at 200%; re-test the longest label and the largest count. If product prefers wrapping, amend `DESIGN.md:119` and align Library/Downloads instead.
5. **R1** — cap the two dashboard routes at a composed width (start at 1200 dp) and update `DESIGN.md:25` to document the split-pane exception. Verify at 840/1200/1600 dp.
6. **R6–R9** — batch the P3 polish: Wi-Fi chip state, metadata separator, shortcut columns, tablet dock width.
7. **Docs** — update `DESIGN.md:25` and `DESIGN.md:119` to match whichever decisions are taken in R1/R2. Code and contract should not disagree.
8. **Regression** — add 200% phone and 1600 dp tablet captures to the UI evidence set; the two paths that produced every finding in this report are the ones most likely to regress.

### Acceptance checks for the fixes

- 200% phone: no clipped/overlapping text; the filter row is one line or a deliberate, documented wrap; all chips reachable.
- 1600 dp tablet: the two-pane layout still opens at ≥840 dp; the header, list measure and dock are composed inside a centered max width; the player remains full-bleed.
- Completed row: one visible primary play affordance plus the overflow; the thumbnail is a real frame or a neutral media glyph, never a third play triangle.
- Browser: the full address hint is visible at 100% and 200%; no ellipsis in the placeholder.
- Downloads default tab: no section header with a zero count and no rows.

---

## 10. Appendix

### Capture index

| File | State |
| --- | --- |
| `01-settings-light.png` | Settings, light, 100% |
| `02-appearance-light.png` | Appearance, light |
| `03-appearance-dark.png` | Appearance, dark |
| `04-home-dark.png` | Home, dark, 100% |
| `05-browser-start-dark.png` | Browser start, dark, 100% |
| `06-library-list-dark.png` | Library list, dark, 100% |
| `07-library-grid-dark.png` | Library grid, dark, 100% |
| `08-player-portrait-dark.png` | Player portrait, dark |
| `09-player-landscape-controls-dark.png` | Player landscape, chrome visible |
| `10-player-queue-sheet-dark.png` | Queue sheet, portrait |
| `11-downloads-active-dark.png` | Downloads, Active, dark, 100% |
| `12-downloads-done-dark.png` | Downloads, Done, dark |
| `15-download-details-dark.png` | Download details, dark |
| `18-home-dark-200.png` | Home, dark, 200% |
| `19-browser-start-dark-200.png` | Browser start, dark, 200% |
| `20-downloads-dark-200.png` | Downloads, dark, 200% |
| `21-library-list-dark-200.png` | Library list, dark, 200% |
| `22-settings-light-200.png` | Settings, light, 200% |
| `23-player-portrait-dark-200.png` | Player portrait, dark, 200% |
| `24-options-dark-200.png` | Download options, dark, 200% |
| `25-library-list-light.png` | Library list, light, 100% |
| `26-tablet-home-light.png` | Home, tablet 1600 dp, light |
| `27-tablet-library-light.png` | Library, tablet 1600 dp, light |
| `28-tablet-downloads-light.png` | Downloads, tablet 1600 dp, light |
| `31-player-landscape-queue-check.png` | Landscape queue check |
| `32-player-queue-sheet-landscape.png` | Landscape queue sheet |
| `36-library-after-app-download.png` | Library list after an app-owned download |
| `37-library-grid-after-app-download.png` | Library grid after an app-owned download |
| `58-home-light-200.png` | Home, light, 200% |
| `59-browser-light-200.png` | Browser start, light, 200% |
| `60-downloads-light-200.png` | Downloads, light, 200% |
| `61-library-light-200.png` | Library list, light, 200% |

### Source-line index

| Area | Files |
| --- | --- |
| Host width / dock | `NovaNavHost.kt:344-358`, `837-848`, `915-926`, `942-948` |
| Downloads filters / sections / rows | `DownloadsScreen.kt:220-228`, `343-365`, `385`, `544-572`, `685-750`, `1475-1489`, `1519-1547`, `1549-1564` |
| Library header / split / large text | `LibraryScreen.kt:334-344`, `441-456`, `572-575`, `701-724`, `757-784`, `944-975` |
| Browser address / shortcuts | `BrowserScreen.kt:462-468`, `1635-1647`, `1698-1701`; `strings.xml:24`; `design_browser_strings.xml:12` |
| Thumbnails | `VideoThumbnailLoader.kt:75`, `81-84`; `NovaComponents.kt:316-340` |
| Player | `PlayerChrome.kt:569-580`, `1877-1902`, `2101-2199` |
| Design contract | `DESIGN.md:25`, `119`; `SCREEN_STATES.md:12`, `84`, `92`; `INTERACTIONS.md:56-57` |

### Device state at the end of the audit

- Portrait, `font_scale=1.0`, `wm size`/`wm density` reset to physical values.
- App left on Home (verified by UI dump); the last theme used was light (captures 58–61).
- The only source-tree addition from this audit is this report; the pre-existing 415-entry dirty tree was left untouched, and the screenshots live under the ignored `build/reports/` tree.

---

*Prepared as analysis only. No source, resource, Gradle, Vault or navigation change was made; no commit, tag, push, signing or deploy was performed.*
