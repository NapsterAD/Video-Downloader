# Vision UI Fix Spec v2 — LATEST screenshots (2026-11-21 wave)

Source: `C:\Users\AD\Desktop\NOVA_UI_Screenshots\final_*.png` (README: "fresh capture wave").
These supersede `docs/VISION_UI_FIX_SPEC.md` (v1, old screenshots). That wave already redesigned
the sheet (poster hero, sizes, batch toolbar), added DoH/Vault/stats and fixed filter counting.
Do not regress the new design. Repo: `C:/Users/AD/Desktop/Android_video_downloader`.

## P0 — real defects seen in latest screens

1. **Dark theme preview tile is NOT dark** (`final_09_settings_top.png`): the "Dark" tile uses
   the same white surface/black bar/gray lines as "Light". In `feature/settings/SettingsScreen.kt`
   (`ThemePreview` / `drawThemePreview`), draw the Dark tile with the dark palette (dark
   background, dark bars, light text lines). Keep System's split preview.
2. **Multi-stream sheet state contradiction** (`final_20_sheet_multistream.png`): first video row
   is highlighted orange with pale fill, but checkbox is unchecked and toolbar says "0 selected";
   CTA says "Download · 422.9 KB". Choose one authoritative state: check the default row and
   show "1 selected", OR drop the highlight and label the row "Recommended". Explain what the
   CTA target is. Work in the sheet component under `feature/download/**`.
3. **Single-format sheet shows no format identity** (`final_15_sheet_light.png`): header says
   "1 format" but no row/label names it. Add a compact format badge/row when formats.size==1
   (e.g. "MP4 · 720p · ~22.6 MB").
4. **Stale source-chip state** (`final_15_sheet_light.png`): Instagram chip appears selected
   while the active sheet item is from vimeo.com. Neutralise unrelated source-chip selection
   when a new candidate/sheet opens (ViewModel method allowed).

## P1 — contrast + spacing (measured in latest screens)

5. Orange small text ("Download video", "Select all", "Invert", section labels) and white on
   orange CTA are ~3:1. Use deep-orange token (#B84A12 / NovaOrangeDeep) for small text and a
   darker orange fill for chips; keep brand orange for 24dp+ icons/fills.
6. Faint gray metadata/labels ("0:19 · 4 formats · www.youtube.com", "STREAM", "VIDEO · 3",
   "0 selected", version pill, settings subtitles) → darken to AA-safe gray.
7. Multi-stream sheet: size labels almost touch circular preview buttons → fixed trailing
   column with right alignment and breathing room.
8. Settings: selected System check badge overlaps preview artwork → inset/move it; last card
   flush with gesture bar → add bottom inset.

## P2 — Library (`final_07_library.png`)

9. "2 videos · 0 audio · 8.8 MB" → "0 audio files"; subtitle "Your videos, available offline"
   conflicts with Audio filter → "Your media, available offline".
10. Storage meter has no fill/percentage — two endpoint dots on empty track. Add meaningful
    fill or drop the track and show used size only.
11. Overflow menus sit slightly low in file cards → centre with the title/metadata block.
    Settings circle shorter than nav pill with cramped inner gap → align centres, consistent gap.
12. `.html` URL titled "localhost:8899/detect.html" labelled MP4 → friendlier title from page
    title/filename, or label by actual extension.

## Verification carryover from old screens (check, fix only if still present)
- Grep all `res/values/*.xml` + `*.kt` for `Â` (mojibake); if found, replace with plain `·`.
- No fixed label may be clipped (e.g. "Trending"); lists need bottom scroll inset so the last
  card is not hidden by the floating bar; detection chip/FAB must not show on a page that
  failed to load (WebView error hook) and must not be occluded by the menu button.

## Hard rules
- UI layer only: `feature/**`, `core/designsystem/**`, `app/src/main/res/**`. ViewModel methods
  for candidate/chip state are allowed. DO NOT touch `engine/**`, Room, gradle, navigation
  signatures or the download pipeline. No new dependencies. Keep 48dp touch targets + dialogs.
- Read this spec ONCE, then start editing within the first 5 tool calls; max 10 reads before the
  first write. Apply P0 → P1 → P2. Do not re-derive the spec.
- Final gate: `:app:assembleDebug` and `:app:testDebugUnitTest` green, then commit.
