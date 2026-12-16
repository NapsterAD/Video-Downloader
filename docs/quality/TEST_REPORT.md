# Test Report — NOVA

**Status:** Latest full gate (2026-12-06 review-fix slices) passed: 93 suites /
781 tests, lint 0 errors, final APK SHA-256 `BAC18C…8E63CD`, and a manual RMX3370
walkthrough of the fixed screens. Earlier sections remain the historical record.
**Revision:** `78c01203e091776636612421d80228a84e0ade8f` + uncommitted B1 Vault/UI work
**Date:** 2026-12-06
**Host:** Windows, JDK 21 (`C:\Users\AD\NovaTools\jdk-21`), Gradle 8.14.3, AGP 8.13.2
**Device:** Realme RMX3370, Android 13 / API 33, attached intermittently.

## Graphite + Lime revamp gates (2026-12-05)

> Snapshot: the gates and APK hash in this section are the 2026-12-05 build. The
> final 2026-12-06 artifact and gates are in "Review-fix slice gates" below.

Owner-selected Graphite + Lime palette, dark by default; the G1–G14 behavior is
unchanged. Lime fills carry `#11140A`/`#14170F` ink; small accent text/icons on
the light canvas use `#4D6B00`. Measured pairs: lime on `#0F1113` 14.76:1, lime
on `#171A1D` 13.63:1, `#4D6B00` on `#F5F6F1` 5.66:1, `#14170F` on lime 14.14:1,
`#11140A` on lime 14.52:1.

| Gate | Command | Result | Evidence |
|---|---|---|---|
| Compile | `:app:compileFullDebugKotlin` | **PASS** | Gradle log in the session record |
| Unit/Robolectric | `:app:testFullDebugUnitTest` | **PASS** — 92 suites, 776 tests, 0 failures, 0 errors, 0 skipped | `app/build/test-results/testFullDebugUnitTest/` |
| Static | `:app:lintFullDebug` | **PASS** — 0 errors, 265 warnings, 6 hints | `app/build/reports/lint-results-fullDebug.xml` |
| Debug APK | `:app:assembleFullDebug` | **PASS** — 131,082,664 bytes, SHA-256 `2CAA3724…60525E7` | `app/build/outputs/apk/full/debug/app-full-debug.apk` |
| Docs/contracts | `scripts/check.ps1 -Profile docs` | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/20261205-234900-docs/` |
| Secret scan | `scripts/check.ps1 -Profile security` | **PASS** — 477 files scanned, 0 hits | `build/reports/harness/20261205-233443-security/` |
| Device walkthrough | Manual RMX3370 pass | **PASS** — dark Home/Downloads/Library/player/Settings/Appearance and light Home/Downloads/player/download details; lime fills keep dark ink, light accent text/icons use `#4D6B00`, and obsidian cards keep raw lime; Dark is selected and persists | `build/reports/harness/20261205-ui-lime-verify/` |
| Harness fast profile | `scripts/check.ps1 -Profile fast` | **PARTIAL** — pre-existing ambiguous `lintDebug`/`testDebugUnitTest` task names in the flavored project | `build/reports/harness/` |

Vault surfaces are `FLAG_SECURE`, so the obsidian Vault screens were verified by
code review and unit tests, not screenshots. The 2026-12-05 UI gap-fix rows below
are the pre-revamp baseline (771 tests / 264 warnings); the revamp keeps that
behavior and adds the palette assertions in `NovaDesignSystemTest`. Palette
references in the dated sections below (orange/papaya, `#FF5A1F`) describe the
pre-revamp UI; the current tokens are Graphite + Lime.

## Review-fix slice gates (2026-12-06)

The three approved slices from the mobile-design review are applied: player
cluster, color/state budget and browser/surface polish. All findings except F-010
(landscape Home URL field below the fold) are resolved; F-010 is deferred. The
palette, G1–G14 behavior, Vault tree and app data are unchanged.

| Gate | Command | Result | Evidence |
|---|---|---|---|
| Unit/Robolectric | `:app:testFullDebugUnitTest` | **PASS** — 93 suites, 781 tests, 0 failures, 0 errors, 0 skipped | `app/build/test-results/testFullDebugUnitTest/`; log in `build/reports/harness/20261206-ui-fix-slices/unit-tests.log` |
| Static | `:app:lintFullDebug` | **PASS** — 0 errors, 266 warnings, 6 hints | `app/build/reports/lint-results-fullDebug.xml`; log in `build/reports/harness/20261206-ui-fix-slices/final-gates.log` |
| Debug APK | `:app:assembleFullDebug` | **PASS** — 131,082,628 bytes, SHA-256 `BAC18CF8D43CEC534345D447DD0FDC4DF7E74E437D08354A2CE487ECE18E63CD` | `app/build/outputs/apk/full/debug/app-full-debug.apk` |
| Device walkthrough | Manual RMX3370 pass | **PASS** — audio title/transport and portrait video header, completed-only Downloads, neutral Library filter/badges with no Ready marker, flat Settings rows and amber 91% storage, browser source dedup/hint/empty history/neutral tab count; light and dark | `build/reports/harness/20261206-ui-fix-slices/` shots `13`–`19` |
| Docs/contracts | `scripts/check.ps1 -Profile docs` | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/20261206-131244-docs/` |
| Secret scan | `scripts/check.ps1 -Profile security` | **PASS** — 480 files scanned, 0 hits | `build/reports/harness/20261206-131244-security/` |
| Device instrumentation | `connectedDebugAndroidTest` | **NOT RE-RUN** — the manual walkthrough covers the changed screens; last instrumentation pass remains 2/2 | `build/reports/harness/verify-20261203-065432/` |

The final APK was installed as package `com.nova.downloader.full`; the installed
APK MD5 `20B10BDE50F63330DE82441018E37503` matches the built artifact. The test
additions are `PlayerControlsOverlayTest` audio/portrait-header cases (2) and
`BrowserSourceHostTest` host normalization (3). The legacy storage copy assertion
in `BackgroundSetupScreenTest` was updated to the new sentence punctuation.

## UI gap-fix gates (2026-12-05)

| Gate | Command | Result | Evidence |
|---|---|---|---|
| Compile | `:app:compileFullDebugKotlin` | **PASS** | Gradle log in the session record |
| Unit/Robolectric | `:app:testFullDebugUnitTest` | **PASS** — 92 suites, 771 tests, 0 failures, 0 errors, 0 skipped | `app/build/test-results/testFullDebugUnitTest/` |
| Static | `:app:lintFullDebug` | **PASS** — 0 errors, 264 warnings, 6 hints | `app/build/reports/lint-results-fullDebug.xml` |
| Debug APK | `:app:assembleFullDebug` | **PASS** — 131,082,612 bytes | `app/build/outputs/apk/full/debug/app-full-debug.apk` |
| Device walkthrough | Manual RMX3370 pass | **PASS** — G2–G5, G7–G10, G13–G14 visible; G1/G11/G12/G13 covered by code/build and not capturable in a still | `build/reports/harness/20261205-ui-gap-verify/` |
| Harness fast profile | `scripts/check.ps1 -Profile fast` | **PARTIAL** — pre-existing ambiguous `lintDebug`/`testDebugUnitTest` task names in the flavored project | `build/reports/harness/` |

The 2026-12-03 release/signing rows below remain the latest full-gate record; the UI
sequence did not touch signing, the manifest or release artifacts.

## Latest gates (player scrubber revision)

| Gate | Command | Result | Evidence |
|---|---|---|---|
| Build (debug + release) | `scripts/check.ps1 -Profile full` | **PASS** — exit 0; debug APK 34.05 MB `7A48567A…F41F3EDB`, release APK 9.15 MB `D67ADA6D…1C31B0FDE961` | `build/reports/harness/20261203-111927-full/summary.json` |
| Unit/Robolectric | `testDebugUnitTest` (part of `full`) | **PASS** — 74 suites, 633 tests, 0 failures, 0 errors, 0 skipped | `build/reports/harness/20261203-111927-full/summary.json` |
| Static | `lintDebug` (part of `full`) | **PASS** — 0 errors, 223 warnings, 6 hints | `build/reports/harness/20261203-111927-full/static.log` |
| Secret scan | `scripts/check.ps1 -Profile full` | **PASS** — 424 files scanned, 0 hits | `build/reports/harness/20261203-111927-full/secret-scan.txt` |
| Docs/contracts | `scripts/check.ps1 -Profile full` | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/20261203-111927-full/summary.json` |
| Player unit slice | `testDebugUnitTest --tests "…feature.player.*"` | **PASS** — 24 tests: overlay 10, portrait info 3, options sheet 1, queue/aspect/labels 6, seek math 4 | `app/build/test-results/testDebugUnitTest/TEST-com.nova.downloader.feature.player.*.xml` |
| Player redesign (device) | Manual RMX3370 pass | **PASS (design + controls)** — portrait stage/info, options sheet (0.75×, Loop On persisted), landscape chrome, aspect Fill→Zoom→Fit, lock/unlock, PiP entered (`mode=pinned`) and exited (`25-pip-state.txt` / `26-pip-exit.txt`), volume rail 8→30; evidence README and dumps in `build/reports/harness/20261203-player-design/` | `build/reports/harness/20261203-player-design/README.md` |
| Player immersive fix (device) | Manual RMX3370 pass | **PASS** — landscape fills 2400×1080 with no bone strips and both bars invisible; portrait keeps the status bar (nav bar transient) with no bottom scrim; rotation re-applies the policy; all bars restored after exit | `build/reports/harness/20261203-player-immersive/README.md` |
| Player scrubber skin (device) | Manual RMX3370 pass | **PASS** — slim 4/6 dp rail with `#FF5A1F` gradient, capsule thumb and press bloom; the first slim build dropped the touch slot to 24 dp, now `SeekBar` measures 144 px = **48 dp** in portrait (`[114,440][966,584]`) and landscape (`[229,768][2279,912]`); tap seek 0:02, drag 0:03, landscape 0:04 | `build/reports/harness/20261203-player-seekbar/README.md` |
| Vault playback (device) | Manual | **NOT RUN** — encrypted vault setup is refused because the device has no secure screen lock; the data-source/lock path is covered by unit tests | `VaultDataSourceTest`, `EncryptedVaultRepositoryTest` |
| Device instrumentation | `connectedDebugAndroidTest` | **NOT RE-RUN** — last pass 2/2 on the test device; USB link unstable | `build/reports/harness/verify-20261203-065432/` |
| Signing | `scripts/check.ps1 -Profile signing` | **EXPECTED FAIL** — release still uses the public Android debug key (R-001) | `build/reports/harness/20261202-215324-signing/` |

## Previous full verification (preceding revision)

| Gate | Command | Result | Evidence |
|---|---|---|---|
| Build | `scripts/check.ps1 -Profile full` (debug + release) | **PASS** — exit 0; build gate 3m 36s | `build/reports/harness/verify-20261203-065432/checks/build.log` |
| Unit/Robolectric | `testDebugUnitTest` (part of `full`) | **PASS** — 69 suites, 606 tests, 0 failures, 0 errors, 0 skipped | `build/reports/harness/verify-20261203-065432/checks/summary.json` |
| Static | `lintDebug` (part of `full`) | **PASS** — 0 errors, 204 warnings, 4 hints | `build/reports/harness/verify-20261203-065432/checks/static.log` |
| Debug APK | `assembleDebug` (part of `full`) | **PASS** — 35.08 MB | SHA-256 `37AB439304AA03D754F7F66E6C1AE41DE2D0ABFB72F82589BF3781C1353DFF25` |
| Release APK | `assembleRelease` (R8, part of `full`) | **PASS** — 9.11 MB | SHA-256 `28334BB94D1740C2BDA68FF40DDA4DC3110CA3B0410E1080ED0A2BBAAB2E64CC` |
| Secret scan | `scripts/check.ps1 -Profile security` | **PASS** — 418 files scanned, 0 hits | `build/reports/harness/verify-20261203-065432/checks/secret-scan.txt` |
| Docs/contracts | `scripts/check.ps1 -Profile docs` | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/verify-20261203-065432/checks/summary.json` |
| Device instrumentation | `connectedDebugAndroidTest` | **PASS** — 1 suite, 2 tests, 0 failures, 0 errors, 0 skipped | `build/reports/harness/verify-20261203-065432/VERIFY.md` |

## Verification runs

| Run | Result | Evidence |
|---|---|---|
| `scripts/bootstrap.ps1` | **PASS** — JDK 21, SDK 36, build-tools 36.0.0, wrapper 8.14.3 | terminal output |
| `scripts/check.ps1 -Profile fast` (player redesign) | **PASS** — build-debug, static 0 errors / 223 warnings, unit 74/633, security 424/0 | `build/reports/harness/20261203-094443-fast/` |
| `scripts/check.ps1 -Profile full` (player redesign) | **PASS** — build (debug + release), static 0 errors, unit 74/633, security 424/0, docs | `build/reports/harness/20261203-095958-full/` |
| `scripts/check.ps1 -Profile docs` (final doc edits) | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/20261203-100731-docs/` |
| `scripts/check.ps1 -Profile fast` (player immersive) | **PASS** — build-debug, static 0 errors / 223 warnings, unit 74/633, security 424/0 | `build/reports/harness/20261203-102026-fast/` |
| `scripts/check.ps1 -Profile full` (player immersive, full-bleed) | **PASS** — build (debug + release), static 0 errors, unit 74/633, security 424/0, docs | `build/reports/harness/20261203-102354-full/` |
| `scripts/check.ps1 -Profile full` (player immersive, portrait status bar) | **PASS** — same numbers after the orientation-specific bar policy | `build/reports/harness/20261203-103534-full/` |
| `scripts/check.ps1 -Profile full` (player scrubber + 48 dp) | **PASS** — build (debug + release), static 0 errors / 223 warnings, unit 74/633, security 424/0, docs | `build/reports/harness/20261203-111927-full/` |
| `scripts/check.ps1 -Profile docs` (scrubber doc sync) | **PASS** — canonical docs, links and task contracts valid | `build/reports/harness/20261203-112647-docs/` |
| `scripts/check.ps1 -Profile fast` (player revision) | **PASS** — build-debug, static (0 errors), unit (620), security (420/0) | `build/reports/harness/20261203-player3/` |
| `scripts/check.ps1 -Profile full` (player revision) | **PASS** — build (debug + release), static (0 errors), unit (620), security (420/0), docs | `build/reports/harness/20261203-player-full/` |
| `scripts/check.ps1 -Profile fast` | **PASS** — build-debug, static, unit, security | `build/reports/harness/20261203-064816-fast/` |
| `scripts/check.ps1 -Profile full` | **PASS** — build, static, unit, security (418 files), docs | `build/reports/harness/verify-20261203-065432/checks/` |
| `scripts/verify.ps1 -RequireDevice` | **PASS** — exit 0; full gate plus device 2/2 on the test device | `build/reports/harness/verify-20261203-065432/` |
| `scripts/check.ps1 -Profile signing` | **EXPECTED FAIL** — debug key detected | `build/reports/harness/20261202-215324-signing/` |
| `.\gradlew.bat build` (baseline) | **PASS** — exit 0, 14m 48s | `build/reports/harness/baseline-build-2026-12-02.log` |

`verify.ps1` without `-RequireDevice` exits 0 when every runnable gate passes and the
device is absent. `-RequireDevice` was used for the last full+device run on the
preceding revision and passed; it has not been re-run for the player revision.

## What the suite covers

The 633 tests include URL safety and the SSRF guard, resume identity, HTTP/range
workers, HLS/DASH parsing and download, conversion restart/resume, MediaStore
publishing, notifications, DataStore persistence, Room migration matrix,
library/player state, the full-screen player chrome, queue/aspect helpers and seek
math, navigation/Compose UI, Vault crypto/envelope/journaling, vault-to-player
privacy, recovery verify/regenerate, and failure classification. The two
instrumentation tests cover the WebView iframe bridge and the Vault secure window.
See `docs/quality/TRACEABILITY.md` for requirement-level mapping and
`docs/quality/HARDENING_CHECKLIST.md` for the release-hardening status.

## Player and Vault playback (2026-12-03)

The player was rebuilt to the supplied artboards as an edge-to-edge Media3
surface with a custom, auto-hiding overlay rather than the stock controller:
orange/glass portrait stage with title/meta and Up next; landscape chrome with
speed/aspect/audio-only/rotate/PiP/lock; playback-options sheet; embedded
subtitle/audio tracks; loop; brightness/volume rails; play/pause, ±10 s, scrub,
double-tap seek, resume and private-media handling. The overlay is a pure
composable, so the controls are tested without a service or a `MediaController`.

| Evidence | Result |
|---|---|
| `PlayerControlsOverlayTest` | **PASS** — 10 tests: back, play/pause, ±10 s, seek bar, speed menu, audio-only toggle, rotate, hidden overflow for Vault items |
| `PlayerPortraitInfoTest` | **PASS** — 3 tests: quick actions and Up next rows render without touching playback |
| `PlayerQueueTest` | **PASS** — 6 tests: queue order/window, aspect cycle and label helpers |
| `PlaybackOptionsSheetTest` | **PASS** — 1 test: sheet shows speed/aspect/tracks/loop and applies a selection |
| `PlayerSeekMathTest` | **PASS** — 4 tests: left/right double-tap split, clamped seek targets, unknown-duration guard |
| Player scrubber (RMX3370) | **PASS** — 4 dp idle / 6 dp active rail, `#FF5A1F` played gradient, 5×24 dp white capsule thumb (5×28 dp active), soft bloom; `SeekBar` bounds `[114,440][966,584]` portrait and `[229,768][2279,912]` landscape = 144 px = 48 dp; `PlayerControlsOverlayTest` now asserts `assertHeightIsAtLeast(48.dp)` (it failed at 24 dp before the fix). Evidence in `build/reports/harness/20261203-player-seekbar/` |
| `VaultViewModelTest` (privacy hand-off) | **PASS** — vault rows map to `LibraryItem.inVault = true`, so legacy `PLAIN_V1` rows also get the private player chrome |
| RMX3370 redesign pass | **PASS** — portrait stage/info with Speed/Subtitles/Audio/Loop and Up next; options sheet set 0.75×, Fill and Loop On and the panel kept them; landscape chrome; aspect Fill→Zoom→Fit; lock left only the Unlock chip and unlock restored the chrome; PiP entered (`mode=pinned`) and exited cleanly; volume rail moved stream volume 8→30. Evidence in `build/reports/harness/20261203-player-design/` |
| Vault decrypting source | `VaultDataSourceTest` (10) covers open/read/seek/decode; `EncryptedVaultRepositoryTest` (23) proves a lock clears playback entries |
| Encrypted Vault playback on device | **NOT RUN** — the test phone has no secure screen lock, so encrypted Vault setup is refused; the seekable decrypt path is unit-tested only |

The scrubber was re-skinned after the redesign pass: a 4 dp idle / 6 dp active
rail, `#FF5A1F` played gradient, white capsule thumb, soft press bloom and a
48 dp touch slot. The first slim build had silently reduced the slot to 24 dp; the
Compose test now asserts the 48 dp floor and the device hierarchy confirms 144 px
in both orientations. See `build/reports/harness/20261203-player-seekbar/README.md`.

The elapsed clock had rendered blank at position 0; it now renders `0:00` and the
live pause/seek pass shows `0:02`, `0:05` and `0:00` as expected. The USB link
still dropped between dumps, so screenshots were captured in separate, retried
sessions; the saved evidence covers the portrait/landscape redesign, options
sheet, aspect cycle, locked state, PiP state via `dumpsys`, and the volume rail.

Honest gaps in the redesign pass: the brightness rail renders and handles drags
but the window `screenBrightness` effect is not exposed by `dumpsys`/uiautomator,
so the backlight change was not instrument-verified; previous/next and Up next
playback need two or more library items and only one existed on the phone (queue
windows are unit-tested); external subtitle sidecar files are not implemented.

## Honest limitations

- The release APK is **not distributable**: it is signed with the public debug
  keystore (R-001) and declares `MANAGE_EXTERNAL_STORAGE` without a Play declaration
  (R-002).
- API 26–28 storage/Vault behaviour is not hardware-verified (R-005).
- No startup/frame/battery budget exists (R-008).
- Real-site extraction is fixture-tested; it is not a universal compatibility claim.
- Device instrumentation is narrowly scoped (WebView bridge + Vault window) and runs
  only when a device is attached; absence is reported as `not_run`, never as a pass.

## Reproduce

```powershell
$env:JAVA_HOME = 'C:\Users\AD\NovaTools\jdk-21'
powershell -NoProfile -File .\scripts\bootstrap.ps1
powershell -NoProfile -File .\scripts\check.ps1 -Profile full
powershell -NoProfile -File .\scripts\verify.ps1
```

Each run writes `summary.json`, per-gate logs and APK hashes under
`build/reports/harness/<timestamp>/`. `verify.ps1` adds `VERIFY.md` with the device
and signing rows. Do not copy stale counts into a release record; use the run tied to
the verified revision.
