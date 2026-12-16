# System Design — NOVA

**Status:** Baseline, matching the single-module Android implementation.
**Related:** `ARCHITECTURE.md` (detailed engine narrative), [DOWNLOAD_MUX_CONVERSION_PIPELINE.md](DOWNLOAD_MUX_CONVERSION_PIPELINE.md),
[DATA_MODEL.md](DATA_MODEL.md), [API_CONTRACTS.md](API_CONTRACTS.md), ADRs in `docs/architecture/adr/`.

## Context

```mermaid
flowchart LR
  User[Device user] --> App[NOVA Android app]
  App --> Web[Websites / CDNs]
  App --> MediaStore[Android MediaStore]
  App --> Keystore[Android Keystore]
  App --> Files[App-private files]
  App --> Notif[Notification / MediaSession]
  App --> System[System credential sheet]
```

No backend, account service, analytics endpoint or remote config exists. The network
is untrusted; the page is untrusted; the device OS is the trust anchor.

## Containers / layers

| Layer | Packages | Responsibility | Depends on |
|---|---|---|---|
| Presentation | `feature/*`, `navigation`, `core/designsystem` | Compose screens, ViewModels, navigation, state rendering | Domain, engine seams |
| Application/domain | `core/model`, `core/common`, ViewModels | Rules: URL safety, duplicate identity, failure kinds, formats | No Android UI |
| Engine | `engine/extraction`, `engine/browser`, `engine/downloader`, `engine/hls`, `engine/dash`, `engine/conversion`, `engine/muxer` | Detection, manifest parsing, transfers, muxing | OkHttp, Media3, Android platform |
| Platform adapters | `core/database`, `core/datastore`, `core/network`, `core/vault`, `core/common/PublicMediaPublisher` | Room, DataStore, connectivity, Keystore/Tink, MediaStore | Android SDK |
| Harness | `scripts/`, `harness/`, `tasks/` | Reproducible checks and agent boundaries | Gradle, PowerShell, docs |

The project is a **modular monolith** in one `:app` module. Feature packages mirror
future Gradle modules; splitting is deferred until a measured need. This avoids
premature module ceremony while keeping dependency direction explicit.

## Key flows

### Detection → options → enqueue

```mermaid
sequenceDiagram
  participant W as WebView/Page
  participant B as NovaMediaBridge
  participant VM as BrowserViewModel
  participant R as ExtractorRegistry
  participant P as Preflight
  participant S as Options sheet
  participant C as DownloadCoordinator
  W->>B: bounded observations (URL, MIME, headers)
  B->>VM: validated candidates
  VM->>R: normalise/merge/dedupe
  R->>P: HLS/DASH preflight
  P-->>S: downloadable VOD or blocked reason
  S->>C: confirmed task (URL + profile)
  C->>C: Room insert before network
```

### Transfer

```mermaid
stateDiagram-v2
  [*] --> QUEUED
  QUEUED --> CONNECTING
  CONNECTING --> DOWNLOADING
  DOWNLOADING --> PAUSED: user pause
  PAUSED --> QUEUED: resume
  DOWNLOADING --> WAITING_FOR_NETWORK: policy/network loss
  WAITING_FOR_NETWORK --> QUEUED: allowed network
  DOWNLOADING --> FAILED
  FAILED --> RETRY_WAIT: retryable
  RETRY_WAIT --> QUEUED
  DOWNLOADING --> VERIFYING
  VERIFYING --> COMPLETED: file valid
  VERIFYING --> FAILED: integrity failure
  QUEUED --> CANCELLED
  PAUSED --> CANCELLED
  RUNNING --> CANCELLED
```

The persisted Room status is authoritative. The foreground service and UI mirror
it; they do not own a second queue.

### Vault move

```mermaid
sequenceDiagram
  participant UI as Vault/Library
  participant V as EncryptedVaultRepository
  participant F as Files
  participant DB as Room
  UI->>V: move(taskId)
  V->>F: encrypt source -> tmp/<id>.part
  V->>F: verify + rename files/<id>.nova
  V->>DB: commit vaulted/storage_format/plaintext_size
  V->>F: delete plaintext
  V->>DB: remove MediaStore row / notification
  Note over V: journal bridges crash windows
```

## Boundaries and dependency rules

1. Presentation never writes files or talks to OkHttp directly; it calls a
   repository/coordinator seam.
2. Domain models do not import Compose or Android UI types.
3. The page bridge exposes one bounded data contract; it is not a general JS
   interface.
4. Vault crypto is pure Kotlin except the Keystore wrapper; it is JVM-testable.
5. Public publishing goes through MediaStore, not raw paths.
6. The foreground service is a mirror, not a second scheduler.

## Concurrency and cancellation

- At most the user-configured number of transfers run, clamped to
  `DownloadCoordinator.MAX_CONCURRENT` (2); the UI setting is 1–3.
- HLS/DASH fetch bounded batches (4) and append in playlist order.
- A per-task mutex prevents move/restore/extract racing on the same row.
- Cancellation closes streams, keeps resumable partials where safe, and removes
  only task-owned temp files.
- `DownloadCoordinator` reconciles interrupted work on startup.

## Failure behaviour

| Failure | Control | User-visible result |
|---|---|---|
| Network loss | Room state + wait reason | Waiting for Wi-Fi/retry |
| Server ignores Range | Restart from zero | No corruption; progress resets |
| Identity change | Discard partial + restart | No corruption |
| Junk HTML/JSON | `MediaResponseGuard` | Failed as junk; no file |
| Storage full | Fail at write; keep row | Storage reason; free space first |
| Process death | Reconcile Room | Task resumes/requeues |
| HLS remux failure | Keep `.ts` honestly | TS file + MIME, not fake MP4 |
| DASH merge failure | Fail task | Clear merge error |
| Keystore loss | Recovery-code path | Unlock or explicit broken state |
| Vault crash mid-move | Journal reconciliation | Plaintext or ciphertext, never both claimed |

## Security boundaries

- **Page → bridge:** untrusted JSON, size/count caps, http(s) only, no native
  handles.
- **Engine → network:** user-initiated URLs, Referer/cookie replay for the detected
  page; no arbitrary native fetch surface. App-initiated fetches pass
  `PrivateAddressGuard` (default-deny for loopback/LAN/link-local/metadata, explicit
  Settings opt-in); WebView browsing is a separate, unfiltered browser surface.
- **App → public storage:** MediaStore insert; no path traversal.
- **Vault → UI:** system credential + Keystore-wrapped keyset; `FLAG_SECURE`;
  excluded from backup.
- **Agent → repo:** harness policies, path boundaries, no production credentials.

## Resource budgets

No approved startup/frame/battery budget exists (NFR-PERF-001). Build size and test
duration are observed, not targets. Do not optimize against invented numbers.

## Deployment topology

Single APK, local-only data. Release is an Android artifact; there is no server
rollout. Recovery is reinstall/upgrade plus Room migration; Vault recovery requires
the recovery code. See `docs/operations/DEPLOYMENT.md` and `RECOVERY.md`.
