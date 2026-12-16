# Changelog

All notable changes are recorded here. The format follows Keep a Changelog;
the project is pre-1.0 and does not yet follow semantic versioning strictly.

## [Unreleased] — 0.1.0

### Added

- Five-destination Compose shell (Home, Browser, Downloads, Library, Settings).
- Multi-layer media detection: document-start hooks, fetch/XHR/MSE observation,
  iframe inventories, service-worker traffic, extractor fallback and manifest
  preflight.
- Durable Room download queue with verified Range/206 resume, parallel ranges,
  bounded retry/backoff, process-death reconciliation and public MediaStore
  publishing.
- Native HLS VOD (AES-128, remux to MP4 with MPEG-TS fallback) and segmented DASH
  (video + audio merge).
- Media3 playback with background audio, library search/filter/sort, share,
  delete and audio extraction.
- B1 encrypted Vault: Tink streaming encryption, Keystore + recovery-code
  envelope, journaled move/restore, in-vault playback and legacy migration.
- Unlocked-session recovery management: verify a saved code without unlocking or
  regenerate it (old code revoked immediately, new code shown once).
- SSRF/private-address guard on app HTTP clients: loopback, RFC1918, CGNAT,
  link-local (cloud metadata) and IPv6 ULA answers are refused by default, with an
  explicit Settings opt-in for intentional LAN downloads.
- Framework artifacts: product/design/architecture/security/quality/operations
  docs, agent harness, quality gates and deterministic check scripts.

### Changed

- Public downloads publish to `Movies/Nova` / `Music/Nova`; app-private storage is
  no longer the primary destination.
- Vault restores select the public root by MIME (`Music/Nova` for audio).

### Tests

- Added DataStore reopen/persistence coverage, a v1→v11 per-version Room migration
  matrix, conversion `SOURCE_READY` restart coverage, SSRF/DNS negative and opt-in
  cases, and Vault recovery repository/ViewModel coverage.

### Known limitations

- Production signing is not configured; the release APK uses the local debug key.
- `MANAGE_EXTERNAL_STORAGE` is declared but not used by the default path; Play
  policy decision is unresolved.
- API 26–28 public-storage and Vault paths are not hardware-verified.
- No startup/performance budget has been approved or measured.
