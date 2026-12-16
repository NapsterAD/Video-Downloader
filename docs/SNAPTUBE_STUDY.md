# SnapTube Design Study — live APK walkthrough (v7.68.0)

Reference: `com.snaptube.premium` installed and driven on the Android 15 emulator
(UI-hierarchy dumps + screenshots; see `C:\Users\AD\Desktop\NOVA_UI_Screenshots\snaptube_1..13`).

## What SnapTube's screens actually contain (verified on device)

| Screen | Structure (uiautomator evidence) |
|---|---|
| Onboarding | Language chooser list + "Get started" |
| Home (MainExplore) | Sticky top bar: Search · YouTube · Music · More; horizontal content carousels ("Gaming Hits", "YouTube Music"); **native ad cards inline** ("Lark Player — Install Now") |
| Bottom nav | **3 tabs**: Download · Play · Settings (library+player merged into Play; settings is a tab) |
| Search landing | "Search to download" field + **Hot searches chips** (BTS, Bad Bunny, Blackpink) + **View sites chips** (YouTube, Instagram, Facebook, TikTok) |
| Search results | **Source filter tabs** (All · Playlist · Google · TikTok · Facebook · Instagram); result cards with duration · views + channel; ads mixed in |
| Detail page | Embedded player + big **Download** CTA + Comments section |
| Resolution sheet ("Download video as") | **Music section** (Fast M4A 128K "best for mobile play", Classic MP3 70K/128K/320K) + **Video section** (Fast 144p "Poor video quality", 240p "Low quality for quick play", 360p, 720p…) + **More formats → All** progressive disclosure + bottom Download CTA |
| Settings | Grouped list (Download settings, Notifications, Theme, Download tools, Recover deleted, **Vault**, WhatsApp saver) + a large "phone clean" monetization cluster |
| Permissions | In-app explainer banners + **All-Files-Access** demand (system settings trip) |
| Palette (aapt2) | brand `#FFCD22` yellow; bg `#FFF`/night `#171717`; bottom bar `#34474E` slate; ink `#212121`/`#2F2F2F` |

## Adopt → Adapt → Avoid (senior verdict)

### ADOPT (concrete, mapped to NOVA)
1. **Tiered download sheet** (the single best idea): group by **Music | Video**, one row per
   format = tier label + resolution/bitrate + honest descriptor + size
   ("Fast (240p) · Low quality for quick play · 5.8 MB"), plus a **"More formats"** second
   sheet. NOVA already has real detected `MediaFormat`s with labels + sizes — the upgrade is
   reorganizing `DownloadOptionsSheet` from chips → grouped descriptive rows.
   Files: `feature/download/DownloadOptionsSheet.kt`, `MediaUrlClassifier` labels.
2. **In-app permission explainer copy**: explain *why* before asking (SnapTube: "Allow storage
   access to show downloaded files"). NOVA's POST_NOTIFICATIONS request should get a one-line
   explainer card in the same voice. Files: `NovaNavHost` request flow, `strings.xml`.
3. **Search landing chips**: NOVA's Home search can land on a sheet with site chips (already
   exist as shortcuts) — zero new backend, pure navigation. Files: `HomeScreen` search action.
4. **Empty-state CTA**: "Search to download" on the empty Downloads tab — NOVA's empty state
   should carry the same one-tap action (search/browse). Files: `DownloadsScreen` empty state.

### ADAPT (with NOVA's honesty)
5. **Detail-page flow** (watch → download): SnapTube's embedded player before download maps
   to NOVA's backlog "play-before-download" via `PageContextHeaders` — preview a detected
   stream in the player, then open the sheet. Already documented in INSPIRATION.md.
6. **3-tab bar** vs NOVA's 4 tabs: SnapTube merges library+player as "Play" and puts Settings
   in the bar. NOVA is browser-first (4 tabs justified); but NOVA's recent circular settings
   pill already covers settings ergonomics — no change needed.
7. **Source filter tabs** in results: applies the day NOVA has multi-site search (currently
   detection is page-scoped); the *labeling* pattern (site origin per format) can already
   show in the sheet's stream list.

### AVOID (deliberately not NOVA)
8. **All-Files-Access** storage demand — NOVA stays app-scoped (Movies dir).
9. **Native ads in feed/results** — NOVA is ad-free by design; SnapTube's ad *cards* are
   indistinguishable from content — the exact anti-pattern NOVA's "honest UI" rule forbids.
10. **Cleaner/boost/battery bloat** (7 settings rows) — monetization scope creep; NOVA's
    settings stay honest. The **Vault** row, though, is the same vault idea already in
    NOVA's backlog (INSPIRATION.md).
11. **Candy demo content**: SnapTube's carousels are editorially curated; NOVA's equivalent
    is its real widget home (recent grabs + active transfers) — keep it real.

## Palette note
SnapTube `#FFCD22` yellow-on-neutral with a dark slate toolbar is the same
warm-accent-on-neutral architecture as NOVA's `#FC6A28` orange-on-white — validates NOVA's
token structure; no palette change warranted.

## Abyss-level decode (jadx 1.5.7, 25,825 classes, 16,015 decompiled)

Decompiled `com.snaptube.premium` (engine + settings + vault) — approach-level study only,
no code reuse; every mechanism below is re-designed NOVA-native.

### Settings (reference for NOVA's settings screens)
Live walk + decompiled fragments (`settings/`): **Download** — folder picker
(`change_download_path`), max concurrent tasks (`setting_max_download_task`), mobile-data
gating, **speed limit** (`setting_speed_limit`); **Playback** — Wi-Fi autoplay, windowed
play (`setting_enable_window_play`), music-locker experiments; **Notifications**, **Theme
(day/night)**, **Language picker** (dozens of locales). Plus the monetization cluster
(`HomeSettingsCleanViewModel`: junk/large-file/photo/trash/WA-info subscribers with
exposure-event telemetry) — ⛔ NOVA refuses the cluster and the telemetry; the clean rows
are ad-real-estate, not utility.

NOVA mapping: concurrency + Wi-Fi gating + theme + notifications already shipped;
folder picker = P2; speed limit = P3; Wi-Fi autoplay = P3 idea; language = P3 (infra ready).

### Vault (Safe Box) — decoded mechanics
`vault/password/VaultPasswordHelper` + `locker/`:
1. Gate: password in **plaintext preferences** (`key_is_safe_box_pw`, MMKV wrapper) — weak.
2. Move: `renameTo` into an app-scoped secret dir; on failure fallback **copy**.
3. Hide: `.nomedia` marker + **random 10-char name** + **extension mangling**
   (`.video`/`.audio`/`.image`) so scanners can't classify; `LockFileDB` (Room) maps
   origin ↔ locked path; secret dir candidates include `getFilesDir()` +
   `getExternalFilesDir()`.

### NOVA Vault design (deliberately stronger)
- **Gate: device credential** via KeyguardManager.createConfirmDeviceCredentialIntent
  (`androidx.biometric` for capability checks; BiometricPrompt needs a FragmentActivity
  which NOVA's single-activity shell is not) — **no stored secret at all** (SnapTube's
  plaintext password is the exact weakness to avoid).
- **Move: `context.filesDir/vault`** — app-internal storage is invisible to every gallery
  and file scanner; original filenames **kept** (no random-name or extension mangling
  needed — the app dir is the boundary, not obfuscation), `.nomedia` added as a
  belt-and-suspenders marker.
- **Record: Room** `downloads.vaulted` flag (**migration v3→v4** — v2→v3 was already
  taken by `audio_url`) — the library already derives from this table; vaulted items
  leave the Library and appear only in the Vault screen after the credential gate.
  Restore moves the file back and clears the flag; delete removes both.
- **Entry points:** Library row menu → "Move to vault"; Settings → Vault row (opens the
  vault). Share/extract-audio are unavailable for vaulted rows.
