# NOVA — Android Video Downloader

Production-quality Android browser + media downloader. SnapTube-style browsing and
media-detection workflow, Swiggy-inspired minimal Material 3 UI.

**Status:** the current tree includes the browser/download engine through Phase 19:
multi-layer sniffing, WebView worker/iframe coverage, adaptive-media preflight,
verified resume, conversion, sustained-load recovery, the complete UI/UX
hardening pass, and the 2026-12-01 deployment pass: public `Movies/Nova`
publishing with Gallery visibility, default-language audio selection, and vault
restore into public storage.
Current gate (2026-12-03): **606/606** JVM/Robolectric tests (69 suites, 0 skipped),
**0 lint errors** (204 warnings, 4 hints); debug and release APKs build from the same
source, and 2/2 device instrumentation tests passed on the RMX3370 (API 33). Latest
evidence is recorded in [docs/quality/TEST_REPORT.md](docs/quality/TEST_REPORT.md). The
release APK is **not distributable yet**: it uses the public debug signing key and
`MANAGE_EXTERNAL_STORAGE` is unresolved. B1 encrypted-vault wiring is in the tree (not
yet released): setup/recovery, recover-code verify/regenerate, encrypted move-in,
in-vault playback and legacy migration. See [docs/UI_AUDIT.md](docs/UI_AUDIT.md) for
the Figma screen-by-screen diff,
[docs/INSPIRATION.md](docs/INSPIRATION.md) for the reference-project study behind phases 9–12,
[docs/PUBLIC_STORAGE_AND_AUDIO_TRACKS_2026-12-01.md](docs/PUBLIC_STORAGE_AND_AUDIO_TRACKS_2026-12-01.md)
for the latest storage/audio evidence,
[docs/UI_REVAMP_2026-12-01.md](docs/UI_REVAMP_2026-12-01.md) for the Home /
Library / Downloads / player revamp,
[docs/VAULT_TIER_A_FREEZE_2026-12-02.md](docs/VAULT_TIER_A_FREEZE_2026-12-02.md)
for the vault threat-model freeze,
[docs/VAULT_WORKFLOW_ANALYSIS_2026-12-02.md](docs/VAULT_WORKFLOW_ANALYSIS_2026-12-02.md)
for the setup/recovery/onboarding/permissions/logic workflow analysis,
[docs/VAULT_DESIGN_2026-12-02.md](docs/VAULT_DESIGN_2026-12-02.md)
for the complete V1.1 → B1 → B2 design of record, and
[RELEASE_CHECKLIST.md](RELEASE_CHECKLIST.md)
for evidence and limitations.

## Stack

| Layer        | Tech                                                        |
|--------------|-------------------------------------------------------------|
| Language     | Kotlin 2.2.21                                               |
| UI           | Jetpack Compose (BOM 2026.06.01) · Material 3 · Google Sans |
| DI           | Hilt 2.57.2 (KSP — no kapt)                                 |
| Architecture | MVVM · StateFlow · Navigation Compose                       |
| Persistence  | Room 2.8.5 · DataStore                                   |
| Media        | Media3 ExoPlayer                                            |
| Networking   | OkHttp                                                      |
| Build        | AGP 8.13.2 · Gradle 8.14.3 · JDK 21 · compileSdk 36 / minSdk 26 |

## Build

```bash
# Requires JDK 21 at C:/Users/AD/NovaTools/jdk-21 (see gradle.properties notes)
$env:JAVA_HOME='C:\Users\AD\NovaTools\jdk-21'
.\gradlew.bat build          # assembleDebug + assembleRelease + lint + tests
.\gradlew.bat test           # debug unit + Compose UI tests (Robolectric)
```

Debug APK: `app/build/outputs/apk/debug/app-debug.apk`
Release APK: `app/build/outputs/apk/release/app-release.apk`

## Verification harness

The framework artifacts live in `harness/`, `tasks/` and `scripts/`. They write
evidence under `build/reports/harness/<timestamp>/`; a skipped gate is `not_run`, never
`passed`.

```powershell
$env:JAVA_HOME = 'C:\Users\AD\NovaTools\jdk-21'

.\scripts\bootstrap.ps1                  # check JDK, SDK, wrapper and device
.\scripts\check.ps1 -Profile fast        # debug build + lint + unit + secret scan
.\scripts\check.ps1 -Profile full        # + release build + docs/task contracts
.\scripts\verify.ps1                     # full + device instrumentation
.\scripts\check.ps1 -Profile signing     # release gate; fails while debug-signed
```

Canonical documents: [AGENTS.md](AGENTS.md) · [PROGRESS.md](PROGRESS.md) ·
[docs/product/PRD.md](docs/product/PRD.md) · [docs/design/DESIGN.md](docs/design/DESIGN.md) ·
[docs/architecture/SYSTEM_DESIGN.md](docs/architecture/SYSTEM_DESIGN.md) ·
[docs/security/THREAT_MODEL.md](docs/security/THREAT_MODEL.md) ·
[docs/quality/TEST_REPORT.md](docs/quality/TEST_REPORT.md) ·
[docs/quality/TRACEABILITY.md](docs/quality/TRACEABILITY.md) ·
[harness/quality-gates.yaml](harness/quality-gates.yaml) · [SECURITY.md](SECURITY.md).

## What works today

- Browser-first shell with **five** bottom destinations (Home / Browser / Downloads /
  Library / Settings), each carrying a visible label as well as its icon
- Home grab surface: search well, clipboard hint, and one live transfer card
  that opens the Downloads queue; no recent-media or sites widgets
- Real WebView with tabs, history, address bar, reload/forward and site shortcuts
- Via-style browser chrome: slim address bar, bottom navigation toolbar
  (back · forward · reload · home · tabs badge · share) and a 2-column tab grid
- Browser power features (Via-style): ⋮ menu with desktop-site UA toggle, find-in-page
  with live match count, persistent bookmarks (DataStore) and an offline ad/tracker blocker
- **Multi-layer media detection**: document-start DOM/fetch/XHR/player/MSE hooks,
  `shouldInterceptRequest`, service-worker traffic, iframe inventories, structured HTML/JSON,
  extractor fallback, manifest preflight and `DownloadListener` — all funnelled through the
  bounded `NovaMediaBridge`
- Media classification (MP4/WebM/audio/HLS/DASH), validation and deduplication → FAB.
  The FAB hops when a playable video is detected and can be dragged vertically,
  snapped to either edge, and kept there across restarts.
- Junk-download guard: login-wall/error HTML or JSON responses fail the task instead of
  being saved as media
- Engine requests replay the page context (Referer + WebView cookies) so referer/cookie-checking
  CDNs serve the real file
- Native HLS downloader: master playlists → best variant → segments, **AES-128 encrypted
  streams**, then remuxed to standard MP4 (with an automatic MPEG-TS fallback)
- DASH: single-file representations via the verified HTTP worker, **segmented DASH**
  (best video + best audio downloaded and merged on-device, no re-encode)
- **Parallel multi-connection downloads** for large files (4–6 byte-range parts, each part
  individually resumable and identity-verified via Range/206 + ETag)
- Download options modal sheet (stream, format + quality, container and size for the selected
  stream, draggable)
- Real resumable download engine: Room queue, OkHttp Range/206 + ETag validation,
  2-concurrent coordinator, retry/backoff, verified pause/resume and file integrity
- Share any link from another app into NOVA (`ACTION_SEND`), open links from the system
  chooser (`ACTION_VIEW`), and a "grab the copied link" clipboard banner
- Background audio: Media3 `MediaSessionService` keeps playback with notification controls
  after leaving the player
- On-device **audio extraction**: copy any downloaded video's audio track into a standalone
  `.m4a` library item (stream copy, no re-encode)
- DataSync foreground service with progress notification + pause/cancel actions,
  runtime notification permission, Wi-Fi-only gating and boot recovery
- Downloads queue UI with filter chips, progress, pause/resume/cancel/retry
- Room-backed library with search, type filters, sorting, sharing and real file deletion
- Media3 offline player with seek/fullscreen controls
- DataStore-backed settings (Wi-Fi only, concurrency, notification detail) + battery shortcut
- Brand splash, edge-to-edge insets, dark theme
- URL validation that rejects `javascript:`, `file:`, `data:` and path-traversal filenames

## Structure

```
app/src/main/java/com/nova/downloader/
├── NovaApplication.kt / MainActivity.kt
├── navigation/          # 5-destination NavHost, bottom bar, shared hand-off state,
│                        # clipboard grab banner, share-in routing
├── core/
│   ├── common/          # URL validation, formatters, browsing-data purge, sharing,
│   │                    # page-context headers (Referer + cookies)
│   ├── designsystem/    # colors, Google Sans type, shapes, spacing, components
│   ├── database/        # Room entity (v11), DAO, database, Hilt module
│   └── model/           # domain models and enums
├── engine/extraction/   # classifier, direct extractor, registry, JS bridge + full page sniffer
├── engine/browser/      # network media sniffer, ad blocker
├── engine/downloader/  # resume validator, junk-content guard, HTTP worker (parallel ranges),
│                        # coordinator, Room repository
├── engine/hls/          # playlist parser (AES-128 keys), cipher, HLS worker (remux to MP4)
├── engine/dash/         # MPD parser (segmented), DASH worker (video+audio merge)
├── engine/muxer/        # AvMuxer seam + platform stream-copy muxer
└── feature/
    ├── home/            # grab surface (search + clipboard hint + live transfer)
    ├── browser/         # WebView, tabs, history, media detection hook
    ├── download/        # options bottom sheet (container + size metadata)
    ├── downloads/       # queue UI + StateFlow ViewModel
    ├── library/         # offline files UI + extract-audio ViewModel
    ├── player/          # Media3 session service + controller UI
    └── settings/        # DataStore-backed settings
```

## Adaptive & cross-platform readiness

- Content is width-capped (≤720dp) and centred on tablets, foldables and desktop
  windowing; phone layout unchanged.
- All user-facing strings live in `strings.xml` (localisation/RTL safe); layout uses
  `sp` text and symmetric start/end insets, so font scaling and RTL flip cleanly.
- UI layer is pure Compose + ViewModels (no Android APIs inside screens except
  WebView/player bridges), so it ports to Compose Multiplatform; the browsing
  engine (WebView) and downloader (OkHttp/Room) remain Android-specific by design.

## Known limitation

Android still controls background execution: Android 15+ limits `dataSync`
foreground services to roughly six hours per rolling day and Android 16 adds job
quotas. Battery exemption requires user approval in system settings. NOVA relies
on persistent Room state and verified resume for recovery; it does not promise
uninterrupted downloads on every OEM device.

Completed media is published through MediaStore into `Movies/Nova` (video) or
`Music/Nova` (audio), so it survives uninstall and is visible to Gallery. In-progress
`.part` files, Vault ciphertext and app-private metadata do not survive uninstall;
Vault items require the recovery code or a future encrypted export. Public media is
deliberately visible to other apps. See the
[workflow security and ownership reference](docs/NOVA_APP_WORKFLOWS.md).

## Design tokens

Lime Paper (Graphite + Lime), dark by default. Dark canvas `#0F1113` · card `#171A1D` · well
`#20242A` · outline `#2C3138` · ink `#EDEFF1` · secondary ink `#A3AAB3`.
Light canvas `#F7F7F3` · card `#FFFFFF` · ink `#0E100C` · secondary ink `#64695D`.
Action fill lime `#CEEB48` with on-accent ink `#11140A`; light-mode accent text
`#4D6B00`; warning `#F5B94A`; error `#FF6B6B`.
Google Sans type · 4dp grid · 20dp screen margin · 16–20dp cards · 54dp address bar · 48dp FAB.
Canonical tokens: `docs/design/design-tokens.json` and
`core/designsystem/` (code wins on conflict).

## Docs

The [UI and UX audit](docs/design/UI_UX_AUDIT_2026-12-16.md) includes the findings and [redesign concepts](docs/design/NOVA_CONCEPT_2026-12-16.svg).

Canonical product/design/architecture/security/quality/operations docs live under
`docs/` and are indexed in [AGENTS.md](AGENTS.md). Start with
[docs/product/PRD.md](docs/product/PRD.md),
[docs/architecture/SYSTEM_DESIGN.md](docs/architecture/SYSTEM_DESIGN.md),
[docs/quality/TEST_REPORT.md](docs/quality/TEST_REPORT.md) and
[PROGRESS.md](PROGRESS.md).

Historical implementation records:
[ARCHITECTURE.md](ARCHITECTURE.md) · [IMPLEMENTATION_PLAN.md](IMPLEMENTATION_PLAN.md) ·
[TEST_PLAN.md](TEST_PLAN.md) · [docs/UI_AUDIT.md](docs/UI_AUDIT.md) ·
[docs/INSPIRATION.md](docs/INSPIRATION.md) · [docs/BLUEPRINT.md](docs/BLUEPRINT.md)

Complete user and engine flows, including the detailed Vault security boundary:
[docs/NOVA_APP_WORKFLOWS.md](docs/NOVA_APP_WORKFLOWS.md).

Reference-app studies (source reading only, nothing copied):

| Doc | Covers |
|---|---|
| [docs/SNAPTUBE_STUDY.md](docs/SNAPTUBE_STUDY.md) | SnapTube screens, settings, vault, adopt/avoid verdicts |
| [docs/SNAPTUBE_FEATURE_MATRIX.md](docs/SNAPTUBE_FEATURE_MATRIX.md) | SnapTube vs NOVA feature-by-feature |
| [docs/SNAPTUBE_SNIFFER_DECODE.md](docs/SNAPTUBE_SNIFFER_DECODE.md) | Detection stack (JS bridge, page/network sniffer) |
| [docs/SNAPTUBE_ROUND2_DECODE.md](docs/SNAPTUBE_ROUND2_DECODE.md) | Task DB, batch/playlist flow, speed limiter, recycle bin, subtitles/audio tracks, floating player |
| [docs/SNAPTUBE_ROUND2_UI_SPEC.md](docs/SNAPTUBE_ROUND2_UI_SPEC.md) | Screen-by-screen UI spec for those findings (copy, states, build order) |
| [docs/GITHUB_REVERSE_ENGINEERING.md](docs/GITHUB_REVERSE_ENGINEERING.md) | GitHub reference projects studied for engine patterns |
