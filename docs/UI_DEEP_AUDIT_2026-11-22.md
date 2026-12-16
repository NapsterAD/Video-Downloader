# NOVA — UI Deep Audit (2026-11-22)

Method: four parallel code-review passes over the **current working tree**
(uncommitted build with the redesigned download sheet): (1) screens batch 1
(Home/Browser/Downloads/Details), (2) screens batch 2 (Library/Player/
Settings/BackgroundSetup/NotificationSettings/Vault), (3) design-system layer,
(4) cross-cutting performance + localization + resource gaps. Plus a manual
pass over MainActivity, AndroidManifest and NovaNavHost. Every finding is
evidence-backed with `file:line`. Scope note: `DownloadOptionsSheet.kt`
findings from this pass are relative to the sheet redesign shipped on 2026-11-21.

Severity: **P0** breakage · **P1** significant · **P2** polish.

---

## P0 — fix first

| # | Finding | Location | Fix |
|---|---|---|---|
| P0-1 | **WebView URL yank.** The `AndroidView` `update` block runs on *every* recomposition and calls `loadUrl(target)` whenever `view.url != activeTab.url`. In-page navigations never update `tab.url` and server redirects drift it, so sniff-detection, the FAB jump animation, find-bar typing or any menu toggle **yanks the user back to the originally loaded URL**; during load `view.url` is null → repeated `loadUrl` spam. | `BrowserScreen.kt:559-560` | Track last-requested URL per tab (`remember(activeTab.id)`), only `loadUrl` when target differs; or sync `tab.url` from `doUpdateVisitedHistory`. |

## P1 — significant

### Interaction bugs
| # | Finding | Location | Fix |
|---|---|---|---|
| P1-1 | **Pause broken while buffering.** `session.playWhenReady = !session.isPlaying` — during buffering `isPlaying=false`, so "pause" re-sets `playWhenReady=true`. | `PlayerScreen.kt:478-481` | Use `!session.playWhenReady`. |
| P1-2 | **Stale permission state.** `notificationsGranted` snapshotted in `remember {}`; grant via system settings → return leaves step 1 stuck on "Tap to allow". | `BackgroundSetupScreen.kt:90` (+ same class: `VaultScreen.kt:127-129` gate) | Recheck on lifecycle RESUME. |
| P1-3 | **Empty-state lies.** Search/filter with no matches shows "Your library is empty"; initial DB frame (no loading state) shows the same. | `LibraryScreen.kt:246-251` | Distinguish `allItems.isEmpty()` vs no-match vs loading. |
| P1-4 | **Stale extraction repopulates FAB.** `maybeDeepExtract` writes `mediaCandidate` unconditionally — an in-flight extract for the *old* page re-arms the FAB for a new tab/page. (Probe path guards this; deep path doesn't.) | `BrowserViewModel.kt:188-213` | Drop result if active tab URL no longer matches. |
| P1-5 | **Content hidden under nav bar.** End-of-scroll spacer is 48dp while the floating bar overlays content (every other screen reserves `NovaSpacing.bottomBarClearance` 96dp). | `DownloadDetailsScreen.kt:454` (same class: `DownloadsScreen.kt:247` `180.dp` magic, `BackgroundSetupScreen.kt:69` / `NotificationSettingsScreen.kt:61` `48.dp` triplicated) | Use the token. |
| P1-6 | **Blank player state.** `previewStream` null + `nowPlaying` null/blank renders nothing — white screen, no empty state. | `NovaNavHost.kt:415-450` | Add empty-state branch. |
| P1-7 | **History list unkeyed.** `items(history) { url -> ... }` has no `key` — only unkeyed collection in the codebase; full list rebinds on every update. | `BrowserScreen.kt:1385` | `items(history.distinct(), key = { it })`. |

### Design system — contrast (all fail WCAG AA on light)
| # | Finding | Location | Ratio | Fix |
|---|---|---|---|---|
| P1-8 | `FChip` selected: white on `#F05E1E` @12sp bold | `FigmaKit.kt:109,114` | 3.3:1 | Dark on-fill ink (contract `onPrimary = NovaInk`) or darken to `#B84A12`. |
| P1-9 | `FBottomNav` selected `#FC6A28` on white @11sp | `FigmaKit.kt:141,148,154` | 2.9:1 | Use `FigOrangeDeep #B84A12` (5.2:1) + dark variants. |
| P1-10 | `NovaSectionLabel(accent=true)` `primary` @11sp | `NovaComponents.kt:265` | 2.9:1 | `novaAccentText()` (#AE3200, 6.5:1) — token already exists. |
| P1-11 | `NovaMicroCaptionText` `novaTextTertiary()` @10sp — used for real labels | `NovaLuxeComponents.kt:93` (consumed at `DownloadDetailsScreen.kt:156,400`, `BrowserSettingsScreen.kt:109,136,157`) | 2.9:1 | Default `novaTextSecondary()` (5.1:1). |
| P1-12 | `NovaStatusPill` text tint on 12% wash: PAUSED amber 2.4:1, DOWNLOADING orange 2.9:1 | `NovaComponents.kt:298-311` | 2.4–2.9:1 | Darkened inks (`#AE3200`, AA amber `#8A5A00`); keep wash as fill only. |

### Design system — theme & targets
| # | Finding | Location | Fix |
|---|---|---|---|
| P1-13 | `error`/`onError`/`errorContainer`/`onErrorContainer`/`outline` undefined → stock M3 pink surfaces (already visible in `LinkGrabBanner.kt:134`). | `Theme.kt:12-62` | Map to `NovaAlert` family; set `outline`. |
| P1-14 | Touch targets < 48dp: `NovaActionPill` 44dp; `NovaChip` 40dp (comment codifies it). | `NovaActionPill.kt:44`, `DesignSystemExtras.kt:63`, `NovaComponents.kt:225` | 48dp / `minimumInteractiveComponentSize()`. |

### Localization (user-visible English hardcoded)
| # | Finding | Location | Fix |
|---|---|---|---|
| P1-15 | Notification channel names/descriptions hardcoded (visible in system settings). | `DownloadNotifications.kt:37-48` | `context.getString()`. |
| P1-16 | Notification content text built inline ("title · size" word order). | `DownloadNotifications.kt:143` | Format resource. |
| P1-17 | Foreground-service text "Download in progress" hardcoded. | `DownloadForegroundService.kt:95` | String resource. |
| P1-18 | "0s left", "h/m/s left", "Today", "Yesterday" hardcoded; surfaced in 3 screens. | `Formatters.kt:41,46-49,66-67` | String/plurals resources. |
| P1-19 | Engine-built sheet labels ("video + audio", "merged with audio", "Audio · …kbps", "Original") hardcoded in parsers/mappers. | `NewPipeFormatMapper.kt:95,130,152`, `site/*.kt` (7 parsers), `BrowserScreen.kt:535`, `LibraryViewModel.kt:193` | Return label resource IDs / structured parts; format in sheet. |

## P2 — polish

### Data honesty & copy
- "1 files" (`home_stats_files`, `HomeScreen.kt:659`), "1 hidden files" (`LibraryScreen.kt:483`), "1 items" (`VaultScreen.kt:326`), "1 simultaneous downloads" (`SettingsScreen.kt:239`) — plural bugs; only one `<plurals>` exists today.
- Unknown-length downloads show "12.3 MB of 0 B" (`DownloadsScreen.kt:888-895`) and a confident "0%" (`HomeScreen.kt:910`, `DownloadDetailsScreen.kt:228`) while bytes flow.
- Completed row labelled "Play"/"Open" but routes to details, not playback (`DownloadsScreen.kt:275,375,1093,1161-1174`).
- "Play" pause icon shows Play mid-buffer (`PlayerScreen.kt:478` — same root as P1-1).
- `containerLabel` hardcodes "MP3/HLS/WebM/MKV/MP4" and mislabels every audio as "MP3" (M4A reality) — `LibraryScreen.kt:837-843`, `VaultScreen.kt:641-647`.
- `relativeDay` English + DST-unsafe (`Formatters.kt:66-67`); countdown hardcodes "m"/"s" (`DownloadDetailsScreen.kt:546-550`).
- Bookmarks: delete button 32dp + contentDescription says "Edit" (`HomeScreen.kt:561,565`).
- `HomeViewModel.kt:40` `queued` count wrong (ignores `RETRY_WAIT`) and dead code.
- Tab-count badge not announced (`BrowserScreen.kt:1094-1114`); "Find in page" openable on new-tab page where it's invisible (`BrowserScreen.kt:383,241`).
- Hardcoded tab titles "New tab" (VM) & "Media"/"Original" bypass `strings.xml` (`BrowserViewModel.kt:29,99,116,128`, `BrowserScreen.kt:533,535`).
- NotificationSettings: no POST_NOTIFICATIONS status row (toggles silently dead on 13+); `.uppercase()` without Locale (`NotificationSettingsScreen.kt:70-144,157`).
- Vault restore/delete show no busy state (`VaultScreen.kt:357-364`); metadata uses " · " concat (RTL bidi risk, `VaultScreen.kt:455-456`).
- Stale-message timer race: same message id twice within 4s is consumed early (`LibraryScreen.kt:713-714`, `VaultScreen.kt:665-666`).
- Library: chip count predicate ≠ filter predicate (`LibraryScreen.kt:217`); extraction IDs collide at same-ms (`LibraryViewModel.kt:187`); `lowercase()` Turkish-i bug (`:229`).
- Player: resume saved unconditionally (0-position clobbers saved resume, `PlayerScreen.kt:291-293`); `future.get()` unguarded crash path (`:195`); no `onPlayerError` handling (`:229-243`).
- Home: rotation resets trend tab + dismisses half-typed add-site dialog; dialog doesn't clear fields (`HomeScreen.kt:274-278,337-341`); " · " concat (`:1289-1290`).
- DownloadDetails: "This download no longer exists" flashes on load (`:102-115`); "MP4 · " dangling separator (`:162`); "0 B" for unknown size (`:172-180`).

### Performance
- 5× `filter`+sort chains per recomposition on DownloadsScreen (`DownloadsScreen.kt:202-215`), chip counts (`LibraryScreen.kt:217-218`), sheet stream splits (`DownloadOptionsSheet.kt:146-147`), Home card chunking (`HomeScreen.kt:1166-1171`) — wrap in `remember(tasks)`/`derivedStateOf`.
- `StatFs` syscall in composition body (`HomeScreen.kt:283-288`).
- Sheet `selectedUrls` keyed on pageUrl; formats refresh leaves stale selection (`DownloadOptionsSheet.kt:135-137`).
- Thumbnail `LruCache`s sized by entry count, no `sizeOf`, no in-flight dedup (`RemoteThumbnail.kt:64`, `VideoThumbnailLoader.kt:29`) — tens of MB pinned during fling.
- `client by lazy` can snapshot pre-DoH `baseClient` (`RemoteThumbnail.kt:56-62`).

### Resources & tokens
- 54 `strings.xml` keys defined but unused (several look like unshipped UI: `downloads_empty_*`, `library_*`).
- Percent format without Locale-aware API (3 sites).
- Hardcoded dp duplicating tokens: `4.dp`→`xs` (5 sites), `28/8/16.dp`→tokens (`AnimatedSplashScreen.kt:92,99,131`); `ScreenBottomClearance = 48.dp` triplicated verbatim.
- `NovaSerifDisplay` actually renders sans (`Type.kt:98-109`) — screens built real serif locally (`BrowserScreen.kt:865-877`) plus duplicate token definitions (`DownloadsScreen.kt:124-135` Neo* copies with drifted weights).
- `NovaStatMetric*` styles lack `tnum`; call sites patch inconsistently (`Type.kt:135-150`).
- `NovaThumbnail(tint)`/`NovaStatusPill(text,tint)` force raw colors despite existing theme helpers; `NovaActionPill`/`NovaGhostButton`/`NovaChip` lack `enabled` state.
- `FigmaKit` entire kit: zero call sites outside itself; hardcoded English, raw `Long` colors, unclickable `FBottomNav` — fix before use or drop.
- Nav labels inject zero-width space for wrapping (`NovaNavHost.kt:514-519`) — TalkBack risk.
- `MainActivity.kt:52` — only status-bar icons updated; navigation-bar icons stale on theme switch.
- Dynamic color (Android 12+) not wired (`Theme.kt:78-84`).

### Session-specific (sheet redesign, 2026-11-21)
- Dead CTA when `candidate.formats` is empty (0 formats extract → hero + button that does nothing).
- Downloads filter row fifth chip clipped with no scroll cue (carried from `UI_AUDIT_2026-11-21.md` P1-5, still open).

---

## Verified clean
- Manifest: permissions complete, `supportsRtl`, service types, FileProvider, singleTask + SEND/VIEW routing all sound.
- Nav patterns (`saveState`/`restoreState`/`launchSingleTop`) consistent.
- Downloads buckets/sorting correct; Library 0B/thumbnail/ellipsis handling correct; Player transport targets ≥48dp; Settings switches reflect real state; strings.xml has no missing keys; `tnum` numerals in formatters; RTL delegated to Compose.
