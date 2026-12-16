# Screenshot Walkthrough × Dribbble — Visual Audit

Source: `C:\Users\AD\Desktop\NOVA_Screenshots\01..12` (captured 20 Nov 2026, 11:36–11:40 AM),
read visually with the image-capable model. Cross-referenced against the five decoded Dribbble
references (docs/UI_REVAMP_DIRECTION.md) and the code as it existed at capture time.

> **POST-FIX STATUS (20 Nov, final wave):** every LIVE item in this audit has since been fixed
> and verified by the final QA gate — P0 player crash (`794ea06`), duplicate titles + real
> thumbnails + browser history + pill guard (`a0deccc`), link-grab pipeline (`f908b2b`).
> PlaybackService manifest action, thumbnail decoder (real frames in screencaps), single
> titles, in-app routing and the browser history module were all confirmed live on the
> emulator. This document is now a **historical pre-fix audit**; the current state is in
> docs/UIUX_AUDIT_2026-11-20.md. The "LIVE/STALE" marks below are preserved for the record.

**Critical framing:** the screenshots predate the later revamp/batch/vault/sniffer waves (same
day, 2–8 PM). Several issues visible in them are already fixed in the current build; each row
below is therefore marked **STALE (already fixed)** or **LIVE (still in code)**.

## Screen-by-screen findings

| # | Screenshot shows | Verdict | Dribbble reference → opportunity |
|---|---|---|---|
| 01 | Splash: giant orange circle + arrow only; **no** NOVA text, tagline, progress bar or footer | STALE-ish / investigate | System `installSplashScreen()` likely owns the visible first frame; Compose splash (~1.6 s) may be hidden. Verify device capture at 0.3 s vs 1.0 s; if hidden, bridge the system splash duration into the compose reveal |
| 02 | Home: NOVA title, search, 4 shortcut tiles (Instagram **pink**), category chips, **fake example.com feed**, download FABs | STALE | Fake feed removed → widget home (Learning OS bento) with real "Continue downloading" + "Recent grabs" (verified live: screenshot at 7 PM shows real "Big buck bunny · 5.3 MB"). Pink tile replaced by theme-aware containers |
| 03 | Settings: polished cards, theme previews (System selected), toggles; "Concurrent downloads — **3 simultaneous**" | STALE for the count (current code caps at 2, comment "offer only real choices"); the card design itself is sound | Ronas banking: one accent, grouped cards — already matched. Add: Vault row (now below fold) reveal |
| 04 | Background setup: **"Background setup" twice** (top bar + big heading) | **LIVE** | Zest/Banking: a screen states its name ONCE. Keep NovaTopBar title, remove the duplicate NovaScreenTitle heading (or vice versa) |
| 05 | Notifications: **"Notifications" twice**; 4 toggles + honest footer | **LIVE** (same duplicate-title defect) | Same fix as 04; the settings themselves match Zest's "calm, trusted" pattern |
| 06 | Browser new tab: header + 2×2 shortcuts, then **~50% empty white space** | **LIVE** | Learning OS bento: fill the void with purposeful modules — "Recent history" (browser VM already has it) + "Detected on this device" entry. No fake content |
| 07 | Browser with detected video: "Webpage not available / ERR_NAME_NOT_RESOLVED" (test URL dead), **"Video dete…" pill clipped/overlapped by a white hamburger FAB** | Pill/FAB overlap **not in current code** (only pill + download FAB now) — likely from an older layout; keep a max-width/ellipsis guard | SnapTube detail-page lesson: always show the *real* detected URL label; here the address bar shows the URL, good |
| 08 | Options sheet: heading, summary "**MP4 · Video · MP4**" (redundant), FORMAT chips, QUALITY chips, dark CTA | STALE for redundancy (current = container·label·size) | SnapTube tier sheet (Music | Video groups with size) now shipped via the multi-stream selection layout |
| 09/10 | Downloads Active/Completed: failure cards "Failed **Å·** 1080p MP4" mojibake, no hero stats | Mojibake **fixed** (no `Å/Â` in current sources; separator is a proper `%1$s · %2$s` string); hero now shipped | Ronas banking hero card + tabular numbers now present; remaining idea: batch multi-select on queue rows (Student Portal) |
| 11 | Library: real downloads with correct metadata; **flat pastel squares + tiny play triangle** thumbnails | **LIVE** (visual quality) | **Vogueon's biggest lesson: media is the hero.** Replace flat chips with real thumbnails via `MediaMetadataRetriever.getFrameAtTime()` / `ThumbnailUtils.createVideoThumbnail()` (platform APIs, no new deps), with the current tinted square as failure fallback |
| 12 | Player: **Google Play sign-in screen instead of NOVA player** | **LIVE anomaly — investigate** | Either a stale capture or a real intent-routing bug (tapping a library item launched Play). Reproduce on the current build first; if reproducible, fix the row click / media MIME handling |

## Ranked action list (LIVE items)

| P | Fix | Scope | Why |
|---|---|---|---|
| **0** | Reproduce the #12 Google Play launch; if real, fix player routing | small | Highest-risk visible behaviour — a library tap must never leave the app |
| **1** | Remove duplicate screen titles in BackgroundSetup + NotificationSettings | ~8 lines + strings | Immediately removes the "amateur double header" signal from 2 of 12 screens |
| **1** | Real video thumbnails in Library/Home (Vogueon imagery-first) | feature/library + designsystem thumbnail component + one cache util | Biggest visual-quality jump; platform APIs only; keep tint fallback |
| **2** | Fill Browser new-tab empty space with real history/recent detections (Learning OS bento) | BrowserScreen + BrowserViewModel (history flow already exists) | Turns dead white into utility without fake content |
| **2** | Verify splash visibility vs system SplashScreen API; if Compose splash hidden, align the timings | MainActivity/theme/splash | The branded splash + progress bar may never be seen by users |
| **3** | Defensive max-width/ellipsis on the "Video detected" pill | one modifier | Cheap insurance against future overlapping FABs |

## Already aligned with the Dribbble set (no work needed)
- 3-level title system, 20dp margins, filled NovaChip filters, primaryContainer selection pill
- Downloads hero stats (banking), status color language (Zest), tabular numerals (banking/portal)
- Widget home with real data (Learning OS), editorial stat strip in Library (Vogueon)
- Muted editorial light tints + dark palette (Vogueon/Zest), theme previews in Settings (M3)
