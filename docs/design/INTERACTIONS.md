# Interactions — NOVA

## Navigation and back

- System back follows the Navigation Compose back stack; a detail/settings route
  returns to its parent tab with state restored.
- Player and Vault are full-screen routes: the bottom bar and grab banners are
  hidden; back exits the route, not the app.
- A notification/shared-link route is consumed once (`consumePendingRoute`) to
  avoid a navigation loop.
- First-run setup is shown once per install; it is not re-shown on every launch.
- Predictive back, where supported, must not bypass a confirmation dialog.

## Duplicate taps and in-flight actions

- Enqueue, pause, resume, retry, delete, move/restore and setup buttons disable or
  show a busy state while the operation runs.
- A duplicate media submission is checked before enqueue (URL + output profile).
- Repeated Grab taps open one options sheet, not stacked sheets.

## Destructive actions

| Action | Confirmation | Postcondition |
|---|---|---|
| Delete library item | Names the file; "Delete from device" | File + Room row removed, or row retained on failure |
| Clear finished history | Explains history vs file | Only Downloads history hidden |
| Move to Vault | Explains public copy removal | Encrypted item; public file/MediaStore row removed |
| Restore from Vault | Explains public re-publish | Collision-safe public file + row |
| Vault reset | Typed confirmation | Envelope/items removed only after explicit intent |
| Clear browsing data | Scope checkboxes | Selected data removed; no silent full wipe |

## Player controls

- The player is edge-to-edge and autoplays the selected item; one tap toggles the
  chrome and the chrome auto-hides after ~3.5 s while playing.
- Portrait shows a 16:9 stage (Back, "Now playing", overflow, play, ±10 s, seek)
  above a scrollable info panel with the single title/meta, Speed/Subtitles/
  Audio/Loop quick actions and Up next.
- Landscape and audio-only use a full-bleed stage with a glass top bar. Video
  keeps a centred transport; audio omits the repeated header title and places
  the transport above the seek rail so the stage title is never covered. Both
  keep the bottom row of speed, aspect, audio-only, rotate, PiP and lock;
  brightness and volume rails sit on the left and right edges.
- The player owns the whole window: it ignores the 720 dp reading measure.
  Portrait keeps the status bar over the top scrim while the navigation bar stays
  transient; landscape hides both. Immersive mode re-applies after rotation or
  focus regain, and bar colours/visibility are restored when the player closes.
- The playback options sheet exposes 0.5×–2× speed, Fit/Fill/Zoom, embedded
  subtitle/audio tracks and loop. Choices persist for the session; external
  subtitle files are not supported yet.
- Locking collapses the chrome to an Unlock chip and disables the tap layer;
  unlocking restores the last chrome state.
- The centre transport is play/pause with ±10 s; double-tapping the left/right
  half of the video seeks ∓/+10 s and shows a short feedback label.
- The scrub bar keeps a slim 4 dp rail (6 dp while pressed/dragged), a lime
  `#CEEB48` played segment, a dark on-accent capsule thumb with a white hairline
  ring and a soft lime bloom while active;
  its 48 dp touch slot keeps the stock Slider drag/keyboard semantics.
- Aspect cycles Fit → Fill → Zoom; PiP is offered for video items on Android 8+
  and never for Vault rows. Exiting PiP returns to the same item and position.
- Up next lists completed non-vaulted items; tapping a row swaps playback in place.
- Audio-only mode and rotation are per-player-session; orientation is handed back
  to the system when the player closes.
- Vault items keep the lock badge and `FLAG_SECURE`, hide share/rename/delete, and
  any Vault lock stops the service player before the keyset is dropped.


## Browser gestures and focus

- Address bar: IME search/go submits once; focus ring is visible. The hint
  ("Search or enter URL") stays whole at 360dp; "See all" opens the source sheet.
- The Wi-Fi-only chip on Downloads carries a chevron because it routes to
  Settings → Downloads; it is not a static status readout.
- The tab counter is a neutral count chip, not an accent notification badge.
- Tabs: tap switches; close has a clear target; the tab grid preserves metadata.
- Find-in-page reports live match count; next/previous wrap predictably.
- The Grab FAB is draggable vertically, snaps to the nearest edge, and stays below
  the address chrome and above the toolbar.
- WebView media requires a user gesture; autoplay is not treated as selection.
- Keyboard/switch access: focus order follows visual order; icon-only controls have
  content descriptions.

## Clipboard and share-in

- Clipboard is read only while foregrounded; a safe new URL shows a dismissible
  banner on Home/Browser only.
- Share-in (`ACTION_SEND` text) and `ACTION_VIEW` http(s) links use the same
  validation and resolution path.
- Unsafe schemes are rejected without navigation.
- A share intent does not auto-download; the user confirms in the options sheet.

## Notifications

- Progress notification mirrors Room state; actions map to pause/resume/retry/
  cancel.
- Notification permission denial does not block downloads; the in-app queue
  remains authoritative.
- Completion notifications avoid media titles for Vault items.
- Tapping a notification routes to the relevant task; it does not create a second
  task.

## Scroll, focus and state restoration

- Tab switch preserves each WebView and its scroll position where the renderer is
  alive; low-memory release keeps tab metadata.
- Library list/grid and Downloads scroll positions are remembered per destination.
- Search/filter state is retained while the screen is on the back stack.
- Player position is persisted by media identity and restored on reopen.
- A process restart restores Room/DataStore state, not ephemeral UI state.

## Error recovery

- Retry is bounded; the UI shows the failure kind and the primary action.
- Expired signed links offer "Refresh link" when the source page is known; it
  either requeues the same task or reports recovery unavailable.
- Storage-full failures are not retried blindly; free space first.
- Junk responses are removed, not retried.
- A renderer crash recreates the tab; a Vault lock clears keys and playback.
