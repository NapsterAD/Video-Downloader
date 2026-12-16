# NOVA App Workflows

This document explains how every user-facing NOVA workflow moves through the UI, engine, persistence, and filesystem. It is the operational reference for development, QA, and support. The Vault section is intentionally detailed because its security boundary is easy to misunderstand.

## Navigation map

The persistent bottom bar owns five destinations:

| Destination | Main purpose | Secondary routes |
|---|---|---|
| Home | Paste or share a link and start resolution | Download options, Browser fallback |
| Browser | Browse, detect media, select a stream | Browser settings, download options, preview |
| Downloads | Observe and control queued, active, failed, and completed tasks | Download details, Player |
| Library | Search and manage completed public files | Player, Vault |
| Settings | Frequently used download controls, category drill-downs, and privacy preferences | Appearance, Downloads, Permissions, Storage & privacy, Vault |

`NovaNavHost` owns cross-screen hand-offs. `NovaSharedViewModel` temporarily holds a detected candidate, duplicate decision, preview stream, current library item, pending browser URL, and notification route.

## App launch and external entry

### Normal launch

1. Android opens `MainActivity` and the animated splash.
2. NOVA starts on Home unless Navigation has restorable state.
3. Persistent Room downloads are reconciled by the coordinator.
4. Queued or interrupted tasks become eligible for scheduling subject to Wi-Fi-only, concurrency, retry, and background rules.
5. The app checks the clipboard only while foregrounded. A new safe HTTP or HTTPS URL produces a dismissible Grab banner.

### Link shared or opened from another app

1. `ACTION_SEND` text or an HTTP/HTTPS `ACTION_VIEW` intent reaches `MainActivity`.
2. The URL is validated; unsafe schemes such as `javascript:`, `data:`, and `file:` are rejected.
3. The link enters the same Grab workflow used by Home.
4. Direct media and supported pages both open download options; unresolved pages fall back to Browser.

### Notification tap

1. A NOVA notification carries an internal route.
2. `MainActivity` forwards the route to `NovaSharedViewModel`.
3. `NovaNavHost` navigates to Downloads or the relevant task while preserving the normal bottom-bar state.

## Home link grab

```text
Paste or share URL
        |
        v
Validate and resolve
        |
        +-- Direct media ---------> duplicate check -> format/options sheet -> enqueue
        |
        +-- Extracted page -------> format/options sheet
        |
        +-- Browser required -----> open Browser and sniff during playback
        |
        +-- Unavailable ----------> honest failure banner
```

1. The user pastes a URL into Home or accepts the clipboard banner.
2. `LinkGrabResolver` probes the URL and runs the extractor registry.
3. A direct MP4, audio file, HLS manifest, or DASH manifest becomes a `MediaFormat`.
4. A supported page can return a `MediaCandidate` with title, thumbnail, duration, and multiple formats.
5. If the page must execute JavaScript or needs an interactive login, NOVA opens it in Browser.
6. A duplicate URL plus output profile never silently creates a second copy. NOVA offers the appropriate action: open the completed file, resume/retry the existing task, or explicitly download again.
7. Direct links do not silently choose Original: they use the same conversion/audio profile sheet as extracted pages.

## Browser workflow

### Normal browsing

1. The address bar resolves a typed domain, URL, or search query.
2. Each tab retains its own WebView, title, URL, favicon, and navigation history.
3. Back, forward, reload, home, tabs, and share live in the browser toolbar.
4. Bookmarks, desktop mode, find in page, ad blocking, and source shortcuts are available without changing the download engine.
5. Navigation clears the old page candidate and increments a generation token so late events from the previous page or a background tab cannot arm Grab.
6. Tab metadata survives heavy multi-tab use. Android low-memory callbacks release detached WebView renderers, and a renderer crash recreates the active tab without terminating NOVA.

### Media detection layers

The layers converge on one bounded candidate model:

1. Document-start JavaScript hooks DOM media elements, `fetch`, XHR, player libraries, resource timing, structured data, and MSE markers.
2. `shouldInterceptRequest` observes WebView subresources and preserves request headers.
3. The process-wide service-worker client observes worker-owned media requests.
4. `DownloadListener` catches explicit browser downloads.
5. Generic HTML extraction and site-specific extractors provide a non-WebView fallback.
6. `CandidateProber` verifies extensionless or uncertain candidates with MIME, range, and magic-byte evidence.
7. HLS/DASH manifests receive preflight checks before the UI enables download.

Segments such as `.ts`, `.m4s`, CMAF chunks, init fragments, and byte-range windows are filtered. They belong to a manifest and must not appear as independent videos.

### Multiple videos and play-first Grab

Pages such as social feeds can contain many `<video>` elements. Collecting every passive URL creates noisy or incorrect choices, so NOVA uses playback as the user's selection signal.

```text
Two or more media elements detected
                |
                v
Clear passive candidates and gray out Grab
                |
                v
Toast: play the video you want
                |
                v
Real `playing` event on one element
                |
                v
Clear the previous selection and open a 20-second capture window
                |
                v
Collect that element's currentSrc/source plus its network requests
                |
                v
Validate candidate -> orange jumping Grab button
```

Important behavior:

- Single-video pages keep normal passive detection.
- A multi-video page ignores feed-wide media noise until a player actually reaches `playing`.
- Inventories from the main document and cross-origin iframes are aggregated per frame; two one-video frames count as a multi-video page.
- WebView requires a user gesture for media playback, so autoplay cannot become the user's selected video.
- The played element is re-reported even when passive scanning saw the same URL earlier.
- Network and service-worker observations are accepted only during the short active capture window.
- Response title and total-size metadata observed on that URL before playback are retained in a bounded page+URL cache and restored when the selected element is reported.
- Playing a different video replaces the previous selection instead of mixing both videos in one sheet.
- When the 20-second capture window expires, the state returns to “play a video” instead of displaying a stale capturing state.
- `blob:` is not treated as a downloadable file. An MSE page can use the explicit recording fallback when available.

### Browser source directory

The visible Sources sheet currently lists:

| Group | Sources |
|---|---|
| Video | YouTube, Vimeo, Dailymotion, Twitch |
| Social | Facebook, Instagram, TikTok, X, Reddit |
| Music | SoundCloud |

The directory is a curated entry list, not a promise that every private, DRM, geo-blocked, or newly changed page will extract. The generic WebView sniffer still works on sites not listed when the player exposes an observable, non-DRM media request.

### Browser detection result

1. A proven candidate turns the Grab FAB from gray to orange and runs its jump animation unless Android animation reduction is enabled.
2. The FAB is independently draggable inside the safe Browser viewport. On release it snaps to the nearest side, preserves its vertical position, and survives relaunches. It stays below the address chrome and above the bottom toolbar.
3. Tapping Grab opens the download-options sheet.
4. If only MSE/blob playback is available, the action becomes Record and requires an explicit user tap before page data may be captured.

## Download options and preview

1. The sheet displays the resolved title, thumbnail, duration, formats, quality, container, and exact or estimated size when available.
2. Adaptive manifests remain disabled until preflight marks them downloadable VOD.
3. The user selects one source rendition.
4. The output profile is selected independently:

   - Original: no re-encode.
   - Compatible MP4: H.264 video plus AAC audio.
   - Smaller HEVC: HEVC video plus AAC audio.
   - Audio M4A: AAC audio only.

5. Unsupported output profiles are filtered using the device encoder list.
6. Preview streams open the Player with the original Referer/request contract but create no local file.
7. Batch download is available for deliberately selected formats; the multi-video Browser flow does not automatically enqueue an entire feed.

## Download engine

### Enqueue and scheduling

1. The coordinator writes a `DownloadTask` to Room before network work begins.
2. Duplicate identity includes the media URL and output profile.
3. The scheduler respects user concurrency, Wi-Fi-only policy, network availability, and retry time.
4. The foreground service and notifications mirror persistent Room state rather than keeping a separate task list.
5. Application startup reconciles interrupted Room work; opening Downloads is not required.
6. A runtime transition away from an allowed Wi-Fi link cancels live workers safely, keeps their partials, and requeues them with `WIFI_REQUIRED`.

### Worker routing

| Input | Worker path | Finalization |
|---|---|---|
| Direct file | Verified HTTP worker, parallel ranges for eligible large files | Atomic publish |
| Video plus separate audio | Merged worker | Platform mux to one file |
| HLS VOD | Manifest, variant, key, and segment worker | Remux to MP4 when safe; TS fallback |
| Segmented DASH | Video and audio representation worker | Merge on device |
| Original conversion profile | Worker output is the final file | Room becomes completed |
| MP4/HEVC/M4A conversion profile | Worker output becomes a hidden source file | Media3 conversion then atomic publish |

HLS and DASH fetch up to four media segments concurrently, then append the
fetched batch in playlist order. Init segments stay first. A failed child
cancels the remainder of that batch before any final file is published.

### Task states and controls

- Queued: eligible but not currently assigned a slot.
- Waiting for Wi-Fi: Wi-Fi-only is enabled without an allowed link.
- Retry wait: a recoverable failure is waiting for backoff.
- Downloading: bytes are being transferred.
- Converting: source download is complete and Media3 is producing the selected output.
- Paused: resumable sidecars and identity metadata remain.
- Failed: error is persisted and Retry or Refresh link can be offered.
- Completed: the final file and database record agree.
- Cancelled: temporary files and the queue owner are removed.
- Removed/Clear finished on a completed task: only the Downloads-history membership is hidden; the file and Library owner remain.

Pause waits for the worker to stop before committing state. Resume uses Range/206 only after identity validation. If the server ignores Range or the ETag/Last-Modified identity changes, NOVA restarts safely instead of appending incompatible bytes.

### Expired link recovery

1. A failed signed CDN task retains its source page and rendition identity.
2. Refresh link re-runs extraction against the source page.
3. If a matching fresh URL is found, the same task is requeued.
4. If no matching rendition exists, the UI reports that recovery is unavailable instead of retrying the expired URL forever.

## Conversion workflow

1. A conversion task downloads/remuxes to a hidden `.source` file.
2. Room records `SOURCE_READY`, the source path, and the requested output profile.
3. After process death, the coordinator resumes from `SOURCE_READY` without downloading the source again.
4. Transformer progress is shown as Converting, not as fake network speed.
5. Output is written to `.conversion.part` inside the allowed download root.
6. Successful output is atomically moved to its final name and the source is deleted.
7. Cancellation removes source and conversion partials.
8. A crash after publish but before the Room completion update is recovered by detecting the already-published final file.

## Downloads screen

1. Count tabs separate Active, Done, and Queued work.
2. Active cards expose pause/resume/cancel and open task details.
3. Failed cards expose retry and, where possible, signed-link refresh.
4. Related formats can be presented as a batch, but each member remains an independent persistent task.
5. Completed rows can play immediately or open details.
6. Clear finished removes finished history rows according to the coordinator action; it is separate from deleting a Library file.
7. Storage cards use actual completed file sizes.

## Download details

1. The route loads the task by persistent id.
2. It shows title, status, progress, source/container metadata, path, and any friendly failure reason.
3. Controls are state-specific: pause, resume, retry, cancel, refresh, play, or copy path.
4. A missing or stale id shows an empty/error state rather than inventing a task.

## Library workflow

1. Library derives from completed, non-vaulted Room tasks.
2. Search matches title and filename.
3. Filters use actual MIME type: All, Videos, Audio.
4. Sorting supports Recent, Name, and Largest.
5. Tapping a row opens the Player.
6. Row actions include share, delete, extract audio when applicable, and move to Vault.
7. Delete removes both the physical file and its Room row.
8. A failed physical delete keeps the Room owner, so NOVA never claims a file was removed when it was not.
9. Extract audio performs a stream copy into a collision-safe `name.m4a` / `name (2).m4a`; it creates a second completed Library row and does not re-encode.
10. Share opens Android's system chooser. Choose Files/Drive or another storage provider to export an important app-owned file.

## Player workflow

1. Library, Downloads, or Download details places a `LibraryItem` in shared state and opens Player.
2. Preview uses a network stream; normal playback uses the local path.
3. Media3 runs through a `MediaSessionService`, allowing background audio and system controls.
5. Resume position is persisted by media URL/path.
6. Rename changes the Room title, not the physical filename.
7. Share uses FileProvider; Delete stops the MediaSession and releases its file handle before removing the file and row.

## Vault workflow

### What Vault is

B1 Vault has two storage generations that share one Room row and one screen. Encrypted rows live in `noBackupFilesDir/vault/files/<taskId>.nova` as Tink `AES256_GCM_HKDF_4KB` ciphertext, with keys wrapped in `noBackupFilesDir/vault/envelope.v1` by an auth-bound Keystore key and the display-once recovery code. Legacy V1 rows stay in `filesDir/vault` as plaintext and are migrated after the first successful setup or unlock. Vaulted rows are excluded from Library and Downloads.

Metadata (titles, names, timestamps) remains plaintext in Room; encryption protects file bytes, not the fact that an item exists. Do not claim protection against a compromised OS or root.

### Move a file into Vault

```text
Library row -> More -> Move to vault
          |
          v
Vault READY + UNLOCKED?
          +-- no --> pending id, open Vault to unlock/set up,
          |           then finish the move after unlock
          v
Encrypt to tmp/<id>.part, verify the tag
          |
          v
fsync journal, rename to files/<id>.nova
          |
          v
Room commit: vaulted=true, storage_format=ENC_V1, plaintext_size=N
          |
          v
Delete the public plaintext, remove its MediaStore row, cancel notification
```

Safety rules:

- Encryption is never in place: read the source, write `tmp/<id>.part`, verify the authentication tag, then rename into `files/<id>.nova`.
- The Room commit (`vaulted=true`, `storage_format=ENC_V1`, `plaintext_size=N`) is the point of no return. Delete the public plaintext only after it; a failed delete is retried from the journal and never reported as a failed move.
- A per-task journal bridges the encryption/decryption and the Room commit. Startup can distinguish committed from uncommitted work without guessing.
- Restore collisions use `name (2).ext`; an existing public file is never overwritten.
- One busy lock prevents audio extraction and vault movement from racing on the same row.
- Moving to Vault cancels the title-bearing completion notification and hides the task from Downloads history.
- If the vault is locked or not set up, the Library records the task id and opens Vault; the move finishes after unlock/setup.

### Open, unlock and set up Vault

1. Vault is reachable from the Library Vault pill and Settings.
2. Fresh install: setup explains encryption, the display-once recovery code, and that uninstalling deletes the vault.
3. Setup requires a secure screen lock. Without one the screen refuses setup and links to Android security settings, because the Keystore key is bound to that lock.
4. Setup generates the keyset, writes `envelope.v1` atomically, proves both wrappers open it, shows the recovery code once, and requires typing it back before continuing.
5. Unlock launches Android's device-credential confirmation, then unwraps the keyset into `VaultSession`. The screen reveals no names or counts while locked.
6. A changed or removed screen lock invalidates the Keystore slot. Entering the recovery code opens the vault and rewraps the same keyset under a fresh Keystore key.
7. Losing both the screen lock and the recovery code is unrecoverable; only reset is offered.
8. A corrupt envelope, or encrypted rows whose envelope is missing, reports `BROKEN`. Reset permanently deletes encrypted files and rows and never re-creates the vault silently.
9. NOVA locks on `MainActivity.onStop` (background, credential sheet, screen off) and when the Vault route is left. Idle-timeout locking is not wired yet.
10. If no secure lock exists, legacy plaintext vaults still open with the warning; encrypted setup stays blocked.
11. `FLAG_SECURE` blocks screenshots and recent-apps thumbnails on Vault and on encrypted playback.

### Actions available inside Vault

Encrypted rows expose Play, Restore to library, and Delete. Playback reads through a Media3 seekable decrypting channel and never writes a plaintext file; the player uses the opaque `nova-vault://vault/<taskId>` URI. Share and rename are hidden for encrypted rows in B1: ciphertext is not shareable, and renaming the ciphertext would break the restore name. Audio extraction remains restore-first.

### Restore from Vault

1. Restore verifies that the Room row is vaulted and the ciphertext exists.
2. The destination is `Music/Nova` for audio and `Movies/Nova` for video, with the app-specific directory as fallback.
3. The ciphertext is decrypted straight to the final collision-safe public name and the written length is checked against `plaintext_size`. A failed decrypt deletes the destination, drops any MediaStore row FUSE created for it, and leaves the ciphertext and Room row untouched.
4. Never decrypt to a hidden partial inside `Movies/Nova` or `Music/Nova`: on API 29+ FUSE tries to index it as `application/octet-stream` and rejects the write, which fails the whole restore.
4. The same Room row changes to `vaulted=false`, `storage_format=PLAIN_V1`, restores the saved pre-vault Downloads visibility, and clears `plaintext_size`.
5. MediaStore is re-indexed, then the ciphertext is deleted. The row reappears in Library.

### Delete from Vault

1. NOVA shows a permanent-delete confirmation.
2. Deleting ciphertext does not need the keyset, so delete works while locked.
3. The file and then the Room row are removed; any leftover journal is reconciled as abandoned work.
4. There is no recycle bin, undo, or secure-erase claim.

### Migration from V1 plaintext

- Runs automatically after the first successful setup or unlock while legacy rows exist, with per-file progress and a failure count.
- Each item uses the same encrypt → verify → rename → Room commit → delete-plaintext sequence. A failed item stays readable and is retried on the next unlock.
- Migration never prevents opening or restoring legacy items before the user sets up encryption.

### Vault failure meanings

| Message | Meaning | User action |
|---|---|---|
| Couldn't move to vault | Source missing, vault directories unavailable, or the encryption copy failed | Confirm the source still exists and retry |
| Couldn't restore from vault | Ciphertext missing or the public destination is unavailable | Retry after storage is available |
| The device key is unavailable | The Keystore slot cannot unwrap the keyset, for example after a lock change | Use the recovery code |
| Recovery code needed | The credential succeeded but the Keystore key no longer works | Enter the saved recovery code |
| The vault key file is damaged | Envelope corrupt, or encrypted rows without an envelope | Reset the vault; the files are unrecoverable |
| Set a screen lock first | No secure keyguard, so encrypted setup cannot bind a key | Set a PIN/pattern/password in Android settings |

### Vault limitations

- Vault is not a backup and B1 has no export yet; uninstalling or clearing app data deletes encrypted files. The B1.5 encrypted-bundle export is the planned answer.
- Metadata (titles, names, timestamps) stays plaintext in Room; encryption protects file bytes, not the existence of an item.
- Deletion removes files but is not secure erase.
- Android cloud backup/device transfer excludes the vault, envelope, journals, download media, and the absolute-path Room index.
- Rooted devices, compromised OS builds, or unlocked debug access are outside the protection model.
- Share, rename, import, share-to-vault, recovery-code regeneration, export and idle auto-lock remain B1.5/follow-up work.

## Settings workflow

The Settings tab is a searchable hub. Storage health and the two most frequently
changed download switches are visible immediately. Lower-frequency controls open
dedicated sub-screens with a back affordance.

### First launch

- A first-launch install marker is captured before DataStore creates its settings
  file. Only a true fresh install opens **Set up NOVA**, so upgrading an existing
  installation does not replay onboarding.
- The guide requests Android notification permission when the platform supports
  the runtime prompt, explains battery reliability, and links to app storage.
- Finishing or closing the guide records `setup_guide_completed` in DataStore so
  it does not reopen on every launch. The guide remains available from
  **Settings → Permissions → Setup guide**.

### Hub

- Storage summary: free bytes, total bytes, used percentage, and a segmented
  NOVA / system / free bar.
- Quick settings: Background downloads and Wi-Fi only.
- All settings search filters category title, current-state summary, and
  user-facing keywords.
- Category rows show their current state: Appearance, Downloads, Permissions,
  and Storage & privacy.

### Appearance

- System, Light, Dark, or AMOLED theme.
- User text-scale selection.

### Downloads

- The Settings hub has no duplicate download switches.
- The Downloads drill-down owns Wi-Fi only and the network-specific Secure DNS
  setting.
- Background delivery is always-on product behaviour rather than a Settings
  toggle. Notification permission, battery reliability, and storage location
  remain in the Setup guide.

### Engine and Browser internals

- Parallel-transfer count, NewPipe extraction, and site-parser switches are
  engine defaults rather than consumer Settings rows. Their persisted
  kill-switch values remain available to support and rollback paths.
- Desktop mode.
- Ad blocking.
- Search engine.
- Bookmarks and editable shortcut pins are persisted in DataStore.

### Notifications and reliability

- Progress, completion, and failed-download notifications.
- Quiet notification behavior.
- Android notification permission/settings shortcut.
- Battery/background setup opens Android-managed settings; NOVA cannot grant itself an exemption.
- Completion-share and failed-retry actions carry task-specific PendingIntent identity, so an older notification can never act on the newest task.

### Storage and browser privacy

- Downloads are stored in NOVA's app-specific media directory. Android removes this directory when the app is uninstalled.
- The Settings row states this ownership honestly; it is not presented as the public `Downloads/NOVA` folder.
- Use Library/Player Share and choose a persistent destination to export important files before uninstalling.
- **Clear browsing data** lives in **Browser → Browser settings**. It clears
  cookies, WebStorage, HTTP auth/form state, cache and history on the retained
  real WebViews, destroys their tabs, and clears NOVA's in-memory
  history/recent searches. The success toast is shown only after every step
  succeeds.

## Persistence and ownership

| Data | Owner | Survives process death | Notes |
|---|---|---|---|
| Downloads and Vault flags | Room | Yes | Queue is the source of truth |
| Browser/settings preferences | DataStore | Yes | Includes bookmarks and shortcuts |
| Download partials | App-specific external/internal files | Yes | Verified before resume |
| Vault files | Encrypted: `noBackupFilesDir/vault` (`envelope.v1`, `files/*.nova`, `tmp/`, `journal/`); legacy: `filesDir/vault` | Yes, until app data is removed | Excluded from backup/D2D; hidden from Library and gallery scanners |
| Browser tabs/WebViews | Activity-scoped shared state | No guaranteed process survival | Retained across bottom-tab navigation in one process |
| Current options/preview hand-off | `NovaSharedViewModel` | No | Recreated from the source flow when needed |
| Downloads-list visibility | Room `visible_in_downloads` | Yes | Independent of Library/file ownership |
| Playback positions | DataStore | Yes | Keyed by preview URL or local path |

## Browser engineering sources

These references inform patterns and testing; repository code must not be copied without a license review.

- [AndroidX WebKit `WebViewCompat`](https://developer.android.com/reference/androidx/webkit/WebViewCompat): document-start injection and WebMessage bridge.
- [Beedio](https://github.com/hikikomoriphoenix/Beedio): Android WebView downloader, request observation, queue, and ad-blocking product reference.
- [IDLIX-App](https://github.com/Asadaaaaa/IDLIX-App): fetch/XHR/player hooks, resource timing, iframe behavior, and ad filtering reference.
- [Cat Catch](https://github.com/xifangczy/cat-catch): manifest detection, deep-search heuristics, filtering, and request-context ideas. Its [privileged bridge security history](https://github.com/xifangczy/cat-catch/issues/986) is also a warning to keep NOVA's bridge report-only.
- [VBrowser-Android](https://github.com/xm0625/VBrowser-Android) and [videosniffer](https://github.com/xm0625/videosniffer): M3U8/MP4 sniffing and download-pipeline architecture; GPL code remains study-only unless obligations are deliberately adopted.
- [sniffWebkit](https://github.com/kaihuang666/sniffWebkit): MIME/extension mismatch and disguised-media heuristics.
- [Android Request Inspector WebView](https://github.com/acsbendi/Android-Request-Inspector-WebView): POST/header visibility patterns missing from native `shouldInterceptRequest`.
- [yt-dlp generic extractor](https://github.com/yt-dlp/yt-dlp/blob/master/yt_dlp/extractor/generic.py): embedded media and structured page patterns.
- [hls.js](https://github.com/video-dev/hls.js), [Shaka Player](https://github.com/shaka-project/shaka-player), and [Video.js](https://github.com/videojs/video.js): player APIs that reveal manifest URLs.
- [RFC 8216](https://www.rfc-editor.org/rfc/rfc8216) and [DASH-IF reference material](https://dashif.org/): manifest semantics and edge cases.
- [Media3](https://developer.android.com/media/media3): playback, transformation, HLS/DASH parsing, and Android codec integration.

## Recommended next workflows

Priority order after the workflow-integrity pass:

1. Add an in-sheet “Played video” badge and detection provenance so users can see why a candidate was selected.
2. Add DRM/protected-stream messaging before Grab rather than failing only after selection.
3. Add subtitle and alternate-audio selection for HLS/DASH after manifest preflight.
4. Add download quality policy presets such as Best, Data saver, and Audio only.
5. Add encrypted-bundle export and import/share-to-vault (B1.5), restoring on another device with the recovery code.
6. Add a recycle bin with retention for Library and Vault deletes.
7. Consider a user-selected SAF destination only as a full URI-based worker/player migration; never fake it with an inert folder picker.
8. Add idle auto-lock options, and an on-demand vault integrity check. Recovery-code verify/regenerate is implemented in the B1 working tree.

## Integrity regression coverage

- JVM/Robolectric suite: 69 suites / 606 tests, including Room v11 migration, the encrypted vault engine (setup, keystore/recovery unlock, journal recovery, restore collision and failed-decrypt cleanup, legacy migration, broken reset, recovery verify/regenerate), the Media3 `DataSource` contract, the Library→Vault pending-move hand-off, public/Vault feed separation, iframe aggregation, play-first expiry, duplicate behavior, and task-specific PendingIntents.
- Android instrumentation: a real WebView fixture proves document-start hooks report distinct main/iframe inventories; a Compose activity test proves Vault sets and clears `FLAG_SECURE`.

## Primary code map

- Navigation and hand-offs: `app/src/main/java/com/nova/downloader/navigation/`
- Browser UI and source directory: `app/src/main/java/com/nova/downloader/feature/browser/`
- Page bridge and detection script: `app/src/main/java/com/nova/downloader/engine/extraction/NovaMediaBridge.kt`
- Network sniffer: `app/src/main/java/com/nova/downloader/engine/browser/MediaSniffer.kt`
- Download coordinator: `app/src/main/java/com/nova/downloader/engine/downloader/DownloadCoordinator.kt`
- Conversion: `app/src/main/java/com/nova/downloader/engine/conversion/`
- Download options: `app/src/main/java/com/nova/downloader/feature/download/DownloadOptionsSheet.kt`
- Downloads UI: `app/src/main/java/com/nova/downloader/feature/downloads/`
- Library: `app/src/main/java/com/nova/downloader/feature/library/`
- Vault storage: `app/src/main/java/com/nova/downloader/core/vault/` (`EncryptedVaultRepository`, `VaultSession`, `VaultStorage`, crypto package)
- Vault UI: `app/src/main/java/com/nova/downloader/feature/vault/`
- Player: `app/src/main/java/com/nova/downloader/feature/player/`
- Settings: `app/src/main/java/com/nova/downloader/feature/settings/`
