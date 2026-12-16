# Traceability — NOVA

**Revision basis:** working tree at `78c0120` + uncommitted B1 Vault/player,
Graphite + Lime and the three approved review-fix slices (2026-12-06).
**Phase 3 fresh evidence (2026-12-06):** `:app:testFullDebugUnitTest` 97 suites /
793 tests / 0 failures / 0 errors / 0 skipped; `:app:lintFullDebug` 0 errors /
264 warnings; `:app:assembleFullDebug` passed (131,085,588 bytes, SHA-256
`9AF18611A29979AC0783FFC524880AC5FEF2EBC90E12CA5475FFD1F8D7C7423C`). Docs and
security profiles passed: `build/reports/harness/20261206-153018-docs/` and
`build/reports/harness/20261206-153024-security/` (485 files, 0 hits). Phase 3
device evidence is in `build/reports/harness/20261206-phase3-states/`.
**Fresh evidence (2026-12-06):** `:app:testFullDebugUnitTest` 93 suites / 781
tests / 0 failures / 0 errors / 0 skipped; `:app:lintFullDebug` 0 errors / 266
warnings / 6 hints; `:app:assembleFullDebug` passed (131,082,628 bytes, SHA-256
`BAC18CF8…18E63CD`); final APK installed on RMX3370 as
`com.nova.downloader.full` (MD5 `20B10BDE…E37503`) and device-walked in light and
dark. Evidence is in `build/reports/harness/20261206-ui-fix-slices/`. The final
docs/security profiles passed: `build/reports/harness/20261206-131244-docs/` and
`build/reports/harness/20261206-131244-security/` (480 files, 0 hits).
**Prior evidence (2026-12-05):** Graphite + Lime gates 92 suites / 776 tests,
lint 0 errors / 265 warnings, 131,082,664 bytes, SHA-256 `2CAA3724…60525E7`; the
G1–G14 UI sequence was device-walked on RMX3370 (Downloads stat strip and filter
order, Library stats/resume chip/grid overflow, browser start-page toolbar
removal and tab badge, full-player queue sheet, mini-player drag, and the 840 dp
Library/Downloads split panes at 1600 dp). See
`build/reports/harness/20261205-ui-gap-analysis/GAP_ANALYSIS.md`,
`build/reports/harness/20261205-ui-gap-verify/` and
`build/reports/harness/20261205-ui-lime-verify/`.
`scripts/check.ps1 -Profile fast` remains partial because its unflavored
`lintDebug`/`testDebugUnitTest` task names are ambiguous.

## Review-fix slices → evidence (2026-12-06)

| Fix | Change | Evidence | Status |
|---|---|---|---|
| F-001 | Audio title ownership and bottom transport; portrait video header uses "Now playing" | `PlayerControlsOverlayTest` audio/portrait cases (2); shots `18`, `19` | Verified (device + unit) |
| F-002 | Artwork fallback uses on-accent ink on lime | Code review; shot `18` | Verified (device) |
| F-003 | Neutral selected filters, badges, count chips and row play; one accent signal | Shots `13`–`15`; `NovaBadge` neutral contract | Verified (device + code) |
| F-004 | `>=85%` storage uses warning ink | Shot `16`; `novaStatusInk(NovaAmber)` | Verified (device) |
| F-005 | Flat 24dp Settings glyphs in the 38dp slot | Shot `16` | Verified (device) |
| F-006 | Library Ready marker removed; neutral type badge; Resume is the row accent | Shots `13`, `14` | Verified (device) |
| F-007 | "Downloading now" renders only for active tasks | Shot `15` | Verified (device) |
| F-008 | Sources de-duplicate pinned shortcut hosts | `BrowserSourceHostTest` (3); shot `17` | Verified (device + unit) |
| F-009 | Address hint shortened to "Search or enter URL" | Shot `17` at 360dp | Verified (device) |
| F-010 | Landscape Home URL field remains below the fold | Static review | Deferred (next design task) |
| F-011 | Portrait video title appears once | Shot `19` | Verified (device) |
| F-012 | 13 em dashes removed; one en dash retained for the OS range | `strings.xml` audit (0 em / 1 en) | Verified (static) |
| F-013 | Library and Download Details shimmer skeletons | `novaShimmer()` code paths; compile/unit gate | Verified (code/build) |
| F-014 | Radius lock to 8/12/16/20/24/28; `NovaCardShape` | Source audit; `DESIGN.md`, `design-tokens.json` | Verified (static) |
| F-015 | Empty browser history is a real empty state | Shot `17` | Verified (device) |
| F-016 | Wi-Fi chip gets a trailing chevron | Shot `15` | Verified (device) |
| F-017 | Tab counter is neutral; no bookmark-count badge exists | Shot `17` | Verified (device) |

## State completeness -> evidence (Phase 3, 2026-12-06)

| Fix | Change | Evidence | Status |
|---|---|---|---|
| S-001 | Downloads waits for the first Room emission and shows a true zero state with "Open browser" | `DownloadsScreenStateTest` (1); first-emission gate in `DownloadsScreen` | Verified (unit; zero state needs destructive data clear on device) |
| S-002 | Library separates blank library, empty type filter and search miss; filter empty names the type, search miss offers "Clear search", both offer "Open browser" | `LibraryEmptyStateTest` (5), `LibraryScreenStateTest` (1), device search miss | Verified (unit + device search state; filter empty needs data clear) |
| S-003 | A failed delete keeps its row and reports `library_delete_failed`; a batch reports once | `LibraryAndBrowserViewModelTest` (2 new cases) | Verified (unit) |
| S-004 | `NovaEmptyState` gains the action slot promised by `COMPONENTS.md` and scrolls at small size/200% text | Action taps in `DownloadsScreenStateTest` and `LibraryScreenStateTest` | Verified (unit) |

## Functional requirements → evidence

| Requirement | Acceptance | Primary tests | Device/manual evidence | Status |
|---|---|---|---|---|
| FR-NAV-001 | AC-NAV-001 | `NovaNavigationUiTest` (3) | 5-destination screenshots, 200% labels | Verified |
| FR-HOME-001 | AC-HOME-001 | `LinkGrabResolverTest` (18), `NovaSharedViewModelGrabTest` (9), `NovaSharedViewModelDuplicateTest` (12) | Clipboard/share-in device pass | Verified |
| FR-BRW-001 | AC-BRW-001 | `LibraryAndBrowserViewModelTest` (30), `AdBlockerTest` (3), `BrowserRequestHeadersTest` (6), `BrowserSourceHostTest` (3) | Browser/tabs/settings screenshots; 2026-12-05 start-page toolbar pass; 2026-12-06 source dedup/empty history | Verified |
| FR-DET-001 | AC-DET-001 | `MediaSnifferTest` (39), `NovaMediaBridgeTest` (8), `BrowserViewModelProbeTest` (9) | iframe bridge instrumentation (1) | Verified |
| FR-DET-002 | AC-DET-002 | `BrowserPlaybackSelectionTest` (6) | Multi-video fixture pass | Verified |
| FR-DET-003 | AC-DET-003 | `ManifestPreflightInspectorTest` (17), `HlsManifestInspectorTest` (8), `CandidateProberTest` (24) | HLS/DASH fixture pass | Verified |
| FR-DL-001 | AC-DL-001 | `DownloadDaoTest` (9), `DownloadsViewModelTest` (5) | Process-kill recovery pass | Verified |
| FR-DL-002 | AC-DL-002 | `ResumeValidatorTest` (10), `HttpDownloadWorkerTest` (17) | MD5 pause/resume pass | Verified |
| FR-DL-003 | AC-DL-003 | `HttpDownloadWorkerTest` (17) | Parallel path not separately device-measured | Verified (unit) |
| FR-DL-004 | AC-DL-004 | `DownloadsViewModelTest` (5), `EngineRobustnessTest` (4) | Process-kill pass | Verified |
| FR-DL-005 | AC-DL-005 | `HlsPlaylistParserTest` (9), `HlsDownloadWorkerTest` (18), `HlsManifestMetadataTest` (2) | HLS fixture → `.ts` fallback | Verified |
| FR-DL-006 | AC-DL-006 | `MpdParserTest` (7), `DashDownloadWorkerTest` (8) | Not device-exercised end-to-end | Verified (unit) |
| FR-DL-007 | AC-DL-007 | `ConversionProfileTest`, `DownloadCoordinatorConversionTest` (2: resume saved source without network; re-download when source lost) | Conversion codec itself not device-exercised | Verified (restart path, unit) |
| FR-DL-008 | AC-DL-008 | `DownloadFilesTest` (7) | MediaStore/Gallery API 33 pass | Verified (API 33) |
| FR-DL-009 | AC-DL-009 | `NetworkPolicyTest` (5) | Wi-Fi policy device pass | Verified |
| FR-DL-010 | AC-DL-010 | `DownloadNotificationStateTest` (12), `DownloadNotificationsTest` (7) | FGS/notification device pass | Verified |
| FR-LIB-001 | AC-LIB-001 | `LibraryAndBrowserViewModelTest` (30) | Library list/grid/sort/resume screenshots (2026-12-05) | Verified |
| FR-LIB-002 | AC-LIB-002 | `LibraryAndBrowserViewModelTest`, `DownloadFilesTest` | Share/delete/extract device pass | Verified (muxer best-effort) |
| FR-PLY-001 | AC-PLY-001 | `PlaybackPositionsTest` (6), `NovaHttpDataSourceTest` (7), `PlaybackServiceManifestTest` (2), `PlayerControlsOverlayTest` (12), `PlayerPortraitInfoTest` (3), `PlayerQueueTest` (6), `PlaybackOptionsSheetTest` (1), `PlayerSeekMathTest` (4), `VaultDataSourceTest` (10) | RMX3370 player redesign pass on a real 5 s MP4: portrait stage/info/Up next, options sheet (0.75×, Fill, Loop On persisted), landscape chrome, aspect Fill→Zoom→Fit, lock/unlock, PiP `mode=pinned`+exit, volume rail 8→30; immersive pass: player route fills 2400x1080 landscape with both bars hidden, portrait keeps the status bar over the top scrim with a transient nav bar, policy survives rotation, bars restored on exit (`build/reports/harness/20261203-player-immersive/`); brightness effect and multi-item prev/next not instrument-verified; encrypted Vault playback not device-exercised (no secure lock) | Verified (player redesign + transport + fullscreen; Vault playback unit) |
| FR-VLT-001 | AC-VLT-001 | `VaultCryptoTest` (7), `VaultEnvelopeTest` (6), `RecoveryCodeTest` (5), `HkdfTest` (2) | API 33 credential gate pass | Verified (API 33) |
| FR-VLT-002 | AC-VLT-002 | `EncryptedVaultRepositoryTest` (23), `VaultRepositoryTest` (20), `VaultRecoveryViewModelTest` (5) | Move/restore/reindex + recovery verify/regenerate API 33 pass | Verified (API 33) |
| FR-VLT-003 | AC-VLT-003 | `VaultGateDecisionTest` (3), `FirstRunStateTest` (4), `VaultSecurityInstrumentedTest` (1) | `FLAG_SECURE` device pass | Verified (API 33) |
| FR-SET-001 | AC-SET-001 | `SettingsDataStoreTest` (2: real file survives reopen, clamping/unknown-value fallback) | Force-stop/relaunch device pass | Verified (unit) |
| FR-SEC-001 | AC-SEC-001 | `UrlValidatorTest` (25), `NovaMediaBridgeTest` (8), `DownloadFilesTest` (7), `MediaRequestReplayTest` (3), `PrivateAddressGuardTest` (6) | Junk/traversal + SSRF default-deny unit pass | Verified (unit) |
| FR-SEC-002 | AC-SEC-002 | `DohDnsTest` (12) | Secure DNS not separately device-verified | Partial |

## UI gap-fix sequence → evidence (2026-12-05)

Source analysis and the approved order are in
`build/reports/harness/20261205-ui-gap-analysis/GAP_ANALYSIS.md`; screenshots and
UI dumps are in `build/reports/harness/20261205-ui-gap-verify/`.

| Gap | Change | Evidence | Status |
|---|---|---|---|
| G1 | Active-download cards show measured speed and ETA instead of a dash | `HomeScreen`/`ActiveDownloadCard` share `rememberTaskSpeeds`; compile and unit gate pass | Verified (code/build; no live transfer captured) |
| G2 | Display type stays Google Sans; Home hero, Library and Downloads titles use the display token | `Type.kt` comments corrected; screenshots `01-launch.png`, `03-library.png`, `15-downloads-wide.png` | Verified (device) |
| G3 | Remove the 720 dp host cap for Downloads/Library so the 840 dp split is reachable; centre capped hosts | Screenshots `14-library-wide-split.png`, `15-downloads-wide.png` (1600 dp) | Verified (device) |
| G4 | Downloads real-data storage strip (available / active / stored) | `StorageUsageTest` (4); screenshot `02-downloads.png` | Verified (device + unit) |
| G5 | Library summary line and saved-position resume chip | `LibraryAndBrowserViewModelTest` resume cases (2); screenshots `03-library.png`, `04-library-grid.png` | Verified (device + unit) |
| G6 | Clarify Original vs re-encode in download options; label audio copy | `DownloadOptionsUiTest` audio-section case; compile | Verified (unit) |
| G7 | Full queue access from the player, current row highlighted | `PlayerQueueSheetTest` (3); screenshots `09-player-fullscreen.png`, `10-player-queue-sheet.png` | Verified (device + unit) |
| G8 | Mini-player upward drag opens the player; X still dismisses | Screenshots `12-mini-player.png`, `13-mini-player-drag-opened.png` | Verified (device) |
| G9 | Hide page toolbar on the browser start page; tab switcher/badge in the address bar | Screenshot `05-browser-start.png`, UI dump `05-browser-start.xml` | Verified (device) |
| G10 | Grid overflow moved off artwork; artist and Ready marker on grid cards | Screenshot `04-library-grid.png` | Verified (device) |
| G11 | Audio stage halo derives from the item artwork | Code review/build; halo not separately visible in a still | Verified (code/build) |
| G12 | Segment tick on filter/scrubber and long-press on play/pause | Compose `HapticFeedbackType` code; unit gate pass; feel not capturable | Verified (code/build) |
| G13 | Remove Material stop indicator and mini-player gap | Screenshots `09-player-fullscreen.png`, `12-mini-player.png` | Verified (device) |
| G14 | Downloads filter order Active / Queued / Done | Screenshot `02-downloads.png` | Verified (device) |

## Graphite + Lime revamp → evidence (2026-12-05)

| Area | Change | Evidence | Status |
|---|---|---|---|
| Token contract | Graphite surfaces, lime action fill, on-accent ink, warning/error/success roles; legacy token names remapped as aliases | `Color.kt`, `Theme.kt`, `docs/design/DESIGN.md`, `docs/design/design-tokens.json`; `NovaDesignSystemTest` | Verified (unit) |
| Dark default | DataStore default/fallback `dark`; `system` follows the OS; unknown stored values resolve to dark | `SettingsDataStoreTest` (2); Appearance device screenshot | Verified (unit + device) |
| Light contrast | Light `primary` carries `#4D6B00` for default text/icons; lime fill sites use `novaPapayaFill()` + on-accent ink | `NovaDesignSystemTest` contrast pairs; light Home/Downloads screenshots | Verified (unit + device) |
| Screen application | Home, Downloads, Library, Browser, Player, Settings, Vault, notifications, launcher/splash | `build/reports/harness/20261205-ui-lime-verify/`; Vault is `FLAG_SECURE`, so code review + unit tests only | Verified (device; Vault code/unit) |
| Accessibility | No white-on-lime; lime-on-light small text/icons use `#4D6B00`; `novaStatusInk` maps status text/icons separately from raw fills | `NovaDesignSystemTest`; screenshots | Verified (unit + device) |
| G1–G14 regression | Same 92 suites / 776 tests and a fresh device walk; no behavior change | `20261205-ui-gap-verify/` and `20261205-ui-lime-verify/` | Verified |

## Non-functional → evidence

| Requirement | Evidence | Status |
|---|---|---|
| NFR-COMPAT-001 | Build config; API 33 device | Partial (API 26–28 unverified) |
| NFR-REL-001 | Resume/worker tests + device MD5 | Verified |
| NFR-REL-002 | Device process-kill pass | Verified |
| NFR-A11Y-001 | P2 spec, 200% screenshots, `NovaReduceMotionTest` (7), `NovaDesignSystemTest` WCAG contrast pairs | Verified (tested screens) |
| NFR-PRIV-001 | Backup rules, Vault tests, no telemetry code | Verified |
| NFR-SEC-001 | `scripts/check.ps1 -Profile security` secret scan | Verified (2026-12-05, 477 files, 0 hits) |
| NFR-PERF-001 | None | Unverified |
| NFR-BUILD-001 | Gradle build log (2026-12-02, exit 0, 14m 48s) | Verified |

## Invariants → evidence

| Invariant | Evidence |
|---|---|
| INV-DL-001 | `ResumeValidatorTest` (10) |
| INV-DL-002 | `DownloadDaoTest`, coordinator/repository code, device pass |
| INV-DL-003 | `DownloadFilesTest`, `HttpDownloadWorkerTest` path-escape case |
| INV-DL-004 | `NovaSharedViewModelDuplicateTest` (12) |
| INV-LIB-001 | `LibraryAndBrowserViewModelTest` |
| INV-VLT-001 | `EncryptedVaultRepositoryTest` (20), journal reconciliation cases |
| INV-VLT-002 | `VaultEnvelopeTest`, backup rules, log review |
| INV-STOR-001 | `DownloadFilesTest`, device publish pass |

## Unmapped / gaps

- `NFR-PERF-001` has no budget or measurement.
- API 26–28 storage/Vault behavior needs a device/emulator pass.
- Real-site extraction is fixture-based; not a universal compatibility claim.
- Encrypted Vault export/restore is not shipped (NOVA-018).
