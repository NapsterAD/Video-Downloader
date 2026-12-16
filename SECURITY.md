# Security Policy — NOVA

## Supported versions

| Version | Supported |
|---|---|
| `master` (unreleased `0.1.0`) | Security fixes only; not a production release |
| Any published build | None yet — production signing and Play review are incomplete |

## Reporting

This is a local, single-developer project. Report issues privately to the repository
owner; do not open a public issue containing an exploit, a real media URL, a Vault
recovery code or device data.

## Security model (summary)

- **No backend.** NOVA has no accounts, no server and no telemetry. Media and
  metadata stay on the device.
- **Browser boundary.** Only `http(s)` navigation is allowed. `javascript:`,
  `file:`, `data:` and `intent:` URLs are rejected at the shared validator. The
  page bridge accepts a bounded JSON contract (32 KB payload, 50 URLs, 2 000-char
  strings) and exposes no native capability.
- **Download integrity.** Bytes are appended only after a `206` with the exact
  local offset and a matching ETag/Last-Modified identity. A mismatch restarts the
  transfer instead of corrupting the file. Destinations are confined to the app's
  allowed media roots.
- **Junk guard.** HTML/JSON login walls and error pages are rejected rather than
  saved as media.
- **SSRF guard.** App-initiated fetches (download, probe, extraction, thumbnail)
  run through `PrivateAddressGuard`: DNS answers and literal-IP hosts that are
  loopback, RFC1918, CGNAT, link-local (cloud metadata), multicast/reserved or IPv6
  ULA are refused by default. Settings → Local network access is the explicit opt-in
  for intentional LAN/loopback downloads. The WebView itself is a browser and is not
  filtered.
- **Public storage.** Completed media is published through MediaStore into
  `Movies/Nova` or `Music/Nova`. Sharing uses a scoped `FileProvider`; raw paths
  are never exposed.
- **Vault (B1).** Encrypted items live in `noBackupFilesDir/vault/files` as Tink
  `AES256_GCM_HKDF_4KB` ciphertext. Keys are wrapped by an auth-bound Keystore key
  and a display-once 160-bit recovery code. While unlocked, the user can verify a
  saved code or regenerate it (the old code is revoked immediately). The vault is
  excluded from Android backup and device transfer, uses `FLAG_SECURE`, and re-locks
  on stop.
- **Vault limits.** Metadata (titles, names, timestamps) remains plaintext in Room.
  Root/forensic extraction and a compromised OS are out of scope (Tier C). Vault
  deletion is not a secure erase. Uninstalling the app destroys the vault unless an
  encrypted export exists.
- **No secrets in source.** `local.properties`, keystores and signing material are
  ignored. The release build currently uses the local debug keystore; that is a
  release blocker for distribution, not a production security claim.

## Permissions

| Permission | Why | Scope |
|---|---|---|
| `INTERNET`, `ACCESS_NETWORK_STATE` | Browse and download | Normal |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Persist active transfers | Normal; Android 15+ runtime limits apply |
| `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Background audio | Normal |
| `POST_NOTIFICATIONS` | Progress and controls | Runtime (Android 13+); denial is handled |
| `WAKE_LOCK` | Finish a bounded transfer | Normal |
| `RECEIVE_BOOT_COMPLETED` | Best-effort queue reconciliation | Normal; OS may block FGS start |
| `READ/WRITE_EXTERNAL_STORAGE` (maxSdk 28) | Publish to public media on API 26–28 | Legacy only |
| `MANAGE_EXTERNAL_STORAGE` | Optional advanced file management | **Unresolved Play-policy decision; not used by the default path** |

## Security gate

Before any distribution: remove or productise `MANAGE_EXTERNAL_STORAGE`, replace the
debug signing key, complete the threat-model review, run the secret/dependency scan,
and verify the release artifact on a physical device. See
`docs/security/THREAT_MODEL.md` and `RELEASE_CHECKLIST.md`.
