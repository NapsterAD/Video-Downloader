# Pill text centering + app-wide sans (2026-11-21)

Font: `core/designsystem/Type.kt` already switched to `FontFamily.Roboto` — Google's system
UI family, the closest distributable stand-in for proprietary Google Sans. Only
Normal / SemiBold / Bold weights are used; `NovaSerifDisplay*` now resolves to the same sans
family so the whole app shares one typeface. Do not edit Type.kt/Theme.kt.

Goal: **every pill/chip/badge label is horizontally and vertically centred inside its
container** — add `textAlign = TextAlign.Center` to the Text and `Arrangement.Center` /
`contentAlignment = Alignment.Center` to the parent Row/Box where needed. Preserve
48dp targets, ellipsis, selected/check cues, real data and all behavior.

Ownership:
1. `feature/home/HomeScreen.kt` + `feature/library/LibraryScreen.kt` —
   `HomeMetricPill`, `HomeTrendChip`, `LibraryFilterChip`, quality/saver/status pills.
2. `feature/downloads/DownloadsScreen.kt`, `DownloadDetailsScreen.kt`,
   `feature/download/DownloadOptionsSheet.kt` — `CountTab`, action pills, quality badges,
   format rows, filter chips.
3. `feature/browser/BrowserScreen.kt`, `BrowserSettingsScreen.kt`,
   `feature/settings/NotificationSettingsScreen.kt` — `NeoMetricPill`, tab counter,
   search-engine rows, switch rows, note-card pills.

Guardrails: no gradle, no engine/ViewModel/nav changes, no shared strings.xml, no resets.
New strings only in a new `values/pillcenter_<area>_strings.xml` if truly needed.
Parent builds, installs, and verifies on screen.
