# SnapTube vs NOVA — Feature Matrix (live-verified, 20 Nov 2026)

Everything in the SnapTube column was observed on-device (v7.68.0 emulator walkthrough,
see docs/SNAPTUBE_STUDY.md) or exposed by its settings/permission surfaces. The NOVA column
reflects the shipped codebase at commit `27cd52f` (108/108 tests).

> **Round-2 decode:** the task database, batch/playlist flow, speed limiter, recycle bin,
> subtitle/audio-track choice and floating-window player were decompiled later —
> see [SNAPTUBE_ROUND2_DECODE.md](SNAPTUBE_ROUND2_DECODE.md) for those findings and its
> revised priority list. It supersedes the shortlist at the bottom of this file.

Legend: ✅ shipped · 🟡 partial · ❌ missing · ⛔ deliberately excluded (policy)

## 1 · Search & Discovery

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| Multi-site in-app search (Google/TikTok/FB/IG/YT tabs) | ✅ verified: source filter tabs | ❌ — browser-first by design (search lands in the in-app browser) | **Gap by design**; NOVA's answer is the full browser + detection. An integrated search sheet could wrap site-search URLs without a backend — P2 candidate |
| Trending / hot searches | ✅ chips ("BTS, Bad Bunny…") | ❌ | P2 (needs editorial source; risks fake-content trap NOVA just removed) |
| Playlists | ✅ "Playlist" result filter (batch grab) | ❌ | **Real gap** — P1: batch-enqueue every video URL found on a playlist page (NOVA's detector already surfaces all `<video>`s; coordinator dedups) |
| Site shortcuts | ✅ chips | ✅ Home + browser new-tab tiles | Parity |
| Search landing with site chips | ✅ | 🟡 (browser address bar + Home search) | Adopt as P2 UX polish |
| In-page comments (YouTube) | ✅ detail page | ❌ | ⛔ Out of scope for a downloader (social UI, ToS gray zone) |

## 2 · Download Engine

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| Resume after interruption | ✅ | ✅ **stronger** — Range/206 + ETag/Last-Modified identity, per-part verified sidecars | NOVA ahead |
| Parallel multi-connection | ✅ (their engine) | ✅ 4-6 ranges, per-part resume, identity-change wipe | NOVA ahead/equal |
| HLS with AES-128 | ✅ | ✅ + MP4 remux with honest `.ts` fallback | Parity |
| Segmented DASH merge | ✅ | ✅ on-device stream-copy merge | Parity |
| Junk-page guard | 🟡 (silent failures) | ✅ MediaResponseGuard — login walls fail honestly | NOVA ahead |
| Referer/cookie replay | ✅ | ✅ PageContextHeaders persisted per task | Parity |
| Wi-Fi-only gating | ✅ | ✅ + network-callback re-scheduling | Parity |
| Concurrency config | ✅ | ✅ 1-2 with honest settings copy | Parity |
| Download directory choice | ✅ "Download settings" | ❌ app-scoped Movies dir (SAF picker unwired) | P2: SAF folder picker (documented limitation) |

## 3 · Queue & Management

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| Queue UI w/ pause/resume/cancel/retry | ✅ | ✅ + hero stats, one status-color system, tnum numerals | Parity |
| Foreground service + notification actions | ✅ | ✅ dataSync FGS + completion alert (user's v2 notifications) | Parity |
| Speed / ETA live | ✅ | ✅ | Parity |
| Batch download | ✅ (playlist) | ❌ | P1 (same as playlist row) |
| Recover deleted files | ✅ settings row | ❌ | ⛔/P3 — gimmick utility; NOVA's delete is explicit with confirm |

## 4 · Library & Player

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| Library tab (Play) | ✅ | ✅ 4-tab split (Library) + stat strip | Parity |
| Background audio | ✅ | ✅ Media3 MediaSessionService | Parity |
| In-app watch page (play before download) | ✅ detail page | 🟡 player only for downloaded files | **P1 candidate**: play-before-download via `PageContextHeaders` (INSPIRATION.md backlog) |
| Share / open-with | ✅ | ✅ FileProvider + share-in intents | Parity |

## 5 · Audio features

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| MP3 bitrate tiers (70K/128K/320K, M4A) | ✅ verified in sheet | 🟡 audio only as detected formats + extract-to-M4A (stream copy) | **Real gap** — P1: (a) surface source audio bitrates from DASH/HLS formats in the sheet (no re-encode); (b) optional MP3 transcode via MediaCodec later |
| Video→audio extract | ✅ | ✅ Library "Extract audio" | Parity |

## 6 · Privacy, storage & policy

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| Storage approach | ❌ demands All-Files-Access (verified: system settings trip) | ✅ app-scoped Movies dir | NOVA ahead (privacy) |
| Ads | ❌ native ads disguised as content (verified: "Lark Player — Install Now") | ✅ none, ever | NOVA ahead |
| Telemetry | ❌ heavy | ✅ none | NOVA ahead |
| In-app permission explainers | ✅ good copy | 🟡 system dialog only | P2: one-line explainer card before POST_NOTIFICATIONS |
| Private vault | ✅ settings row | ❌ (backlog: INSPIRATION.md) | P2 feature candidate (biometric + `.nomedia`) |

## 7 · Utilities & reach (NOVA's honest-scope answers)

| Feature | SnapTube | NOVA | Verdict |
|---|---|---|---|
| WhatsApp status saver | ✅ | ❌ | ⛔ social-saver scope creep; browser already covers public pages |
| Phone clean / boost / junk tools | ✅ 7 rows | ❌ | ⛔ monetization bloat, anti-honesty |
| Multi-language UI | ✅ dozens (language onboarding verified) | 🟡 strings centralized + RTL-safe, no translations | P3: community translations possible later (infra ready) |
| Theme (dark) | ✅ | ✅ light/dark/system | Parity |
| Onboarding | ✅ language picker | 🟡 splash only | P2: 1-2 screen onboarding (optional) |

## Priority shortlist for NOVA (feature-wise, honest scope)

| P | Feature | Why | Where it lands |
|---|---|---|---|
| **P1** | Playlist/batch enqueue | Highest user value; engine + dedup already exist | detector → coordinator batch enqueue + queue UI |
| **P1** | Audio bitrate tiers in sheet | Data already detected; zero re-encode | options sheet from detected formats |
| **P1** | Play-before-download | Closes the detail-page loop; headers seam ready | player + `PageContextHeaders` |
| **P2** | SAF download folder picker | Removes a documented limitation | settings + engine path config |
| **P2** | Permission explainer card | SnapTube's copy pattern, honest version | nav/notifications flow |
| **P2** | Vault (biometric `.nomedia` folder) | Real differentiator, bounded scope | library + settings |
| **P2** | Search-landing site chips | Pure navigation, no backend | Home search |
| **P3** | MP3 transcode (MediaCodec) | Only after source-bitrate tiering proves insufficient | engine + muxer |
| **P3** | Onboarding / translations | Polish; infra (strings/RTL) already ready | screens + res |

Everything SnapTube has that NOVA deliberately refuses (All-Files-Access, disguised ads,
cleaner bloat, comment scraping) stays refused — that difference is NOVA's product identity.
