# NOVA — Deep Audit Report

Date: 2026-11-19 · Scope: full codebase (security, correctness, architecture, quality)
Method: manual review of all engine/extraction, engine/downloader, core/*, feature/* and
build files. 60 unit/Robolectric tests pass; `assembleDebug`, `assembleRelease`, `lintDebug`
are green.

## Verdict

Solid, well-layered codebase with unusually strong resume-safety and input-validation
discipline for a downloader. The critical download path (URL validation → safe filename →
Range/206 + ETag verification → scoped FileProvider sharing) is well designed and tested.
Four findings should be addressed before any real distribution, two of which are functional.

---

## High

### H1 — Cleartext HTTP is silently blocked, but media is commonly served over http — ✅ FIXED
**Where:** `app/src/main/AndroidManifest.xml` (no `usesCleartextTraffic`, no `networkSecurityConfig`); `targetSdk = 36`.
**Impact:** On Android 9+ the default policy blocks cleartext (http://) traffic to non-loopback
hosts. `UrlValidator` happily resolves `http://` URLs, so browsing and downloading from
http:// media hosts will fail with `CLEARTEXT communication not permitted` (OkHttp) or
`ERR_CLEARTEXT_NOT_PERMITTED` (WebView). Many direct MP4/audio hosts are http-only.
**Fix applied:** `app/src/main/res/xml/network_security_config.xml` permits cleartext with the
system trust anchors, wired via `android:networkSecurityConfig`. Verified live: `http://neverssl.com`
renders in the in-app browser. Non-http(s) schemes are still rejected by `UrlValidator`.

### H2 — Release build is signed with the public debug keystore
**Where:** `app/build.gradle.kts` (`signingConfigs.localRelease` → `~/.android/debug.keystore`, password `android`).
**Impact:** The minified "release" APK is signed with the universally known Android debug key.
Anyone can resign/republish; unsuitable for distribution.
**Recommendation:** Keep for local installs, but generate a real upload keystore
(`keytool -genkeypair`) and gate it behind a property/env var so CI or Play signing takes over.

---

## Medium

### M1 — "Wi-Fi only off" still blocked cellular downloads — ✅ FIXED
**Where:** `core/network/NetworkMonitor.kt:23-28` (`isDownloadAllowed`).
**Impact:** The method always returned `false` for metered networks
(`if (!caps.hasCapability(NOT_METERED)) return false`) before ever considering `wifiOnly`.
So with the setting disabled, transfers over cellular were still refused — contradicting
"Use mobile data when disabled".
**Fix applied:** The policy moved to a pure `core/network/NetworkPolicy.kt`
(`isDownloadAllowed(link, wifiOnly)`): `wifiOnly` off accepts any internet link; on requires
an unmetered Wi-Fi/Ethernet link. `NetworkMonitor` now only adapts capabilities. Covered by
`NetworkPolicyTest` (5 cases, all green).

### M2 — Downloader has no SSRF / private-address guard — ✅ FIXED (2026-12-03)
**Where:** `engine/downloader/HttpDownloadWorker.kt` + `core/common/UrlValidator.kt` (`isSafe` allows all http/https).
**Impact:** The engine fetches any http(s) URL, including loopback, RFC1918 and link-local
addresses (`192.168.*`, `10.*`, `169.254.169.254`, `localhost`, …). A malicious/compromised page
could direct the downloader at internal hosts (e.g. router admin, metadata endpoint) on the
user's network. User-initiated, so risk is moderate, but a downloader should refuse
private ranges unless the user explicitly opts in.
**Recommendation:** Add a host guard in the worker (block loopback/private/link-local unless an
override flag is set), and reuse it in `UrlValidator.isSafe` for download sources.
**Fix applied:** `core/network/PrivateAddressGuard` classifies IPv4/IPv6 answers and literal
hosts; the DoH resolver, download client and NewPipe clients reject private/link-local
targets by default. Settings → Local network access is the explicit opt-in. Covered by
`PrivateAddressGuardTest` and `DohDnsTest`.

### M3 — Concurrency setting advertises 3 but engine caps at 2
**Where:** `engine/downloader/DownloadCoordinator.kt:40` (`MAX_CONCURRENT = 2`) vs
`core/datastore/SettingsDataStore.kt` (`concurrency.coerceIn(1, 3)`) and the Settings UI.
**Impact:** The settings row can show "3 simultaneous downloads" but the coordinator never
starts more than 2. UI and engine disagree.
**Recommendation:** Single source of truth — raise `MAX_CONCURRENT` to 3 or clamp the setting
to 2; add a unit test asserting the bound.

### M4 — No version control; stray build artifact committed to the tree
**Where:** project root (`classes.jar`, 198 KB; `.git` absent).
**Impact:** No history/rollback; the stray `classes.jar` is an accidental artifact that does
not belong in source.
**Recommendation:** `git init` + `.gitignore` for `build/`, `classes.jar`, `local.properties`,
`.gradle/`, `*.keystore`; commit the sources.

---

## Low

### L1 — JS bridge is exposed to every page
**Where:** `feature/browser/BrowserScreen.kt` (`addJavascriptInterface(NovaMediaBridge, …)`).
The bridge is narrowly scoped and validates everything (http(s) only, 50/2000 caps), so it is
not a code-execution risk on API 24+, but any site can spam `report()` to surface candidate
URLs or a fake "Video detected" FAB. Acceptable; consider gating the FAB behind a
user-confirmable "Download this media" prompt before enqueueing.

### L2 — No Content-Type re-validation in the download worker
**Where:** `engine/downloader/HttpDownloadWorker.kt:93-95`.
The doc comment claims re-validation, but the code accepts any `200..299` and writes bytes
regardless of `Content-Type` (an HTML error page served with 200 would be saved as `.mp4`).
**Recommendation:** Check `Content-Type` against the expected media type (with a fallback for
missing/octet-stream), or verify the `MediaUrlClassifier` extension matches.

### L3 — Storage card mixes two filesystems
**Where:** `feature/library/LibraryScreen.kt` (`StorageSummary` uses `StatFs(context.filesDir)`)
while downloads live in `getExternalFilesDir(MOVIES)`.
The "used / total" fraction compares internal total against external usage. Cosmetic, but the
bar is misleading. Use `StatFs` on the actual download root.

### L4 — Home button opens a new tab every press
**Where:** `feature/browser/BrowserScreen.kt` (`onHome = { viewModel.newTab(); input = "" }`).
Repeated taps accumulate blank tabs. Prefer resetting the active tab to blank or navigating to
the configured home page.

### L5 — Enqueue dedupe has a race and a blind spot
**Where:** `engine/downloader/DownloadCoordinator.kt:64-66`.
`pending()` excludes PAUSED/FAILED/COMPLETED, so a completed task can be re-enqueued (a second
copy) and two near-simultaneous enqueues both pass the check. Low likelihood, low impact.

### L6 — Test coverage gaps
No tests for: `AdBlocker`, `NetworkMonitor` (the M1 bug would have been caught), bookmarks
(DataStore JSON round-trip), or `BrowsingData.clear`. No instrumented/device tests. Add unit
tests for the pure blockers/policies, which are the highest-value seams.

### L7 — BootRecoveryReceiver is `exported=false`
**Where:** `app/src/main/AndroidManifest.xml` + `BootRecoveryReceiver.kt`.
Receivers listening for `BOOT_COMPLETED` are commonly declared `exported` to receive system
broadcasts; here it is best-effort and the queue is reconciled on next app open anyway.
Verify on a physical device that the receiver actually fires; otherwise it is dead code.

---

## Strengths (no action needed)

- **Resume integrity** — `ResumeValidator` refuses to append unless a 206's `Content-Range`
  start byte exactly matches local length and stored ETag/Last-Modified identity matches.
  This is the right way to avoid corrupting files on resume.
- **Path traversal defense** — `UrlValidator.safeFileName` + `HttpDownloadWorker`'s
  `canonicalFile` parent check are defense-in-depth; a `../` filename cannot escape the folder.
- **Input safety** — `javascript:`/`file:`/`data:`/`intent:` are rejected at the single
  `UrlValidator` chokepoint used by both browser and downloader.
- **Scoped sharing** — `FileProvider` paths are limited to `Movies/` + `downloads/`; share
  intents use `FLAG_GRANT_READ_URI_PERMISSION` + `ClipData` + chooser.
- **Notification hygiene** — `FLAG_IMMUTABLE` PendingIntents, `IMPORTANCE_LOW` channel,
  `setOnlyAlertOnce`.
- **Architecture** — clean `core` / `engine` / `feature` layering, Hilt DI, pure ViewModels,
  interfaces behind persistence/launcher/file-manager for testability.
- **Test suite** — 60 tests including Robolectric Compose UI tests and a thorough
  `ResumeValidator` table.

## Priority order

1. ~~**H1** cleartext policy~~ — ✅ fixed & verified live (neverssl.com over http).
2. ~~**M1** NetworkMonitor meter check~~ — ✅ fixed with pure `NetworkPolicy` + tests.
3. **H2** release keystore — replace before any distribution.
4. **M2** private-address guard in the downloader.
5. **M3/M4** concurrency consistency + `git init`.
6. Remaining low items as time allows.
