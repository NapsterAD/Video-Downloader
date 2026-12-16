# Data Model — NOVA

**Storage:** one Room database (`nova.db`, schema v11) plus Preferences DataStore.
No server database. All data is device-local.

## Room entity: `downloads`

| Column | Type | Meaning / invariant |
|---|---|---|
| `id` | TEXT PK | Stable task id; also the Vault ciphertext filename |
| `title` | TEXT | Display title; not a unique key |
| `source_url` | TEXT | User/detected source |
| `resolved_url` | TEXT | Final downloadable URL after redirects/refresh |
| `page_url` | TEXT? | Referer/page context; nullable for legacy/direct |
| `audio_url` | TEXT? | Paired audio stream for merged formats |
| `format` | TEXT | Container label (MP4/TS/M4A/…) |
| `quality` | TEXT | Human label (e.g. 720p) |
| `file_name` | TEXT | Sanitised display filename |
| `mime_type` | TEXT | Expected media MIME |
| `destination_path` | TEXT | Absolute path inside an allowed root |
| `total_bytes` | INTEGER | 0 when unknown; progress is 0 in that case |
| `downloaded_bytes` | INTEGER | Persisted resume offset |
| `status` | TEXT | `DownloadStatus` enum name |
| `etag` | TEXT? | Resource identity for resume |
| `last_modified` | TEXT? | Fallback resource identity |
| `retry_count` | INTEGER | Bounded retry counter |
| `error_code` | TEXT? | Machine-readable failure code |
| `error` | TEXT? | Sanitised user/debug message (no tokens/titles in logs) |
| `wait_reason` | TEXT? | `WIFI_REQUIRED` / `RETRY_BACKOFF` |
| `vaulted` | INTEGER 0/1 | Row belongs to the Vault |
| `visible_in_downloads` | INTEGER 0/1 | Queue history membership, independent of file ownership |
| `pre_vault_visible_in_downloads` | INTEGER? | Restores the pre-vault queue visibility |
| `storage_format` | TEXT | `PLAIN_V1` / `ENC_V1` |
| `plaintext_size` | INTEGER | Plaintext length for `ENC_V1`; 0 otherwise |
| `created_at`, `updated_at` | INTEGER | Epoch millis |
| `adaptive_stream_kind` | TEXT? | `HLS` / `DASH` input protocol |
| `request_method` | TEXT | Default `GET`; replay contract |
| `request_body` | TEXT? | Bounded same-origin body |
| `request_headers_json` | TEXT? | Bounded safe headers |
| `output_profile` | TEXT | `ORIGINAL` / `COMPATIBLE_MP4` / `EFFICIENT_MP4` / `AUDIO_M4A` |
| `post_process_state` | TEXT | `NONE` / `SOURCE_READY` |
| `conversion_source_path` | TEXT? | Hidden source retained across conversion restart |

There are no secondary indexes; the table is a local queue with a few hundred rows at
most. Add an index only with a measured query need.

## Enums (persisted by name)

- `DownloadStatus`: QUEUED, CONNECTING, DOWNLOADING, PAUSED, COMPLETED, FAILED,
  RETRY_WAIT, CANCELED.
- `WaitReason`: WIFI_REQUIRED, RETRY_BACKOFF.
- `AdaptiveStreamKind`: HLS, DASH.
- `OutputProfile`: ORIGINAL, COMPATIBLE_MP4, EFFICIENT_MP4, AUDIO_M4A.
- `PostProcessState`: NONE, SOURCE_READY.
- `VaultStorageFormat`: PLAIN_V1, ENC_V1.
- `ManifestPreflightState`: PENDING, DOWNLOADABLE_VOD, DRM_PROTECTED,
  UNSUPPORTED_ENCRYPTION, LIVE_STREAM, EXTERNAL_AUDIO_REQUIRED, MALFORMED.
- `FailureKind`: NETWORK, HTTP, MANIFEST, MERGE, JUNK, STORAGE, UNKNOWN.

## Migrations (append-only, forward)

| From → To | Change |
|---|---|
| 1 → 2 | `page_url` |
| 2 → 3 | `audio_url` |
| 3 → 4 | `vaulted` (default 0) |
| 4 → 5 | `wait_reason` |
| 5 → 6 | `adaptive_stream_kind` |
| 6 → 7 | request method/body/headers |
| 7 → 8 | output profile, post-process state, conversion source |
| 8 → 9 | `visible_in_downloads` (default 1) |
| 9 → 10 | `pre_vault_visible_in_downloads` |
| 10 → 11 | `storage_format`, `plaintext_size` |

Rules: never edit an old migration; add a new one; test old→new with a fixture;
`exportSchema=false` means the DDL is the source of truth. A destructive fallback is
not configured.

## DataStore keys

`wifi_only`, `concurrency`, `progress_notifications`, `completion_notifications`,
`failed_notifications`, `quiet_notifications`, `desktop_mode`, `ad_block_enabled`,
`search_engine`, `theme_mode`, `app_font_scale`, `bookmarks`, `new_tab_shortcuts`,
`newpipe_extractor_enabled`, `site_parsers_enabled`, `secure_dns_enabled`,
`extractor_latest_known`, `extractor_health_checked_at`, `browser_fab_left`,
`browser_fab_y_fraction`, `setup_guide_completed`.

First-run state is **not** in DataStore/backup; it lives in `noBackupFilesDir` so a
restored backup cannot skip onboarding.

## Filesystem layout

```text
filesDir/                         # app-private, not public
  vault/                          # legacy PLAIN_V1 (migrated to ENC_V1)
  vault_journals/
noBackupFilesDir/                 # excluded from backup/device transfer
  vault/
    envelope.v1
    files/<taskId>.nova
    tmp/<taskId>.part
    journal/<taskId>.enc
  first_run marker
cacheDir/                         # OS may delete; never vault bytes
Movies/Nova/                      # public, MediaStore-owned (video)
Music/Nova/                       # public, MediaStore-owned (audio)
```

Temporary transfer files: `<name>.part` (sequential) and `<name>.pN.part`
(parallel sidecars), all inside the allowed download root. Conversion uses a hidden
`.source` file and `.conversion.part` output.

## Ownership and consistency

- Room is authoritative for task state; the foreground service/UI are projections.
- A completed row requires a present, finalized file.
- Library is derived from completed, non-vaulted rows; no second catalogue.
- Vault operations are journaled; the Room commit is the point of no return for a
  move.
- Deleting a file is two-phase in effect: physical delete then row delete; a failed
  physical delete keeps the row.

## Retention, backup and recovery

- No automatic retention/purge; the user deletes items or clears history.
- Public files survive uninstall; app-private media and the Vault do not.
- Auto Backup/device transfer excludes the Vault, journals, Room DB and app-private
  media (`backup_rules.xml`, `data_extraction_rules.xml`).
- Local RPO: last Room/DataStore write; no server copy. RTO: reinstall + restore
  public files; Vault requires the recovery code or an export.
- There is no cloud backup claim. An encrypted export bundle is planned, not
  shipped.

## Data classification

| Data | Class | Protection |
|---|---|---|
| Public media | User content, intentionally public | MediaStore; Gallery visibility |
| App-private media | User content, private to app | App sandbox |
| Vault ciphertext | Sensitive | Tink AEAD + Keystore/recovery envelope; no backup |
| Room metadata | Sensitive-ish (titles/URLs) | App sandbox; not encrypted (documented) |
| Settings | Low | DataStore; backup exclusion for vault-related flags |
| Logs | Must be sanitised | No titles, tokens, Vault data |
