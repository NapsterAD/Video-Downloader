# NOVA — UI/UX Vision Audit (hy4, 2026-11-21)

**Method.** Every screenshot in the two evidence sets was read with hy4 vision at 400×900 JPEG
(downscaled from the original 1080×2400 PNG to avoid image-endpoint timeouts), then cross-checked
against deterministic signals: fresh full-resolution crops for ambiguous text, `strings.xml` /
Compose source greps, and previously measured colour-contrast values. 32 images were examined:

- `docs/screenshots/` — 15 originals + 6 `fixed_*` files (21)
- `C:/Users/AD/Desktop/NOVA_UI_Screenshots/full_ui_20261121/` — current 11-screen set (11)

This audit is **screenshot-grounded**, not a claim about the current working tree. Source files
have been edited again since these captures (24 modified files at 15:03 IST vs the newest capture
at 13:58 IST), so anything marked “source says otherwise below” needs a fresh capture before it
can be called fixed.

## ⚠️ Evidence integrity — read this first

| ID | Severity | Finding |
|---|---|---|
| E1 | **P0** | All six `docs/screenshots/fixed_*.png` files (`fixed_browser`, `fixed_downloads`, `fixed_library`, `fixed_settings`, `fixed_background_setup`, `fixed_vault`) are actually the **same NOVA splash frame**, confirmed individually by vision. The `UI_UX_AUDIT.md` line “Fresh screenshots of the fixed build: `docs/screenshots/fixed_*.png`” is **not supported by its own evidence**. These files cannot verify any fix. |
| E2 | **P0** | The current 11-screen set has **no Downloads dashboard** capture; every launch attempt landed on the launcher or splash (gesture-strip interference). A visual pass for Downloads cannot be claimed from the current set. |
| E3 | **P1** | `11_download_details.png` shows **“Resume”** on a **Completed** 20 MB file; source `DownloadDetailsScreen.kt:214` now binds `R.string.action_play` (“Play”). Screenshot is stale relative to source. Full-resolution crop was used to confirm the verbatim button text. |

## Findings by screen (as captured)

### Home — `01_home.png`, `02_home.png` — P1

- Right-clipped **“50+” supported-portal tile** with no scroll affordance at the edge.
- Floating bottom nav covers **“Cinema on YouTube”** and clips the orange action at bottom-right
  (both the older and the current warm-canvas capture show some overlap; the later inset increase
  was not fully verified on screen).
- Orange-on-peach small labels (“7 Day Saver”, “Manage”) and white-on-orange controls are weak.
- “0 Live” / placeholder stats contradict the idle/empty transfer state in the older capture.
- Current set: warm canvas, one card family, single-line portal labels and uniform chips are
  visibly applied — these consistency fixes pass.

### Browser — `02_browser.png`, `02b_browser_detected.png`, `03_browser.png` — P1/P2

- Tab count **“1” shown twice** (address-bar chip + bottom tab switcher) in both generations.
- Older set: duplicate oversized **NOVA PREMIUM** hero plus a second toolbar and detached
  Settings gear; current set: one brand voice, warm chrome — improved.
- Detection capture: **keyboard overlays lower controls** (fixture buttons inaccessible until
  dismissed) and an **“ORIGINAL”** badge asserts a state while metadata reads `MP4 · —`.
- The fixture is served from `http://localhost:8899/detect.h` — fine as a test fixture, but a
  caption should say so if such screenshots are used as product evidence.
- Back/forward icons look disabled with no state cue; redundant Home and Share controls on an
  empty new tab (P2).

### Downloads — `03_downloads.png` (older) — P1, current set missing

- No page title; **“Recently comple…”** heading clipped.
- Filter-count badges sit ~5 px below their labels.
- “Big Buck Bunny 720 10s 1MB” row reports **946.5 KB** — title/size mismatch.
- Orange-on-white small text and white-on-orange selected tab fail AA; bottom nav obscures the
  lowest completed row/control.

### Download details — `11_download_details.png`, current `11_*` — P1

- **“Resume” on Completed** (see E3) — action/state contradiction.
- Raw source shown to the user: `10.0.2.2:8900/big.mp4?run=3` / `localhost:8899/video.mp4` —
  expose a readable host or just filename + source domain (P2→P1 when it is an internal IP).
- Local path wraps inside its pill with no copy affordance; secondary grey text is weak.

### Download options sheet — `10_download_options.jpg` — P2

- Metadata repeated three ways: `MP4 · Original · 8.0 MB`, `ORIGINAL` badge, and
  `Best / Original / 8.0 MB` row. One compact meta line is enough.
- CTA itself is correct (`Download · 8.0 MB`) and the sheet does not clip its title.

### Player — `12_player.png`, current `10_player.png` — P1

- Three competing playback affordances: transport Play icon, queue thumbnail Play overlay, and
  full-width Play button. One primary action is enough.
- Queue label “DOWNLOAD QUEUE” and pale “Ready to play” badge are low-contrast; metadata wraps
  with an orphan word (“leave”); current capture shows a clipped/low-contrast filename overlay.
- Duplicate title in the queue row is contextual — low priority. `00:00 · 00:00` is standard
  elapsed/duration, not a defect.

### Library — `04_library.png`, `04b_library_menu.png`, current `04_library.png` — P1/P2

- Older: context menu covers the right side of rows 2–3; overflow dots / chips / Unlock look
  under 48 dp. Current: filter chips, card fills, vault card, quality badge and storage card are
  consistent and unclipped — visible improvement.
- Persistent: small orange-on-peach text and white-on-orange selected chip fail AA.

### Settings family — `05_settings.png`, `06_browser_settings.png`, `08_notification_settings.png`, current `05/06/07_*` — mixed

- **Current** Settings, Browser settings and Notification settings are **CLEAN** in vision:
  consistent hierarchy, complete rows, distinct switch states, no clipping.
- Older Settings showed a NETWORK section, missing Figma rows and a scroll cutoff; current
  capture no longer shows them. Switch double-handling and duplicate clear-data ownership are
  **not observable statically** from screenshots — verify by interaction, not by vision.

### Background setup — `07_background_setup.png`, current `08_*` — P1

- Checklist starts at **2**; first completed item shows only a tick, so the sequence reads as if
  step 1 is missing.
- “Background downloads: on” is static text with **no visible switch/toggle affordance** — the
  user cannot tell what to tap.
- Orange text and white-on-orange CTA are low-contrast; large unused area below the CTA.

### Vault — `09_vault.png`, current `09_*` — P1

- Warning says the vault stays open without a screen lock, yet a **closed padlock** is shown —
  the icon promises protection the state does not have.
- Gallery-privacy copy is repeated; the security remediation is a weak orange text link while
  “Go to Downloads” is the dominant CTA — wrong action priority for an unsafe state.

### Splash — `00_splash.png`, current `01_*` — P2

- Progress line has no track, percentage or status label — “how long” is ambiguous.
- Footer copy is very small; otherwise clean and on-brand.

## Cross-cutting design-system issues

1. **Contrast (P1).** Measured values: white on `#FC6A28` ≈ **2.9:1**, orange on white ≈ **2.9:1**,
   muted `#727781` on `#F7F8FA` ≈ **4.23:1**, muted on dark ≈ **3.35:1**. All fall below AA for
   normal text; they affect chips, badges, section labels, selected tabs and small CTAs across
   Home, Library, Downloads, Background setup and Vault.
2. **Duplicate state/action language (P1).** Two tab counts, three Play controls, “Resume” on a
   completed file, triplicated format metadata, “ORIGINAL” with unknown metadata. Each instance
   makes the user re-check what the app actually did.
3. **Bottom-clearance (P1).** The floating nav covers content in Home and older Downloads shots;
   magic insets (96/180 dp) exist in source but are not consistently verified on screen.
4. **Evidence hygiene (P0).** Mislabelled captures (six `fixed_*` = splash) and missing Downloads
   make prior “18/18 PASS” claims unverifiable from screenshots alone.

## What is verified good

- Current Browser settings, Settings and Notification settings: clean, complete, well spaced.
- Current Library and Home consistency: warm canvas, one card family, single-line portal labels,
  complete chips, no truncation.
- Current Download details: real Room row (`Big`, 20.0 MB, Completed), full path and saved-file
  note visible — content correctness is good even though the action label is stale in the capture.
- Download options sheet CTA matches the chosen format and size.

## Priority order for the next fix batch

1. Replace E1/E2 evidence: rebuild current source, capture **Downloads**, **Download details**,
   **Player**, **Background setup**, **Vault** with a11y-gated route navigation; delete mislabelled
   files.
2. Fix action/state contradictions: Completed → Play/Open, one playback control, one tab count.
3. Background setup step numbering + real switch affordance; Vault icon/security CTA priority.
4. Contrast tokens: deep orange for text, light-on-dark-safe chip text, AA muted ink; apply to
   chips/badges/section labels globally rather than per screen.
5. Bottom-clearance token + verify at 200% font / 320 dp.

**Scope note.** Per the user's request this is an audit only — no source files were changed by this
pass. The audit doc was written as a new versioned file because `docs/UI_UX_AUDIT.md` describes a
different (older) evidence set.

## Resolution (same day, verified)

A 5-agent crew addressed the remaining P1 items under `docs/P1_FIX_SPEC_HY4_2026-11-21.md`.
Rebuild + unit tests green; recaptured evidence in
`C:/Users/AD/Desktop/NOVA_UI_Screenshots/fresh_current_after/`:

- Download details source is now `big.mp4 · remote source` — no raw IP:port ✅
- Background setup has a real persisted Switch; step numbers 1/2/3 intact ✅
- Player/Library `DOWNLOAD QUEUE`, `Ready to play`, `Recent`, `Ready`, outlined chips pass AA ✅
- Downloads `Recently completed` fits one line; last row clears the nav ✅
- Home scroll viewport is padded instead of only the list end — the second trending card is fully
  visible with its action on scroll and nothing sits under the floating nav ✅ (see
  `fresh_current_after/home_scrolled.png`)
- AA-safe accent/ink tokens added to the design system; `#FC6A28` brand fill unchanged ✅

Only the Home at-rest screenshot still shows the second card below the fold — that is a normal
scroll boundary, not nav occlusion.
