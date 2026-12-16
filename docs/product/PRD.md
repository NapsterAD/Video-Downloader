# Product Requirements — NOVA

**Status:** Baseline v1 — derived from the shipped tree and the B1 working tree.
Owner sign-off pending (see Open Questions).
**Owner:** Repository owner
**Last reviewed:** 2026-12-02
**Risk profile:** B (Moderate)

## Problem and outcome

Android users need a trustworthy way to save web media. The product must detect the
real stream, download it durably, publish it where the user can find it, and keep
selected items private. Success is a completed, playable file after interruption —
not a green build.

## Roles and permissions

NOVA has one local role: the device user. There are no accounts, admins or remote
tenants. Android grants/denies OS permissions; the app never self-grants.

| Role | Allowed | Denied |
|---|---|---|
| Device user | Browse, download, manage library, move/restore/delete Vault items | Access another app's private data; bypass DRM or device credential |
| Other apps | Receive a shared file through the system chooser | Read app-private storage, Vault bytes or the Room database |
| Web page | Report bounded media observations through the bridge | Invoke native capabilities, read files, escape the URL scheme allow-list |

## Scope

**Must have:** five-destination shell; browser + tabs/history/bookmarks; multi-layer
detection; direct/HLS/DASH download; verified resume; queue controls; public
publish; library/player; settings; encrypted Vault; share-in and clipboard grab.

**Should have:** batch download, conversion profiles, audio extraction, recovery
code verify/regenerate, encrypted export.

**Later:** direct-to-vault, SAF destination, backup bundle, recycle bin, speed
limit, subtitles, API 26–28 hardware verification.

**Non-goals:** DRM/live/login-wall bypass, cloud accounts, bundled yt-dlp/FFmpeg,
root/forensic protection claims, ads, iOS/desktop client.

## User journeys

1. **Grab a link:** paste/share URL → validate → direct media or extractor →
   options sheet → enqueue → progress → completed → play/share.
2. **Browse and detect:** open a page → play the desired item (multi-video pages) →
   Grab FAB → preflight → options → download.
3. **Interrupted transfer:** pause/kill/network loss → Room state survives → resume
   only with matching identity/offset → complete exactly once.
4. **Adaptive media:** HLS master/variant/segments or DASH video+audio → download →
   remux/merge → honest `.ts` fallback or clear failure.
5. **Private item:** Library → Move to Vault → unlock/setup → encrypted move →
   disappears from public storage → play in Vault → restore/delete.
6. **Failure:** junk HTML, expired URL, storage full, denied notification, no
   Wi-Fi → specific state and next action, never a fake completed row.

## Functional requirements

| ID | Requirement | Priority | Acceptance |
|---|---|---|---|
| FR-NAV-001 | Five labelled destinations with route isolation and detail routes | Must | AC-NAV-001 |
| FR-HOME-001 | Validate and resolve pasted/shared/clipboard links; duplicate-safe enqueue | Must | AC-HOME-001 |
| FR-BRW-001 | Tabs, history, bookmarks, find-in-page, desktop UA, ad blocking | Must | AC-BRW-001 |
| FR-DET-001 | Multi-layer detection through one bounded candidate contract | Must | AC-DET-001 |
| FR-DET-002 | Multi-video pages use play-first selection with a bounded capture window | Must | AC-DET-002 |
| FR-DET-003 | Validate/dedupe candidates; preflight HLS/DASH before enabling download | Must | AC-DET-003 |
| FR-DL-001 | Persist the task in Room before network work; reconcile on startup | Must | AC-DL-001 |
| FR-DL-002 | Append only after verified Range/206 offset + identity; restart on mismatch | Must | AC-DL-002 |
| FR-DL-003 | Parallel ranges with individually resumable, identity-verified parts | Should | AC-DL-003 |
| FR-DL-004 | Pause/resume/cancel/retry with bounded backoff and process-death recovery | Must | AC-DL-004 |
| FR-DL-005 | HLS VOD: variant selection, AES-128, ordered segments, MP4/TS output | Must | AC-DL-005 |
| FR-DL-006 | Segmented DASH: best video + audio, on-device merge, honest failure | Must | AC-DL-006 |
| FR-DL-007 | Conversion profiles with hidden source and atomic publish | Should | AC-DL-007 |
| FR-DL-008 | Publish completed media to `Movies/Nova` / `Music/Nova` via MediaStore | Must | AC-DL-008 |
| FR-DL-009 | Wi-Fi-only policy, network transitions and honest waiting states | Must | AC-DL-009 |
| FR-DL-010 | Foreground service + notification controls; denial-safe | Must | AC-DL-010 |
| FR-LIB-001 | Library is a projection of completed downloads; search/filter/sort | Must | AC-LIB-001 |
| FR-LIB-002 | Delete removes file + row; share via FileProvider; extract audio | Must | AC-LIB-002 |
| FR-PLY-001 | Media3 playback, background audio, resume position, full-screen route | Must | AC-PLY-001 |
| FR-VLT-001 | Encrypted Vault setup/unlock/recovery with Keystore + recovery code | Must | AC-VLT-001 |
| FR-VLT-002 | Journaled move/restore/delete and legacy plaintext migration | Must | AC-VLT-002 |
| FR-VLT-003 | Vault excluded from backup/transfer, `FLAG_SECURE`, lock on stop | Must | AC-VLT-003 |
| FR-SET-001 | DataStore settings for theme, Wi-Fi, concurrency, notifications | Must | AC-SET-001 |
| FR-SEC-001 | Scheme/path/traversal validation, junk guard, bounded bridge, SSRF/private-address guard | Must | AC-SEC-001 |
| FR-SEC-002 | DNS-over-HTTPS option and cleartext policy documented | Should | AC-SEC-002 |

## Non-functional requirements

| ID | Constraint | Target | Verification |
|---|---|---|---|
| NFR-COMPAT-001 | Android 26–36; phone/tablet/foldable widths | Build + API 33 device; API 26–28 unverified | Build config, device matrix |
| NFR-REL-001 | No corrupt append; completed row implies a readable file | 100% of resume paths | Resume/worker tests + device MD5 |
| NFR-REL-002 | Interrupted task recoverable after process death | Reconcile on next launch | Device process-kill pass |
| NFR-A11Y-001 | 200% text, TalkBack names, AA contrast, reduced motion | No clipping/overlap; no colour-only status | P2 audit + device screenshots |
| NFR-PRIV-001 | No analytics/telemetry; Vault/media excluded from backup | Verified by config and tests | Backup rules, threat model |
| NFR-SEC-001 | No secrets in tracked source; least-privilege permissions | Secret scan clean | `scripts/check.ps1 -Profile full` |
| NFR-PERF-001 | Cold start, frame timing, battery | **Not yet approved/measured** | Must be set before release |
| NFR-BUILD-001 | Reproducible toolchain; debug/release from one source | Pinned versions; both APKs build | Gradle build log |

## Business invariants

| ID | Invariant |
|---|---|
| INV-DL-001 | Bytes are appended only when the response offset and content identity match persisted state. |
| INV-DL-002 | A task is written to Room before network work; a completed row requires a present, finalized file. |
| INV-DL-003 | Every destination path resolves inside an allowed media root. |
| INV-DL-004 | Duplicate media identity (URL + output profile) never silently creates a second copy. |
| INV-LIB-001 | Library is derived from completed downloads; there is no second media catalogue. |
| INV-VLT-001 | No destructive Vault step occurs until the replacement is written, flushed, verified and the Room row is committed. |
| INV-VLT-002 | No plaintext key, recovery code or vault bytes are written to logs, backup, cache or public storage. |
| INV-STOR-001 | Public publish is collision-safe and never overwrites an existing file. |

## Constraints and dependencies

- Kotlin 2.2.21, Compose BOM 2026.06.01, AGP 8.13.2, Gradle 8.14.3, JDK 21.
- Room schema v11; DataStore settings; Media3; OkHttp; Tink; NewPipeExtractor.
- No backend, no account system, no remote config.
- Android background-execution policy is a hard constraint, not a bug to route
  around.

## Data and privacy

- Local only: Room metadata, DataStore settings, app-private media, Vault ciphertext.
- Public media is intentionally visible in Gallery under `Movies/Nova` /
  `Music/Nova`.
- Vault metadata remains plaintext in Room; file bytes are encrypted.
- No telemetry. Logs must not contain titles, URLs with tokens, or Vault data.
- Uninstall removes app-private media and the Vault; public published files remain.

## Assumptions and risks

See `docs/security/RISKS.md`. The highest residual risks are production signing,
`MANAGE_EXTERNAL_STORAGE` policy, API 26–28 storage behaviour, real-site drift, and
unverified performance budgets.

## Acceptance criteria and traceability

See `docs/product/ACCEPTANCE_CRITERIA.md` and
`docs/quality/TRACEABILITY.md`.

## Open questions

1. Distribution channel and `MANAGE_EXTERNAL_STORAGE` decision.
2. Owner-approved performance budgets.
3. Whether API 26–28 is a release requirement.
4. Whether encrypted export must precede the first public release.
5. Production signing owner and key custody.

## Change history

| Date | Change | Reason |
|---|---|---|
| 2026-12-02 | Baseline created from shipped behaviour + B1 tree | Framework adoption |
