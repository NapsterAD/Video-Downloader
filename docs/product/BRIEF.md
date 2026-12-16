# Product Brief — NOVA

**Status:** Baseline, derived from the shipped tree at `78c0120` + uncommitted B1
work. Owner sign-off is the one open governance item.
**Date:** 2026-12-02
**Risk profile:** B (Moderate) — public app, untrusted web content, local media,
privacy-sensitive Vault. Not a payments or safety-critical product.

## One sentence

NOVA lets an Android user browse, detect and download web media into a durable,
resumable local library, with an encrypted Vault for private items.

## Target users

| User | Goal | Frequency | Constraints |
|---|---|---|---|
| Primary: phone-first media collector | Save a video/audio file from a page without a desktop | Daily–weekly | Mobile data, battery, Android background limits, changing sites |
| Secondary: privacy-conscious user | Keep selected files out of Gallery and other apps | Occasional | Understands that Vault is not forensic protection |
| Secondary: power user | Control queue, quality, container, Wi-Fi policy | Weekly | Wants honest failure states, not silent retries |

## Problem

Mobile browsers expose media inconsistently: progressive URLs, HLS/DASH manifests,
blob/MSE playback, signed CDN links and login walls. A share sheet or a naive
"long-press save" loses the file, corrupts on resume, or saves an HTML error page.
Users need one place that detects the real stream, downloads it durably, and tells
the truth when it cannot.

## Job to be done

> When I find a video or audio item on a site, I want to save it to my phone and be
> confident it is complete and playable, even if the network drops or the app is
> killed, without exposing private files to Gallery.

## Why this product

- Existing downloader apps often bundle opaque runtimes, show ads, or claim site
  coverage they cannot deliver. NOVA keeps a small Kotlin engine, explicit
  supported paths and honest failure states.
- Android's own share/save flow does not handle adaptive manifests, verified
  resume, or a private vault.
- The repository already contains a working engine, UI and test suite; the gap is
  process discipline and release evidence, not a new product idea.

## Success metrics

| Metric | Definition | Current evidence | Target |
|---|---|---|---|
| Verified download completion | Completed file passes size/integrity checks after pause/restart | Device MD5 matches source (RELEASE_CHECKLIST) | No regression |
| Resume correctness | No append without matching offset + identity | `ResumeValidatorTest`, `HttpDownloadWorkerTest` | 100% of resume paths |
| Detection precision on fixtures | Correct candidate, no segment/junk rows | `MediaSnifferTest`, `CandidateProberTest` | No known fixture regression |
| Crash-free core journey | Launch → browse → detect → download → play | 584-test gate + device passes | No release-blocking crash |
| Vault confidentiality | No plaintext vault bytes in public storage/backup/logs | Vault tests + API 33 device pass | No regression; API 26–28 pending |
| Accessibility | 200% text, TalkBack labels, AA contrast | Device screenshots + P2 audit | No clipping/overlap |

Metrics that are **not** established: cold-start time, frame timing, battery per
hour, real-site success rate. Do not claim them until measured.

## Scope

**Must have (shipped baseline):** browser + tabs, multi-layer detection, verified
resume queue, HLS/DASH, public publish, library/player, settings, encrypted Vault.

**Should have:** batch downloads, conversion profiles, audio extraction, vault
recovery-code verification/regeneration, encrypted export.

**Later:** direct-to-vault downloads, SAF folder choice, encrypted backup bundle,
recycle bin, speed limit, subtitles, API 26–28 verification.

**Non-goals:** DRM bypass, live-stream recording, login-wall circumvention, a
bundled Python/FFmpeg runtime, cloud accounts/sync, root/forensic Vault claims,
ad-supported distribution.

## Constraints and dependencies

- Android only; `minSdk 26`, `compileSdk/targetSdk 36`, Kotlin 2.2.21, AGP 8.13.2,
  JDK 21, Gradle 8.14.3.
- Android 15+ `dataSync` foreground-service limits and Android 16 job quotas are
  not bypassed; Room + verified resume is the recovery mechanism.
- NewPipeExtractor is GPL-3.0; use is covered by owner-supplied permission and
  requires notices/source obligations in a release.
- The app has no backend, so authorization is local (file ownership, Vault gate),
  not account-based.
- Distribution channel is not decided; Play policy for `MANAGE_EXTERNAL_STORAGE`
  is unresolved.

## Build / reuse / defer decision

Build: the Kotlin engine and Compose UI (already present). Reuse: Android Media3,
OkHttp, Room, Tink, NewPipeExtractor. Defer: yt-dlp runtime, FFmpeg, cloud sync.
No new dependency is justified without a measured gap.

## Assumptions (unvalidated)

- Users accept app-owned/public media folders rather than a full file manager.
- The tested site set is representative enough for the supported route matrix.
- A future Play release will remove or justify all-files access.
- The owner will supply production signing material before distribution.

## Open questions

1. Is `MANAGE_EXTERNAL_STORAGE` part of the product, or should it be removed?
2. Which distribution channel (Play, direct APK, F-Droid) governs policy?
3. What are the owner-approved startup/performance budgets?
4. Is API 26–28 support a release requirement or best-effort?
5. Should encrypted export/import ship before the first public release?
