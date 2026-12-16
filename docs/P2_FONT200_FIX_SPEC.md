# P2 font-200 re-fix spec (evidence-backed)

Evidence (font_scale = 2.0, on-device captures):
- `C:/Users/AD/Desktop/NOVA_UI_Screenshots/p2_font200/_small/home4.jpg`
- `C:/Users/AD/Desktop/NOVA_UI_Screenshots/p2_font200/_small/downloads.jpg`
- Settings PASS reference: `.../_small/settings.jpg`

Vision findings to fix (keep Settings as the pattern to follow — wrapping, no hidden meaning):

1. **Bottom nav (all screens):** labels collapse into `HomeBro…` / `Dow…` / `Libr…` /
   `Setti…`; words merge and meaning is lost. Make each tab label wrap to 2 lines
   (`maxLines = 2`, `fillMaxWidth`, no word-merging), keep icon 24dp, let the bar grow
   (`heightIn(min = 68.dp, max = 112.dp)`) and keep 48dp touch targets. No ellipsis that
   merges adjacent tabs.
2. **Home:** serif title `Discover …`, eyebrow `NOVA DOWNLOA…`, search placeholder
   `Paste URL or…`, and trending subtitle `Open YouTube to bro…` are ellipsized at 200%.
   Allow the title 2 lines, eyebrow/subtitle 2 lines, and keep the Sniff button inside bounds.
3. **Downloads:** filter chips lose `Active/Completed/Queued` meaning, Turbo caption
   `TURBO ENG…`, storage caption `free of 9.7…`, and ledger names are truncated. Let the
   micro-caption labels wrap to 2 lines inside their cards; keep values/counts on one line.

## Guardrails

- Working tree has all previous crew edits — never stash/reset/revert.
- No gradle, no engine/Room/ViewModel/nav-route changes, no new deps, no shared strings.xml.
- New strings only in a new `values/p2fix_<area>_strings.xml`.
- Parent rebuilds, recaptures at font_scale 2.0, vision re-checks, restores font_scale 1.0.
