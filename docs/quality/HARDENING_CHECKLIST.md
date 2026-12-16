# Hardening Checklist — NOVA

**Revision:** `78c01203e091776636612421d80228a84e0ade8f` + uncommitted B1 work
**Date:** 2026-12-03
**Scope:** release hardening for a local-first Android app with no server, no
telemetry and a solo owner. Statuses are evidence-based; `not_run` is not a pass.

## Verification gates

| Check | Status | Evidence / note |
|---|---|---|
| Debug + release assembly | PASS | `check.ps1 -Profile full` on the player-redesign revision, exit 0; debug 35.10 MB, release 9.15 MB; hashes in `docs/quality/TEST_REPORT.md` (`20261203-095958-full`) |
| JVM/Robolectric suite | PASS | 74 suites / 633 tests / 0 failures / 0 errors / 0 skipped (`20261203-094443-fast`) |
| Android Lint | PASS at error level | 0 errors / 223 warnings / 6 hints; warnings are advisory, not waived as errors |
| Secret scan | PASS | 424 files, 0 hits (player-redesign fast gate) |
| Docs, links and task contracts | PASS | `check.ps1 -Profile docs`; task validator passes |
| Player UI (device) | PASS (redesign + controls) | RMX3370 on a real 5 s MP4: portrait stage/info/Up next, options sheet (0.75×, Fill, Loop On persisted), landscape chrome, aspect Fill→Zoom→Fit, lock/unlock, PiP `mode=pinned`+exit, volume rail 8→30; brightness effect and multi-item prev/next not instrument-verified; encrypted Vault playback not device-run |
| Device instrumentation | PASS (preceding revision) | 1 suite / 2 tests / 0 failures on RMX3370 (API 33), 2026-12-03; not re-run for the player revision |
| Release signing | EXPECTED FAIL | Public Android debug key (R-001). Do not distribute |
| Performance budgets | NOT DEFINED | No cold-start/frame/battery target or measurement (R-008 / NOVA-013) |

## Security and privacy

| Control | Status | Note |
|---|---|---|
| Threat model and trust boundaries | Reviewed | `docs/security/THREAT_MODEL.md`; Vault freeze record in `docs/VAULT_TIER_A_FREEZE_2026-12-02.md` |
| Permission least privilege | Open decision | `MANAGE_EXTERNAL_STORAGE` declared but not used by the default path (R-002) |
| SSRF / private-address guard | Implemented | Default-deny on app HTTP clients; DNS answers + literal IPs; explicit Settings opt-in; `PrivateAddressGuardTest`, `DohDnsTest` (R-004) |
| Cleartext traffic | Accepted risk | Globally permitted for media compatibility (R-003); prefer HTTPS where the source allows |
| Vault encryption | Implemented | Tink streaming AEAD; Keystore + display-once recovery envelope; no plaintext temp/cache copies |
| Vault backup exclusion | Implemented | Vault, journals, Room DB and app-private media excluded from backup/device transfer |
| Vault metadata | Accepted risk | Titles/URLs remain plaintext in Room (R-010); documented, not silently ignored |
| Recovery-code loss | Mitigated | Verify/regenerate from the unlocked Vault (old code revoked); losing both Keystore and every saved code remains unrecoverable; encrypted export planned (NOVA-018, R-011) |
| Logging hygiene | Reviewed | No telemetry; logs must omit titles, tokens, URLs and Vault data |
| Dependency/licence review | Open | NewPipeExtractor GPL-3.0 under owner permission (R-007); no SBOM/CVE scan yet (R-016) |

## Reliability and data

| Control | Status | Note |
|---|---|---|
| Verified resume | PASS | Range/206 + ETag/Last-Modified identity; tests cover mismatch, 416 and 200 fallback |
| Process-death recovery | PASS | Room requeue on launch; device process-kill pass recorded in `RELEASE_CHECKLIST.md` |
| Corrupt/partial state | PASS | Junk-content guard, `.part` reconciliation, two-phase delete; no destructive DB fallback |
| Room migrations | PASS (matrix) | `DownloadDaoTest` opens a hand-built v1 database and, for every start version 1–10, applies the production migrations to v11 and validates the current schema; the legacy v3→v11 open is also covered |
| Public storage lifecycle | PASS on API 33 | MediaStore publish to `Movies/Nova` / `Music/Nova`; uninstall survival verified |
| Legacy API 26–28 | UNVERIFIED | Provider/storage/Vault differences (R-005 / NOVA-012) |
| Vault restore/delete | PASS on API 33 | Journaled move/restore; `BROKEN` state for missing envelopes |
| Encrypted export | NOT SHIPPED | Planned as NOVA-018 |

## Accessibility and UX

| Control | Status | Note |
|---|---|---|
| 200% text | Verified on tested screens | P2 audit + device screenshots; no clipping reported |
| TalkBack names | Verified on tested screens | Content descriptions on icon-only controls; full-screen audit remains manual |
| Contrast | Verified for documented pairs | `#4D6B00`/`#5C6158` on light surfaces; `#7C8277` decorative only; lime on graphite 14.8:1; on-accent ink on lime 14.5:1 |
| Reduced motion | PASS | `NovaReduceMotionTest`; animations collapse when requested |
| Dark theme | PASS | Token-mapped dark palette; navigation test covers dark theme |
| Responsive widths | Partial | Phone verified; tablet/foldable widths code-reviewed, not device-verified |
| RTL / localisation | Code-reviewed | `strings.xml`, `sp` text and start/end insets; no RTL device pass |

## Release blockers

1. **R-001** — production upload key and custody; the release APK is debug-signed.
2. **R-002** — `MANAGE_EXTERNAL_STORAGE` policy decision before store submission.
3. **R-007** — GPL-3.0 notice/source-offer review for NewPipeExtractor.
4. **R-008** — approved performance budgets and one representative measurement.
5. **R-005** — API 26–28 storage/Vault verification; the device pass covers API 33 only.

## Sign-off

**Not release-ready.** The engineering gates that can run on this host pass, but the
blockers above require owner decisions or hardware evidence. Do not convert an
`EXPECTED FAIL`, `NOT RUN` or `UNVERIFIED` row into a pass by editing this file;
attach new evidence and update the row.
