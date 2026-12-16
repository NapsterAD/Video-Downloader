# FFmpegKit LGPL-3.0 Dynamic Linking & Codec Notice

NOVA bundles the maintained LGPL-3.0 release of FFmpegKit (`dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`) for optional advanced media post-processing (MP3 via `libmp3lame`, Opus via `libopus`, custom audio bitrates, and burned captions via `libass`/`fontconfig`/`freetype`).

## Non-GPL Codec Posture

- **Artifact:** `dev.ffmpegkit-maintained:ffmpeg-kit-full:8.1.9`
- **Excluded GPL libraries:** This configuration does **not** include `-gpl` external libraries (`libx264`, `libx265`, `xvidcore`, `vid.stab`).
- **Active video & audio components used by NOVA:**
  - `libmp3lame` (LGPL) for `.mp3`
  - `libopus` (BSD-3-Clause) for `.opus`
  - Android MediaCodec hardware encoders (`h264_mediacodec`, `hevc_mediacodec`) with built-in LGPL `mpeg4` fallback when burning captions into `.mp4`
  - `libass` / `fontconfig` / `freetype` / `fribidi` / `harfbuzz` for subtitle overlay rendering paired with bundled SIL OFL Google Sans fonts (`app/src/main/res/font`)

## LGPL-3.0 Dynamic Linking & Source Offer

FFmpeg and FFmpegKit native libraries (`libffmpegkit.so`, `libavcodec.so`, `libavfilter.so`, `libavformat.so`, `libavutil.so`, `libswresample.so`, `libswscale.so`) are packaged as dynamically linked shared `.so` libraries inside the Android APK (`lib/<abi>/`), allowing end-users to inspect or replace compliant compatible shared library builds cleanly.

- **Corresponding upstream source code & build scripts:** [https://github.com/ffmpegkit-maintained/ffmpeg](https://github.com/ffmpegkit-maintained/ffmpeg) (release `8.1.9`)
- Users requesting written correspondence or archive links for the corresponding LGPL-3.0 library source bundled with any binary distribution receive the exact pinned release tag (`8.1.9`) and build configuration referenced above.
