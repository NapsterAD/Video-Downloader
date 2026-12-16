# Engine inspiration — granular takeaways from two OSS downloaders

Sources analyzed (cloned + code-read, 2026-11-20):
- **grabbit** (ChandraChaan/grabbit) — lean Kotlin engine, NewPipeExtractor-based, no yt-dlp binaries
- **AIO-Video-Downloader** (shibaFoss) — Java multi-engine: NewPipe + ytdlp + ffmpeg + aria2c

## Big decision this research supports

**NewPipeExtractor (pure JVM) as the primary site-extractor — NOT yt-dlp.**

grabbit proves YouTube extraction end-to-end without any .so/binary:
- Dependency: `com.github.TeamNewPipe:NewPipeExtractor:v0.26.5` (JitPack repo needed in settings.gradle)
- `NewPipe.init(OkHttpDownloader(), Localization("en","US"), ContentCountry("US"))`
- `StreamInfo.getInfo(ServiceList.YouTube, canonicalWatchUrl)` → title, thumbnail, duration, all streams
- Pure Kotlin, drops into NOVA's `ExtractorRegistry` as another `MediaExtractor`
- Multi-service out of the box: ServiceList = YouTube, SoundCloud, Bandcamp, PeerTube...

## From grabbit — 3-tier format model (YouTubeExtractor.kt)

Map every stream into exactly three user-facing kinds:
1. **Progressive** (video+audio muxed) — label "720p · video + audio" — always playable, download via HttpDownloadWorker
2. **DASH video-only + best audio paired, merged on device** — per resolution pick ONE video stream by
   codecRank: avc(0) < vp9(1) < av1(2) (phone muxers prefer H.264); pair m4a audio for mp4, webm audio for webm;
   label "1080p · MP4 · merged with audio"
3. **Audio-only** — sorted by averageBitrate, label "Audio · 128 kbps · M4A"

Data model additions needed in MediaFormat/DownloadTask (grabbit's MediaItem):
`audioUrl` (paired audio for merge), `groupKey` (one logical download = 2 streams),
`durationSec`, `thumbUrl`, `pageTitle`.

## From grabbit — AvMuxer.kt (NO ffmpeg merge!)

Platform `MediaExtractor` + `MediaMuxer` **stream-copy** (no re-encode):
- merge(videoPath, audioPath, outFd, webm flag) → MP4 or WebM with both tracks, rotation hint preserved
- remuxToMp4(tsPath, outFd) → HLS .ts → playable MP4 (fails gracefully if codecs don't fit)
- Progress callback 0→50% video copy, 50→100% audio copy
This replaces any ffmpeg-binary plan for the common case; NOVA's DownloadFiles muxer seam should
grow this implementation.

## From grabbit — UrlSniffer heuristics (port into MediaSniffer/MediaUrlClassifier)

1. **Ad-host ignore list** (doubleclick, googlesyndication, google-analytics, adservice) — never surface these as media
2. **googlevideo.com/videoplayback** → treat as YouTube stream, label properly
3. **Instagram/Facebook byte-range trick**: cdninstagram/fbcdn URLs with `bytestart`/`byteend`
   → rebuild the URL WITHOUT those params = full-file download URL
4. **Mime-in-query fallback**: extension-less CDN URLs → `mime=` or `type=` query param decides video/audio
5. Runs on WebView IO thread — must stay cheap/side-effect free (NOVA already follows this)

## From grabbit — NewPipeDownloader.kt (OkHttp bridge)

Implement `org.schabi.newpipe.extractor.downloader.Downloader` over OkHttp:
- forward method/headers/body, desktop UA, 429 → throw ReCaptchaException (UI can then suggest opening the page)

## From AIO — dual-extractor + self-update pattern

- `NewPipeLibraryManager` (primary) + `ytdlpWrapper/YtDlpLibraryManager` (fallback general engine)
- **Extraction rules rot**: AIO calls `YoutubeDL.getInstance().updateYoutubeDL(context, channel)` with an
  update channel setting (stable/nightly). Whichever extractor NOVA ships, add a library-version check +
  update path in settings; a downloader whose extractor is 6 months old is functionally dead.
- aria2c as download engine: skip — NOVA's OkHttp + parallel ranges + resume already covers this lighter.

## Mapping to NOVA (engine crew's implementation targets)

| NOVA file | Change inspired by |
|---|---|
| gradle/libs.versions.toml + settings.gradle | + JitPack repo, + NewPipeExtractor dep |
| engine/extraction/YoutubeExtractor.kt (NEW) | grabbit YouTubeExtractor (3-tier model, async via Dispatchers.IO) |
| engine/extraction/NewPipeDownloader.kt (NEW) | grabbit NewPipeDownloader (OkHttp bridge, ReCaptcha on 429) |
| engine/extraction/ExtractorRegistry.kt | route: direct/manifest first → NewPipe for known services |
| core/model/Models.kt (MediaFormat) | + audioUrl, groupKey, durationSec, thumbUrl |
| engine/downloader/AvMuxer.kt (NEW or extend DownloadFiles seam) | platform MediaMuxer stream-copy merge + TS remux |
| engine/browser/MediaSniffer.kt + MediaUrlClassifier | ad-hosts, IG/FB range-strip, mime-query fallback |
| settings (DataStore) | extractor lib version + update check |

## Non-goals (explicitly rejected)
- yt-dlp binaries as PRIMARY engine (heavy .so, packaging complexity) — revisit only as fallback if
  NewPipe coverage proves insufficient; AIO shows the update pattern if that day comes.
- aria2c — redundant with existing OkHttp engine.
