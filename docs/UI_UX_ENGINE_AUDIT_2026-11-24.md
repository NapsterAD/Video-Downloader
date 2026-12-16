# UI/UX + Engine Deep Audit — 2026-11-24 (Round 3)

**Scope:** full (UI/UX + engine) · **Build:** G1 assembleDebug ✅ · G2 full unit suite ✅ (56 test files)
**Method:** mechanical gate script + static sweep + invariant verification. Device walk at 100%/200%/
light/dark **not performed** in this round — findings that depend on rendered output are marked
`[visual-verify]`.

---

## Summary

- **P0: none.** No core task is broken and no data-loss path was found.
- **P1: 2** (token drift carried over; Wi-Fi-only placement ambiguity).
- **P2: 5** (font overrides, borderline indicator contrast, idle-card height, empty-state coverage).
- **Engine: clean.** Every invariant in `engine-contract.md` verified against code + tests, with
  evidence below.

---

## P0

None.

---

## P1

### P1-1 — Screen-local palettes violate G4 (carried from the 1.1.0 gate run, still open)

`feature/browser/BrowserScreen.kt` defines a private `Neo*` palette that duplicates eight design
tokens, plus two inline colours, instead of using `core/designsystem/Color.kt`:

| Location | Drift |
|---|---|
| `BrowserScreen.kt:1257–1289` | `NeoBoneCanvas`, `NeoClay`, `NeoPapaya`, `NeoPapayaFill`, `NeoAccentDeep`, `NeoObsidian`, `NeoInkSecondary`, `NeoInkTertiary`, `NeoGhostBorderLight`, `NeoHairlineLight` — duplicates of `NovaBoneCanvas`, `NovaClayWell`, `NovaPapaya`, `NovaPapayaFill`, `NovaAccentText`, `NovaObsidian`, `NovaTextSecondary`, `NovaTextTertiary`, `NovaGhostBorder` |
| `BrowserScreen.kt:994` | inline `Color(0xFFD4D7DA)` (inactive FAB) |
| `BrowserScreen.kt:1328,1333,1404` | inline dark-theme border alphas |
| `DownloadsScreen.kt:113` | `NeoPeach #FFB59A` |
| `SettingsScreen.kt:619` | inline `card = Color(0xFF141414)` (AMOLED preview palette) |

Three hexes have **no token counterpart** and should be promoted, not deleted:
`NeoClayDark #2E2823`, `NeoAccentDeepDark #FFB59E`, `NeoPapayaInk #FFFFFF`.

**Fix:** (1) add the three missing dark variants to `Color.kt` as semantic tokens and map them in
both schemes; (2) replace duplicates with existing tokens; (3) re-run `scripts/check-gates.sh` — G4
must go green. Low risk, mechanical.

### P1-2 — Wi-Fi-only control placement vs. the 2026-11-24 instruction `[visual-verify + confirm]`

User (2026-11-24, Codex history): "background download … remove karo" ✅ done; **"downloads mein
wifi only ko shift karo"** — currently `settings_wifi_only` lives in `SettingsScreen.kt:255`
(`DownloadsSettingsScreen`, i.e. Settings → Downloads sub-page). The Downloads **tab**
(`feature/downloads/DownloadsScreen.kt`) has no Wi-Fi toggle, and the main Settings screen shows
Wi-Fi state only as summary text (`SettingsScreen.kt:365`), not a duplicate control.

If "downloads mein" meant the Downloads destination tab, this is an open item; if it meant the
Downloads settings page, it is done. **Ask the user, then move or close.** One setting, one home —
either way the current state has no duplicate control, which was the original complaint.

---

## P2

### P2-1 — Font-size overrides outside `NovaTypography`

| Location | Override |
|---|---|
| `LibraryScreen.kt:341,363` | 17.sp serif titles |
| `LibraryScreen.kt:611` | 15.sp |
| `BrowserScreen.kt:1343,1352,1361` | 28 / 20 / 10.sp FAB badge |
| `AnimatedSplashScreen.kt:115,147` | 14 / 11.sp |

Display styles and the FAB badge are legitimate deviations, but they bypass the scale-safe
`NovaTypography` roles. Prefer adding roles (e.g. `NovaTypography.titleMedium`, a badge style) so
200% behaviour stays uniform. `[visual-verify]` at 200%.

### P2-2 — Papaya as indicator fill is borderline 3:1 `[visual-verify]`

`novaPapaya()` = `#FF5A1F`, used as `CircularProgressIndicator` / icon fill in
`DownloadDetailsScreen.kt:139,296`, `LibraryScreen.kt:524,866`, `PlayerScreen.kt:550`,
`SettingsScreen.kt:894`. Contrast vs bone canvas ≈ **3.0:1** — passes WCAG non-text AA on white,
dips slightly below on `NovaAccentSurface` wash. Not a failure today; if any of these sit on the
wash, switch to `novaPapayaFill()` (`#C2410C`). No text is affected (`novaAccentText()` is used for
accent text).

### P2-3 — Home idle card height (carried from Round 2 §10, still open)

`feature/home/HomeScreen.kt` idle hero still consumes ~240px with nothing active. Round 2 flagged it;
it remains the largest dead surface in the app. Consider collapsing idle to a one-line grab state.

### P2-4 — Empty-state component used only in Library

`NovaEmptyState` appears in `LibraryScreen.kt` only. Downloads relies on the idle hero, Browser on
inline cards, Home on the hero. Acceptable per-screen, but the shared component is underused — new
screens should prefer it before inventing a fourth empty idiom.

### P2-5 — Gate-script build-file warning

`scripts/check-gates.sh` reports modified `app/build.gradle.kts` (pre-existing in the working tree).
G3 requires explicit user approval — verify the change is approved before committing.

---

## Engine verification — all invariants pass

| Invariant | Evidence |
|---|---|
| Unique destination per task | `DownloadCoordinator.kt:210` — `while (exists || taken)` rename loop; `MseRecordingManager.kt:134` same for recordings |
| Short-file 200-reset | `HttpDownloadWorker.kt:179` "A fresh 200 restarts the object: reset" + `:163–170` 206 `Content-Range` total |
| HLS BYTERANGE exact length | `HlsDownloadWorker.kt:205` exact-length verification; parser `HlsPlaylistParser.kt:93–151` window + implicit offset logic |
| Junk guard at the boundary | `MediaResponseGuard.isJunkContentType` called from `HttpDownloadWorker:586`, `HlsDownloadWorker:330`, `DashDownloadWorker:286`, `CandidateProber:174,274,286` — HTML/JSON/JS rejected, unknown allowed by design |
| No silent video-only degrade | `MergedDownloadWorker.kt:44–47` — throws when `audioUrl` missing/unsafe |
| Retry ladder single source | `RetryBackoff.kt` — 1s/3s/8s shared by engine + UI countdown; deadline survives restart (`DownloadCoordinator:401–413`) |
| Honest concurrency | `SettingsDataStore.kt:98,126` `coerceIn(1,2)`; `DownloadCoordinator.kt:67` `MAX_CONCURRENT = 2` |
| Path escape blocked | `MergedDownloadWorker.kt:38` canonical-parent check; same in sibling workers |
| Vault boundary | `DownloadDao.kt:23` library query filters `vaulted = 0`; `LibraryViewModel.kt:105,114` filters again defensively; vault action re-checks `COMPLETED && !vaulted` (`:188`) |
| Header hygiene | Only `User-Agent` + page-context `Referer`/cookies replayed (`HttpDownloadWorker:559–561`); no `Authorization` leakage found |
| Preflight honesty | `NovaSharedViewModel.kt:322–329` — uninspectable manifest → `MALFORMED` "could not be inspected", never silently offered |
| Motion | G16 green: `LocalReduceMotion` provided by `NovaTheme`, 8 consumer files, zero screen-local `Settings.Global` reads |
| PiP / background-download | G14 green: no API usage, no strings |

**Test coverage:** `HttpDownloadWorkerTest`, `HlsDownloadWorkerTest` (BYTERANGE + reset),
`HlsPlaylistParserTest`, `NovaMediaBridgeTest`, `DownloadDaoTest`, `DashDownloadWorkerTest`,
`CandidateProberTest`, `BrowserPlaybackSelectionTest`, `NovaReduceMotionTest` (7 new this round).
All synthetic/domain-agnostic — no real-site fixtures.

---

## Gate tally

| Gate | Result |
|---|---|
| G1 build | ✅ |
| G2 tests | ✅ (full suite) |
| G3 deps | ⚠️ pre-existing `build.gradle.kts` diff — confirm approval |
| G4 tokens | ❌ P1-1 |
| G5 heights | ✅ (only decorative 1–10dp fixed heights remain) |
| G6/G7/G8/G9 | ⚠️ static-pass; `[visual-verify]` on device pending |
| G10 clearance | ✅ 8 screens use `bottomBarClearance`, no magic padding |
| G11 nav highlight | ⚠️ 16 routes mapped; tab walk needs device |
| G12 routes | ✅ share/notification/browser hand-offs wired |
| G13 honesty | ✅ preflight + junk guard copy verified |
| G14 removed features | ✅ |
| G15 strings | ✅ no hardcoded `text = "…"` in `feature/` |
| G16 motion | ✅ (fixed this round) |

---

## Recommended next actions (ordered)

1. **P1-1 fix** — token migration in `Color.kt` + 3 files; re-run gates to green. (I can do this now.)
2. **P1-2 confirm** — one question to the user about where Wi-Fi-only should live.
3. Device walk — install on emulator, verify G6/G7/G8/G9/G11 at 100% / 200%, light / dark, then
   attach screenshots as this round's visual evidence.
