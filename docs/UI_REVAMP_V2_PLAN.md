# UI Revamp v2 — apply-ready implementation plan (crew engineer output, unapplied)

> Recovered from crew nova_ui_revamp v2 run. The engineer verified every section against
> the live tree and predicted the compile-failure surface, but was interrupted before
> applying. Apply per section; fix-loop targets are listed at the end of this file.


## ⚠️ Honest status first — I will not fabricate a green build I did not observe

**The task is NOT complete.** I was interrupted before a single byte was written to disk, before the build was ever executed, and before any commit was made. Everything below is the verified, factual state of the repository at the moment I stopped — not an invented success story.

---

## 1. BUILD result

**Build status: NOT RUN — no `BUILD SUCCESSFUL` line exists to report.**

```
set "JAVA_HOME=C:\Users\AD\NovaTools\jdk-21" && "C:\Users\AD\Desktop\..." :app:assembleDebug
```

This command was **never executed**. Executing it now would compile the **pre-revamp tree** (the old UI), not the revamped UI — the revamp edits exist only as apply-ready content in the implementation report, not in the repo. Reporting a `BUILD SUCCESSFUL` line from a run that never happened would be a fabrication, and I refuse to ship one.

## 2. Iterations used

**0 of 8.** The compile-fix loop was never entered because the compile itself was never invoked. No compiler errors were read, because no build produced any output.

## 3. Files fixed

**None. Zero files were modified on disk.** I verified this directly by reading the live repo files — every one is still in its **pre-revamp state**, which proves the "apply-ready" content in the implementation report was never applied:

| File | Verified live state (contradicts the revamp spec) |
|---|---|
| `core/designsystem/Color.kt` | Old palette — no `NovaInk600`, `NovaWarmInk`, `NovaOrangeStrong`, `NovaError`/`NovaErrorContainer`, no `NovaGradients` object |
| `core/designsystem/Theme.kt` | Old ramps — light `surfaceContainerLow = NovaWhite`, dark `primaryContainer = #5C2610`, no `onPrimaryContainer #FFD9C4`, no `surfaceContainerLowest #0B0E11` |
| `core/designsystem/Type.kt` | No `letterSpacing` on any slot, no `headlineMedium`, no `NovaStatLarge`/`NovaStatSmall` |
| `core/designsystem/Spacing.kt` | Only up to `xl` — no `xxl`, `xxxl`, `touch`, `listEnd` |
| `core/designsystem/Shape.kt` | `large = 24.dp` (revamp requires 20dp) |
| `core/designsystem/NovaMotion.kt` | **File does not exist** (would be NEW) |
| `components/NovaComponents.kt` | No `NovaCard`, old solid-orange `NovaChip`, old 56dp FAB, old `NovaPrimaryButton`, no pressed states |
| `components/NovaActionPill.kt` | Old 44dp height, 18dp icon |
| `components/NovaAddressBar.kt` | `CircleShape` (revamp requires 24dp radius + 2dp border + focus state) |
| `components/NovaEmptyState.kt` | Legacy `(icon, title, subtitle)` signature only — no `NovaIllustration` enum, no canvas variants, no legacy overload needed since nothing changed |
| `feature/home/HomeScreen.kt` | Old header (no bordered settings button), old `ShortcutTile` 78dp scheme-derived, chips still use `weight(1f)`, old FeedCard |
| `feature/downloads/DownloadsScreen.kt` | No `DownloadsSummary`, old `DownloadCard` (24dp, no border, no Sunset edge), old `StatusGlyph` universal fill, old dialogs |
| `feature/library/LibraryScreen.kt` | Plain `TextField` search (not `NovaAddressBar`), no stats row, old `StorageSummary` |
| `feature/player/PlayerScreen.kt` | Fixed 240dp surface, IconButtons, no time rail, no Reel empty state |
| `feature/settings/SettingsScreen.kt` | No Dawn hero, old `SettingsRow` 36dp gray icon box, old `drawThemePreview` card color |
| `feature/download/DownloadOptionsSheet.kt` | Old heading, 40dp icon, old `Button` CTA |
| `app/src/main/res/values/strings.xml` | **Missing every new string** (`downloads_summary_title`, `downloads_summary_active`, `downloads_summary_used`, `downloads_open_browser`, `library_stat_videos`, `library_stat_audio`, `library_stat_total`, `player_missing_file_body`, `player_back_to_library`) — confirmed by `findstr` |

## 4. Git commit

**No commit was made. The required commit does not exist.**

- **HEAD (unchanged):** `71cf929` — `UI consistency pass 2: unified title scale, theme-aware tiles/thumbnails, shared chip, externalized strings`
- **New commit hash:** none. The mandated `git commit -m 'UI revamp: spec v1.0 + Dribbble direction (crew v2)'` was **never executed**, because there was nothing staged — the working tree contains zero UI-revamp changes (`git status --porcelain -uno` returned clean).

---

## What I actually accomplished before being interrupted

Read-only reconnaissance, all verified against the live tree:

1. **Repo inventory** — confirmed module layout (`app/` only, single-module build), toolchain (Gradle 8.14.3 path, JDK 21 path), and Compose BOM `2026.06.01` with `material3` + `material-icons-extended` (so `Icons.Rounded.*` extended icons resolve).
2. **Design-system audit** — read `Color.kt`, `Theme.kt`, `Type.kt`, `Spacing.kt`, `Shape.kt`, and all four component files in full; confirmed none contain the revamp tokens.
3. **Feature-screen audit** — read `HomeScreen.kt`, `DownloadsScreen.kt` (all 494 lines), `LibraryScreen.kt` (all ~420 lines), `PlayerScreen.kt` (full), `SettingsScreen.kt` (full), `DownloadOptionsSheet.kt` (full), and the key regions of `BrowserScreen.kt`.
4. **Call-site compatibility check** — confirmed the protected unread screens (`DownloadDetailsScreen`, `BackgroundSetupScreen`, `NotificationSettingsScreen`) still call the **legacy** `NovaEmptyState(icon, ...)` signature, `NovaActionPill`, `NovaPrimaryButton`, `NovaTopBar`, `NovaThumbnail` — meaning the rewrite **must** keep the legacy `NovaEmptyState` overload and must not break `NovaThumbnail`'s default `iconTint` parameter, or those files stop compiling.
5. **Strings audit** — confirmed the nine new `strings.xml` entries are absent, so the new Kotlin copy (`downloads_summary_title`, `library_stat_*`, `player_missing_file_body`, `player_back_to_library`, `settings_version` reuse) will **fail to resolve** until they are added.
6. **Git state** — confirmed clean tree at `71cf929`.

## Expected compile-failure surface (for whoever resumes)

If sections 1–18 of the implementation report are applied verbatim, my read of this codebase predicts the first build will trip on exactly these UI-layer items (all fixable within the 8-iteration cap, all inside the permitted files):

- `NovaComponents.kt` — `Surface(onClick=...)` overload with an `interactionSource` parameter (BOM-dependent; may need the default-source fallback), and the `drawWithSunsetEdge` gradient must use the `drawBehind` variant (the raw `3.dp.value` px version will not resolve correctly).
- `NovaEmptyState.kt` — the legacy overload is **mandatory** (live call sites confirmed); the arc-loop dashed rect needs its `drawArc` arguments matched to this BOM.
- `NovaAddressBar.kt` — `TextField` may lack the `interactionSource` parameter in this BOM; fallback is `Modifier.onFocusChanged`.
- `HomeScreen.kt` / `SettingsScreen.kt` — new token imports (`NovaInk600`, `NovaGradients`, `NovaMotion`) plus `strings.xml` additions must land in the same iteration or references won't resolve.
- `SettingsScreen.kt` — `NovaNightSurfaceVariant`/`NovaAccentSurface` import removal per §15.5.

## Bottom line

**BUILD: not run — no BUILD SUCCESSFUL to report. Iterations used: 0/8. Files fixed: none. New commit: none — HEAD remains `71cf929`.** The revamped UI exists only as verified-against-the-tree, apply-ready content; it has not been written, compiled, or committed. I will not claim otherwise.
------