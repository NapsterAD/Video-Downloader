# NOVA — UI/UX Consistency Audit (2026-11-21)

> **Status: FIXED (same day).** A four-agent coding crew (3 fix agents with disjoint
> write scopes + 1 hy4-flash-free vision reviewer) implemented all findings below.
> Final `./gradlew build` is green (debug + release + lint + 307 tests), and the
> rebuilt APK was verified on the API-37 emulator: Home has no contradictory stats
> or duplicate "Supported Portals", Browser has one tab count + no PREMIUM chip,
> Downloads has a title and inline filter counts, Library has one Figma-style header,
> Background setup shows step "1", and Settings contains the new Extraction section,
> Parallel downloads switch, Battery settings, Download folder and Figma subtitle.
> Fresh screenshots of the fixed build: `docs/screenshots/fixed_*.png`.
>
> **Second pass (re-audit → re-fix):** a fresh source audit + on-device re-verification
> found 6 leftovers, all now fixed: Rename action is live with a real rename dialog
> and Room persistence (`NovaSharedViewModel.renameCurrent`); the bottom bar is now
> always composed so the Settings slot highlights (device parent node `selected=true`);
> the NETWORK section was folded into DOWNLOADS (Secure DNS still functional); dead
> `onOpenSettings`/`viewModel` params, Person/Tune imports and 20+ dead strings were
> removed; and `DownloadOptionsUiTest` asserts the real corrected CTA copy again.
> Final `./gradlew build` green; device re-verification was 18/18 PASS with zero crashes.

**How this was produced.** A two-agent audit crew (senior UI/UX designer + Compose layout reviewer) examined the current app: 15 screenshots in `docs/screenshots/`, 12 Figma frames in `docs/figma_*.png` plus the live Figma node inventory, fresh `uiautomator` text/bounds dumps from the API-37 emulator, and the current Compose source. A CrewAI flow (`nova_ui_audit/`) was scaffolded with the same two personas for repeatable re-runs, but **no LLM provider key is configured**, so the in-harness crew performed this run. No code was changed by the audit.

**Evidence honesty:** neither agent could visually open the PNGs (no image input on the available model). Findings rest on exact node geometry/colors, text+bounds dumps, and source lines. Figma itself has zero text overlaps/out-of-frame nodes, and the current dumps have no ellipsis or overlapping TextView boxes — so the reported defects are *structural* causes (duplicate copy, cramped layout, missing options) and Figma drift, not claimed glyph-level collisions.

## Priority table

| # | Sev | Screen | Issue | Fix | Evidence |
|---|-----|--------|-------|-----|----------|
| 1 | **High** | Player | 3× "Play", 2× "Detect", 2× "00:00"; duplicate title in queue card | One transport control, one title, real duration; restore Figma's Rename action | `12_player.png`; `PlayerScreen.kt:398-404,466-479`; Figma 06 |
| 2 | **High** | Download details | "Resume" action on a **Completed** file | Replace with Open/Play; keep Resume only for Paused | `11_download_details.png`; Figma 09 shows Pause/Cancel for active |
| 3 | **High** | Settings | Figma rows **Battery settings** and **Download folder** absent; extra NETWORK section | Restore Figma IA under PERMISSIONS / STORAGE & PRIVACY | Figma 07 nodes 16:209/16:214; `SettingsScreen.kt:267-285` |
| 4 | Medium | Options sheet | "MP4 · Video · MP4 · 14 B" duplicate metadata | `MP4 · 1080p · 14 B`; CTA `Download 1080p MP4 · 14 B` | Figma 03 compact meta line |
| 5 | Medium | Browser | Tab count "1" shown twice (top chip + bottom toolbar) | Keep one count with content description | `02_browser.png` |
| 6 | Medium | Settings | "NOVA / Discover videos & music" card copies Home subtitle | Restore Figma "Make NOVA work your way"; drop brand card | Figma 07; `05_settings.png` |
| 7 | Medium | Library/Browser | "NOVA PREMIUM" chip duplicated above page title; Downloads has no title | One Figma-style title+subtitle pattern per tab | Figma frames 01/02/04/05 |
| 8 | Medium | Home | "0 Live" + "—" stats contradict "Nothing downloading" | Hide stats when idle; never pair placeholder with real 0 | `01_home.png`; Figma 01 has no stats strip |
| 9 | Medium | Home | 3 stat values misaligned by 15 px | Single Row, shared baseline, 8 dp value→label gap | `audit_home.xml` dumps |
| 10 | Medium | Background setup | Step markers 2,3 but no 1 | Add step-1 check with legend or number 1 | `07_background_setup.png`; Figma 08 node 16:232 |
| 11 | Medium | Settings | Two engine kill-switches unexposed (`newPipeExtractorEnabled`, `siteParsersEnabled`) | Add Advanced/Extraction SwitchRows bound to DataStore | `SettingsDataStore.kt:38-40`; zero UI refs |
| 12 | Medium | Settings | Concurrency chevrow silently flips 1↔2 | Radio/dialog or labelled Switch, remove chevron | `SettingsScreen.kt:224-232` |
| 13 | Medium | Browser/Notification settings | Switch rows double-handled (row click + Switch) | Parent clickable + `Switch(onCheckedChange=null)` or drop parent click | `BrowserSettingsScreen.kt:231,252`; `NotificationSettingsScreen.kt:115,136` |
| 14 | Medium | Clear browsing data | Implemented in Settings **and** Browser settings | Single owner in Settings; Browser row deep-links | Figma 07 places it once |
| 15 | Low | Vault | "hidden from every gallery" twice | Shorten empty-state copy | `09_vault.png` |
| 16 | Low | Background setup | "Background downloads: on" pill restates switch | Delete pill | Figma 08 |
| 17 | Low | Settings/Notifications | Title/subtitle boxes touch (0 gap; Figma 7–12 px) | 4 dp Spacer between title and subtitle | dumps + Figma 07/12 |
| 18 | Low | Downloads | Filter count badges 5 px below labels | Vertically center or inline "Active 2" | `03_downloads.png`; Figma 04 |
| 19 | Low | Home | Settings gear detached from nav pill (87 px gap) | Move to top bar or into pill | `01_home.png`; Figma 01 |
| 20 | Low | Settings row geometry | `padding(start=60.dp)` misaligned by 2 dp | Shared settings-row icon slot constant | `SettingsScreen.kt:463` |

## P0 — layout risks at 200% font / 320 dp (from the Compose reviewer)

- Fixed-height tiles clip growing text: `HomeScreen.kt:939,976,741,364,407,632`; `DownloadsScreen.kt:430,619`; `BrowserScreen.kt:777,1000`. Replace `height(x.dp)` → `heightIn(min = x.dp)` and add `overflow = Ellipsis` wherever `maxLines` is set.
- Bottom nav labels clip: `NovaNavHost.kt:494,563-568` (`height(68.dp)`, `maxLines=1`, no overflow).
- Browser tab-count badge is a 16 dp circle holding Text: `BrowserScreen.kt:840-848` → `defaultMinSize(24.dp)`.
- Unweighted metadata Rows run off-card: `DownloadsScreen.kt:842-871`, `HomeScreen.kt:1055-1061`, `LibraryScreen.kt:429-434`, `VaultScreen.kt:319-320`, `PlayerScreen.kt:416-421,475-479`. Compose one string, `weight(1f)` + `maxLines=1` + `Ellipsis`.
- Download sheet row overflow: `DownloadOptionsSheet.kt:511-541` → weight the title column, ellipsize `inline`.
- Bookmark tile title collides with overlay delete button: `HomeScreen.kt:466-484` → reserve `padding(end=32.dp)`.
- Off-grid dp and inconsistent radii: `NovaNavHost.kt:487-516`, `SettingsScreen.kt:155,192,199,463`, `BackgroundSetupScreen.kt:101`, `LibraryScreen.kt:427,442`, `DownloadOptionsSheet.kt:89,177`. Use `NovaSpacing.*` and `MaterialTheme.shapes.*`.
- Bottom-clearance magic numbers doubled: `HomeScreen.kt:267` (180 dp), `DownloadsScreen.kt:170 + 309` (96 + 80 dp), `LibraryScreen.kt:325`, `VaultScreen.kt:282`. One `NovaSpacing.bottomBarClearance` token.

## What is actually correct

- Notification settings screen matches the Figma four toggles + note card exactly.
- Settings values **are** genuinely persisted and consumed: Wi-Fi only, background downloads, secure DNS, ad-block, desktop mode, search engine, four notification toggles (`SettingsDataStore.kt:99-143`; `DownloadCoordinator.kt:220,258`; `DownloadForegroundService.kt:79-96`; `DohDns.kt:118`).
- Figma frames contain zero text-node overlaps or out-of-frame text.

## Suggested fix order

1. Player + Download details duplicate/wrong actions (#1, #2).
2. Settings IA: restore Figma rows, expose the two engine switches (#3, #11, #12).
3. Options sheet + Browser duplicate labels (#4, #5, #14).
4. P0 font-scale layout fixes (fixed heights → `heightIn`, weighted meta rows).
5. Header consistency and Home stats (#6–#10).
6. Spacing/grid cleanup (#17–#20).

## CrewAI repeatable harness

`nova_ui_audit/` contains a CrewAI 1.15 flow with two agents (`ui_designer`, `compose_reviewer`), three sequential tasks, a deterministic evidence tool (`nova_evidence`), and `.env.example`. To run with a real LLM: copy `.env.example` → `.env`, add your provider key, then `cd nova_ui_audit && crewai run`. Report is written to `output/nova_ui_audit.md`. Current machine has **no provider key set**, so this run used the in-harness agents instead.
