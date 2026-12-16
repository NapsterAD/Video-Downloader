# NOVA Android UI and UX audit

16 December 2026 · Design recommendation · No app changes

**Native Android fit passes.** The five destinations, real Back navigation, bottom sheets, media controls and typography feel coherent. The most consequential gaps occur when a user needs to predict what a tap will do to a file. Start with the boundary between public storage and Vault. Next, fix the path from submitting a link to finding the resulting task.

[Open the four proposed screens](NOVA_CONCEPT_2026-12-16.svg) · [Design contract](DESIGN.md) · [Expected states](SCREEN_STATES.md) · [Acceptance criteria](../product/ACCEPTANCE_CRITERIA.md)

![Proposed Home, format sheet, Downloads and public restore dialog with illustrative data](NOVA_CONCEPT_2026-12-16.svg)

These independent examples use fictional public media and generic Vault copy. They illustrate hierarchy at compact width. They are not screenshots or an approved change to the design contract.

## Assessment

| Dimension | Score out of 4 | Basis |
|---|---:|---|
| Accessibility | 2 | Good control names in the dock and player. The selected format lacks state semantics, secondary text fails contrast in Light and the dock counters text scaling. |
| Performance | 2 | Cached thumbnails and lazy collections help. One completed-history item composes every row. The intro consumes touches for a fixed timeline. Frame time remains unmeasured. |
| Appearance and theming | 3 | Dark, Light and AMOLED share consistent tokens. The large Home panel dominates a small decision. Decorative ink carries meaningful data in the picker. |
| Android interaction | 3 | Familiar navigation and sheets. A single icon handles several browser actions, optional permissions look mandatory and some destructive actions bypass confirmation. |
| Adaptivity | 2 | One-column Library and split inspectors are useful. Fixed controls leave little room for actual files at 200%. The global dock has a constrained width budget. |
| **Total** | **12/20** | **Acceptable, with significant work needed.** This is an expert assessment. It does not measure task success, accessibility certification or user sentiment. |

**18 findings** — 1 P0, 9 P1, 7 P2 and 1 P3. P0 blocks the requested operation in a specific path. P1 materially affects trust, accessibility or task completion. P2 introduces friction with a workaround. P3 is polish. Priorities reflect impact and recoverability. No production frequency data was available.

### Evidence and limits

- Reviewed the working tree at `78c01203e091776636612421d80228a84e0ade8f`, with 426 existing status entries at baseline. File references below use the working copy under `app/src/main/java/com/nova/downloader/`. Resource names refer to `app/src/main/res/values/`.
- Inspected 13 archived Realme RMX3370 Android 13 frames in `build/reports/harness/20261207-phase5-redesign/`. Home Dark 100% and Light 200%, Browser Light idle and Dark typing/tabs, Downloads and Library Dark 100% and Light 200%, Settings Dark 100% and 200%, Appearance AMOLED 200% and Player Dark 200%. Used the bundle README for provenance. Several captures show an earlier all-label dock. Current Compose and the final Home captures take precedence. The Settings eyebrow in older frames is also stale.
- The current Full debug APK SHA-256 matches the final bundle, `465208C69DF15D904D67B7D6748F6AE804816CB6265972F0696234837B2039F0`. This does not date every frame to that last build. No physical device was attached. A temporary read-only API 37 AVD booted, but debug installation failed in three attempts (package service interruption, service unavailable, then missing temporary APK). Stopped and closed it. No fresh device pass, instrumentation, TalkBack session, tablet run, Vault capture or usability study. Do not infer clipping from a partly scrolled frame.
- **Code** means the behavior or condition follows from the source. **Frame** means the visual evidence is in the archived set. **Measured** means calculated from tokens or layout constraints. Risk predictions and suggested copy are proposals. No real titles, links, recovery material or private screenshots are reproduced.

## Fix first

### 01 · P0 · Locked Vault loses the rest of a batch
**Code · Library and Vault · FR-VLT-001/002, AC-VLT-002 · Harden**

Select three public files and choose Move to Vault while locked. `LibraryScreen.kt:502–514` clears the selection. `LibraryViewModel.kt:247–265` stores one ID and exits the loop on Locked or NotSetUp. `core/vault/VaultPendingMoves.kt:16–33` holds a single ID. `VaultViewModel.kt:1122–1147` handles that one ID. The remaining files can stay public without a batch summary. The risk is mistaken privacy, not loss of those files.

**Change.** Keep the selection until authentication and confirmation. Show “Move 3 files to Vault?” and explain that verified moves remove the local public originals. Keep the operation in memory, scoped to the current request. On cancellation, return to selection without moving another item. After process death require a fresh decision. Until the complete flow exists, block locked batch submission and offer “Unlock to move 3 files”.

**Verify.** Exercise locked, uninitialized, already unlocked and mid-batch lock. With one failure, show “2 moved · 1 still public” and retain the unresolved selection. Never show names outside an unlocked secure view. Setup alone must move nothing.

### 02 · P1 · Restore can expose a file in one tap
**Code · Vault · FR-VLT-002/003 · Harden**

“Restore to library” calls the restore callback immediately in `VaultScreen.kt:1478–1480`, wired at 820 and 849 to `VaultViewModel.kt:1059–1065`. `core/vault/EncryptedVaultRepository.kt:1596–1665,2052–2063` prefers public Movies, Music or Pictures and can fall back to app storage. A menu tap can change who sees a file.

**Change.** Open a secure confirmation identifying the selection, destination and visibility, as shown in the concept. Make “Keep in Vault” the safe dismissal. If only app storage is available, explain that different outcome. Report the actual location after success. Use “Restore encrypted backup” only for the separate backup flow.

**Verify.** Back, outside tap, screen lock and cancellation produce zero writes. Confirm once, prevent repeat taps and show the actual outcome. A failed restore keeps the Vault item accessible. Preserve secure-window and lock behavior.

### 03 · P1 · “Moved” can overstate privacy
**Code · Library, Vault · FR-VLT-002, AC-VLT-002 · Clarify and harden**

The single-item menu calls Move directly (`LibraryScreen.kt:1362–1366`). `EncryptedVaultRepository.kt:1567–1584` returns success after the encrypted commit even if local deletion needs retry or provider cleanup is uncertain. `LibraryViewModel.kt:295–304` maps success to “Moved to vault”. The copy can imply the original is gone. The public Library also displays the Vault count regardless of authentication (`LibraryScreen.kt:347,984–1024`).

**Change.** Confirm the move. Distinguish “Saved in Vault · original removal pending” from “Moved to Vault” using a real cleanup result. Preserve the confirmed encrypted copy and journal. If deletion is unverified, tell the user to check the original. Hide the count when locked and retain a text label at large sizes. Keep the existing Gallery import's separate verified-originals decision and cloud-copy explanation.

**Verify.** Simulate a successful commit followed by failed deletion. The encrypted save remains successful, the public copy is acknowledged and the message changes only when cleanup is confirmed. Do not infer cleanup from a disappearing Library row.

### 04 · P1 · Remove, cancel and delete have different costs
**Code · Downloads, details, Library · FR-DL-004, FR-LIB-002 · Clarify**

`DownloadsScreen.kt:505–578` confirms actions using generic text. `DownloadDetailsScreen.kt:408–496` invokes remove/cancel and returns immediately. `engine/downloader/DownloadCoordinator.kt:390–442` hides completed entries, but cancellation deletes partials and the task. Library's single-file prompt says “This removes the file from your library” while `LibraryViewModel.kt:214–225` deletes the file. Its batch copy is clearer.

| Intent | Proposed action | Consequence shown before confirmation |
|---|---|---|
| Hide a finished entry | Remove from Downloads | The file stays in Library and on your device. |
| Clear finished history | Clear finished entries | Give the count and explain that saved files remain. Hide the action for zero entries. |
| Stop and discard | Cancel download | Name the task and say partial progress will be lost. Offer Pause when available. |
| Delete media | Delete from device | Name the file or count and state that the local file will be deleted. |
| Remove a failed transfer | Discard transfer | Explain whether any saved partial will be removed. |

**Verify.** The row, details and menus use the same action policy. Back preserves data. A failed deletion retains the row and a recoverable error. Never offer Undo for an irreversible delete.

### 05 · P1 · Home can discard a rejected request
**Code + frame · Home · FR-HOME-001, AC-HOME-001 · Harden**

`HomeScreen.kt:180–188` clears the query and hides the keyboard immediately. `navigation/NovaSharedViewModel.kt:223–226` can return on invalid input or an in-flight request without accepting the new one. The empty arrow also looks available. Resolver failures disappear after six seconds (`LinkGrabBanner.kt:121–148`). A user may have to reconstruct their input.

**Change.** Keep the draft on-screen until an accepted handoff. With a link show “Check link”, with a search show “Search web”, and while busy show “Checking link…” with one submission in flight. Give the IME and button the same behavior. Show field-level correction for rejected input, and Retry or Edit after a timeout. Keep validation unchanged. Never retain signed URLs in logs or saved state for this convenience.

**Verify.** Try blank, rejected scheme, text, safe link, offline, rapid repeat and a second edit during resolution. Each gets feedback. An earlier result cannot clear a newer draft. Nothing queues before confirmation.

### 06 · P1 · Duplicate prompt offers actions that do nothing
**Code · Share, paste and download · FR-HOME-001 · Clarify**

`NovaNavHost.kt:681–721` labels every unfinished duplicate Resume. `NovaSharedViewModel.kt:751–761` handles paused, retry-wait, failed and canceled states, then does nothing for other states. Active and queued matches are eligible in `DownloadCoordinator.kt:149–160`. A tap can simply close the prompt.

**Change.** Route queued/running/waiting tasks to “View download”. Offer Resume for paused tasks, an appropriate recovery action for failures, and Open for readable completed files. Keep “Download again” explicit and secondary. If the file disappeared, retain the dialog and offer recovery. Route actions by task ID and output profile.

**Verify.** Each state opens the promised screen or changes the intended row exactly once. Include stale content URIs, storage-full and junk responses. No extra download starts from dismissal.

### 07 · P1 · The queue can hide the task just created
**Code + frame · Downloads · FR-DL-001/004/009 · Restructure**

The ViewModel defaults to ALL. `DownloadsScreen.kt:196–217,301–359,403–468,1922–1926` maps that to Active, excludes queued items from the active bucket and appends recent completions even under Queued. The archived Dark frame shows “Active 0” selected over three completed rows with “Done 10”. A newly queued standalone item can be absent from the landing list.

**Change.** Use two main views, **In progress** and **Done**. In progress contains all unfinished rows, grouped into Needs attention, Transferring, Waiting, Paused and Queued. Count each task once. Preserve queued-only filtering as a secondary option. Open Done when only completions remain on initial entry. Respect a deliberate filter and avoid automatic jumps as rows change. After enqueue reveal the new row by ID.

**Verify.** Test queued-only, failed-only, completed-only, mixed, filtered, true zero and a batch. The selected count matches its contents and no completed ledger appears under a pending filter. Keep the existing initial loading state and truthful empty action.

### 08 · P1 · Unknown sizes can produce a 100% batch
**Code + arithmetic · Downloads · FR-DL-001, NFR-REL-001 · Harden**

`DownloadBatch.kt:48–67` uses downloaded bytes as the denominator for unknown totals. Two running items at 4 MB and 6 MB with unknown totals give 10/10. `DownloadsScreen.kt:1728–1740` renders that ratio as 100% and a full rail even with zero finished items.

**Change.** While any unfinished size is unknown show “0 of 2 complete · 10 MB received” with indeterminate progress. Use a separate “Finishing” state after transfer. Reserve completion for confirmed outputs.

**Verify.** Unknown-only, mixed sizes, retry, conversion and failure never look complete before the corresponding files are ready. Counts remain readable without color.

### 09 · P1 · The options sheet hides critical selection information
**Code + measured · Options · FR-DET-003, FR-DL-007/008, NFR-A11Y-001 · Harden**

`DownloadOptionsSheet.kt:317–365,379–440,482–530,831–929` renders Audio first even when Video is chosen. Preview requires a long press. The output chips expose selection, but stream tiles use a decorative check and a combined click without selected semantics. A blocked tile has a decorative lock, while the footer explains only the chosen blocked state. If no stream reaches the component, the nullable enabled check permits a no-op button. That last condition is a defensive gap, not a reproduced production route.

**Change.** Lead with the selected media type, a visible Preview action and single-choice rows. Give each row radio semantics, a spoken name, quality, estimate and a readable reason when blocked. Keep output profile, bitrate and subtitles under More options with the current summary visible. Pin intended destination and visibility above the action. Use “Download MP4 · ~84 MB” for an estimate, “Size unknown” when necessary and “Convert to MP3” for conversion. Never present source size as final converted size. Disable confirmation without an eligible choice.

**Verify.** Preview and Back preserve the pick. A mixed list explains each disabled row. Pending, empty and blocked states cannot enqueue. Test selection with TalkBack and no long press. Confirm the actual saved format after adaptive fallback.

### 10 · P1 · Light-theme metadata is too faint
**Measured · Options and Library · NFR-A11Y-001, AC-A11Y-001 · Accessibility**

Token calculations use linearized sRGB relative luminance and (lighter + 0.05) / (darker + 0.05). The design contract calls for 4.5:1 for normal text and 3:1 for meaningful icon boundaries. These are opaque pairs, excluding disabled alpha, images and animation.

| Actual pair | Ratio | Decision |
|---|---:|---|
| Decorative `#7C8277` on Light well `#EEEFE8` | 3.41:1 | Fails small text. Used for unselected “No re-encode” and audio bitrate at `DownloadOptionsSheet.kt:529,899`. |
| Secondary `#64695D` on the same well | 4.88:1 | Use for the two labels. |
| Secondary `#A3AAB3` on Dark well `#20242A` | 6.65:1 | Keep. |
| On-accent `#11140A` on lime `#CEEB48` | 13.83:1 | Keep. |
| Light accent ink `#4D6B00` on fixed obsidian `#0F1113` | 3.08:1 | The small count in `LibraryScreen.kt:1015–1021` fails in Light. Use on-obsidian ink if a count is shown. |

**Verify.** Check enabled text, selected outlines, focus and disabled-state explanations in each theme. Put important blocked reasons outside a dimmed container. Keep the player stage independent of app theme.

## Improve the everyday flow

### 11 · P2 · First launch spends attention before the user can act
**Code · Startup and setup · FR-DL-010, FR-SET-001, NFR-PERF-001 · Onboard**

`AnimatedSplashScreen.kt:91–107,244` has a 2,050 ms timeline and consumes touches even though the destination composes underneath (`NovaApp.kt:16–25`). This is authored duration, not measured startup latency. `BackgroundSetupScreen.kt:131–148,201–229,262–288,337–370` counts battery exemption toward essential readiness, offers optional all-files settings on Android 11+ and places Continue after the cards. There is a skip path. The permission dialog is user-triggered here. `NovaNavHost.kt:735–737,769–771` invokes the notification launcher again on confirmation. Actual system prompt frequency was not tested.

**Change and verify.** Let returning users and shared links reach the task immediately. Keep a short brand handoff only while startup work is necessary. Lead the guide with Continue, explain public saving and request notifications contextually once. “Notifications show progress outside NOVA. You can always check Downloads.” Remove broad file access from normal setup. Describe battery changes as optional, with no continuity guarantee. Check a fresh install, denial, repeat download, Back and reduced motion.

### 12 · P2 · Home repeats instructions and clipboard information
**Frame + code · Home and Browser · FR-HOME-001, NFR-PRIV-001 · Simplify**

Dark Home shows “Discover videos & music”, “Ready to Download”, another explanatory sentence, an input hint and the clipboard claim. The permanent hint is rendered whenever typing stops (`HomeScreen.kt:223–242,396–436`). A separate offer can appear above Home or Browser. The host reads on resume and only replaces the offer for a non-null candidate (`NovaNavHost.kt:210–226,322–345`). The fallback in `ClipboardGrabBanner.kt:147–148` uses `UrlValidator.displayUrl`, which can leave a query visible.

**Change and verify.** Keep the NOVA wordmark, a compact heading and the field. Use one paste action with a safe host only. Clear stale offers after clipboard changes. Avoid reading on unrelated routes. Never show query strings in the hint. Keep one live transfer when relevant and let idle space remain empty. Test absent, denied, dismissed, replaced and cleared clipboards. Typing must leave the field stable when the keyboard opens.

### 13 · P2 · The browser action changes meaning without persistent guidance
**Code + frame · Browser · FR-BRW-001, FR-DET-001/002/003, AC-DET-002 · Clarify**

The new-tab hierarchy works. On a page, a one-time toast explains play-first. The floating button can mean play first, download, start recording or stop recording (`BrowserScreen.kt:242–248,1134–1183,1217–1234,1302–1310`). `BrowserViewModel.kt:519–555,1319` already owns a 20-second capture window. The screen does not show a corresponding countdown.

**Change and verify.** Use a short label beside the existing control while its meaning is changing. Use “Play a video first”, “Checking this video · 12 s”, “Choose format”, “Start recording” and “Stop recording”. Distinguish a recording from detection. Read the deadline from the existing state, announce transitions once and avoid per-second speech. Test two videos, replacement, expiration, tab switch, disabled motion and unavailable formats. Keep the existing drag option and a tap path. Measure the hit area of the 40 dp visual Go circle at line 1521 before classifying it as undersized.

### 14 · P2 · Playlist filtering hides selected items
**Code · Playlist · FR-HOME-001, FR-DL-001 · Clarify**

`PlaylistOptionsSheet.kt:112–130,249–279,427–439` initially selects all. “Clear all” and “Select all” apply to visible URLs while the footer counts the whole selection. With 20 unique tracks, searching for two and clearing both can still leave 18 queued for confirmation.

**Change and verify.** Say “Clear 2 shown” and “18 selected outside this search”. Provide Review selected and Clear entire selection. Verify counts after changing the filter, duplicates, zero matches and zero selections. Keep the existing disabled zero-selection action.

### 15 · P2 · Large text loses both labels and working space
**Frame + code + measured · Shell, Downloads, Library · FR-NAV-001, NFR-A11Y-001, NFR-COMPAT-001 · Adapt**

The selected-only dock agrees with [DESIGN.md](DESIGN.md). README describes five visible labels. `NovaNavHost.kt:845–865,935–990` computes `(12f / fontScale).coerceAtLeast(5f).sp`. At 200% the declared size is 6sp. The selected label does not grow with surrounding content. At 320 dp, subtract 32 dp outer and 12 dp inner padding, four 48 dp slots and 56 dp for the selected icon, padding and gap. Only 28 dp remain for the label before animation. This predicts truncation risk. It does not prove device overlap.

The Light 200% Downloads frame spends most of the visible area on metrics and stacked filters before the first item. Library drops the Vault word at large scale and leaves a fingerprint icon (`LibraryScreen.kt:984–1024`). The one-column grid itself is helpful.

**Change and verify.** Evaluate the board's stable, labelled destinations at ordinary widths. At large text allow flexible height, wrapping and a full-width selected title when names cannot fit. Preserve accessible names and 48 dp targets. Put free space in one line and move secondary totals into details. Scroll the summary away, keep filters reachable and move the Vault control to its own row when necessary. Use a rail at expanded widths while retaining the existing split inspectors. Review the dock change against the current contract and `NovaNavigationUiTest.kt:63` before implementation.

### 16 · P2 · Storage labels imply unsupported precision
**Code + frame · Settings · FR-SET-001, FR-DL-008 · Clarify**

`core/common/StorageUsage.kt:40–69` calculates remaining used space by subtracting NOVA from all used space. `SettingsScreen.kt:1493–1494` calls that remainder “System OS”. The archived Settings screen attributes 206.7 GB to the OS, even though the calculation includes other apps and files. The card also pushes settings below the fold at 200%.

**Change and verify.** Use “Other apps and files” or “Other used space”. Show free space first, then open details for the breakdown. Distinguish unavailable data from zero. Show the active save folder, with separate audio and video destinations when relevant. Test unknown storage, a changed folder, low space and a return from system settings. Preserve search hiding the summary.

### 17 · P2 · Long histories can do unnecessary work
**Code · Downloads · NFR-PERF-001 · Optimize**

`DownloadsScreen.kt:319–331,1509–1531` inserts the whole Done ledger as one lazy item, then composes every row inside a Column. This is an avoidable scaling risk. No frame drops were measured.

**Change and verify.** Emit completed items individually with stable task IDs and dividers. Keep the three-row preview bounded if retained. Compare first visible row, frame timings and memory for 10, 100 and 1,000 synthetic rows on the same device. Check restored scroll position after opening a file and returning. Use the measurements to propose a budget.

### 18 · P3 · Portrait “Up next” needs a clear scope
**Frame + code · Player · FR-PLY-001 · Polish**

`PlayerChrome.kt:1162–1196` prints the full count and renders up to eight rows. A count of nine appears in the archived Player frame. The screenshot alone cannot show where the list ends.

**Change and verify.** After eight, offer “View all 9” into the existing queue sheet. Retain the dark stage, 48 dp scrub zone, tap alternatives for gestures and two-column large-text quick actions. Test 0, 8 and 9 items, rotation and Back. Keep public queues out of Vault playback and preview as in `PlayerScreen.kt:1107–1108`.

## Redesign specification

**Keep Lime Paper.** The existing graphite, warm paper, lime and Google Sans make NOVA recognizable. The redesign moves the emphasis from explanatory panels to decisions. Spend the strongest fill on the next action in the content area. Keep icon style, focus, pressed feedback and selection consistent across the five destinations.

| Surface | First view | Secondary actions and fallback |
|---|---|---|
| Home | One editable field, Paste when available, clear next action | Browser entry, then one relevant transfer. No site feed or permanent clipboard claim. |
| Browser | Address bar, shortcuts, then history on a blank tab | Retain bookmarks, history and find. On a page show the current detection action near the thumb. Avoid duplicate New tab actions when space is tight. |
| Options | Title and safe host, Preview, Video or Audio, recommended quality | More options preserves selected values. Keep the footer above the keyboard. Explain output visibility before download. |
| Downloads | Actionable rows, reason and next action, with a compact free-space line | Done holds completed history. Details holds source, path, exact format and diagnostics. Missing media gets a readable-file check and recovery action before Play or Share. |
| Library | Search, media filter, sort and list/grid, clear Vault entry | Preserve Resume, contextual row menus and a persistent selection count. Remove the redundant “Downloaded Media” heading when space is short. |
| Player | Dark stage, transport, seek and one title | Retain mini-player for eligible public audio. Expose full queue in portrait. Keep private playback isolated. |
| Settings | Search and four current categories with summaries | Move the full usage chart under Storage & privacy. Keep expanded theme tiles and live text-size feedback. |
| Vault | Distinct locked and secure unlocked surfaces | Suppress unrelated dock, mini-player and grab banners on the secure route. In `NovaNavHost.kt:239–266,305–321`, Vault is absent from the hide list and the global grab banner excludes only Player. Verify actual layering before changing navigation. Preserve PIN, recovery and backup distinctions. |

### Interaction rules for the next design pass

- Use the existing 20 dp margin and 4 dp spacing scale. Start at 28/31 for page titles, 16 sp body, 14 sp metadata and 12 sp minimum supporting labels. Use content-driven heights with 48 dp minimum hit areas. Preserve 54 dp minimum for the primary action. Give long titles two lines with a route to the full value.
- Keep toggles and filters neutral. Reserve amber for a wait with a reason, and error ink for an actionable failure. Never use color or motion alone. A transfer row should read as title, status, meaningful progress and one main action. Put secondary operations in a menu.
- Use the persisted transfer state as the single source. Paused offers Resume. Wi-Fi wait explains automatic continuation and links to policy. Retry wait states the next attempt only if known. Expired links offer Refresh. Low storage offers Free space. Invalid media explains removal. Verifying and conversion stay visibly unfinished. Share the policy between queue, details, duplicates and batch recovery.
- Keep first-load skeletons, type-specific empty states, clear-search recovery, the real browser fallback, duplicate checks, hoisted preview selection, reduced motion and media isolation. Avoid new permissions, dependencies, telemetry and public thumbnails of Vault files.

## Recommended order and validation

| Sequence | Findings | Implementation boundary | Evidence for acceptance |
|---|---|---|---|
| 1. Protect file decisions | 01–04 | Library, Vault UI, transfer actions. Review any change to the repository result or protected paths separately. | Synthetic single and multi-file tests, cancel and relock paths, failed cleanup and missing file. Secure-device observation with no private captures. |
| 2. Make every request traceable | 05–09, 13–14 | Home, shared ViewModel, Browser, format and playlist sheets, transfer presentation | Invalid input through correction, duplicate by status, play-first expiry, mixed formats, enqueue while slots are busy and unknown-size progress. |
| 3. Make the interface readable | 10–12, 15–16 | Theme roles, responsive shell, onboarding and Settings. Review any design-contract change first. | Light, Dark and AMOLED at 100% and 200%, compact and expanded widths, RTL, keyboard, reduced motion and TalkBack. |
| 4. Validate scale and finish | 17–18 | History rendering and player queue | Timed synthetic histories, playback, rotation, Back, mini-player, backgrounding and lock. |

**Proposed usability check.** With five first-time participants and fabricated media, ask each to save an audio version, find a waiting transfer, recover a duplicate, distinguish removing history from deleting a file, then predict the visibility of three items after a locked move and a restore. Record first action, completion without hints, wrong turns and location predictions manually. Aim for all five to predict privacy and deletion correctly and at least four to complete each routine task unaided. These are proposed decision criteria. No participant results are claimed.

**Regression matrix.** Start at 320 and 360 dp, a short landscape window, and widths on both sides of the 840 dp inspector threshold. Include IME open, 200% system text combined with the app text setting, RTL, a hardware keyboard and TalkBack. Check logical focus, full names, announced status changes without progress spam, dismiss focus return and reachable controls. Check notification denial and interrupted downloads. Use synthetic data on a disposable test device for failure cases. No Vault screenshots, logs of media or permission changes to a personal device.

### Verification record

- `scripts/check.ps1 -Profile fast` via Windows PowerShell, evidence `build/reports/harness/20261216-105112-fast/summary.json`. Debug assembly passed. Secret scan passed with 487 files and zero hits. **Fast remains failed** because the unqualified lint and unit task names are ambiguous across variants. PowerShell 7 also collides with the script's read-only IsWindows variable. No harness edits.
- `gradlew.bat --console=plain --continue lintFullDebug testFullDebugUnitTest lintPlayDebug testPlayDebugUnitTest` exited 0. Each variant reports 97 suites, 793 tests, 0 failures, 0 errors, 0 skipped. Each lint report shows 0 errors, 267 warnings, 6 hints. These are existing checks and may reuse Gradle outputs. They do not validate the proposed changes.
- Review references include `NovaNavigationUiTest`, `DownloadOptionsUiTest`, `DownloadsScreenStateTest`, `LibraryScreenStateTest`, `NovaSharedViewModelDuplicateTest`, `DownloadBatchTest`, `BrowserPlaybackSelectionTest` and `VaultRecoveryViewModelTest`. Extend coverage for the cases above after approval. No tests were changed. No release assembly or signing was requested.

### Optional follow-up commands

1. **P0–P1** `$impeccable harden` for 01–09, then `$impeccable clarify` for file consequences and recovery copy.
2. **P1–P2** `$impeccable colorize` for 10, `$impeccable onboard` for 11, `$impeccable distill` for 12, `$impeccable clarify` for 13–14 and 16, and `$impeccable adapt` for 15.
3. **P2–P3** `$impeccable optimize` for 17. Re-run `$impeccable audit` after implementation, then finish 18 and visual details with `$impeccable polish`.

The follow-ups can be requested individually, together or in a different order. The recommended first slice is the locked three-file move and secure restore confirmation.
