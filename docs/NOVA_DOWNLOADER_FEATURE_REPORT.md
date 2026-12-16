# NOVA Feature Gaps From GitHub References

22 November 2026 · Compared with the current NOVA source

**Start with three changes:** consolidate Browser download controls, keep paired audio intact in batch downloads, and add recovery for expired media links. NOVA already has the main download and playback features. The backlog below lists the specific changes still needed.

## Already in NOVA

| Area | Present in the app |
| --- | --- |
| Browser | WebView media detection, DOM bridge, dedicated site parsers, optional NewPipe extraction, subresource ad blocking, bookmarks, history, find in page, desktop mode and a default search-engine setting. [Browser][nova-browser] · [Search settings][nova-browser-settings] · [Registered parsers][nova-extract] |
| Download options | Android share-in and pasted links, a navigation-level format sheet, real audio/video choices, a default selected stream, **More formats**, measured and estimated sizes, stream preview, and batch enqueue for selected formats. [Shared link flow][nova-shared] · [Sheet entry][nova-nav] · [Format sheet][nova-sheet] · [Preview][nova-preview] · [Batch][nova-batch] |
| Transfers | Persistent Room queue, per-task pause/resume/retry, clear finished history, Wi-Fi-only and background controls, notifications, transfer progress, HTTP ranges and HLS/DASH handling. Existing-file collisions are handled by suffixing the destination name. [Downloads][nova-downloads] · [Coordinator][nova-coordinator] · [HTTP worker][nova-http] · [HLS parser][nova-hls] |
| Library | Search and media filters, sorting by recent/name/size, cached video thumbnails, playback, share, audio extraction and move to Vault. The player also offers title rename. [Library actions][nova-library] · [Thumbnail cache][nova-thumbnails] · [Title rename][nova-rename] |
| Playback and privacy | In-app playback, background audio, remote preview resume position and a Vault for saved files with device authentication on phones with a secure lock. [Background playback][nova-playback] · [Preview resume][nova-preview-resume] · [Vault][nova-vault] |

## Fixes to existing features

| Priority | Actual change | Acceptance check |
| --- | --- | --- |
| First | **One Save video action.** The preview card and floating button currently open the same sheet. Replace the duplicate controls with one contextual action for the active tab's verified main media. Keep navigation and errors from receiving delayed media from a previous page. The deep extractor already checks the current URL, so extend ownership to the sniffing and DOM paths and account for two tabs with the same URL. [NOVA controls][nova-browser] · [Candidate state][nova-browser-state] · [QuickTube video gate][qt-filter] | Video page shows one action. A listing with muted previews, a failed page, and an old response from another tab leave the current action clear. |
| First | **Keep paired audio in batch downloads.** The single-download path passes the paired audio URL. The batch path enqueues the video URL without it. Use the same format-to-task mapping for both. [Single enqueue][nova-single] · [Batch enqueue][nova-batch] | A selected video-plus-audio format produces the same playable result through single and batch enqueue. |
| First | **Validate remaining resume cases.** Existing HTTP/HLS support can be hardened by using the full object total from Content-Range when the task has no known total and checking the bounds and length of ranged HLS responses, including initialization ranges. [HTTP worker][nova-http] · [HLS parser][nova-hls] · [HLS worker][nova-hls-worker] | Bounded HTTP responses and HLS byte ranges produce the expected bytes. An incorrect range fails before the file is published. |
| Next | **Distinguish connecting from downloading.** The UI already has progress, rate and ETA display paths. Update the persisted transfer state when bytes arrive, and expose **Waiting for Wi-Fi** or **Retrying in…** when the scheduler can supply those reasons. [Worker state][nova-worker-status] · [Downloads][nova-downloads] | Connecting changes to Downloading when data starts. Rate and ETA appear from valid samples, and failed work stays out of the active count. |
| Next | **Fix the format-sheet handoff to preview.** The preview callback navigates to Player while the shared candidate still drives the modal. Hide the sheet during preview and restore the full selection on return. Improve the existing failure actions and label a batch total as estimated when any selected size is estimated. [NOVA sheet host][nova-nav] · [Format sheet][nova-sheet] · [Seal picker state][seal-state] · [YTDLnis format guidance][ytd-formats] | Player opens clear of the sheet. Back restores the selection and More formats state. A batch containing an estimated size also shows an estimated total. |
| Next | **Make Completed downloads quicker to open.** Library already plays files and offers item actions. In Downloads, tapping a completed row opens Details and Remove has a prominent button. Give playable completed files a direct **Play** action and put destructive actions in the menu. [Completed row][nova-completed] · [Library actions][nova-library] | Play opens a valid local file in one tap. A missing file gives a useful recovery action. |

## New capabilities worth adding

| Priority | Feature | Scope |
| --- | --- | --- |
| First | **Refresh expired media links** | Re-resolve the saved source page for the same item and format. If identity and range validation allow it, resume the partial file. Otherwise offer a clean restart. Current Retry requeues the stored link. [NOVA coordinator][nova-coordinator] · [Resume validator][nova-resume] · [XDM recovery][xdm-recovery] |
| Next | **Resume or open a duplicate** | Pending URLs already deduplicate. Add a visible **Resume existing** or **Open existing** choice for a matching paused/completed item with valid local data. Offer **Download again** explicitly. [NOVA coordinator][nova-coordinator] · [XDM duplicate flow][xdm-recovery] |
| Next | **Editable New Tab pins** | Replace the fixed **More** shortcut with **Add shortcut** and allow rename, reorder and remove. Search-engine selection already exists in Browser Settings. A compact address-bar switcher is optional. [NOVA New Tab][nova-new-tab] · [MaterialYouNewTab shortcuts][mynt-pin] · [Search routing reference][mynt-search] |
| Next | **Player controls** | Add a seek bar, playback speed and a distinct **Listen in background** mode that can disable video rendering. Show adaptive resolution, audio or subtitle selection only when real alternatives exist. [NewPipe playback actions][np-router] · [LibreTube audio mode][lt-audio] · [LibreTube track selection][lt-quality] |
| Next | **Specific URL gaps** | Add Instagram share paths, Reddit share links and Dailymotion embed/player URLs to existing handlers. Evaluate Pinterest video pins and Streamable as additions after the current link variants are covered. [Cobalt URL rules][cobalt-routes] · [Dailymotion matcher][ytdlp-dm] |
| Next | **Batch management beyond enqueue** | Group variants by actual media item, show progress for the batch and support retry of eligible failed items. NOVA already enqueues a list of selected streams. Add remote playlist enumeration or bulk editing only where item lists are available. [NOVA batch][nova-batch] · [YTDLnis playlists][ytd-playlists] · [YTDLnis queue][ytd-queue] |
| Separate feature | **Private browser tabs** | Isolate session cookies, cache, history, recent tabs and extractor context. Device authentication can then protect access to the private tabs. Treat downloads and their notifications as explicit privacy decisions. Existing Vault is for files. [Aurex private lock][au-lock] · [Android WebView profiles][android-profiles] |
| Separate feature | **Per-site permission and shield controls** | Show the requesting origin for camera, mic and location, with **Allow once**, **Deny** and revocation for remembered grants. Add a per-site exception to the existing blocker for playback compatibility. Aurex's OS permission bridge can grant a web request after app permission already exists. NOVA needs its own origin decision. [Aurex permission flow][au-perms] · [Aurex blocking][au-block] · [Android WebView permission handling][android-perms] |

## Ideas to consider later

- **Download scheduling and segment checkpoints.** User-selected times and charging constraints are different from existing retry backoff and Wi-Fi settings. HLS currently recreates the partial file after interruption, so per-segment checkpoints could help long transfers. Measure disk space and retry behavior before increasing parallelism. Live recording would need elapsed time and a **Stop and save** action. [HLS restart][nova-hls-restart] · [YTDLnis scheduling][ytd] · [SuperX stream types][super]
- **Optional file tools.** Consider folder export, reversible trash, trim, subtitle export, chapters, physical filename editing and audio language selection. NOVA already has file sharing, library title rename and audio extraction. [YTDLnis editing][ytd] · [QuickTube features][qt]
- **Player and Browser extras.** An in-app mini-player, real multi-item playback queue, local-file resume position, repeat/shuffle, reader mode, popup controls and custom gestures are independent additions. These can sit behind secondary controls. [QuickTube architecture][qt-arch] · [Aurex features][au]
- **Additional extraction runtime.** The Android wrapper behind dvd exposes a metadata API. A separate evaluation can measure coverage, APK size, latency and cancellation. Start with the native route gaps above. [dvd][dvd] · [Android metadata API][ytandroid]

## What to verify on device

1. Test the Browser action across a listing, direct video, redirect, error and rapid tab switch while a download is active.
2. Verify pause/retry after app restart and refresh using both the same media and different media with the same size. Compare output bytes and check that audio and video play.
3. Check the main flow at large font scale and profile tab changes on a physical device with a release build.
4. For each added URL handler, record URL recognition, format resolution, transfer and playable output separately. Upstream's own published run is a reminder that a source listing cannot stand in for these results. [QuickTube verification][qt-tests]
5. For private tabs, test ordinary and private sessions in parallel, closing the last private tab, restart, and permission denial or revocation. Check that history and download suggestions do not expose private activity.

[nova-browser]: ../app/src/main/java/com/nova/downloader/feature/browser/BrowserScreen.kt#L426
[nova-browser-settings]: ../app/src/main/java/com/nova/downloader/feature/browser/BrowserSettingsScreen.kt#L109
[nova-extract]: ../app/src/main/java/com/nova/downloader/engine/extraction/ExtractionModule.kt#L66
[nova-shared]: ../app/src/main/java/com/nova/downloader/navigation/NovaSharedViewModel.kt#L116
[nova-nav]: ../app/src/main/java/com/nova/downloader/navigation/NovaNavHost.kt#L490
[nova-sheet]: ../app/src/main/java/com/nova/downloader/feature/download/DownloadOptionsSheet.kt#L140
[nova-preview]: ../app/src/main/java/com/nova/downloader/navigation/NovaSharedViewModel.kt#L236
[nova-batch]: ../app/src/main/java/com/nova/downloader/navigation/NovaSharedViewModel.kt#L261
[nova-downloads]: ../app/src/main/java/com/nova/downloader/feature/downloads/DownloadsScreen.kt#L183
[nova-coordinator]: ../app/src/main/java/com/nova/downloader/engine/downloader/DownloadCoordinator.kt#L88
[nova-http]: ../app/src/main/java/com/nova/downloader/engine/downloader/HttpDownloadWorker.kt#L156
[nova-hls]: ../app/src/main/java/com/nova/downloader/engine/hls/HlsPlaylistParser.kt#L92
[nova-library]: ../app/src/main/java/com/nova/downloader/feature/library/LibraryScreen.kt#L275
[nova-thumbnails]: ../app/src/main/java/com/nova/downloader/feature/library/VideoThumbnailLoader.kt#L29
[nova-rename]: ../app/src/main/java/com/nova/downloader/feature/player/PlayerScreen.kt#L737
[nova-playback]: ../app/src/main/java/com/nova/downloader/feature/player/PlaybackService.kt#L61
[nova-preview-resume]: ../app/src/main/java/com/nova/downloader/feature/player/PlayerScreen.kt#L229
[nova-vault]: ../app/src/main/java/com/nova/downloader/feature/vault/VaultScreen.kt#L104
[nova-browser-state]: ../app/src/main/java/com/nova/downloader/feature/browser/BrowserViewModel.kt#L175
[qt-filter]: https://github.com/devgalib/QuickTube/blob/cba42694f4a7138f471baeeb77c8537a610f34fe/feature/browser/src/main/java/com/edureminder/quicktube/feature/browser/BrowserViewModel.kt#L191-L225
[nova-single]: ../app/src/main/java/com/nova/downloader/navigation/NovaSharedViewModel.kt#L301
[nova-hls-worker]: ../app/src/main/java/com/nova/downloader/engine/hls/HlsDownloadWorker.kt#L184
[nova-worker-status]: ../app/src/main/java/com/nova/downloader/engine/downloader/DownloadCoordinator.kt#L259
[seal-state]: https://github.com/JunkFood02/Seal/blob/main/app/src/main/java/com/junkfood/seal/ui/page/downloadv2/configure/DownloadDialogViewModel.kt#L136-L166
[ytd-formats]: https://ytdlnis.org/docs/guides/formats
[nova-completed]: ../app/src/main/java/com/nova/downloader/feature/downloads/DownloadsScreen.kt#L1189
[nova-resume]: ../app/src/main/java/com/nova/downloader/engine/downloader/ResumeValidator.kt
[xdm-recovery]: https://github.com/itsolaph/xdm#expired-links
[nova-new-tab]: ../app/src/main/java/com/nova/downloader/feature/browser/BrowserScreen.kt#L1178
[mynt-pin]: https://github.com/prem-k-r/MaterialYouNewTab/blob/main/scripts/shortcuts.js#L646-L735
[mynt-search]: https://github.com/prem-k-r/MaterialYouNewTab/blob/main/scripts/search.js#L215-L239
[np-router]: https://github.com/TeamNewPipe/NewPipe/blob/dev/app/src/main/java/org/schabi/newpipe/RouterActivity.java
[lt-audio]: https://github.com/libre-tube/LibreTube/blob/master/app/src/main/java/com/github/libretube/ui/fragments/PlayerFragment.kt#L724-L743
[lt-quality]: https://github.com/libre-tube/LibreTube/blob/master/app/src/main/java/com/github/libretube/ui/views/CustomExoPlayerView.kt#L917-L951
[cobalt-routes]: https://github.com/imputnet/cobalt/blob/main/api/src/processing/service-config.js
[ytdlp-dm]: https://github.com/yt-dlp/yt-dlp/blob/master/yt_dlp/extractor/dailymotion.py#L94-L108
[ytd-playlists]: https://ytdlnis.org/docs/guides/playlists/
[ytd-queue]: https://github.com/deniscerri/ytdlnis/blob/main/app/src/main/java/com/deniscerri/ytdl/database/viewmodel/DownloadViewModel.kt#L722-L820
[au-lock]: https://github.com/aman-nitb-cse/Aurex-Browser/blob/fe71ab721dc7a72a077f70501e89d0f9ce54aa7b/app/src/main/java/com/aurex/browser/BrowserState.kt#L2704-L2761
[android-profiles]: https://developer.android.com/reference/androidx/webkit/ProfileStore
[au-perms]: https://github.com/aman-nitb-cse/Aurex-Browser/blob/fe71ab721dc7a72a077f70501e89d0f9ce54aa7b/app/src/main/java/com/aurex/browser/BrowserState.kt#L4252-L4298
[au-block]: https://github.com/aman-nitb-cse/Aurex-Browser/blob/fe71ab721dc7a72a077f70501e89d0f9ce54aa7b/app/src/main/java/com/aurex/browser/BrowserState.kt#L3888-L3909
[android-perms]: https://developer.android.com/develop/ui/compose/migrate/interoperability-apis/wrap-webview-in-compose#handle-web-permissions-in-compose
[nova-hls-restart]: ../app/src/main/java/com/nova/downloader/engine/hls/HlsDownloadWorker.kt#L70
[ytd]: https://github.com/deniscerri/ytdlnis#-features
[super]: https://github.com/alexch33/super-video-downloader#features
[qt]: https://github.com/devgalib/QuickTube#features
[qt-arch]: https://github.com/devgalib/QuickTube/blob/main/docs/ARCHITECTURE.md
[au]: https://github.com/aman-nitb-cse/Aurex-Browser
[dvd]: https://github.com/yausername/dvd
[ytandroid]: https://github.com/yausername/youtubedl-android#get-stream-info
[qt-tests]: https://github.com/devgalib/QuickTube#site-support
