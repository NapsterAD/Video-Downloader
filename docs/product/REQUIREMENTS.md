# Requirements Register — NOVA

**Status:** Baseline v1 (owner sign-off pending)
**Source of intent:** `docs/product/PRD.md`
**Verification:** `docs/quality/TRACEABILITY.md`, `docs/quality/TEST_REPORT.md`

Priority: **M** must, **S** should, **C** could. Status: **Verified** = automated
evidence exists in the current tree; **Partial** = code + some tests/device
evidence; **Unverified** = no credible evidence yet.

## Functional requirements

| ID | Requirement (testable) | P | Acceptance | Implementation | Verification | Status |
|---|---|---|---|---|---|---|
| FR-NAV-001 | Five labelled destinations (Home, Browser, Downloads, Library, Settings) preserve route isolation; detail/settings routes hide the bar where specified | M | AC-NAV-001 | `navigation/NovaNavHost.kt`, `NovaDestination.kt` | `NovaNavigationUiTest` (3) | Verified |
| FR-HOME-001 | A pasted/shared/clipboard `http(s)` URL is validated and resolved; duplicates offer open/resume/retry rather than a silent second copy | M | AC-HOME-001 | `LinkGrabResolver`, `NovaSharedViewModel`, `HomeViewModel` | `LinkGrabResolverTest` (18), `NovaSharedViewModelGrabTest` (9), `NovaSharedViewModelDuplicateTest` (12) | Verified |
| FR-BRW-001 | Browser supports tabs, history, bookmarks, find-in-page, desktop UA and an offline ad blocker without exposing native capability | M | AC-BRW-001 | `feature/browser`, `engine/browser` | `LibraryAndBrowserViewModelTest` (28), `AdBlockerTest` (3), `BrowserRequestHeadersTest` (6) | Verified |
| FR-DET-001 | Detection observes DOM/fetch/XHR/MSE/iframe/service-worker/network evidence through one bounded candidate contract | M | AC-DET-001 | `NovaMediaBridge`, `PageDetectionScript`, `MediaSniffer`, `ServiceWorkerSniffer` | `MediaSnifferTest` (39), `NovaMediaBridgeTest` (8), `BrowserViewModelProbeTest` (9) | Verified |
| FR-DET-002 | Multi-video pages require a real `playing` event; only that item is captured during a 20 s window | M | AC-DET-002 | `BrowserViewModel` play-first flow | `BrowserPlaybackSelectionTest` (6) | Verified |
| FR-DET-003 | Candidates are validated, normalised and deduplicated; adaptive rows stay disabled until VOD/DRM preflight passes | M | AC-DET-003 | `ExtractorRegistry`, `CandidateProber`, manifest inspectors | `ManifestPreflightInspectorTest` (17), `HlsManifestInspectorTest` (8), `CandidateProberTest` (24) | Verified |
| FR-DL-001 | The task is persisted in Room before network work; startup reconciles interrupted tasks | M | AC-DL-001 | `DownloadCoordinator`, `DownloadDao` | `DownloadDaoTest` (8), `DownloadsViewModelTest` (5) | Verified |
| FR-DL-002 | Resume appends only after a `206` with the exact local offset and matching ETag/Last-Modified; otherwise restart from zero | M | AC-DL-002 | `ResumeValidator`, `HttpDownloadWorker` | `ResumeValidatorTest` (10), `HttpDownloadWorkerTest` (17), device MD5 pass | Verified |
| FR-DL-003 | Large fresh transfers use 4–6 byte-range parts, each with an identity-verified sidecar that survives pause/cancel | S | AC-DL-003 | `HttpDownloadWorker` parallel path | `HttpDownloadWorkerTest` (17) | Verified |
| FR-DL-004 | Pause/resume/cancel/retry use bounded backoff; cancellation keeps resumable partials; process death requeues | M | AC-DL-004 | `DownloadCoordinator`, `RetryBackoff` | `DownloadsViewModelTest`, `EngineRobustnessTest` (4), device process-kill pass | Verified |
| FR-DL-005 | HLS VOD selects the best variant, fetches ordered segments, decrypts AES-128, remuxes to MP4 and falls back to `.ts` honestly | M | AC-DL-005 | `HlsPlaylistParser`, `HlsDownloadWorker` | `HlsPlaylistParserTest` (9), `HlsDownloadWorkerTest` (18), `HlsManifestMetadataTest` (2) | Verified |
| FR-DL-006 | Segmented DASH downloads best video + audio and merges on device; failure is reported, never published as a fake MP4 | M | AC-DL-006 | `MpdParser`, `DashDownloadWorker`, `MergedDownloadWorker` | `MpdParserTest` (7), `DashDownloadWorkerTest` (8) | Verified |
| FR-DL-007 | Conversion profiles download to a hidden source, convert, and atomically publish; crash after publish is recovered | S | AC-DL-007 | `engine/conversion`, coordinator post-process | `ConversionProfileTest` (2), `DownloadCoordinatorConversionTest` (2); codec conversion not device-exercised | Verified (restart path) |
| FR-DL-008 | Completed media publishes through MediaStore into `Movies/Nova` (video) or `Music/Nova` (audio), collision-safe | M | AC-DL-008 | `PublicMediaPublisher`, `DownloadFiles` | `DownloadFilesTest` (7), device MediaStore/Gallery pass | Verified (API 33) |
| FR-DL-009 | Wi-Fi-only blocks metered links; a network transition cancels safely, keeps partials and requeues | M | AC-DL-009 | `NetworkPolicy`, `NetworkMonitor`, coordinator | `NetworkPolicyTest` (5), device policy pass | Verified |
| FR-DL-010 | A `dataSync` foreground service mirrors Room state with pause/resume/retry/cancel actions; notification denial is safe | M | AC-DL-010 | `DownloadForegroundService`, `DownloadNotifications` | `DownloadNotificationStateTest` (12), `DownloadNotificationsTest` (7) | Verified |
| FR-LIB-001 | Library is a projection of completed non-vaulted downloads with search, type filter and Recent/Largest/Name sort | M | AC-LIB-001 | `LibraryViewModel` | `LibraryAndBrowserViewModelTest` (28) | Verified |
| FR-LIB-002 | Delete removes file + row or keeps the row on failure; share uses FileProvider; audio extraction creates a new row | M | AC-LIB-002 | `LibraryViewModel`, `PlatformAvMuxer` | `LibraryAndBrowserViewModelTest`, `DownloadFilesTest` | Verified (muxer best-effort) |
| FR-PLY-001 | Media3 playback, background audio via `MediaSessionService`, persisted position, full-screen edge-to-edge player with an auto-hiding custom overlay (play/pause, ±10 s, seek, speed, aspect, embedded tracks, loop, audio-only, rotate, PiP, lock, brightness/volume, double-tap seek) | M | AC-PLY-001 | `PlaybackService`, `PlayerScreen`, `PlayerViewModel`, `VaultDataSource` | `PlaybackPositionsTest` (6), `NovaHttpDataSourceTest` (7), `PlaybackServiceManifestTest` (2), `PlayerControlsOverlayTest` (10), `PlayerPortraitInfoTest` (3), `PlayerQueueTest` (6), `PlaybackOptionsSheetTest` (1), `PlayerSeekMathTest` (4), `VaultDataSourceTest` (10) | Verified (player redesign on RMX3370; Vault decrypt path unit) |
| FR-VLT-001 | Vault setup creates a Tink keyset wrapped by Keystore + display-once recovery code; unlock uses the system credential | M | AC-VLT-001 | `core/vault/crypto`, `VaultViewModel` | `VaultCryptoTest` (7), `VaultEnvelopeTest` (6), `RecoveryCodeTest` (5), `HkdfTest` (2) | Verified (API 33) |
| FR-VLT-002 | Move-in encrypts to temp, verifies, renames, commits Room, then deletes plaintext; journal reconciles crashes; restore/delete are consistent; unlocked recovery verify/regenerate rewraps only the recovery slot | M | AC-VLT-002 | `EncryptedVaultRepository`, `VaultJournal` | `EncryptedVaultRepositoryTest` (23), `VaultRepositoryTest` (20), `VaultRecoveryViewModelTest` (5) | Verified (API 33) |
| FR-VLT-003 | Vault is excluded from backup/device transfer, sets `FLAG_SECURE`, clears keys/list on lock | M | AC-VLT-003 | manifest rules, `VaultScreen`, `VaultSession` | `VaultGateDecisionTest` (3), `FirstRunStateTest` (4), `VaultSecurityInstrumentedTest` (device) | Verified (API 33) |
| FR-SET-001 | Settings persist theme, Wi-Fi-only, concurrency, notifications and local-network access | M | AC-SET-001 | `SettingsDataStore`, `SettingsViewModel` | `SettingsDataStoreTest` (2); device force-stop/relaunch pass | Verified (unit) |
| FR-SEC-001 | Reject non-http(s) schemes, unsafe filenames and traversal; reject HTML/JSON junk; bound the page bridge; refuse private/link-local/metadata hosts unless opted in | M | AC-SEC-001 | `UrlValidator`, `MediaResponseGuard`, `NovaMediaBridge`, `PrivateAddressGuard`, `DohDns` | `UrlValidatorTest` (25), `NovaMediaBridgeTest` (8), `DownloadFilesTest` (7), `MediaRequestReplayTest` (3), `PrivateAddressGuardTest` (6), `DohDnsTest` | Verified |
| FR-SEC-002 | DNS-over-HTTPS can be enabled; cleartext policy is explicit and documented | S | AC-SEC-002 | `DohDns`, network security config | `DohDnsTest` (9), `docs/SECURE_DNS.md` | Partial |

## Non-functional requirements

| ID | Requirement | Target | Verification | Status |
|---|---|---|---|---|
| NFR-COMPAT-001 | Android 26–36; responsive phone/tablet/foldable | Build + API 33 device | Build config; API 26–28 unverified | Partial |
| NFR-REL-001 | No corrupt append; completed implies readable | 100% | Resume/worker tests + device MD5 | Verified |
| NFR-REL-002 | Process-death recovery | Requeue on launch | Device process-kill pass | Verified |
| NFR-A11Y-001 | 200% text, TalkBack names, AA contrast, reduced motion | No clipping; no colour-only status | P2 audit + device screenshots + `NovaReduceMotionTest` | Verified (tested screens) |
| NFR-PRIV-001 | No telemetry; Vault/media excluded from backup | Config + tests | Backup rules, threat model | Verified |
| NFR-SEC-001 | No secrets in tracked source | Scan clean | `scripts/check.ps1 -Profile full` | Verified (2026-12-02) |
| NFR-PERF-001 | Cold start / frame / battery budgets | Not set | None | Unverified |
| NFR-BUILD-001 | Reproducible toolchain; debug + release | Both APKs build | Gradle build log | Verified (2026-12-02) |

## Business invariants

| ID | Invariant | Enforced by | Verification |
|---|---|---|---|
| INV-DL-001 | Append only on matching offset + identity | `ResumeValidator` | `ResumeValidatorTest` |
| INV-DL-002 | Room before network; completed implies file | Coordinator + repository | `DownloadDaoTest`, device pass |
| INV-DL-003 | Destination inside allowed root | `DownloadFiles`, canonical path check | `DownloadFilesTest`, `HttpDownloadWorkerTest` |
| INV-DL-004 | Duplicate identity does not silently duplicate | `NovaSharedViewModel`, coordinator | `NovaSharedViewModelDuplicateTest` |
| INV-LIB-001 | Library is a projection | `LibraryViewModel` | `LibraryAndBrowserViewModelTest` |
| INV-VLT-001 | No destructive step before verified replacement + commit | `EncryptedVaultRepository`, journal | `EncryptedVaultRepositoryTest` |
| INV-VLT-002 | No plaintext key/vault bytes in logs/backup/cache | Crypto store, backup rules, logging | `VaultEnvelopeTest`, `FirstRunStateTest`, code review |
| INV-STOR-001 | Collision-safe public publish | `PublicMediaPublisher` | `DownloadFilesTest`, device pass |

## Traceability gaps (honest)

- Encrypted Vault export/restore is not shipped (`NOVA-018`).
- API 26–28 public storage and Vault behaviour is not hardware-verified.
- Real-site extraction success is not a guarantee; fixture/site tests cover the
  supported parsers only.
- NFR-PERF-001 has no approved budget or measurement.
