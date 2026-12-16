# Test Strategy — NOVA

## Objective

Produce evidence that the download contract, storage/Vault boundaries and user
journeys work — not a coverage number. Tests are deterministic where possible;
device tests cover what Robolectric cannot.

## Test layers

| Layer | Tooling | What it proves | Examples |
|---|---|---|---|
| Unit/domain | JUnit 4 on JVM | Pure rules: URL safety, resume gate, parsers, failure kinds | `UrlValidatorTest`, `ResumeValidatorTest`, `HlsPlaylistParserTest` |
| Repository/integration | JVM + fake I/O, MockWebServer | Worker/manifest/queue behaviour without a device | `HttpDownloadWorkerTest`, `HlsDownloadWorkerTest`, `DownloadDaoTest` |
| Compose UI | Robolectric 4.18.1, SDK 35 | Navigation, options sheet, state rendering | `NovaNavigationUiTest`, `DownloadOptionsUiTest` |
| Device instrumentation | AndroidJUnitRunner on RMX3370 (API 33) | WebView bridge and Vault secure-window behavior | `BrowserIframeBridgeInstrumentedTest`, `VaultSecurityInstrumentedTest` |
| Manual/device matrix | Real device, screenshots | Permissions, process death, public storage, 200% text, dark mode | `RELEASE_CHECKLIST.md` |
| Static | Android Lint, Gradle build | API misuse, manifest/resource issues, R8/release assembly | `lintDebug`, `assembleRelease` |
| Security | Secret scan, dependency review, threat model | No tracked secrets; known dependency/licence risks | `scripts/check.ps1`, `docs/security/` |

## What is intentionally not automated

- Real-site extraction success (fixtures cover parsers; sites drift).
- DRM/live/login-wall behaviour (out of scope; preflight rejects).
- Play Store policy and production signing (owner/release process).
- Dependency CVE scanning: there is no lockfile/SBOM yet. CI records
  `releaseRuntimeClasspath` inventory; licence and vulnerability review remains a
  manual owner gate (`docs/security/RISKS.md` R-016).
- Exhaustive OEM background-execution behaviour (platform limits accepted).

## Determinism rules

- No live network in unit tests; use MockWebServer/fixtures.
- No wall-clock sleeps where a virtual scheduler works; bounded polling only.
- Fixtures have provenance; never regenerate expected output to hide a regression.
- Tests must not depend on device locale, timezone or prior app data.
- Flaky tests are quarantined with an owner and a fix date, not silently retried.

## Gate matrix

| Gate | Command | Required | Failure action |
|---|---|---|---|
| G0 Scope | Task contract + requirement IDs | Yes | Block |
| G1 Baseline | `scripts/check.ps1 -Profile fast` | Yes | Triage pre-existing failure |
| G2 Static | `lintDebug` | Yes (0 errors) | Fix or documented waiver |
| G3 Behaviour | `testDebugUnitTest` | Yes (0 failures/skips) | Fix |
| G4 Security | secret scan + dependency review | Yes | Block on secret/high finding |
| G5 Review | actual diff + evidence | Yes | Revise |
| G6 System | `assembleDebug` + `assembleRelease` + device tests | Release only | Block release |
| G7 Release | signing, policy, recovery plan | Release only | Block deploy |
| G8 Production | smoke on installed release | Release only | Pause/recover |

A skipped gate is `not_run`, not `passed`.

## Device matrix

| Class | Device/API | Status |
|---|---|---|
| Primary | Realme RMX3370, Android 13 / API 33 | Verified (current evidence) |
| Modern | API 35/36 emulator or device | Build-compatible; not fully device-verified |
| Legacy | API 26–28 | **Unverified** — storage/Vault provider differences |
| Layout | Phone, tablet/foldable width, 200% text, dark | Phone verified; tablet widths code-reviewed |

## Evidence format

Every gate record includes: revision, command, exit code, pass/fail/skip counts,
duration, report path, and device/API for UI checks. Use
`docs/quality/TEST_REPORT.md` and `PROGRESS.md`. Do not paste fabricated results.

## Definition of done

- Requirement + acceptance criterion traceable.
- Build and lint pass; relevant unit/integration/UI tests pass.
- User-facing change has rendered/device evidence or an explicit "not run".
- Diff reviewed; no weakened tests or protected-path changes without approval.
- Docs/traceability/risk updated; residual gaps stated.
