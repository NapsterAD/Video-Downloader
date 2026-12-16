# API and Boundary Contracts — NOVA

NOVA has **no backend API**. The contracts that matter are local seams and the
untrusted page bridge. External websites/CDNs are not contracted; extraction is
best-effort and must fail honestly.

## 1. Page bridge — `NovaMediaBridge`

The only JavaScript-to-native surface. It accepts a bounded JSON array; each entry
is either a URL string or an observation object.

```json
[
  "https://cdn.example/video.mp4",
  { "u": "https://cdn.example/stream.m3u8", "m": "application/vnd.apple.mpegurl" }
]
```

Rules:

| Rule | Limit / behaviour |
|---|---|
| Payload size | 32 KB maximum; larger payloads rejected |
| URL count | 50 per call |
| String length | 2 000 chars per URL/MIME |
| Scheme | `http` / `https` only; `javascript:`, `file:`, `data:`, `intent:` rejected |
| Native capability | None exposed; no file/network/exec methods |
| Transport | `WebMessageListener` preferred; legacy `@JavascriptInterface` only as fallback |
| Trust | Page content is untrusted; observations are candidates, not proof |

The bridge is not a general RPC. Adding a method requires a threat-model review and a
negative test.

## 2. Extractor seam

```kotlin
interface MediaExtractor {
    suspend fun extract(url: String, context: ExtractionContext): MediaCandidate?
}
```

Contract:

- Return `null` when the extractor does not support the URL or finds no media.
- Never throw for an ordinary unsupported page; map failures to a typed result.
- Normalise URLs, preserve query escaping/order, and attach only bounded metadata.
- The registry merges observations, prefers stronger evidence (MIME/body) and
  deduplicates by normalised URL.
- A candidate is not downloadable until validation/probe/preflight accepts it.

## 3. Download worker seam

```kotlin
interface DownloadWorker {
    suspend fun download(task: DownloadTask, onProgress: (Long, Long) -> Unit): Result
}
```

Contract:

- The task is already persisted in Room; the worker must not create a second queue.
- Write only inside the task's allowed root; use task-owned temp/sidecar files.
- Append only through `ResumeValidator` (206 + exact offset + identity match).
- Report progress monotonically; finalize only after the file is complete.
- Cancellation keeps resumable partials where safe; failure persists a typed reason.
- HLS/DASH output must report the actual final filename/MIME (e.g. `.ts` fallback).

## 4. Resume validator

```kotlin
sealed interface ResumeDecision {
    data object Append : ResumeDecision
    data object Restart : ResumeDecision
    data object Complete : ResumeDecision
}
```

Accept `Append` only when:

1. HTTP status is `206`;
2. `Content-Range` starts at the exact local byte count;
3. the response ETag or Last-Modified matches the stored identity;
4. the total size is consistent.

Otherwise `Restart` (discard partial) or fail explicitly. `416` with a complete local
file is `Complete`. This is a security/integrity boundary, not an optimisation.

## 5. MediaStore publish

`PublicMediaPublisher` inserts a pending row, writes/streams bytes, clears pending,
and returns the public URI. Rules:

- Video → `Movies/Nova`; audio → `Music/Nova` (MIME-selected).
- Collision-safe display names; never overwrite an existing public file.
- API 26–28 uses legacy storage permission; API 29+ uses scoped MediaStore.
- Delete/rename keep the MediaStore row consistent where the platform permits.
- Vault paths are never published or exposed through FileProvider.

## 6. Vault envelope

`noBackupFilesDir/vault/envelope.v1`:

- magic + format version;
- authenticated header (slot list, KDF/AEAD parameters) bound as AAD;
- slot records: Keystore slot and recovery slot, each a wrapped copy of the Tink
  keyset;
- fresh nonce per wrap; atomic temp→fsync→rename write;
- read-back and unwrap through both slots before `READY`;
- unknown version/corrupt envelope fails closed; never silently overwritten.

Item files: `<taskId>.nova`, Tink `AES256_GCM_HKDF_4KB`, AAD = item id + format
version. Plaintext length is stored in Room for playback/restore arithmetic.

## 7. Notification / MediaSession

- Notification actions are explicit PendingIntents with immutable flags.
- The service mirrors Room state; it does not own a task list.
- MediaSession is private (`exported=false`) and only exposes local/stream playback.
- Vault playback notifications must not contain the media title.

## 8. External service expectations

| Service | Contract | Failure behaviour |
|---|---|---|
| Websites / CDNs | No guaranteed schema; HTML/JSON/manifests can change | Detect/preflight may fail; report unsupported/junk |
| HLS | RFC 8216-style playlists; VOD only | Reject live/DRM/malformed; `.ts` fallback |
| DASH | MPD with SegmentTemplate/List; VOD | Reject unsupported layout; fail merge honestly |
| MediaStore | Android provider contract | Fall back/explain; never fake success |
| Android Keystore | Auth-bound key may be invalidated | Recovery-code path; explicit BROKEN state |

No provider terms, DRM or login-wall bypass is implemented or promised.
