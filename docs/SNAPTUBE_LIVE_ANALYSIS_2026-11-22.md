# SnapTube Live Analysis — 2026-11-22

Method: physical Android phone (`RMX3370`, realme, 1080×2400), SnapTube
`com.snaptube.premium` launched fresh, 13 screenshots captured via
`adb exec-out screencap -p` and driven with `adb shell input tap/keyevent`.
Screenshots saved to `C:\Users\AD\Desktop\NOVA_UI_Screenshots\snaptube_live\`.

**Scope note:** observation of a proprietary app for *pattern study only*.
No code, resources, layout XML, assets or copy are to be copied into NOVA —
only reimplemented behaviors/ideas where they fit NOVA's own design language
and where NOVA's own docs do not explicitly reject them.

## Capture inventory

| # | Screen | File |
|---|---|---|
| 1 | Onboarding — "Confirm your language" sheet (English/Hindi/Tamil + Skip/Confirm) | `01_launch.png` |
| 2 | Search/Download tab home — Snaptube wordmark, URL bar, 3-tab bottom nav | `02_after_skip.png` |
| 3 | YouTube tab — content feed cards with one-tap download arrows | `03_youtube_tab.png` |
| 4 | Search focus — "Link you copied" card, recent/hot searches, View sites | `04_search_focus.png` |
| 5 | Search results — source tabs, Shorts carousel, mixed list + native ad | `05_search_results.png` |
| 6 | Video detail/watch page — player + big Download CTA + headphone icon | `07_download_picker2.png` |
| 7 | Download sheet — "Download video as" with Music/Video tiers | `08_resolution_picker.png` |
| 8 | More formats page — full list with descriptive copy + quality badges | `09_more_formats.png` |
| 9 | Downloaded library — list with filter/delete/search + ad injection | `11_play_tab.png` |
| 10 | Settings — General / Download tools / Phone clean sections | `12_settings.png` |

## Design methodology (observed)

- **Single accent (yellow `#FFCC00`-family) + near-black canvas.** One CTA color
  repeated everywhere (Download buttons, selected chips, radio checks, tab
  underlines). No second accent, no gradients in controls.
- **Wordmark as hero** — large bold "Snaptube" centered on the search tab,
  with a faint rotated collage of social-app icons behind it (decorative
  wallpaper, not content).
- **Top source tabs** (Search / YouTube / Music / More) with a 3px active
  underline; **bottom nav has only 3 items** (Download / Play / Settings) —
  opposite of NOVA's 5-slot pill.
- **Every result is one tap from download**: a white down-arrow sits on each
  card, separate from opening the detail page. The detail page repeats the
  same action as a full-width primary button.
- **Sheets are modal, drag-handled, dark**, with a short direct title
  ("Download video as") — not a centered heading.
- **Tiered format lists**: MUSIC and VIDEO sections, each row =
  icon + friendly name + right-aligned size + radio. Descriptive subtitle
  only on the "More formats" page, keeping the default sheet compact.
- **Quality badges inline** ("Low", "Slow") next to a format name; default
  row pre-selected with a yellow check.
- **Ads woven into every list** (search, detail, downloads) with a dismiss X
  and an "AD" badge — explicitly REJECTED by NOVA's study docs.

## Functions & features (observed)

| Feature | Where observed | NOVA status / takeaway |
|---|---|---|
| Paste link / URL in search bar to grab | Home search bar, hint prefilled with a copied t.me link | NOVA has this (link-grab pipeline) — SnapTube's hint literally shows the last copied URL |
| **Clipboard detection card** ("Link you copied") with thumbnail + title + yellow Download button | Search focus screen | NOVA has a clipboard banner; the *card with thumbnail + one-tap Download* is a stronger pattern worth adopting |
| Recent searches (chips + clear-all trash) | Search focus | Missing in NOVA — low-cost, high-value |
| Hot/trending search chips | Search focus | NOVA has "Curated Trending" cards; chip form is an alternative |
| "View sites" circular icons (YouTube/Instagram/Facebook/TikTok/More) | Search focus | NOVA has source shortcuts on Home — same idea |
| Per-source result filters (All/Playlist/Google/Instagram/Facebook) | Search results | NOVA has no cross-site search — gap by design |
| Shorts carousel + vertical results | Search results | NOVA lists streams in a sheet instead |
| Direct one-tap download arrow on each result | Feed + search + detail | NOVA uses a download FAB / preview — different affordance |
| Download sheet with Music/Video tiers + sizes + default best | Sheet | NOVA's sheet is richer (poster, HLS/DASH estimates, preview, batch) — NOVA is *ahead* here |
| "More formats" full list with descriptions + quality badges | More formats page | NOVA's multi-stream sheet shows tiers/sizes; descriptive copy + badges could be borrowed |
| Detached headphone icon = audio-only download | Detail page | NOVA supports audio streams in the sheet — parity |
| Downloaded library with filter/delete/search icons | Play tab | NOVA has richer Library (stats, storage, filters) — NOVA ahead |
| Vault (Settings → Download tools) | Settings | NOVA has Vault — parity |
| Theme switcher | Settings → General → Theme | NOVA has Appearance (System/Light/Dark) — parity |
| Recover deleted files | Settings → Download tools | Gap in NOVA (trash/restore) — candidate feature |
| WhatsApp status saver / Junk clean / Boost / Battery saver | Settings | **Reject** — bloat, against NOVA's docs |
| Native ads injected in lists | Search, detail, downloads | **Reject** — NOVA must stay ad-free |

## What NOVA should adopt (ranked, safe/compatible)

1. **Clipboard "Link you copied" card** — richer than a banner: thumbnail, title,
   one-tap Download. Fits NOVA's existing `LinkGrabBanner` + `grab` pipeline.
2. **Recent searches** with clear-all on the search/new-tab page (strings + a
   small DataStore list).
3. **Quality badges** ("Best"/"Low") inline in the sheet — NOVA already added
   "Best" in the 2026-11-22 audit fix; "Low"/estimate hint can follow.
4. **Descriptive subtitle on "More formats"** — NOVA's sheet can show a short
   role/container hint on expand without clutter.
5. **Visual language note only**: single-accent discipline and compact sheet
   titles validate NOVA's current orange-accent direction; do NOT copy yellow.

## What NOVA should NOT adopt

- Ads in lists (rejected in study docs).
- WhatsApp saver, junk cleaner, booster, battery saver (rejected "cleaner bloat").
- Source-specific search filters (NOVA has no cross-site search engine).
- 3-tab bottom nav (NOVA's 5-slot pill is already established and tested).

## Browser-redesign implications

SnapTube's browser is **not** a WebView browser in the sampled screens — it is a
search/feed + in-app detail page with a single download CTA. NOVA's browser has
a real WebView, tabs, find, desktop mode, ad-block, sniffers — strictly more
capable. The transferable ideas for NOVA's browser redesign are therefore
**UI affordances**, not architecture:
- a prominent, always-visible primary download affordance (SnapTube's big CTA)
  → supports the proposed "contextual download bar" over a floating FAB,
- clipboard card + recent searches on the new-tab page,
- compact, tiered, single-accent sheet patterns.

No code from SnapTube was inspected or copied; all findings are from live UI
screenshots on a physical device.
