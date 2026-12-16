# 7-Screen Design Implementation Spec (from Downloads/android-app.pdf)

> **Superseded palette (2026-12-05):** The warm-cream/orange values below document
> the original Figma export. The shipped app uses Graphite + Lime; see
> [design/DESIGN.md](design/DESIGN.md). The layout, real-data and state guidance
> still applies.

Source: `C:/Users/AD/Downloads/android-app.pdf` — Figma export, 1 page, 7 mobile screens,
warm cream / white / vivid orange (#FC6A28 family) design language. All content must come
from Room / SettingsDataStore / engine state — no fake counters or demo media.

## Global design tokens
- Light canvas: warm off-white `#FFF7F0`; cards white; ink `#17191F`; muted `#6A6F79`.
- Dark canvas: `#1C1815`; cards `#241F1B`; same orange accent.
- Accent: `#FC6A28`, deep orange for small text `#B84A12`, pale peach `#FFF0E8`.
- Rounded cards 20-24dp, soft shadows, 12-16dp gutters, floating bottom nav (existing).
- Use existing NovaTheme tokens; add screen-local warm backgrounds only where needed.

## Screen 1 — Discover & Grab (Home)
- Header: "Discover & Grab" + "7 Day Saver" peach/orange pill.
- Sniff bar: URL/link input + orange "Sniff" action (wire to existing `onGrabLink`).
- Active download card: real top active task (progress, bytes, speed, destination).
- Three metric cards: device storage available (StatFs), peak speed (derived from live speeds
  when available; `—` otherwise), active task count (real).
- Supported Portals: 6 tiles — YouTube, Insta Reels, TikTok, Facebook, X Spaces, 50+ M.
  Tap opens in Browser. "Manage" opens Browser settings.
- CuratedTrending: tabs Cinema / Music / Tech; show honest suggested-portal cards with real
  URLs (bookmarks when present), no invented videos.

## Screen 2 — Browser
- NOVA PREMIUM brand header (logo + text) above URL bar; keep tab pill/menu/controls.
- Media preview panel when a candidate is detected: poster/thumbnail, LIVE 4K style badge,
  quality/size, orange download CTA. Reuse FAB + options sheet state.

## Screen 3 — Library (mostly landed in bd3dca2)
- Search, count chips (All/Videos/Audio & Music), AES-256 vault card + Unlock,
  "Downloaded Media" + Updated + Recent sort, file cards with quality badge + Ready,
  device storage with used/total and percentage. Polish: quality/Ready badges on cards.

## Screen 4 & 6 — Downloads dashboard (two variants of one state)
- Count tabs Active/Completed/Queued (real counts).
- Dark "Turbo Engine" card: concurrency (real setting), aggregate speed (live), ETA when
  derivable, segmented activity strip. No invented "8x" if app runs 2 concurrent tasks.
- "Downloading Now" header + Pause All (wire coordinator).
- Active cards: thumbnail, title, progress %, bytes, speed, ETA, pause/cancel.
- Disk Storage: device used/free + NOVA downloads size, segmented bar with real values.
- Recently Completed: real completed tasks, play/share actions.

## Screen 5 — Media detail / Player
- Dark cinematic hero (existing local thumbnail or tinted fallback), orange download/play CTA,
  metadata, download queue for the current item, share/delete.

## Screen 7 — Active now / offline media
- Row of large image cards with orange play buttons from Library items, storage footer.
  Can live as a section on Home/Downloads rather than a new navigation destination.

## Verification gate
- `:app:assembleDebug` + `:app:testDebugUnitTest` green.
- Re-capture each changed screen at the same state, downscale to ~400px, vision-check layout,
  clipping, contrast and state consistency; cross-check with fresh a11y dumps.
- Commit only after on-screen verification.
