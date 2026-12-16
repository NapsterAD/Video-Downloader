# Public storage and original audio tracks — 2026-12-01

Three deployment fixes requested after the first pass:

1. Download the video's **default audio language**, not the first dub the
   service happens to list.
2. Save finished files into a **public Nova folder** that Gallery can see, and
   show that location in Settings → Storage.
3. Make the **video title** the file identity Gallery shows.

## 1. Default audio language

NewPipe exposes every YouTube audio dub as an `AudioStream`. The first entry is
not guaranteed to be the video's own language. `AudioStream` also carries:

- `audioTrackId`
- `audioTrackName`
- `audioLocale`
- `audioTrackType` (`ORIGINAL`, `DUBBED`, `DESCRIPTIVE`, `SECONDARY`)

`NewPipeStreamInfoAdapter` now keeps all four fields in `SnapshotAudio`.
`NewPipeFormatMapper.primaryTrack()` uses this preference order:

1. `audioTrackType == ORIGINAL` — the uploader's own audio, matching the watch
   page.
2. `audioTrackId == null` — legacy services with one default track.
3. The first stream, as a last resort.

Only one track enters the tier builder, so merged and audio-only tiers never
advertise the same video twice in different languages. Tests in
`NewPipeAudioTrackTest` cover a dub listed before the original, the null-id
fallback, the first-track fallback, and duplicate suppression.

## 2. Public Nova folder

Workers still download into app-specific staging
(`getExternalFilesDir(DIRECTORY_MOVIES)` or `filesDir/downloads`). Scoped
storage does not allow the workers' `.part` sidecars and atomic renames inside
a public media folder, so staging stays private.

On completion `DownloadCoordinator.publishCompleted()` calls
`PublicMediaPublisher`:

- **Android 10+ (API 29+)**: insert a `MediaStore` row with
  `RELATIVE_PATH = Movies/Nova` (video) or `Music/Nova` (audio),
  `IS_PENDING = 1`, copy the finished bytes, then clear `IS_PENDING`. The row's
  `DATA` path becomes the canonical `destinationPath`; the staging copy is
  deleted only after the copy succeeds.
- **Android 8–9 (API 26–28)**: copy into
  `Environment.getExternalStoragePublicDirectory(...)/Nova` and run
  `MediaScannerConnection.scanFile`. This path needs `WRITE_EXTERNAL_STORAGE`,
  declared with `maxSdkVersion="28"` and requested from Settings → Storage.
- If publishing is unavailable (for example the legacy permission was denied),
  the download still completes in app storage instead of failing a transfer
  that already succeeded.

`FileProvider` gained explicit `Movies/Nova` and `Music/Nova` mappings so
sharing still works from the public location. The player keeps using
`Uri.fromFile`, which is valid because the app owns the MediaStore row.

A temporary instrumented probe (run on the Realme RMX3370, Android 13) proved
that a MediaStore-owned file in `Movies/NovaProbe` can be appended, renamed and
deleted through the `File` API. That is why the `DATA` path can stay canonical
instead of maintaining a second copy.

## 3. Title association

The publisher sets both:

- `DISPLAY_NAME` = sanitized video title + the real container extension.
- `TITLE` = the original video title.

MediaStore resolves same-name collisions with a numeric suffix; the coordinator
adopts the provider's actual file name so the Library row and the public file
never disagree. The staging name is no longer what Gallery shows.

Container-level `©nam` metadata is intentionally not rewritten: doing so would
require a full remux of every ORIGINAL download. MediaStore `TITLE` plus the
display name covers Gallery, Files and the share sheet without touching the
streams.

A user rename is a filesystem operation. MediaStore keeps `DISPLAY_NAME` and
`DATA` current on its own, so Gallery, Files and the share sheet follow the new
name. Android 13's MediaProvider treats `TITLE` as insert-time metadata: an
instrumented probe updated `IS_FAVORITE` and `IS_PENDING` by item URI
successfully (1 row each) while `TITLE` updates returned 0 rows, both in and out
of `IS_PENDING`; the same held for the audio row. `updateTitle()` therefore
remains a best-effort refresh for older releases. New downloads still insert
the correct `TITLE`, and the app's own Library keeps the authoritative title in
Room.

Downloads created before this change remain in app-specific storage and are not
migrated automatically; they still play from the app. Migration was left out of
this pass because the app has no shipped install base yet. New downloads and
vault restores use the public folder.

## 4. Settings → Storage

The storage card now reports the shared volume (where downloads actually land)
instead of `filesDir`, and adds:

- the location (`Movies/Nova · audio in Music/Nova`),
- an **Open** row that launches the system Files app at `Movies/Nova`,
- a **Gallery sees finished downloads automatically** note,
- an **Allow storage access** row on API 26–28 only, wired to the runtime
  permission request.

## Files

- `core/common/PublicMediaPublisher.kt` — MediaStore/legacy publisher.
- `engine/downloader/DownloadCoordinator.kt` — publish on completion.
- `engine/downloader/DownloadModule.kt` — Hilt binding.
- `engine/extraction/NewPipeFormatMapper.kt` — track fields and preference.
- `engine/extraction/NewPipeStreamInfoAdapter.kt` — live track mapping.
- `core/vault/VaultRepository.kt` — restore into `Movies/Nova` and re-index.
- `feature/settings/SettingsScreen.kt`, `SystemSettings.kt`, `strings.xml` —
  location, open-folder and permission UI.
- `AndroidManifest.xml`, `res/xml/file_paths.xml` — legacy permission and
  public FileProvider paths.
- `test/.../NewPipeAudioTrackTest.kt` — language-selection tests.

## Verification

### Gates

- `:app:testDebugUnitTest` — **56 suites, 511 tests, 0 failures, 0 errors,
  0 skipped**.
- `:app:assembleDebug` — **success**; `app-debug.apk` **35,097,121 bytes**.
- `:app:lintDebug` — **0 errors, 226 warnings, 4 hints**.

### Device run (Realme RMX3370, Android 13 / API 33)

Final build installed with `adb install -r`. Two public test clips were
downloaded — `https://download.samplelib.com/mp4/sample-5s.mp4` (video) and
`https://download.samplelib.com/mp3/sample-3s.mp3` (audio). The metadata-only
YouTube links were not downloaded.

- **Publish:** `Movies/Nova/Sample 5s.mp4`, 2,848,208 bytes. MediaStore row
  `_display_name=Sample 5s.mp4`, `title=Sample 5s`,
  `relative_path=Movies/Nova/`, `is_pending=0`,
  `owner_package_name=com.nova.downloader`. App staging
  (`Android/data/.../files/Movies`) was empty after completion.
- **Downloads UI:** Done `1` for the video; row
  `Sample 5s — 2.7 MB · MP4 · Just now`.
- **Audio publish:** `Music/Nova/Sample 3s.mp3`, 52,079 bytes. MediaStore audio
  row `_display_name=Sample 3s.mp3`, `title=Sample 3s`,
  `relative_path=Music/Nova/`, `is_pending=0`, same owner. Downloads then showed
  Done `2`, and the Library counted one video plus one audio item.
- **Gallery:** Gallery Go lists a public `Nova` folder containing the 0:05
  video (December grouping), with the same 2.8 MB total. Capture:
  `docs/screenshots/gallery_nova_2026-12-01.png`. Gallery apps index photos
  and video, not audio; the MP3 is published to `Music/Nova` for music apps
  and Files.
- **Settings → Storage:** `20.8 GB free of 225.4 GB`, `NOVA 2.8 MB`,
  `Downloads folder — Movies/Nova · audio in Music/Nova`, and
  "Gallery sees finished downloads automatically." The API ≤28 permission row
  correctly stays hidden on API 33.
- **Folder row:** opens Files directly at `Movies/Nova` (direct
  `com.android.documentsui` intent with `CLEAR_TOP`, no chooser) even when Files
  was warm at another folder.
- **Rename:** the player dialog renamed the file to
  `Movies/Nova/Sample 5s Renamed.mp4`; MediaStore `_display_name` and `_data`
  followed immediately. `TITLE` stayed at the publish-time value — see the
  platform note above.
- **Delete:** the player's delete dialog removed the file and its MediaStore row;
  Downloads returned to zero done items.
- **Share:** the system share sheet received `Sample 5s Renamed.mp4` through
  `FileProvider` from the public path.
- **Duplicate title:** choosing **Download again** from the "You already have
  this video" dialog kept the existing file and published
  `Movies/Nova/Sample 5s (1).mp4` (2,848,208 bytes) with its own MediaStore row,
  so a re-download never overwrites an earlier file. The duplicate was deleted
  from the player afterwards, leaving the original video and audio test files.
- **Vault move:** `Movies/Nova` became empty and the MediaStore row disappeared;
  the source moved to `files/vault/Sample 5s.mp4` (2,848,208 bytes,
  `.nomedia` present). Library showed the vault count `1` and no public row.
- **Vault restore:** `AndroidVaultRepository.restore()` returned `Success` to
  `Movies/Nova/Sample 5s.mp4` (2,848,208 bytes, Room `vaulted=false`), and a
  fresh MediaStore row (`_id=1000067161`, `title=Sample 5s`,
  `relative_path=Movies/Nova/`) was created by the scan.
- **Uninstall survival:** after an instrumented test uninstalled the app, the
  public `Movies/Nova/Sample 5s.mp4` and its MediaStore row were still present.
  The file is not tied to app-private storage.
- **Audio-language selection:** covered by the four `NewPipeAudioTrackTest`
  cases. A live multi-dub download is still outstanding; see the caveat below.

### Caveats

- The live multi-audio fixture (for example a Hindi-original video with an
  English dub) has not been downloaded on-device. Track selection is proven by
  unit tests and the NewPipe metadata mapping, not by a real dual-audio file.
- The API 26–28 legacy path (public copy plus `WRITE_EXTERNAL_STORAGE` and a
  media scan) is implemented and lint-clean but was not exercised on hardware;
  the available test device runs Android 13.
- Beeg/Txxx live end-to-end checks remain user-side because the assistant does
  not fetch adult URLs.
- Vault screenshots are impossible by design: the vault window sets
  `FLAG_SECURE`, so `adb screencap` returns an empty frame while it is open.
