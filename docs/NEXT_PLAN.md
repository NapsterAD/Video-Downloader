# NOVA — Remaining Work Plan

Post deep-audit roadmap. Baseline is green: **490/490** JVM/Robolectric tests,
**2/2** device instrumentation, **0** lint errors, and both debug + release
APKs build from the same source. The engine, sniffer, navigation, settings
restructure, and end-to-end workflows are complete and verified, so the work
below is hardening and optional parity rather than foundation.

## P0 — Hygiene (no behavior change)

- [x] Mark Phase 13 as done in `IMPLEMENTATION_PLAN.md`; the checklist is
      complete but the status column still reads "in progress".
- [x] Clear the remaining deprecation warnings:
      `Icons.Rounded.ArrowForward` → `Icons.AutoMirrored.Rounded.ArrowForward`,
      `TrackSelectionParameters.Builder(context)` in `PlayerScreen`,
      `createComposeRule` → the Compose v2 rule in tests, and
      `CookieManager.clearFormData()` in `BrowsingData`.

## P1 — Engine correctness

- [x] **FailureKind taxonomy + per-kind primary action.** Failed rows now carry
      a category (network, HTTP, manifest, merge, junk, storage, unknown) and
      show the right primary action per kind: Retry for transient failures,
      Free space for a full disk, Remove for non-media junk. Touch:
      `FailureKind`, `DownloadsScreen`, `DownloadDetailsScreen`; 8 tests.
- [x] **Resume hardening.** Resumed appends now validate Content-Range even
      when the server omits ETag/Last-Modified, and HLS ranged segments/init
      ranges must answer 206 with the exact requested window (not just the
      right byte count). Touch: `HttpDownloadWorker`, `HlsDownloadWorker`;
      new tests cover shifted windows without identity and shifted HLS ranges.
- [ ] **Batch single-quality selection.** **Deferred**: the single-item sheet
      revamp removed the multi-select batch entry point (`startBatchDownload`
      is test-only). Revisit only if playlist/multi-item selection returns;
      adding a picker to `BatchCard` would be post-download, not selection.

## P1.5 — Gaps found during the workflow audit

- [x] **Rename actually renames the file.** `Player → Rename` used to change
      only the Room title, so Share/file managers showed the old name. The
      file is now renamed on disk (extension preserved, collisions get a
      numbered suffix, sanitized) and the task's `fileName`/`destinationPath`
      follow. `DownloadFilesTest` covers it.
- [x] **Player speed/audio-mode state survives re-entry.** The service player
      owns playback speed and audio-only mode; the screen now reads both back
      when it binds instead of painting 1x/video while the session was still
      1.5x/audio-only.
- [x] **Bottom-nav sub-route reset.** Tapping the parent tab from Vault /
      Player / Settings children now returns to the tab root instead of
      restoring the child route (or ignoring the tap).
- [x] **Wi-Fi-only means Wi-Fi.** The policy no longer requires
      `NOT_METERED`, which blocked every transfer behind a VPN/hotspot; queued
      tasks start normally on Wi-Fi.

## P2 — Feature parity (optional)

- [ ] DASH/HLS alternate audio-track selection for multi-track manifests.
- [ ] Recycle bin (Room `trashedAt`, 30-day purge, restore/delete-forever).
- [ ] Download speed limit (bits/s preset ladder).
- [ ] Free-space pre-check on batch enqueue.
- [ ] Persist last measured speed so cold-start rows show it immediately.
- [ ] Subtitle sidecar download + CC badge.

## P3 — Polish

- [ ] Social-host explainer line in the grab banner.

## Not planned

- [ ] Overlay-window player, bundled FFmpeg, and ad-attribution fields remain
      refused for platform and licensing reasons.

## Definition of done

- Engine items are unit-tested against the existing MockWebServer and fixture
  corpus with no regression to the 490-test suite.
- UI items stay consistent with the Neo-Luxe tokens, are 200% font-scale and
  dark-mode safe, and keep all copy in resource files.
- Every item ends with `testDebugUnitTest assembleDebug` green and a device
  install verified through `adb`.
