# NOVA — Release Readiness Checklist (Phases 7 + 9–19)

Latest build/JVM evidence was gathered on 2 Dec 2026; device instrumentation last
ran on 1 Dec 2026 on the RMX3370 (Android 13, WebView 157) and was `not_run` in the
2 Dec final verification because the phone was detached. The older dated sections
below are retained as historical checkpoints rather than current totals.

## Build & tests

- [x] Latest gate (2026-12-02): debug + release APK assembled, lint has 0 errors, and
      the JVM/Robolectric suite passes 584/584 with 0 skipped
- [x] Real-device instrumentation passed 2/2 on 2026-12-01 (WebView iframe bridge and
      Vault secure-window behavior); re-run `scripts/verify.ps1 -RequireDevice` when
      the phone is attached
- [x] Release APK produced at `app/build/outputs/apk/release/app-release.apk`
- [x] R8 rules shipped in `app/proguard-rules.pro`

## Functional regression matrix

| Scenario | Result |
|---|---|
| App launches, 5-destination labelled navigation | ✅ verified at 100% and 200% text |
| HTML5 `<video>` detection → FAB → options sheet | ✅ verified with local fixture |
| Direct MP4 download completes | ✅ 8 MB file, MD5 matches source |
| Pause / resume | ✅ partial `.part` preserved; final MD5 matches |
| Process killed mid-transfer | ✅ re-queued from Room on relaunch; final MD5 matches |
| Server ignores Range | ✅ unit test: verified restart from zero |
| Resource identity changes | ✅ unit test: verified restart from zero |
| 4xx/5xx from server | ✅ unit test: error propagates, no destination written |
| Destination escapes folder | ✅ unit test: rejected |
| Notification permission denied | ✅ download still completes; app coherent |
| Notification permission granted | ✅ channel created, notification posted, service `isForeground=true` |
| Foreground service lifecycle | ✅ boots with idle notification, stops when queue empty |
| Library from completed downloads | ✅ real items, search/filter/sort, storage total |
| Media3 player UI | ✅ controls render, no crash (fixture payload is not real video) |
| Settings persistence | ✅ Wi-Fi toggle survived force-stop + relaunch |
| 200% font scale | ✅ fixed overflowing chip rows (now horizontally scrollable) |
| Dark mode | ✅ all destination screens render |

## Deployment pass (1 Dec 2026)

- Public storage: completed downloads publish into `Movies/Nova` (video) or
  `Music/Nova` (audio), appear in Gallery, survive app uninstall, and show their
  location in Settings → Storage. Verified on-device with `sample-5s.mp4`
  (2,848,208 bytes; MediaStore `_display_name`, `title`, `relative_path` and
  `owner_package_name` all correct, `is_pending=0`) and `sample-3s.mp3`
  (52,079 bytes in `Music/Nova`). Gallery Go shows the public `Nova` folder and
  the 0:05 video (`docs/screenshots/gallery_nova_2026-12-01.png`).
- Rename keeps MediaStore `DISPLAY_NAME` current; delete removes the file and
  its MediaStore row; share hands the public file to the system chooser through
  `FileProvider`.
- Vault move removes the public copy and its row; restore recreates the public
  file and a fresh MediaStore row. Android 13 treats `TITLE` as insert-time
  metadata, so renames keep the publish-time title in that one column while
  Gallery follows `DISPLAY_NAME`.
- Default audio language: NewPipe `ORIGINAL` track before a null id before the
  first stream (`NewPipeAudioTrackTest`, 4 cases).
- Gate: **56 suites / 511 tests / 0 failures / 0 skipped**;
  **0 lint errors, 226 warnings, 4 hints**; debug APK **35,097,121 bytes**,
  release APK **9,394,630 bytes**.
- Release is signed with the local debug keystore (`localRelease`); production
  signing, Play pre-launch checks, and the GPL/EasyList notices remain
  release-owner tasks.
- Play policy: `MANAGE_EXTERNAL_STORAGE` is declared for an optional,
  currently-unused advanced file-management capability and exposed in
  Settings → Storage & privacy. Remove the permission, or ship the capability
  plus a Play all-files-access declaration, before submission. Normal downloads
  use MediaStore and do not need it.

## UI revamp (1 Dec 2026)

- Clipboard hint is now a compact single row and only renders on Home and
  Browser; Downloads, Library, Settings and the player never show it.
- Home stays the grab-first screen: wordmark, hero, search well, clipboard hint
  and (only while a transfer runs) one live download card. The interim
  Continue watching / Recent grabs / Sites / storage-stats feed was reverted
  at the user's request; `HomeViewModel` now exposes only `active` and
  `queued`.
- Library keeps list as default and adds a two-column grid plus an explicit
  Recent / Largest / Name sort menu; grid cards expose the full file action
  menu.
- Wi-Fi-only policy moved to Settings → Downloads; Downloads keeps a compact
  status chip, adds Resume all when paused, and explains Wi-Fi/backoff waits.
- The player route hides the bottom navigation and both grab banners.
- Gate after the pass: **56 suites / 511 tests / 0 failures / 0 skipped**;
  **0 lint errors, 200 warnings, 0 hints**; debug APK **35,090,605 bytes**,
  release APK **9,404,422 bytes** (both rebuilt from this tree).
- Evidence: `docs/UI_REVAMP_2026-12-01.md` and the `*_2026-12-01.png`
  screenshots (grab-first Home, Library grid, sort menu, Downloads chip,
  Settings → Downloads, full-screen player, and 200% text passes for Home and
  Library).

## Vault Tier A freeze (2 Dec 2026)

- V1 is explicitly **Tier A**: app-private plaintext files in `filesDir/vault`,
  the system credential gate, `FLAG_SECURE`, backup/device-transfer exclusion,
  and the Library entry point. Root/forensic (Tier C) is out of scope.
- Added crash-recovery coverage for the file-move journal: uncommitted moves
  roll back, committed moves keep the vault file and drop the journal, and a
  duplicated copy is discarded in favour of the source.
- Added a vault-move test that the title-bearing completion notification is
  removed, and removed media titles from debug logs.
- Gate decision is now a pure function with tests: no secure keyguard and no
  biometrics reports `UNPROTECTED` (the honest open-vault note), while either a
  secure keyguard or enrolled biometrics reports `LOCKED`.
- B1 crypto skeleton landed after the freeze (2 Dec 2026): envelope codec/store,
  Tink streaming keyset with Keystore and recovery wrappers, generated 160-bit
  recovery code, and a seekable Media3 `DataSource`. No V1 runtime change.
- Device pass (RMX3370, Android 13/API 33): the locked vault opened through the
  real system credential sheet with the device PIN and re-locked after leaving.
  A fresh audio move removed its MediaStore row; restore put the file back in
  `Music/Nova`, re-indexed it, and Gallery saw it again. The same fresh
  move/remove/restore/reindex check passed for video in `Movies/Nova`.
  API 26-28 remains unverified.
- Restore now selects the public folder by MIME: audio to `Music/Nova`, video
  to `Movies/Nova`. The previous Movies-only root failed on API 33 because FUSE
  rejects an audio MIME type in the video collection; regression test
  `restore_places_audio_in_the_music_root`.
- V1.1 patch landed on top of the freeze (2 Dec 2026), no crypto change:
  restore now remembers and restores the pre-vault Downloads visibility
  (Room v10, `pre_vault_visible_in_downloads`); the vault shows a persistent
  uninstall-loss warning whenever it holds files, locked or unlocked; and the
  first-run marker moved from backed-up SharedPreferences to
  `noBackupFilesDir`, with the legacy pref excluded from both
  `fullBackupContent` and `dataExtractionRules`.
- V1.1 device check (RMX3370, Android 13/API 33): the installed v9 database
  migrated to v10 on launch; a fresh move/restore preserved the row's hidden
  Downloads state, the uninstall warning appeared in both lock states, and the
  restored video regained its `Movies/Nova` MediaStore row (`is_pending=0`).
- B1 encrypted-vault wiring (2 Dec 2026, uncommitted): Tink encrypted move-in,
  setup/recovery with a typed display-once code, seekable in-vault playback,
  restore/delete, legacy V1 plaintext migration, and a `BROKEN` state for
  encrypted rows without an envelope.
- Current gate (2026-12-03 `verify.ps1 -RequireDevice`): **69 suites / 606 tests / 0
  failures / 0 skipped**; **0 lint errors, 204 warnings, 4 hints**; debug APK
  **35.08 MB** (SHA-256 `37AB4393…3DFF25`), release APK **9.11 MB**
  (SHA-256 `28334BB9…AB2E64CC`); device instrumentation 2/2 on RMX3370 (API 33).
  Evidence: `docs/quality/TEST_REPORT.md` and
  `build/reports/harness/verify-20261203-065432/`.
- Not in V1.1: encrypted-bundle export/import, idle auto-lock, custom vault PIN,
  direct-to-vault downloads, SQLCipher. Recovery-code verify/regenerate is implemented
  in the B1 working tree but is not part of the released V1.1 build. Those remaining
  items are the V2 Tier B design,
  documented in `docs/VAULT_TIER_A_FREEZE_2026-12-02.md` and
  `docs/VAULT_WORKFLOW_ANALYSIS_2026-12-02.md`; the design of record for
  V1.1 → B1 → B2 is `docs/VAULT_DESIGN_2026-12-02.md`.
- Before a Play submission, either ship the advanced capability behind
  `MANAGE_EXTERNAL_STORAGE` and file the all-files-access declaration, or
  remove the permission. The default MediaStore/SAF path does not need it.

## Phase 19 current gate (24 Nov 2026)

- HLS/DASH media segments fetch in bounded batches of four and append in
  playlist order. Init, range length, AES, retry, cancellation and publication
  rules remain enforced.
- The shared engine transport has bounded connect/read/write stalls and no
  whole-file call deadline.
- Android memory pressure releases detached Browser WebViews, and a renderer
  crash recreates the active tab without process termination.
- Browser page content and the detection FAB reserve the bottom toolbar's real
  height. The previous landscape overlap, where shortcut cards continued under
  the toolbar, is fixed.
- All five persistent navigation labels remain whole at 200% system text. The
  bar keeps its 80dp geometry and compact apparent label size while TalkBack
  retains the full destination name.
- Device fixture: HLS detection produced the orange FAB, the session title
  `NOVA Fixture HLS`, a 720p row and estimated size. Download completed to a
  real `.ts` fallback, and the completed row correctly reports `TS`.
- Measured artifacts from the final source: debug APK **35,952,121 bytes** and
  release APK **9,347,882 bytes**. Sanitized validation, a production signing
  policy and store-console pre-launch checks remain required before distribution.

## Phase 9–12 evidence (20 Nov 2026)

Independent Tester-Agent verification of `df98b5e..f9bf980` (build `f9bf980`):

- `.\gradlew.bat build --console=plain` → **BUILD SUCCESSFUL in 6m 9s**:
  debug APK `app/build/outputs/apk/debug/app-debug.apk` (24.79 MB), release APK
  `app/build/outputs/apk/release/app-release.apk` (4.02 MB, R8 minify + resource
  shrink — no extra proguard rules needed for media3-session), lint **0 errors** /
  64 warnings.
- Unit + Compose suite: **106 tests / 0 failures / 0 errors / 0 skipped**
  (19 suites, counted from `test-results/testDebugUnitTest` XML), re-run with
  `--rerun-tasks` → identical 106/0/0/0 totals. **No flakes.**
- Regression audit (code read + diff review, claims cross-checked against tests):
  - Pending-URL navigation and clipboard banner: no double-navigate/loop;
    `pendingBrowserUrl` is consumed by `BrowserScreen` and the effect is idempotent.
  - Manifest: `ACTION_SEND` (text/plain) + `ACTION_VIEW` (http/https, BROWSABLE),
    `singleTask` + `onNewIntent` routing, `PlaybackService` with
    `foregroundServiceType="mediaPlayback"` +
    `FOREGROUND_SERVICE_MEDIA_PLAYBACK` — all present and coherent.
  - `PlayerScreen`: `MediaController.releaseFuture` in `onDispose`; media item set
    only when the file is playable; no leak on recomposition.
  - `LibraryViewModel.extractAudio`: `Dispatchers.IO`, audio rows guarded,
    `extractingIds` cleared in `finally`, `"ex-"` id prefix, `COMPLETED` status.
  - HLS: `EXT-X-KEY` applies to following segments only, `METHOD=NONE` clears,
    explicit-hex else sequence IV, key fetched once per URL (unit-proven:
    4 requests for playlist+key+2 segments), junk guard on segments, failed
    remux keeps the `.ts`.
  - `MpdParser`: `$Number$`/`$$` substitution, SegmentTemplate on set or
    representation, timescale default 1, SegmentList, contentType attr→mime
    fallback, `singleFileUrl()` = highest-bandwidth BaseURL — all unit-tested.
  - Parallel HTTP: `bytes=0-0/<total>` probe gate, per-part `ResumeValidator`
    gate, oversized sidecar deleted, complete-sidecar skip requires stored
    identity, identity conflict wipes all sidecars, concat removes sidecars,
    small files keep the single-request sequential path (unit-proven counts).
  - Sniffer JS: `${'$'}` escapes intact, `NovaMediaBridgeTest` untouched since
    baseline, caps in force (32 KB payload / 50 URLs / 2 000 chars; JS MAX_TOTAL
    500, 8 MB scan ceiling, batched flush).
- Defects filed (non-blocking, see QA report): stale `activeTab` capture at
  `BrowserScreen.kt:351/:373` reports the tab's first URL as page context after
  in-tab navigation → wrong Referer on referer-checking CDNs (honest failure,
  junk guard catches the response); ~29 unused string resources
  (pre-existing); `DownloadsViewModel.enqueue` uncalled surface (pre-existing).
- Gate verdict: **DEPLOYMENT READY** — build/lint/tests ×2 green; known defects
  are honest-failure or cosmetic and recommended for a fast follow-up.

### Post-gate amendment (20 Nov 2026, Manager)

- **Defect #1 fixed** (`95b9c57`): retained-WebView closures (JS bridge,
  network sniffer, DownloadListener) now resolve the tab URL from the
  ViewModel at report time, keyed by the stable tab id — in-tab navigation
  no longer reports a stale `pageUrl`/Referer.
- Re-verified after the fix: **106/106 tests, 19 suites, 0 failures** (same
  totals as both QA runs); final `./gradlew build` → **BUILD SUCCESSFUL**
  with debug APK 26.1 MB and release APK 4.2 MB regenerated at the fix
  commit; app installed and relaunched on the Android 15 emulator
  (`MainActivity` foreground, process alive).
- Remaining follow-ups (cosmetic, non-blocking): unused-string cleanup,
  dead `DownloadsViewModel.enqueue` surface,
  coordinator `running`-map TOCTOU hardening (pre-existing).

## Known limitations (not claims of support)

- Fixture payload is synthetic bytes — actual video decode/seek was not verified.
- Notification action tap was not manually exercised; action wiring is unit-tested
  and the service posts two actions.
- Boot recovery is best-effort; Android 12+ may block foreground services started
  from the background. Room + safe resume is the real recovery path.
- Android 15+ limits `dataSync` foreground services (≈6 h per rolling 24 h) and
  Android 16 adds job quotas. No bypass is attempted.
- Battery optimisation exemption is never requested automatically.
- HLS is natively supported (manifests + segments, AES-128, delivered as MP4 with a
  `.ts` fallback); segmented DASH is supported through on-device video+audio merge.
  NewPipeExtractor is included behind the public API. A bundled Python yt-dlp
  runtime is deliberately excluded. Written owner permission, NewPipe's GPL-3.0
  source/notice obligation and the EasyList attribution must remain in the
  release record. DRM-protected, live and login-restricted media is out of scope.
- New downloads and vault restores publish into the public `Movies/Nova` /
  `Music/Nova` folders. Files created by pre-2026-12-01 builds remain in
  app-specific storage; no automatic migration is shipped yet. SAF folder
  picker is not wired yet.
- Platform muxer operations (remux/merge/extract) are best-effort stream copies:
  codecs the platform muxer cannot handle fall back to the original container
  (HLS `.ts`) or fail the task with a clear error (DASH merge, audio extraction).

## Verdict

Phase 1–7 foundation is functionally complete and verified for the tested paths.
The app is **not** a guarantee of universal site compatibility; remaining work is
feature expansion (advanced extractors, SAF folder choice, real-video playback QA)
rather than foundation repair.
