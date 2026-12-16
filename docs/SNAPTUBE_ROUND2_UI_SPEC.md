# SnapTube Round-2 → NOVA UI Specification

Companion to [SNAPTUBE_ROUND2_DECODE.md](SNAPTUBE_ROUND2_DECODE.md). That file explains
**what** SnapTube's code does; this one specifies **what the user sees in NOVA** — screen by
screen, component by component, with exact copy and the empty/loading/error states.

Design rules that bind every item below (established by the revamp rounds):

- One status → one colour (`NovaStatusColor`); never a second palette for a new feature.
- Every destructive action lives behind a menu **and** a confirmation, never beside the
  primary tap.
- Numbers are tabular (`fontFeatureSettings = "tnum"`) and estimates carry `~`.
- Targets ≥ 48dp; text is `sp` and wraps at 200 %; no fixed heights that clip.
- Nothing renders a `0 B/s` or a fake `0%` — unknown means "—".

---

## 1 · FailureKind — the row tells you what to do

**Where:** `feature/downloads/DownloadsScreen.kt` → `FailedTaskCard`;
`feature/downloads/DownloadDetailsScreen.kt` FAILED branch.

Today every failure reads the same three words ("Download failed") and offers Retry. After the
split, the card's **subtitle** becomes the cause and the **primary action** becomes the fix:

| Kind | Row subtitle (body small, secondary) | Primary action | Icon |
|---|---|---|---|
| `NETWORK` | "Connection dropped" | **Retry** | `Replay` |
| `AUTH` | "Needs sign-in on this site" | **Open page** | `OpenInBrowser` |
| `EXPIRED_LINK` | "Link expired" | **Refresh link** | `Refresh` |
| `NO_SPACE` | "Not enough storage" | **Free up space** | `Storage` |
| `NOT_MEDIA` | "That link wasn't a video" | **Open page** | `OpenInBrowser` |
| `CONVERT` | "Couldn't finish the file" | **Retry** | `Replay` |

Layout: the existing `FailedTaskCard` row keeps its 48dp clay icon well, title, meta line and
retry beacon. Only the **meta line text** and the **beacon icon/callback** change — no new
component, no new layout. In `DownloadDetailsScreen` the FAILED branch already renders three
pills; the first pill becomes the table's primary action, `Retry` stays second, `Cancel` third.

Copy strings: `failure_network`, `failure_auth`, `failure_expired`, `failure_no_space`,
`failure_not_media`, `failure_convert`, `action_open_page`, `action_free_space`.
`action_free_space` opens system storage settings — never a "clean my phone" screen.

---

## 2 · Batch — one quality for the whole batch

**Where:** `feature/downloads/DownloadsScreen.kt` → `BatchCard` (added this round);
`feature/download/DownloadOptionsSheet.kt` → batch CTA.

**A. Batch card gets a subtitle + a quality chip**

```
┌───────────────────────────────────────────────┐
│ Big buck bunny                    [720p MP4]  │   ← chip = the batch's chosen quality
│ 3 of 5 finished · 62%                         │
│ ▓▓▓▓▓▓▓▓▓▓▓▓░░░░░░░░                          │
│ 1 failed                          Retry failed│
└───────────────────────────────────────────────┘
```

- Chip is a `QualityBadge` (already exists in the sheet) rendered top-right; it shows the
  format the batch was queued with, or **"Mixed"** when members disagree (legacy batches).
- When members disagree, an inline `TextButton` "Align quality" appears under the bar: tapping
  it shows a small dialog listing the distinct qualities with counts, and choosing one
  re-targets every member that has a close match (see the decode's nearest-match rule).
  Members without a close match keep their own quality and the dialog says so — "2 items have
  no 720p version".

**B. Batch CTA in the sheet states the match promise**

When more than one format is selected and their qualities differ, the batch button's label
becomes "Queue 5 · match closest quality" instead of a bare count. Same button, longer label,
ellipsized at 200 %.

**C. Free-space pre-check**

- In the sheet, a batch whose summed **known** sizes exceed free space renders the batch CTA
  disabled with a one-line reason above it: "Need 4.2 GB · 1.8 GB free".
- Unknown sizes are excluded from the sum, and when *any* size is unknown the line reads
  "Need at least 4.2 GB · 1.8 GB free" — never a false exact claim.
- In the batch card, the same check runs before "Retry failed": if it cannot fit, the button
  opens the storage explanation instead of queueing.

---

## 3 · Audio track selection (DASH/HLS)

**Where:** `feature/download/DownloadOptionsSheet.kt` — a new section between the media strip
and the stream list.

Only shown when the manifest actually exposes **two or more audio tracks** (single-track
content must not gain a meaningless row):

```
AUDIO
 ○ English         192 kbps
 ● Hindi           128 kbps · Original
 ○ Audio description
```

- Radio-style rows (`Role.RadioButton`), one line each, 48dp tall, label + bitrate in `tnum`.
- The default selection is the track the worker picks today (highest bandwidth) — the UI must
  not change the file when the user ignores it.
- When the user picks a track, the CTA label gains the language: "Download 720p MP4 · Hindi".
- If the DASH worker cannot honour a choice (segmented MPD without an audio `AdaptationSet`),
  the rows are absent rather than disabled — absent means "not available", which is honest.

Player parity: the player already has the "Listen in background" switch. When a downloaded file
carries **more than one** audio track, the same audio-section pattern appears in the player's
details card to switch tracks on a local file.

---

## 4 · Recycle bin

**Where:** `feature/library/LibraryScreen.kt` (row menu), new `feature/trash/TrashScreen.kt`,
`navigation/NovaNavHost.kt` (route), `feature/settings/SettingsScreen.kt` (entry row).

**A. Library row menu**

The existing row `DropdownMenu` order is **Play → Extract audio (video only) → Share →
Move to vault → Delete**. Only the last item changes:

```
Play
Extract audio        (video only)
Share
Move to vault
Move to trash        ← was "Delete"
```

Same `DropdownMenuItem` shape. The leading icon becomes `Icons.Rounded.DeleteOutline` here, so
the solid `Icons.Rounded.Delete` glyph belongs exclusively to **Delete forever** inside the
Trash screen — the two actions never look identical.

Copy: `action_move_to_trash` "Move to trash". A one-shot snackbar on the Library after the move
reads "Moved to Trash · Undo" — Undo restores immediately, 4 s.

**B. Trash screen** (`Routes.TRASH`, Library tab keeps the highlight)

- Top bar: "Trash" + back. Under it, one honest line: "Items here still take up space."
- Empty state: `NovaEmptyState` with "Trash is empty" / "Deleted downloads appear here for 30 days."
- Rows: the same `LibraryRow` component with the thumbnail, title, and a meta line
  "5.3 MB · deleted 2 days ago".
- Selection mode: long-press starts multi-select; the top bar swaps to "3 selected" with
  **Restore** and **Delete forever** actions. Restore is the primary (papaya) action.
- Auto-purge policy is stated once at the bottom of the screen, not per row:
  "NOVA deletes trashed files after 30 days."

**C. Settings entry**

Under the existing `settings_storage_privacy` section, a `NavRow` (the same component the Vault
and Folder rows use — icon, title, subtitle, chevron) placed directly **after the Vault row**:

- icon `Icons.Rounded.DeleteOutline`
- title "Trash"
- subtitle "2 items · 10.6 MB" (or "Empty" when nothing is trashed)
- `onClick` → Trash route

Same `RowDivider()` above it as every other row in that section.

**D. Downloads screen**

A completed row whose file was trashed shows the existing "File missing — remove or
re-download" line and its Play beacon is disabled — no fifth bucket is added to the filter
chips (the Downloads screen stays a transfer ledger, not a file manager).

---

## 5 · Speed limit

**Where:** `feature/settings/SettingsScreen.kt` → `settings_downloads` section, after the
concurrency switch; new `feature/settings/SpeedLimitSheet.kt`.

**A. The row**

Inside `settings_downloads`, after the existing Wi-Fi-only `SwitchRow`, insert a `NavRow`
(icon `Icons.Rounded.Speed`, title "Download speed limit") whose **subtitle carries the live
value**: "Unlimited" by default, otherwise "5 Mbps". No switch — the default state is a value,
not an off state, so a `SwitchRow` would be a lie.

**B. The sheet** (bottom sheet, same chrome as the options sheet)

- Title (serif): "Download speed limit"
- One honest caption: "Applies to NOVA only. Android or your carrier may still slow things down."
- Presets as a vertical radio list, same ladder as the reference —
  `128 Kbps · 512 Kbps · 1 Mbps · 2 Mbps · 5 Mbps · 10 Mbps · 20 Mbps · 50 Mbps · 100 Mbps · Unlimited`
  — with the live value in `tnum` on the right of each row.
- Selecting is immediate (no Save button); the sheet dismisses on pick. The row summary updates
  from the same state, so the two can never disagree.

**C. Where the limit is visible while downloading**

The Downloads hero already shows `AGGREGATE SPEED`. When a limit is active, a micro pill sits
next to it reading "¼ 5 Mbps" (limit glyph) — one glance explains a "slow" transfer instead of
the user blaming the app.

---

## 6 · Subtitles

**Where:** `feature/download/DownloadOptionsSheet.kt` — a "Subtitles" row inside the audio
section when a subtitle track exists; `feature/library/LibraryScreen.kt` badge.

- One row: "Subtitles · English (.vtt)" with a checkbox, default **off**.
- Multiple languages → the row opens a small picker (same pattern as the audio section).
- When enabled, the CTA gains a suffix: "Download 720p MP4 + subtitles".
- The downloaded sidecar appears in the Library **inside the parent item's row**, not as its
  own item: a `NovaMicroCaptionText` "CC" badge next to the container badge, and the row menu
  gains "Open subtitles file" which shares/opens the `.vtt` through the same `FileProvider`.
- If a subtitle download fails, the media still completes; the row shows "CC failed" in the
  alert colour and offers "Retry subtitles" — a sidecar never takes the media down with it.

---

## 7 · Grab banner — honest social-host line

**Where:** `navigation/ClipboardGrabBanner.kt` + `navigation/LinkGrabBanner.kt`.

When the link's host is one NOVA knows hides its media behind a rendered page
(instagram/x/tiktok/facebook — the site-parser allowlist), the banner subtitle changes from the
generic copy to:

> "This site loads the video on the page — open it and NOVA will detect it."

and the CTA from "Download" to **"Open page"**. Direct-media links keep today's behaviour
("Download" starts immediately). Same banner, same height, same dismiss — only the two strings
and the callback differ, so nothing shifts at 200 % font.

---

## 8 · Copy inventory (strings.xml additions)

| Key | Value |
|---|---|
| `failure_network` | Connection dropped |
| `failure_auth` | Needs sign-in on this site |
| `failure_expired` | Link expired |
| `failure_no_space` | Not enough storage |
| `failure_not_media` | That link wasn't a video |
| `failure_convert` | Couldn't finish the file |
| `action_open_page` | Open page |
| `action_free_space` | Free up space |
| `action_move_to_trash` | Move to trash |
| `trash_title` | Trash |
| `trash_empty_title` | Trash is empty |
| `trash_empty_body` | Deleted downloads appear here for 30 days. |
| `trash_body_note` | Items here still take up space. |
| `trash_retention` | NOVA deletes trashed files after 30 days. |
| `trash_deleted_ago` | deleted %1$s ago |
| `action_restore` | Restore |
| `action_delete_forever` | Delete forever |
| `trash_moved` | Moved to Trash |
| `action_undo` | Undo |
| `speed_limit_title` | Download speed limit |
| `speed_limit_row` | Download speed limit |
| `speed_limit_note` | Applies to NOVA only. Android or your carrier may still slow things down. |
| `speed_unlimited` | Unlimited |
| `speed_pill` | %1$s limit |
| `batch_quality_mixed` | Mixed |
| `batch_align_quality` | Align quality |
| `batch_no_match` | %1$d items have no %2$s version |
| `batch_match_cta` | Queue %1$d · match closest quality |
| `batch_space_need` | Need %1$s · %2$s free |
| `batch_space_need_min` | Need at least %1$s · %2$s free |
| `audio_section` | Audio |
| `subtitles_section` | Subtitles |
| `subtitles_language` | Subtitles · %1$s (%2$s) |
| `subtitles_failed` | CC failed |
| `action_retry_subtitles` | Retry subtitles |
| `grab_social_hint` | This site loads the video on the page — open it and NOVA will detect it. |

---

## 9 · Screen-by-screen checklist

| Screen | Change | Risk |
|---|---|---|
| Downloads | Failed-card subtitle + primary action per kind; batch chip + align; speed-limit pill | Low — same components |
| Download details | FAILED pill order; batch-free-space message | Low |
| Options sheet | Audio section, subtitles row, batch match CTA, space pre-check | **Medium** — the sheet is the busiest surface |
| Library | Menu order + "Move to trash" + undo snackbar; CC badge | Low |
| Trash (new) | Full screen: list, multi-select, restore, delete forever, retention note | Medium — new route + Room v6 column |
| Settings | Speed-limit row + sheet; Trash row | Low |
| Grab banner | Social-host copy + CTA switch | Low |

Build order that keeps the suite green at every step:
**1 → 8 → 5 → 7 → 2 → 3 → 6 → 4** (cheapest and lowest-risk first; the Trash screen is last
because it carries the Room migration).
