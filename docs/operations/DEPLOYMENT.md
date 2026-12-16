# Deployment — NOVA

**Status:** Procedure defined; production deployment has **not** been executed.
The current release APK is a local, debug-key-signed build and is not distributable.

## Prerequisites

- JDK 21 at `C:\Users\AD\NovaTools\jdk-21` (or `JAVA_HOME` set).
- Android SDK with `compileSdk 36`, build-tools and platform-tools.
- An attached device for instrumentation (`adb devices` shows `device`).
- Production signing material (not in the repo) for any real distribution.
- Owner approval for the release candidate and the Play-policy decision.

## 1. Bootstrap and verify

```powershell
.\scripts\bootstrap.ps1
.\scripts\check.ps1 -Profile full
.\scripts\verify.ps1          # includes device tests when attached
```

Record the exact revision, command, exit code and report paths. A green build alone
is not a release gate.

## 2. Version and artifact identity

- Set `versionCode`/`versionName` in `app/build.gradle.kts` deliberately.
- Build debug and release from the same source revision.
- Record APK SHA-256, size and the source revision.
- The release build must use R8/resource shrinking and the production signing config.

```powershell
Get-FileHash app\build\outputs\apk\play\release\app-play-release.apk -Algorithm SHA256
Get-FileHash app\build\outputs\apk\full\release\app-full-release.apk -Algorithm SHA256
```

## 3. Signing (blocker)

Current `localRelease` points at `~/.android/debug.keystore`. Replace it with an
upload/release key supplied through an environment variable or a local properties
file outside Git. Never commit a keystore or password. Verify with
`apksigner verify --print-certs`.

## 4. Install / upgrade smoke

```powershell
adb install -r app\build\outputs\apk\play\release\app-play-release.apk
# Or sideload the full flavor alongside it (applicationIdSuffix ".full"):
adb install -r app\build\outputs\apk\full\release\app-full-release.apk
```

Smoke on a clean install and an upgrade from the previous schema:

1. Launch; no crash; five destinations render.
2. Browse a fixture; detect; options; download; pause/resume; complete.
3. Kill the process mid-transfer; relaunch; task reconciles.
4. Publish to `Movies/Nova`; verify Gallery visibility.
5. Open Vault; set up/unlock; move/restore/delete one item.
6. Deny notifications; confirm the download still completes.
7. 200% text and dark mode on the main screens.

## 5. Policy and legal review

- Keep strict `play` vs `full` flavor isolation: `play` (`FULL_EXTRACTION_ENABLED = false`) must never bundle `youtubedl-android` / embedded Python binaries, whereas `full` (`FULL_EXTRACTION_ENABLED = true`, `.full` application ID suffix) bundles `youtubedl-android` for sideload distribution.
- Remove or productise `MANAGE_EXTERNAL_STORAGE`; file the Play declaration if kept.
- Include NewPipe GPL-3.0 notices/source offer, FFmpegKit LGPL-3.0 dynamic-linking source offer ([FFmpegKit LGPL Notice](../licenses/FFMPEGKIT_LGPL_NOTICE.md)), EasyList attribution, and (`full` flavor only) `youtubedl-android` / yt-dlp notices.
- Verify privacy disclosure: local-only data, no telemetry, public media visibility,
  Vault limits, uninstall behavior.
- Confirm supported API levels and store listing claims match evidence.

## 6. Rollout

- Prefer an internal/beta track first; define cohort and duration.
- Watch crash/ANR and core-journey success; no server-side rollback exists for an
  installed Android app. A bad release requires a fixed build or a remotely safe
  degradation (not currently implemented).
- Pause promotion on a release-blocking defect; record the decision.

## 7. Post-deploy evidence

Record: version, revision, artifact hash, install/upgrade result, smoke results,
device/API, known issues and monitoring owner. Update `PROGRESS.md` and the release
record.

## Rollback reality

Android does not guarantee downgrade of an installed app. Keep the previous APK and
a migration-compatible schema; ship a forward fix. Vault format changes must remain
backward-readable until migration is complete.
