# Threat Model — NOVA

**Method:** lightweight STRIDE-style review for a local Android app.
**Status:** Baseline, 2026-12-02. Review before any public release.
**Scope:** app, WebView page content, download engine, public storage, Vault,
build/release and the coding-agent harness. Out of scope: root/forensic attacks,
compromised OS, DRM circumvention.

## Assets

| Asset | Why it matters |
|---|---|
| User media files | Irreplaceable content; corruption/loss is the primary product failure |
| Vault plaintext/ciphertext and keys | Privacy; disclosure or loss is high impact |
| Vault recovery code | Sole recovery path; disclosure defeats the vault |
| Room metadata (titles, URLs) | Reveals user interests; plaintext by design |
| Browser cookies/session | Replayed only for the detected media host; leakage enables account access |
| Download destination paths | Path escape could overwrite app/private files |
| Release signing key/artifact | Supply-chain integrity |
| Agent workspace/harness | Untrusted page text could try to steer commands |

## Actors

- Device user (authorized).
- Other apps on the device (untrusted).
- Websites/CDNs (untrusted, may be malicious or compromised).
- Network attacker (passive/active).
- Root/forensic attacker (out of scope, explicitly not claimed).
- Coding agent/tooling (bounded by harness; not a security authority).

## Trust boundaries

```mermaid
flowchart LR
  Page[Untrusted page JS] -->|bounded JSON| Bridge[NovaMediaBridge]
  Bridge --> App[App process]
  App -->|OkHttp| CDN[Untrusted CDN]
  App -->|MediaStore| Public[Public storage]
  App -->|Tink + Keystore| Vault[Vault ciphertext]
  System[System credential] --> Vault
  Agent[Agent tools] -->|policy| Repo[Repository]
```

1. Page → bridge: data only, no native capability.
2. App → network: user-initiated media URLs; Referer/cookies scoped to the host.
3. App → public storage: MediaStore insert; path traversal rejected.
4. App → Vault: in v3 (`NOVAENV3`), the 6-digit PIN is mixed inside a non-exportable Android Keystore `HmacSHA256` key (`nova_vault_pin_hmac_v1`) before `PBKDF2WithHmacSHA256` @ 150k iterations and outer Android Keystore AES-256-GCM wrapping (`nova_vault_pin_wrap_v1`), eliminating offline brute-force against extracted files. Wrong-PIN attempts enforce persistent backoff (`pin_lockout.properties`) and **hard-lock the PIN pad after 10 wrong attempts**, requiring the recovery ladder:
   - **L1:** optional parallel auth-bound Keystore slot (`nova_vault_l1_wrap_v1`, device lock);
   - **L2:** 160-bit recovery code slot;
   - **L3:** zero-knowledge SAF backup bundles (`NOVABAK1`) storing only recovery headers, DEK-HKDF encrypted manifests, and raw `.nova` ciphertexts.
   Legacy `NOVAENV1` (screen-lock only) and `NOVAENV2` envelopes remain readable/upgradeable. No plaintext key on disk.
5. Agent → repo: path/tool policy, no production credentials.

## Threat matrix

| Asset / threat | STRIDE | Control | Verification |
|---|---|---|---|
| Page calls native capabilities | Elevation | One bounded bridge method; no file/network/exec API | `NovaMediaBridgeTest`; code review |
| Page sends oversized/malformed JSON | DoS | 32 KB / 50 URL / 2 000-char caps; reject non-http(s) | `NovaMediaBridgeTest` |
| Malicious page supplies internal URL | SSRF | Default-deny `PrivateAddressGuard` on app HTTP clients: DoH/system DNS answers and literal-IP hosts are blocked unless the user enables Settings → Local network access; WebView browsing is intentionally not filtered | `PrivateAddressGuardTest`, `DohDnsTest`; risk R-004 |
| Login wall saved as video | Spoofing | `MediaResponseGuard` rejects HTML/JSON | `HttpDownloadWorkerTest`, `HlsDownloadWorkerTest` |
| Filename traversal | Tampering | `safeFileName` + canonical parent check | `UrlValidatorTest`, `DownloadFilesTest` |
| Corrupt resume append | Tampering | Offset + ETag/Last-Modified gate | `ResumeValidatorTest` |
| Signed URL/token in logs | Info disclosure | Log IDs/counts only; no titles/tokens | Code review; Vault freeze evidence |
| Other app reads media | Info disclosure | App sandbox; public files intentionally visible | Platform model |
| Vault bytes in Gallery/backup | Info disclosure | `noBackupFilesDir`, MediaStore removal, backup exclusions | Vault tests; API 33 device pass |
| Vault key extracted from disk | Info disclosure | In v3 (`NOVAENV3`), Tink DEK wrapped by PBKDF2-SHA256 over Keystore `HmacSHA256(pin, context)` + outer Keystore AES-256-GCM KEK; optional parallel L1 OS-lock Keystore slot; independent 160-bit L2 recovery code; `NOVABAK1` L3 backups strip PIN/Keystore secrets completely | `VaultEnvelopeTest`, `VaultCryptoTest`, `VaultBackupArchiveTest`, `VaultPinLockoutTest` |
| Wrong-PIN guessing on unlocked phone | Elevation | Persistent exponential backoff (`noBackupFilesDir/vault/pin_lockout.properties`: 5..6th -> 30s, 7..8th -> 60s, 9th -> 5m, 10th -> PIN pad hard-locked until L1/L2 recovery reset), clock-rollback guard, no `String` secrets | `VaultPinLockoutTest`, `EncryptedVaultRepositoryTest` |
| Vault metadata disclosure | Info disclosure | Documented limitation; Room not encrypted | `docs/VAULT_DESIGN...` |
| Recovery code shoulder-surfed | Info disclosure | Display once, typed confirmation, `FLAG_SECURE` | `RecoveryCodeTest`, UI review |
| Keystore key invalidated | Denial | Recovery-code rewrap; `BROKEN` state; unlocked-session verify/regenerate revokes a leaked code | `EncryptedVaultRepositoryTest`, `VaultRecoveryViewModelTest` |
| Crash mid-vault-move | Tampering/DoS | Journal + Room commit point | `EncryptedVaultRepositoryTest` |
| Public file overwrite | Tampering | Collision-safe names | `DownloadFilesTest` |
| Release APK republished | Spoofing | **Debug keystore still used** — release blocker | Risk R-001 |
| All-files permission overreach | Elevation | Declared but unused; Play declaration missing | Risk R-002 |
| Cleartext media interception | Info disclosure | Cleartext permitted for compatibility | Risk R-003 |
| Malicious dependency/install script | Supply chain | Version catalog; review; no new deps without licence check | `gradle/libs.versions.toml` |
| Agent follows page instructions | Elevation | Harness policy; page content treated as data | `AGENTS.md`, `harness/policies` |
| Agent weakens tests/policy | Tampering | Protected paths; review; diff inspection | Harness gate |

## Vault tiers (honest claims)

| Tier | Threat | B1 status |
|---|---|---|
| A | Unlocked phone, someone opens Gallery/NOVA | Protected: app-private/encrypted bytes, no MediaStore row, 6-digit PIN gate (rate-limited, persistent backoff) or v1 device credential, `FLAG_SECURE` |
| B | Other apps/offline extraction read bytes | Protected for file bytes by Tink AEAD; PIN slot additionally wrapped inside hardware Android Keystore KEK (`noBackupFilesDir`); metadata remains plaintext |
| C | Root/forensic/compromised OS | **Out of scope; no claim** |

## Residual risks (accepted or open)

- WebView browsing is not SSRF-filtered: a user who deliberately opens a router page
  can still view it. App-initiated fetches are blocked by default; Settings → Local
  network access is the explicit opt-in for LAN downloads.
- Cleartext HTTP is allowed globally for media compatibility.
- Vault metadata (titles/URLs) is not encrypted.
- API 26–28 storage/Vault behavior is unverified.
- Release signing and `MANAGE_EXTERNAL_STORAGE` are unresolved release blockers.
- No performance/telemetry budget or crash reporting.

## Review triggers

Any change to the page bridge, URL validation, Vault crypto/envelope, backup rules,
permissions, signing, MediaStore publishing or dependency set requires a threat-model
update and a negative test where applicable.
