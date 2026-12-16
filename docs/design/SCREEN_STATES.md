# Screen States — NOVA

Every state below must be implemented or explicitly marked unavailable. A blank
screen is never an acceptable loading/error state.

## Home

| State | Behaviour |
|---|---|
| Initial | Wordmark, hero, search well, clipboard hint only if a safe link is present |
| Loading/resolving | Search action shows progress; duplicate check runs before options |
| Empty | No active transfer card; the grab surface is the content |
| Success | Options sheet opens with resolved candidate |
| Error | Honest failure banner (unsupported/unavailable); no fake download row |
| Offline | Resolution fails with a network message; Browser fallback remains |
| Clipboard denied/empty | Hint hidden; paste still works |
| Duplicate | Open/resume/retry choice, never a silent second copy |

## Browser

| State | Behaviour |
|---|---|
| Initial/new tab | Address bar focused/empty, shortcuts visible; a pinned host is not repeated in Sources |
| History empty | Centred title/body explanation, not a disabled input pill |
| Loading | Progress in the address bar; page content preserved |
| Success | Page rendered; detected candidates arm the FAB |
| No media | FAB disabled/grey; no invented candidate |
| Multi-video | FAB disabled until a real `playing` event; toast explains play-first |
| Capture window | 20 s countdown state; expiry returns to "play a video" |
| Manifest blocked | Row disabled with reason (live/DRM/malformed/unsupported) |
| Offline/error | WebView error page or honest in-app message; back/reload available |
| Renderer crash | Active tab is recreated; app does not terminate |
| Ad block on/off | Persisted; no page-breaking overlay |

## Download options sheet

| State | Behaviour |
|---|---|
| Loading | Preflight/probe progress; confirm disabled |
| Ready | Source rows, quality/container/size, output profile; confirm enabled |
| Blocked | Reason shown; confirm disabled |
| Duplicate | Existing task action offered |
| Error | Retry/refresh or dismiss; no enqueue |

## Downloads

| State | Behaviour |
|---|---|
| First load | Shimmer skeleton until the first Room emission; never a premature "empty" frame |
| Empty | Explanation + browse/grab action |
| Completed only | No "Downloading now 0" header; Recently completed leads the list |
| Populated | Active/queued/done counts; status colour + label; filter pill uses inverted ink, row Play stays neutral |
| Paused | Resume/resume-all; partials retained |
| Waiting for Wi-Fi | "Waiting for Wi-Fi" + policy shortcut |
| Retry wait | "Retrying shortly" + reason |
| Failed | Failure kind + primary action (retry/refresh/remove); storage/junk not blindly retryable |
| Completed | Play/details; file exists |
| Offline | Queue remains visible; transfers wait/fail honestly |

## Download details

| State | Behaviour |
|---|---|
| Loading | Skeleton/progress |
| Found | Title, status, progress, source/container, path, actions |
| Missing id | Empty/error state, not an invented task |
| Deleted file | Not surfaced on this screen yet: a public file removed outside NOVA is not reconciled by a data-layer sweep, so its row can outlive it. Deferred to data-layer reconciliation (outside the visual phase); the Player already reports "File is no longer available" when binding fails. |

## Library

| State | Behaviour |
|---|---|
| Empty | Explanation + browse action |
| Populated | List/grid, thumbnail, one neutral type badge, size/date, actions; completed files need no "Ready" caption; filter capsules use the inverted neutral ink well and Resume is the single lime row signal |
| Search no match | "No results" with clear query action |
| Filter empty | Type-specific empty state |
| Vault entry | Locked/unlocked/not-set-up/broken/migrating indicator |
| Delete failure | Row retained; error explains the file was not removed |
| 200% text | One-column grid; labels wrap/ellipsize; controls remain reachable |

## Player

| State | Behaviour |
|---|---|
| Opening | Media binds in the service; a centred spinner shows until the controller is ready; autoplay starts the item |
| Portrait video | 16:9 stage with glass Back/"Now playing"/overflow, lime play, ±10 s, seek and time; the full title appears once in the info panel below |
| Fullscreen | The player owns the whole window: it bypasses the 720 dp reading measure. Portrait keeps the status bar over the top scrim with a transient navigation bar; landscape hides both. Immersive mode re-applies after rotation or focus regain, and bar state is restored on exit |
| Landscape / audio | Full-bleed surface with glass top bar (no repeated title for audio), bottom transport above the seek rail and bottom row: speed, aspect, audio-only, rotate, PiP, lock. The audio stage owns artwork/title so centred transport cannot cover it |
| Playing/paused | Centre play/pause, ±10 s, scrub bar, speed menu, audio-only (video), rotate; chrome auto-hides while playing and stays visible when paused/ended |
| Options sheet | Playback speed 0.5×–2×, Fit/Fill/Zoom, embedded subtitle and audio tracks, loop switch; choices persist for the session |
| Gestures | One tap toggles the chrome; double-tap the left/right half seeks ∓/+10 s; locked mode disables the tap layer and shows only the unlock chip |
| Up next | Completed, non-vaulted library items in `updatedAt` order; the current item is skipped; row tap swaps playback without leaving the route |
| Ended | Play restarts the item from 0:00; chrome stays visible |
| Background audio | MediaSession notification; playback continues |
| PiP | Video items only, Android 8+; Vault and audio-only sessions do not offer it; exiting PiP returns to the same player state |
| Error | Codec/network/file message stays out of the way of Back; Retry re-binds on the same item |
| Vault playback | `FLAG_SECURE`; no share/rename/delete; locking the Vault stops playback and clears the media item |
| Missing file | Error + back; no crash |

## Settings and drill-downs

| State | Behaviour |
|---|---|
| Default | Current values loaded from DataStore |
| Saving | Optimistic/disable duplicate taps |
| Permission denied | Explanation + system-settings shortcut, never a loop |
| Storage | Real totals; Vault/public split; clear-data confirmation; ≥85% used renders in warning ink |
| Unsupported OEM | Honest copy; no fake battery exemption |

## Vault

| State | Behaviour |
|---|---|
| UNINITIALIZED | Intro/threat model; setup requires a secure lock |
| INITIALIZING | Progress; no file moved |
| READY + LOCKED | System credential gate; recovery-code fallback |
| READY + UNLOCKED | List, search/sort, restore/delete, uninstall warning |
| MIGRATING | Blocking per-file progress; app remains usable elsewhere |
| BROKEN | Honest recovery/reset path; no fake repair |
| Empty | Explanation + move-from-Library action |
| Operation busy | Row-level busy state; duplicate taps prevented |

## Global states

- **Permission denied:** notification denial does not block download; background
  limits are explained, not bypassed.
- **Low storage:** fail before/at write with a storage reason; do not publish a
  truncated file.
- **Process death:** Room state is authoritative; UI never shows a completed row
  without a file.
- **Reduced motion:** transitions snap; no information is lost.
- **Dark/forced theme:** all surfaces, status colours and icons remain legible.
