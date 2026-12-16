# NOVA vault workflow analysis

**Date:** 2 Dec 2026
**Status:** analysis and V2 design input, revision 2. No V1 behaviour change in
this pass. Revision 2 applies the 2 Dec 2026 review: D2/D4, generated recovery
code, SAF re-lock, permission-denial detection, Tink API names, and the wrapped
Tink-keyset envelope.
**Scope:** vault first setup, recovery, onboarding, permissions, vault logic.
**Basis:** frozen V1 tree at `78c0120` (working tree still dirty), gate
**57 suites / 518 tests / 0 failures / 0 skipped**.
**B1 wiring:** landed after this analysis (2 Dec 2026, uncommitted); current
gate **65 suites / 584 tests / 0 failures / 0 skipped**, 0 lint errors.

> **Design of record:** `docs/VAULT_DESIGN_2026-12-02.md` governs scope,
> phasing and target behaviour. This document remains the detailed evidence
> and rationale behind it.

This document follows the requested reading order:

1. vault first setup
2. recovery
3. onboarding
4. permissions
5. vault logic

That is a good order for reasoning about the feature. It is **not** the
recommended runtime order. Runtime order is analysed in section 3.3, where the
recommendation is: short onboarding first, optional vault setup, just-in-time
permissions, and mandatory vault setup at the first move - not a recovery-code
wall in front of a download app the user has not used yet.

---

## 0. Executive summary

### 0.1 What V1 is today

V1 is a **Tier A** privacy boundary:

- completed files move from public `Movies/Nova` or `Music/Nova` into
  app-private `filesDir/vault`;
- a `.nomedia` marker is written;
- the vault screen is gated by the system device credential
  (`KeyguardManager.createConfirmDeviceCredentialIntent`) and is `FLAG_SECURE`;
- the vault re-locks on `ON_STOP`;
- vault rows, journals, downloads and `nova.db` are excluded from Auto Backup
  and device transfer;
- a durable move journal repairs the file/Room crash window.

V1 is **not** encryption:

- the files in `filesDir/vault` are plaintext;
- there is no vault recovery secret and no export;
- uninstalling the app deletes the only copy;
- anyone with root or a forensic image can read the files (Tier C, explicitly
  out of scope).

### 0.1.1 Build status (2 Dec 2026): three layers, not one

| Layer | Status | What is actually there |
|-------|--------|------------------------|
| Frozen V1 runtime (`78c0120`) | Shipped | Plaintext `filesDir/vault` + `.nomedia`, system-credential gate, `FLAG_SECURE`, `ON_STOP` re-lock, journaled move/restore/delete, backup exclusions |
| B1 crypto skeleton | Built, **unwired** | Envelope codec/store, `VaultCrypto`, Keystore KEK wrapper, generated recovery code + HKDF, seekable `VaultDataSource`, 28 tests |
| B1 integration + B2 | **Not built** | Setup UI/state machine, encrypted move-in, playback wiring, export, V1→V2 migration, `storage_format` column, direct-to-vault |

B1 is **not** complete. Section 5.16 defines its full definition of done; the
skeleton only proves the crypto and streaming primitives. No vault file is
encrypted at runtime yet, and the vault UI still uses the V1 plaintext path.

### 0.2 Findings at a glance

| # | Finding | Severity | Where |
|---|---------|----------|-------|
| 1 | There is no vault setup step: the directory is created lazily on the first move, with no consent, recovery or key material | **P0 for V2** | `VaultRepository.vaultDir()` |
| 2 | There is no recovery path beyond the device credential. Lost lock screen, removed PIN or invalidated Keystore key means no way back in | **P0 for V2** | `VaultScreen`, no envelope |
| 3 | Uninstall deletes vault-only files. A file already restored to public `Movies/Nova` survives, which is V1's existing escape hatch. There is still no export and no honest uninstall warning | **P1 for UX** | `VaultRepository.restore()`, no export path |
| 4 | Vault bytes are plaintext at rest, so Tier B is not met | **Known V1 limit** | `filesDir/vault` |
| 5 | On a device with no secure lock the vault opens with a warning. That is honest, but it is not a Tier A gate | **P1** | `vaultGateDecision()` |
| 6 | Notification permission can be requested twice (onboarding and first download) and a permanent denial needs an explicit "asked before" flag, because `shouldShowRequestPermissionRationale` is also false before the first request | **P1** | `BackgroundSetupScreen`, `NovaNavHost` |
| 7 | On API 26-28 the storage permission is only offered inside Settings, after a public publish may already have fallen back to app storage | **P1** | `StorageSummaryCard` |
| 8 | Vault restore forces `visibleInDownloads = false` instead of preserving the pre-vault value; the row appears in Library but not Downloads | **P2** | `AndroidVaultRepository.restore()` |
| 9 | Large moves have a spinner but no progress; `ON_STOP` is not guaranteed in multi-window; there is no idle timeout | **P2** | `VaultScreen`, lifecycle observer |
| 10 | Onboarding eligibility is inferred from the settings file, while the marker SharedPreferences and DataStore settings are part of backup. The marker should live in `noBackupFilesDir` so a restored backup cannot skip or replay onboarding | **P2** | `FirstRunState` |

### 0.3 The two rules that must not be broken in V2

1. **No plaintext Tink keyset on disk.** The envelope wraps the serialized Tink
   keyset, not a raw 32-byte DEK. The keyset is generated in memory and only
   ever written wrapped.
2. **No destructive step before the replacement is proven.** A plaintext source
   is deleted only after the ciphertext is written, flushed, verified and the
   Room row is committed. The same rule applies in reverse for export/restore.

### 0.4 Final recovery decision (review, 2 Dec 2026)

**Generated recovery code is the default.** A 160-bit random code (Crockford
Base32, 32 characters in four-character groups), shown once and stored by the
user, is the primary recovery secret. A custom passphrase is an "advanced"
option, not the default. Recovery is still mandatory: every vault has at least
one recovery wrapper.

Reason: the recovery wrapper is the weakest link in Tier B. An attacker with
the envelope and ciphertext can attack the recovery wrapper offline and bypass
the Keystore entirely. A human 12-character passphrase is often only 50-60 bits
of entropy; a generated 160-bit code is not brute-forceable. A KDF cannot add
entropy that the secret does not have.

Consequences:

- the default path needs no Argon2id dependency;
- the code is high-entropy, so HKDF-SHA256 is sufficient to derive the wrapping
  key; the envelope stores only the KDF id, a 16-byte salt and the nonce;
- the advanced passphrase path still uses PBKDF2-HMAC-SHA256 (platform API 26+)
  and can use Argon2id only if a vetted dependency (for example BouncyCastle's
  `Argon2BytesGenerator`) or a native binding is added and benchmarked;
- the code is a recovery secret, **not a backup**: uninstall still deletes the
  vault and encrypted files, and the code cannot unwrap anything after the
  envelope is gone.

Everything else in this document follows from those two rules.

---

## 1. Vault first setup

### 1.1 Current V1: setup does not exist

There is no `VaultSetupScreen`, no setup state and no envelope. The first move
is the setup:

```
Library item overflow
  -> "Move to vault"
  -> LibraryViewModel.moveToVault(id)
  -> AndroidVaultRepository.moveToVault(task)
  -> vaultDir() creates filesDir/vault lazily
  -> ensureNoMedia() writes filesDir/vault/.nomedia
  -> uniqueDestination() picks a non-colliding name
  -> writeJournal()
  -> place(): atomic rename, or streamed copy + length check
  -> dao.upsert(vaulted = true, visibleInDownloads = false, new path)
  -> journal.delete()
  -> DownloadNotifications.cancelCompleted()
```

Relevant code:

- `feature/library/LibraryViewModel.kt` - `moveToVault`, `restoreFromVault`,
  `deleteVaulted`, `vaulted` projection, busy ids.
- `feature/library/LibraryScreen.kt` - `LibraryVaultPill`, item overflow menu,
  vault result banner.
- `core/vault/VaultRepository.kt` - all file/Room/journal work.
- `feature/vault/VaultScreen.kt` - gate, lock face, list, restore/delete.

What the first move does **not** do:

- explain the threat model or the difference between "hidden" and "encrypted";
- create a recovery code, a Tink keyset or any wrapper;
- prove that the vault can be opened again;
- warn that uninstall deletes the file;
- provide a "cancel setup" state, because there is no setup.

The result is a vault that exists as a side effect of a file operation. That is
acceptable for V1's narrow Tier A promise, but it is the wrong foundation for
Tier B.

The B1 skeleton added on 2 Dec does **not** change this flow. It supplies the
envelope, key wrappers, recovery code and seekable decrypting source, but the
setup state machine, setup UI and journaled encrypted move-in are still to be
built (section 5.17). Until then, treat `VaultCrypto` as a proven library, not
as the vault runtime.

### 1.2 Why "lazy directory" is not enough for V2

Tier B has a key lifecycle. A key cannot be created after the first file is
already inside the vault, because the first file would either be plaintext or
would need an unplanned migration. V2 therefore needs an explicit state:

- `UNINITIALIZED` - no envelope, no encrypted files;
- `INITIALIZING` - envelope being created and verified;
- `READY` - envelope exists, vault can be locked/unlocked;
- `MIGRATING` - V1 plaintext files are being converted;
- `BROKEN` - envelope missing/corrupt, or a required key is unusable.

The envelope file, not a boolean in DataStore, is the source of truth. A
DataStore flag can be stale after a restore; the envelope is either there and
verifiable or it is not.

### 1.3 Target setup triggers

| Trigger | Mandatory? | Why |
|---------|-----------|-----|
| First "Move to vault" | Yes | The first byte must not enter without keys |
| Settings -> Storage & privacy -> Vault -> "Set up vault" | Optional | Lets a user prepare before downloading |
| Onboarding "Set up vault now" card | Optional | Privacy-first users can opt in early |
| V1 upgrade with a non-empty `filesDir/vault` | Yes, blocking wizard | Plaintext files must be migrated before V2 can call the vault encrypted |
| Direct-to-vault download (later B2) | Yes, before the download starts | The engine needs the key before writing ciphertext |

Do **not** create a vault at app launch just because the app started. It wastes
a key, asks for a recovery code before the user has a reason, and makes the
onboarding abandonment problem worse.

### 1.4 Setup state machine

```mermaid
stateDiagram-v2
    [*] --> UNINITIALIZED
    UNINITIALIZED --> INITIALIZING: user starts setup
    INITIALIZING --> READY: envelope written + both unwraps verified
    INITIALIZING --> UNINITIALIZED: cancel / write fail / verify fail
    READY --> MIGRATING: V1 plaintext found
    MIGRATING --> READY: all files verified
    MIGRATING --> BROKEN: unrecoverable migration failure
    READY --> BROKEN: envelope missing/corrupt or key unusable
    BROKEN --> [*]: reset vault only (data loss)
```

`READY` is independent of the session lock. A vault can be `READY` and
`LOCKED`, or `READY` and `UNLOCKED`.

### 1.5 Setup sequence (target)

1. **Entry.** The user taps "Move to vault", "Set up vault" or the onboarding
   card. Show a one-screen explanation, not a wall of text:
   - what the vault hides (Gallery, other apps, casual browsing);
   - what it does not hide (root/forensic, screenshots are blocked but the
     device itself is not a safe);
   - that the generated recovery code is the only way back if the screen lock
     is lost;
   - that uninstall deletes the vault.
2. **Device check.** Read `KeyguardManager.isDeviceSecure` and
   `BiometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`.
   If neither is available, offer the system security settings. Setup may
   continue with recovery-code-only access, but the session must require the
   code; never silently open. If the device is secure, use the time-bound
   auth-bound Keystore path in step 4.
3. **Generate the Tink streaming keyset.** Generate
   `PredefinedStreamingAeadParameters.AES256_GCM_HKDF_4KB` with
   `KeysetHandle.generateNew(...)`, then serialize it with
   `TinkProtoKeysetFormat.serializeKeyset(keyset, InsecureSecretKeyAccess.get())`.
   The serialized keyset is the only secret that is wrapped; there is no raw
   32-byte DEK. Keep it in memory and zero the byte array after wrapping.
4. **Create the Keystore KEK.** Alias `nova.vault.kek.v1`. Use an auth-bound
   key with a time-bound validity window (for example 300 seconds):
   - API 30+: `setUserAuthenticationParameters(300,
     AUTH_DEVICE_CREDENTIAL or AUTH_BIOMETRIC_STRONG)`;
   - API 26-29: `setUserAuthenticationValidityDurationSeconds(300)` and
     `setUserAuthenticationRequired(true)`.

   `KeyguardManager.createConfirmDeviceCredentialIntent` can authorize this
   time-bound key from the existing `ComponentActivity`; `FragmentActivity` is
   **not** automatically required. A `FragmentActivity` is only needed for a
   per-use `BiometricPrompt` + `CryptoObject` design, which is not B1. If the
   device cannot create the auth-bound key, fall back to a non-auth-bound KEK
   plus the mandatory UI gate and recovery code. Wrap the serialized keyset
   with AES-GCM and bind the envelope header as AAD.
5. **Enrol recovery.** Generate a 160-bit code, display it once, and require
   an explicit "I saved this code" acknowledgement. Derive a recovery KEK with
   HKDF-SHA256 (16-byte salt, fixed info string), wrap the same serialized
   keyset, and store only the KDF id, salt and nonce. A custom passphrase is an
   advanced alternative: PBKDF2-HMAC-SHA256 with at least 600,000 iterations;
   Argon2id only if a vetted dependency/native binding is added.
6. **Write the envelope atomically.** Write `envelope.tmp`, flush/fsync, rename
   to `envelope.v1`, and fsync the directory where the platform allows it.
7. **Verify before declaring success.** Read the envelope back, unwrap the
   serialized keyset with **both** wrappers, parse it with
   `TinkProtoKeysetFormat.parseKeyset(..., InsecureSecretKeyAccess.get())`, and
   obtain a `StreamingAead` primitive. If either path fails, delete the
   temp/envelope and remain `UNINITIALIZED`. Do not move any user file.
8. **Create directories.** `noBackupFilesDir/vault/files`,
   `noBackupFilesDir/vault/tmp`, `noBackupFilesDir/vault/journal`. A
   `.nomedia` marker is defence in depth; `noBackupFilesDir` is already
   app-private.
9. **Start the first move.** The move is a separate transaction (section 5).
   Setup success only means "the vault is ready"; it does not mean "this file
   is already inside".

### 1.6 Envelope shape

The exact bytes are an implementation detail, but the shape is not. Envelope v1
wraps **one serialized Tink keyset**, not a raw 32-byte DEK. Both the Keystore
wrapper and the recovery wrapper encrypt the same keyset bytes.

The file is a header followed by two wrapped blobs. All integers are big-endian
and every length is bounded and validated before allocation.

| Part | Field | Purpose |
|------|-------|---------|
| Header (AAD) | magic `NOVAENV1`, `u16` version, `u16` flags, `u32` headerLength | Reject unknown files; drive migrations |
| Header (AAD) | `envelopeId` (16 bytes), `createdAt`, `updatedAt` | Identity and diagnostics |
| Header (AAD) | `keysetFormat` (`1` = Tink proto), `keystoreAlias` | Parse the wrapped keyset; bind the KEK alias |
| Header (AAD) | `keystoreNonce` (12 bytes) | AES-GCM nonce for the Keystore wrapper |
| Header (AAD) | `recoveryKdf` (`1` HKDF-SHA256, `2` PBKDF2-HMAC-SHA256, `3` Argon2id reserved), `recoveryCodeFormat` (`1` generated Crockford-160, `2` custom passphrase), `recoverySalt`, `recoveryIterations`, `recoveryNonce` | Re-derive the recovery KEK on any device; 0 iterations for HKDF |
| Body | `u32` length + Keystore-wrapped keyset ciphertext | Normal unlock path |
| Body | `u32` length + recovery-wrapped keyset ciphertext | Fallback when the Keystore key is gone/invalidated |

The AAD is the header bytes from `magic` through the end of the header. The
wrapper nonces are stored in the header but are deliberately **not** part of the
AAD: Android Keystore generates the GCM IV during `Cipher.init`, so the app
cannot supply it in advance. GCM still binds the IV through the authentication
tag; changing the stored nonce makes the unwrap fail.

Rules:

- Never write the plaintext Tink keyset, the recovery KEK or the recovery code.
- Serialize with `TinkProtoKeysetFormat.serializeKeyset(keyset,
  InsecureSecretKeyAccess.get())`; parse with `parseKeyset(bytes,
  InsecureSecretKeyAccess.get())`. `InsecureSecretKeyAccess` is intentionally
  explicit at every call site.
- Call `StreamingAeadConfig.register()` once before generating, parsing or
  using the keyset.
- Use a fresh nonce per wrap; never reuse a nonce with the same key. Rewriting
  the envelope generates fresh nonces.
- Version the format from day one. `envelope.v1` must be readable by future
  code even after `v2` exists. Unknown magic/version/flags fail closed; never
  overwrite a corrupt envelope silently.
- Keep the envelope in `noBackupFilesDir`; if it is restored without the
  encrypted files it is useless, and if it is restored with them it may refer
  to a Keystore key that no longer exists. The recovery code is the bridge.
- The recovery code is shown once and never stored. Only the KDF id, salt and
  nonce are stored.
- If a future format needs a raw DEK or a per-file key, it gets a new
  `keysetFormat`/envelope version; it must not silently reuse v1.

### 1.7 Setup UI contract

Required screens or states:

1. intro/threat model;
2. generated recovery code display + "I saved this code" acknowledgement;
3. optional advanced custom passphrase (not the default);
4. device credential / biometric check;
5. progress;
6. success with a clear "what happens next".

Copy rules:

- "Hidden from Gallery" is not the same as "encrypted". Say both only when both
  are true.
- "This recovery code is shown once. If you lose it and your screen lock, NOVA
  cannot recover your files." This must be visible before the code can be
  dismissed.
- For the advanced passphrase: "If you forget this passphrase and lose your
  screen lock, NOVA cannot recover your files."
- "Uninstalling NOVA deletes the vault. The recovery code is not a backup.
  Export anything you want to keep."
- Never say "military-grade", "unbreakable" or "root-proof".
- Do not pre-fill or autofill the code/passphrase into logs, analytics or crash
  reports.

Interaction rules:

- The generated code stays on screen until the user confirms it was saved.
  Offer "Copy code" and a plain-language warning that the clipboard is visible
  to other apps on older Android versions.
- A custom passphrase is behind an "Advanced: use my own passphrase" control,
  not the default path.
- Back at any step before the envelope is verified returns to the previous
  screen with no file moved.
- Back after the envelope is written but before the first move leaves a valid
  empty vault; the next move uses it.
- If the envelope is written but verification fails, clean it up and show a
  retry, not a half-initialized vault.
- `FLAG_SECURE` applies to setup screens too, including the code display.
- 48dp targets, screen-reader labels, paste allowed for the advanced
  passphrase, no custom PIN keypad that blocks password managers.

### 1.8 Setup failure matrix

| Failure | State after | User-visible result | Recovery |
|---------|-------------|---------------------|----------|
| User cancels intro | `UNINITIALIZED` | Back to Library/Settings | Retry later |
| No secure lock and user refuses recovery-code-only access | `UNINITIALIZED` | Explain why the vault cannot be gated | Set a lock or accept recovery-code-only |
| Keystore unavailable / auth-bound key unsupported | `UNINITIALIZED` | "This device cannot create the vault key" | Fall back to non-auth KEK + UI gate, then fail honestly if that also fails |
| Recovery code not acknowledged as saved | `UNINITIALIZED` | Code stays on screen; setup cannot continue | Save the code, then continue |
| Tink keyset generation/parse fails | `UNINITIALIZED` | "Setup could not create the vault key" | Retry; never write a partial envelope |
| Custom passphrase mismatch | `UNINITIALIZED` | Inline error, no envelope | Retry |
| Weak custom passphrase | `UNINITIALIZED` | Strength guidance | Retry or use the generated code |
| Disk full during envelope write | `UNINITIALIZED` | "Not enough space" | Free space, retry |
| Envelope write succeeds, read-back fails | `UNINITIALIZED` | "Setup could not be verified" | Delete envelope, retry |
| Process killed during setup | `INITIALIZING` on next launch | Detect stale temp, clean it | Retry |
| V1 plaintext vault found | `MIGRATING` | Blocking migration wizard | Section 5.7 |
| Envelope exists but is corrupt | `BROKEN` | Do not overwrite it silently | Reset with explicit data-loss confirmation |

### 1.9 Setup decisions (S1-S6)

The section 7 decisions use `D1-D10`; these setup-local decisions are `S1-S6` so
the two lists cannot be confused.

| ID | Decision | Recommendation | Consequence |
|----|----------|----------------|-------------|
| S1 | One vault keyset or one keyset per file? | One Tink streaming keyset for B1 | A recovery-secret change only rewraps the keyset; no media re-encryption. Per-file keys can come later if crypto-erase requirements demand it |
| S2 | Auth-bound KEK or non-auth-bound KEK + UI gate? | Time-bound auth-bound KEK unlocked by `createConfirmDeviceCredentialIntent`; API 30+ `setUserAuthenticationParameters`, API 26-29 `setUserAuthenticationValidityDurationSeconds`; no `FragmentActivity` requirement for this path; fallback non-auth + mandatory UI gate | Auth-bound gives a stronger "key unusable without recent user auth" property. It does not replace the UI gate, and the app process can use the key during the validity window |
| S3 | Is a recovery secret mandatory? | Yes: a generated 160-bit code is the default; a custom passphrase is advanced | Without a recovery wrapper, Keystore invalidation or a lock change can make the vault permanently unreadable |
| S4 | Can setup continue on a device with no secure lock? | Only with recovery-code-only access, never silently open | Keeps Tier A honest on that device |
| S5 | Where does the envelope live? | `noBackupFilesDir/vault/envelope.v1` | No cloud backup by construction; device transfer must be tested |
| S6 | What happens to an existing V1 vault? | Blocking, resumable migration | Never leave a mixed plaintext/ciphertext vault without a per-file marker |

### 1.10 Setup acceptance tests

- Envelope round-trip: create, read back, unwrap with Keystore, unwrap with the
  generated recovery code, parse the Tink keyset, open the first encrypted file.
- Both wrappers unwrap the same serialized Tink keyset; neither contains a raw
  32-byte DEK.
- Wrong recovery code fails with an authentication error, not a crash.
- Corrupt header/tag fails closed.
- No plaintext keyset, recovery code or recovery KEK appears in the envelope,
  logs or temp files.
- Cancel at every step leaves `UNINITIALIZED` and no moved file.
- Process death during envelope write leaves either the old valid envelope or
  no envelope, never a half-written one.
- A V1 vault with files enters migration, not "setup again".
- A device with no lock cannot silently open a V2 vault.
- Time-bound auth-bound key authorization works through
  `createConfirmDeviceCredentialIntent` on API 26/29/30/33/36, or the code
  takes the documented non-auth fallback.

---

## 2. Recovery

"Recovery" is overloaded in this project. Keep the four meanings separate:

| Kind | What it recovers | V1 status | V2 status |
|------|------------------|-----------|-----------|
| Journal recovery | A file move interrupted between filesystem and Room | Implemented and tested | Keep; extend to encrypt/decrypt/migrate |
| Access recovery | A forgotten/again-available device credential | System credential sheet | System credential, then recovery-code fallback |
| Key recovery | A Keystore key that is invalidated or missing | Does not exist | Recovery code unwraps the Tink keyset |
| Data recovery | Reinstall, new device, factory reset, uninstall | **Not provided** | Export is the only path; no backup of vault bytes |

### 2.1 Current V1 recovery

**Journal recovery.** `AndroidVaultRepository.reconcile()` runs in
`NovaApplication.onCreate`. For every `vault_journals/*.move`:

- if the Room row already points at the destination and the file exists, the
  journal is deleted;
- if the source still exists, the destination duplicate is deleted and the
  journal is removed (the move is rolled back);
- if only the destination exists, the file is moved back to the source;
- if neither exists, the journal is removed.

Reconciliation never completes an uncommitted move. A move is completed only
when the Room row already points at the destination; otherwise the file is
returned to the source and the journal is dropped. "Recovered" does not mean
"finished the move for the user". A committed journal retries the idempotent
MediaStore removal/reindex before it is dropped, covering a crash after the
Room commit but before that side effect.

Tests in `VaultRepositoryTest`:

- `reconcile_rolls_back_an_uncommitted_vault_move`
- `reconcile_keeps_a_committed_vault_move_and_drops_the_journal`
- `reconcile_retries_mediastore_cleanup_for_a_committed_vault_move`
- `reconcile_retries_reindex_for_a_committed_restore`
- `reconcile_keeps_the_source_when_a_copy_left_both_files_behind`
- `reconcile_retries_mediastore_cleanup_for_a_committed_vault_move`
- `reconcile_retries_reindex_for_a_committed_restore`

**Access recovery.** `VaultScreen` uses the system credential confirmation
intent. It works from a `ComponentActivity`; it does not use
`BiometricPrompt`/`CryptoObject`. If the device has no secure lock and no
usable biometric, `vaultGateDecision` returns `UNPROTECTED` and the vault opens
with the explicit `vault_no_lock_note` warning. There is no app-level recovery
secret in V1.

**No key recovery.** If the device credential is lost, or a future Keystore key
is invalidated, V1 has no fallback. The file is still plaintext, but there is
no app-level way to open the vault UI.

**No data recovery.** Auto Backup and device transfer exclude the vault,
journals, downloads and `nova.db`. Uninstall deletes app-private storage. There
is no export.

### 2.2 Target recovery decision tree

```mermaid
flowchart TD
    A[Open vault] --> B{Secure lock and time-bound auth-bound KEK usable?}
    B -- yes --> C[createConfirmDeviceCredentialIntent]
    C -- success --> D[Unwrap Tink keyset with Keystore KEK]
    C -- cancel or fail --> E{Use generated recovery code?}
    B -- no or key invalid --> E
    D -- success --> F[Unlocked session]
    D -- key invalid or missing --> E
    E -- yes --> G[HKDF-SHA256 to unwrap keyset]
    G -- success --> H[Create new KEK if needed and rewrap]
    H --> F
    G -- fail --> I{Try again?}
    I -- yes --> E
    I -- no --> J[Explain: data cannot be decrypted]
    J --> K[Reset vault: delete all encrypted files]
```

Important distinctions:

- **Wrong recovery code** is a normal retry, not a lockout that can be bypassed
  by killing the process. Rate-limit the UI for usability, but never claim it
  stops an offline attacker.
- **Keystore invalidation** is recoverable only if the recovery wrapper is
  intact. Rewrap the existing Tink keyset with a new KEK; do not re-encrypt
  every file.
- **Auth-bound key lifetime.** The B1 key is time-bound, not per-use. After
  `createConfirmDeviceCredentialIntent` succeeds, the key is usable for the
  configured window (for example 300 seconds). This works from the existing
  `ComponentActivity`; `FragmentActivity` is only required for a per-use
  `BiometricPrompt` + `CryptoObject` design.
- **Both wrappers lost** means the data is unrecoverable. Offer a reset that
  deletes ciphertext, never a fake "repair".
- **App uninstalled / data cleared** means both wrappers are gone. Export is
  the only mitigation; the recovery code alone cannot help.

### 2.3 Recovery secret policy

**Default: generated recovery code.**

- 160 bits from `SecureRandom`, encoded as 32 Crockford Base32 characters
  (alphabet `0123456789ABCDEFGHJKMNPQRSTVWXYZ`, no I/L/O/U), displayed in
  four-character groups.
- Show it once; require an explicit "I saved this code" acknowledgement; allow
  copy with a clipboard warning. Never store it in DataStore, Room, logs or
  analytics.
- Derive the recovery KEK with HKDF-SHA256: IKM is the decoded 20-byte code,
  salt is 16 random bytes stored in the envelope, info is a fixed domain
  string such as `NOVA vault recovery v1`, output is 32 bytes.
- Store only the KDF id, salt, iterations (0 for HKDF) and nonce. The
  authenticated unwrap is the verifier; there is no separate code hash.
- Wrong code is a normal authentication failure. Add a UI delay for usability,
  but never claim it stops an offline attack.

**Advanced: custom passphrase.**

- At least 12 characters, or a 6-word diceware-style phrase; allow paste and
  Unicode; normalise with NFKC; no maximum length.
- Reject common passwords and the app name. Use a strength estimator rather
  than a naive character-class rule.
- PBKDF2-HMAC-SHA256 with at least 600,000 iterations and a 32-byte salt is the
  platform-only fallback (`PBKDF2WithHmacSHA256` is available on API 26+).
- Argon2id (`m = 64 MiB`, `t = 3`, `p = 1`, 16-byte salt) is allowed only with
  a vetted dependency such as BouncyCastle's `Argon2BytesGenerator` or a native
  binding, benchmarked on the target device. It is not a B1 requirement.
- A 4-digit PIN is never acceptable: roughly 10,000 possibilities, trivial to
  brute-force offline. An 8+ digit numeric PIN is allowed only with an explicit
  warning and is still worse than the generated code.
- Derive on a background dispatcher; show progress; never block the main
  thread.

**Why the generated code is the default.** The recovery wrapper is the weakest
link in Tier B: an attacker with the envelope and ciphertext can attack it
offline and bypass the Keystore. A KDF cannot add entropy that a human secret
does not have. The generated code is not brute-forceable; a 12-character
passphrase is often only 50-60 bits.

**The code is not a backup.** It only unwraps the keyset in the existing
envelope. Uninstall, clear-data or factory reset removes the envelope and
ciphertext, and the code then unwraps nothing. Export is the only data-recovery
path.

### 2.4 Changing the recovery secret

1. Require the current recovery code/passphrase, or a valid Keystore unwrap plus
   an explicit re-auth.
2. Generate a new code (default) or derive a new recovery KEK from the new
   custom passphrase.
3. Unwrap the existing serialized Tink keyset and wrap it with the new recovery
   KEK. Re-wrap the Keystore copy too, with a fresh nonce, so the envelope
   rewrite is atomic and both wrappers are current.
4. Write a new envelope to a temp file, fsync and rename.
5. Verify the new envelope by unwrapping **both** wrappers and parsing the
   keyset.
6. Only then discard the old envelope. Show the new generated code once and
   require acknowledgement.

No media file is re-encrypted. This is the main reason to use one vault keyset.

### 2.5 Keystore invalidation paths

| Event | What happens | Correct response |
|-------|--------------|------------------|
| New biometric enrolled | **Not an invalidation path for this design.** A time-bound key whose user-authentication type includes `AUTH_DEVICE_CREDENTIAL` is not tied to biometric enrolment; only a biometric-bound key (`AUTH_BIOMETRIC_STRONG` without the device-credential bit) is affected. | If a future config uses a biometric-bound key, catch `KeyPermanentlyInvalidatedException`; otherwise the credential path continues to work. Recovery-code rewrap remains the fallback for any invalidation. |
| Screen lock changed/removed | Time-bound auth-bound keys may be invalidated; non-auth keys may survive | Recovery-code rewrap; if no recovery code, data is lost |
| Key used outside its validity window | `UserNotAuthenticatedException` (or an auth-required failure) | Re-run `createConfirmDeviceCredentialIntent`, then retry; do not create a new keyset |
| App data cleared | Keystore aliases and envelope are gone | No recovery; fresh install |
| App uninstalled | Keystore aliases and `noBackupFilesDir` are gone | No recovery; export was the only path |
| Factory reset / new device | Everything is gone | No recovery; encrypted export is a future feature |
| OS upgrade / OEM bug | Keystore may throw `KeyStoreException` or return null | Fail closed; try the recovery code; never silently create a new empty vault over existing files |

`createConfirmDeviceCredentialIntent` is sufficient for a time-bound
auth-bound key and works from the current `ComponentActivity`. A
`FragmentActivity` is only required if the design later moves to per-use
`BiometricPrompt` + `CryptoObject` authentication. The app must still handle
`KeyPermanentlyInvalidatedException`, `UserNotAuthenticatedException`,
`UnrecoverableKeyException` and `KeyStoreException`; the recovery-code path is
the same in all cases.

### 2.6 Export before uninstall

Android does not provide a reliable "user is about to uninstall" callback.
NOVA cannot intercept uninstall and must not pretend to.

Uninstall loss is **P1**, not P0. A file already restored to public
`Movies/Nova` survives uninstall; that is V1's existing escape hatch. V1.1 only
needs honest warning copy, not a full export flow. V2 adds export.

Practical mitigation:

- Show a persistent warning in the vault whenever it is non-empty:
  "Uninstalling NOVA deletes these files. The recovery code is not a backup.
  Restore or export what you want to keep."
- Add "Export all" in Settings -> Storage & privacy -> Vault (V2).
- Put the same warning in onboarding/vault setup, not only in a help page.
- On Android 13+, the system may show a "clear app data" confirmation; NOVA
  cannot add to it.
- Do not claim that "export before uninstall" is automatic.
- Do not imply that the recovery code can restore data after uninstall; it
  cannot, because the envelope is gone.

### 2.7 Recovery failure matrix

| Situation | Result | Must not happen |
|-----------|--------|-----------------|
| Device credential works, Keystore key valid | Unlock | No recovery-code prompt needed |
| Device credential works, Keystore key invalid | Recovery-code prompt; rewrap on success | Silent new vault |
| Auth-bound key outside validity window | Credential confirmation, then retry | Treating `UserNotAuthenticatedException` as a lost vault |
| No device credential, recovery code known | Unlock with the code | Opening without any gate |
| No device credential, recovery code lost | Unrecoverable; reset only | Fake repair or data loss without confirmation |
| Envelope corrupt | Fail closed; reset only | Overwriting the envelope with a fresh one |
| Wrong recovery code 10 times | UI delay/retry | Permanent lockout that a process kill bypasses; false security claim |
| App uninstalled | No recovery | Claiming backup/restore of vault |

### 2.8 Recovery acceptance tests

- Keystore round-trip on a real device and an emulator, including a time-bound
  auth-bound key authorized by `createConfirmDeviceCredentialIntent`.
- `setUserAuthenticationParameters` on API 30+ and
  `setUserAuthenticationValidityDurationSeconds` on API 26-29.
- Simulated `KeyPermanentlyInvalidatedException` -> recovery code -> rewrap ->
  reopen the same file.
- Wrong recovery code -> auth failure -> no file deletion.
- Correct recovery code on a device with a changed lock -> unlock.
- Envelope corruption -> `BROKEN`, reset requires typed confirmation.
- Both wrappers unwrap the same Tink keyset; a raw-DEK payload is rejected.
- Journal recovery for an interrupted encrypt, decrypt, export and migration.
- Uninstall/reinstall test that proves the vault is gone and the export is the
  only surviving copy.

---

## 3. Onboarding

### 3.1 Current V1 onboarding, step by step

1. `NovaApplication.onCreate()` calls `FirstRunState.initialize(this)` before
   any UI.
2. **First-run marker.** Current V1: `FirstRunState` reads
   `files/datastore/nova_settings.preferences_pb`; if the marker
   `first_run_eligible` is not already stored, it stores `!settingsFile.exists()`
   in `SharedPreferences`, which is backed up. Target V1.1: write the marker in
   `noBackupFilesDir/nova_first_run` (or a `noBackupFilesDir` JSON file) so a
   restored backup cannot carry a stale marker. The settings file still decides
   eligibility on a genuinely fresh install.
3. `NovaNavHost` collects `setupGuideCompleted` from DataStore. The value is
   `null` until DataStore answers.
4. `OnboardingPolicy.shouldOpenFirstRunGuide` returns true only when:
   `firstRunEligible == true`, `setupGuideCompleted == false`, and the route
   has not already been handled in this process.
5. When true, the nav host navigates to `FIRST_RUN_SETUP` with
   `launchSingleTop`. This is `BackgroundSetupScreen(autoRequestNotifications =
   true)`.
6. The screen shows:
   - "Set up NOVA" / "Keep downloads reliable";
   - a static background-download card;
   - step 1 Notifications (real runtime permission on API 33+);
   - step 2 Battery optimization (system settings shortcut);
   - step 3 Storage location (opens `Movies/Nova` in Files, or app details);
   - an honest note about Android background limits;
   - "Finish setup".
7. On entry, `LaunchedEffect` auto-launches `POST_NOTIFICATIONS` once on API
   33+, before the user taps the step.
8. Finish calls `settingsViewModel.setSetupGuideCompleted()` and pops back.
   Back does the same: **back is treated as completion**.
9. Pending shared links and notification routes wait for
   `setupGuideCompleted == true`; they are not lost, just deferred.
10. The bottom bar is hidden on this route; the first-run guide is a drill-down
    with a back affordance.

Relevant code:

- `core/common/FirstRunState.kt`
- `navigation/OnboardingPolicy.kt`
- `navigation/NovaNavHost.kt` (`FIRST_RUN_SETUP`, `LaunchedEffect`,
  `BackgroundSetupScreen`)
- `feature/settings/BackgroundSetupScreen.kt`
- `feature/settings/SystemSettings.kt`
- `core/datastore/SettingsDataStore.kt`

### 3.2 Current onboarding gaps

| Gap | Effect |
|-----|--------|
| The screen is "background setup", not app onboarding | New users never learn what NOVA is, what the vault is, or what the privacy tiers mean |
| Notification permission is requested before context | Android 13 denial is more likely; the user has not started a download yet |
| Back = complete | A user can dismiss onboarding without reading anything, and it will not return |
| No vault introduction | The vault appears later as a pill in Library, with no setup explanation |
| No API 26-28 storage step | Public publishing can silently fall back to app storage; the user only sees a completed download |
| Permanent notification denial has no settings fallback | The "Tap to allow" row relaunches a prompt that may never appear. A separate "asked before" flag is required: `askedBefore && !granted && !rationale` is permanent; rationale `false` alone is ambiguous |
| Setup guide is only reachable from Settings -> Permissions | Users who dismiss it have no obvious second chance |
| First-run marker uses settings-file existence and is backed up | A restored backup can leave a stale marker and skip or replay onboarding; move the marker to `noBackupFilesDir` |
| Onboarding is not versioned | A future vault introduction cannot be shown once to existing users without a new flag |

### 3.3 Target onboarding options

| Option | Flow | Pros | Cons | Recommendation |
|--------|------|------|------|----------------|
| A. Vault-first | Launch -> vault setup -> recovery -> onboarding -> permissions -> Home | Strong privacy identity; keys exist before any file | Recovery-code wall before the user has downloaded anything; high abandonment; unused key; conflates "download app" with "safe" | Only if the product is explicitly privacy-first |
| B. Lazy vault | Launch -> short onboarding -> Home -> first move triggers setup | Contextual, no forced crypto, fewer steps | Extra step at the first move | Good baseline |
| C. Hybrid | Short onboarding with an optional "Set up vault now" card; mandatory setup at first move | Best of both; privacy-first users can opt in; everyone else is not blocked | Slightly more UI states | **Recommended** |

The requested document order (setup -> recovery -> onboarding -> permissions ->
logic) is a reasoning order, not a runtime order. Runtime should not ask for a
recovery code before the user has a file to protect.

### 3.4 Recommended runtime flow

```mermaid
flowchart TD
    A[App launch] --> B{First run?}
    B -- no --> H[Home]
    B -- yes --> C[Onboarding: what NOVA does]
    C --> D[Privacy tiers + optional vault card]
    D -- Set up now --> E[Vault setup + recovery]
    D -- Skip --> F[Permission preview]
    E --> F
    F --> G[Home]
    G --> I[First download]
    I --> J{Notifications granted?}
    J -- no --> K[Explain, then ask]
    J -- yes --> L[Download]
    K --> L
    G --> M[First Move to vault]
    M --> N{Vault ready?}
    N -- no --> O[Vault setup + recovery]
    N -- yes --> P[Unlock + move]
    O --> P
```

This is the **B1 integration order**, not the B2 target. B2 adds exactly one
thing: direct-to-vault downloads before the file ever reaches public storage.
Do not label this runtime flow "B2".

Onboarding pages, at most three:

1. **What NOVA does.** Browser, grab, download; finished files go to
   `Movies/Nova` and are visible in Gallery.
2. **The vault is different.** Files move out of the public folder, disappear
   from Gallery, and are gated. In V2, say "encrypted" only when the encryption
   path is actually shipped.
3. **Permissions, honestly.** "Notifications show progress. You can skip this
   and still download." Do not auto-prompt here; show a "Continue" button and
   ask at the first download or from the notification card.

If the user taps "Set up vault now", run the full setup in section 1, then
return to onboarding or Home. If they skip, do not create a key.

### 3.5 First-run state rules

| Situation | Current | Target |
|-----------|---------|--------|
| Fresh install | Eligible, guide shows | Show onboarding once |
| Upgrade from an older build | Marker says not eligible if settings exist | Show a one-time "what's new" only if the vault format changed |
| Reinstall | App data gone, guide shows | Show onboarding again; vault is gone |
| Clear app data | App data gone, guide shows | Show onboarding; vault is gone |
| Backup restore | Marker/settings may be restored; guide may be skipped | Marker in `noBackupFilesDir` is not restored; onboarding shows on a restored install. DataStore settings may be restored, but they do not gate the guide |
| Work profile / multi-user | Separate app data and Keystore | Show onboarding per profile; vault is per profile |
| Process death mid-onboarding | Marker already true; guide shows again | Same; do not set `setupGuideCompleted` until finish |
| Deep link while onboarding incomplete | Deferred until completed | Keep; route after onboarding, never drop the link |

### 3.6 Onboarding acceptance tests

- Fresh install shows onboarding exactly once.
- Upgrade does not replay onboarding.
- Finish and back both mark completion; a process restart does not show it
  again.
- A shared link or notification route survives onboarding and lands on the
  right screen afterwards.
- Denying notifications does not block Home, downloads or the vault.
- A backup restore does not restore the first-run marker, so onboarding is shown
  on the restored install.
- Vault setup from onboarding returns to the right place and does not create a
  second envelope.
- 200% font scale, RTL, and landscape do not clip the setup steps.

---

## 4. Permissions

### 4.1 Permission matrix

| Capability | Manifest | Runtime grant | When it is needed | If denied |
|------------|----------|---------------|-------------------|-----------|
| Notifications | `POST_NOTIFICATIONS` | Android 13+ (API 33+) | Download progress, completion, failures, foreground-service notice | Downloads still run; no drawer notification; Android may still show the FGS in Task Manager |
| Public media write (legacy) | `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion=28`) | API 26-28 | Publishing a finished file to `Movies/Nova` / `Music/Nova` | File stays in app-specific storage; Gallery does not see it; the row still completes |
| Public media read (legacy) | `READ_EXTERNAL_STORAGE` (`maxSdkVersion=28`) | API 26-28 | Reading legacy public paths if needed | Own files are still readable; avoid broad reads |
| Biometric | `USE_BIOMETRIC` (normal) if `BiometricPrompt` is used | No runtime dialog; enrolment is a system setting | Vault unlock / auth-bound KEK | Fall back to device credential or recovery code |
| Device credential | none | none | Vault unlock via `KeyguardManager` | If no secure lock, the vault is unprotected; V2 must require recovery-code-only or block setup |
| Keystore | none | none | V2 envelope | If unavailable, setup fails honestly |
| Battery optimization | none (special access) | System settings | Long background downloads | Downloads may be limited; do not block the app |
| All files access | `MANAGE_EXTERNAL_STORAGE` | Special app access, API 30+ (Settings → Special app access) | Only an advanced "manage files outside Movies/Nova" capability; **not** needed for default MediaStore publishing or SAF export | Keep the MediaStore/SAF path. Declaring the permission requires a Google Play all-files-access declaration; remove it if the advanced capability is not shipped |
| Foreground service | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | No runtime dialog; Android 14+ type declarations | Active download/playback | Service start fails or is restricted; handle gracefully |
| Install unknown apps | none | none | Not needed | - |

### 4.2 Current V1 flows

**Onboarding.** `BackgroundSetupScreen(autoRequestNotifications = true)`
auto-launches `POST_NOTIFICATIONS` on API 33+ as soon as the first-run route
is composed. The step can also be tapped later; if the permission is already
granted, it opens the app notification settings.

**First download.** `NovaNavHost` has a `requestNotifications` launcher and
calls it from the download sheet's start action on API 33+. There is no
rationale screen and no check for "denied permanently"; the launcher simply
returns.

**Notification settings.** `NotificationSettingsScreen` checks
`areNotificationsEnabled`, offers the runtime permission, and rechecks on
resume. The four style toggles are no-ops while the permission is denied, and
the screen says so.

**Storage (API 26-28).** `StorageSummaryCard` in Storage & privacy requests
`WRITE_EXTERNAL_STORAGE` when the user taps the storage card. This happens
after downloads may already have completed in app storage. Granting it does not
republish those files.

**Battery.** `openBatterySettings` opens the system battery-optimization list,
falling back to app details. It does not request the app-specific exemption
directly.

**Vault.** No runtime permission. `VaultScreen` checks
`KeyguardManager.isKeyguardSecure` and, on API 29+,
`BiometricManager.canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)`.
`createConfirmDeviceCredentialIntent` is the gate.

### 4.3 Current permission gaps

1. **Double prompt.** Onboarding auto-asks; the first download asks again if
   the user denied or skipped.
2. **Permanent denial loop.** The onboarding "Tap to allow" row and the
   notification screen both relaunch the permission even when Android will not
   show it again. `shouldShowRequestPermissionRationale == false` alone is
   ambiguous: it is also false before the first request. The app needs its own
   persisted "asked before" flag; permanent denial is
   `askedBefore && !granted && !shouldShowRequestPermissionRationale`.
3. **No rationale.** Android 13 users see the system prompt with no in-app
   explanation of why notifications matter.
4. **API 26-28 storage is late.** The app can complete a download into app
   storage and never tell the user that Gallery will not see it. The storage
   card is buried in Settings.
5. **No republish.** Granting storage later does not move existing app-storage
   downloads into `Movies/Nova`.
6. **Battery shortcut is generic, but not a gap.** It opens the optimization
   list, not the app-specific exemption request. That is Play-policy-safe and
   intentional; the app must not request `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`
   just to get a one-tap dialog.
7. **No biometric enrolment state.** The vault gate reports `UNPROTECTED` on a
   device with no lock; it does not offer to enrol or explain the tradeoff
   beyond the warning note.
8. **No notification-channel state.** A user can grant the runtime permission
   but disable the "Downloads" channel; the app only checks
   `areNotificationsEnabled`, not the channel.

### 4.4 Target permission policy

**Principle: just-in-time, explain-then-ask, never block the core.**

| Permission | Ask at | Rationale | Permanent denial |
|------------|--------|-----------|------------------|
| Notifications | First download (and a non-blocking onboarding preview) | "Progress and completion alerts; downloads still run without this." | Inline card + "Open notification settings"; only after `askedBefore && !granted && !rationale`; never re-prompt |
| Storage (API 26-28) | Before the first public publish, or onboarding if the user wants Gallery visibility | "Android 9 and older need this to save into Movies/Nova." | Complete in app storage; show "Saved inside NOVA" and a Settings action to grant and optionally republish |
| Biometric | Vault setup / unlock | "Use fingerprint or face; your screen lock still works." | Device credential or recovery code |
| Battery | Before a long download or from setup | "Android may pause long transfers; this opens the battery setting." | Warning only; the generic settings shortcut is Play-policy-safe |
| All files access | Settings → Storage & privacy (advanced) | "Reserved for advanced file tools. Normal downloads use MediaStore and do not need this special system access." | Not required; SAF/MediaStore remain the default. Open the system special-access page, never a runtime dialog |
| Vault credential | Vault setup | "The vault is protected by your screen lock. If you lose it, use the recovery code." | Recovery-code-only or block setup |

Permission state machine:

```mermaid
stateDiagram-v2
    [*] --> NOT_ASKED
    NOT_ASKED --> ASKED: persist askedBefore, then launch prompt
    ASKED --> GRANTED: system grants
    ASKED --> DENIED_ONCE: user denies
    DENIED_ONCE --> GRANTED: user grants from settings
    DENIED_ONCE --> DENIED_PERMANENTLY: next request returns false and !rationale
    DENIED_PERMANENTLY --> GRANTED: user grants from settings
    GRANTED --> REVOKED: user revokes in settings
    REVOKED --> DENIED_ONCE: ask again with rationale
```

Rules:

- Recheck on every `ON_RESUME`; settings can change while the app is backgrounded.
- Persist `askedBefore` **before** launching the system prompt. Permanent denial
  is `askedBefore && !granted && !shouldShowRequestPermissionRationale`.
  `shouldShowRequestPermissionRationale == false` alone is not permanent; it is
  also false before the first ask.
- Never infer a permanent denial from a single `false`.
- Do not ask the same permission twice in one session without a user action.
- Keep a "Not now" path everywhere.
- Do not request `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; open the generic
  battery-optimization settings instead.
- The vault setup must not be blocked by notification or storage permissions;
  it only needs the credential/recovery-code decision.

### 4.5 Permission copy

- Notifications: "NOVA can show progress and completion alerts. Downloads still
  work if you skip this."
- Storage (legacy): "Android 9 and older need storage access to put files in
  Movies/Nova. Without it, files stay inside NOVA."
- Biometric: "Unlock the vault with your fingerprint or face. Your screen lock
  also works."
- Battery: "Android may pause long downloads in the background. This opens the
  setting; it is optional."
- Vault: "Your screen lock protects the vault. If you lose it, the generated
  recovery code is the only way back."

### 4.6 Permission acceptance tests

- Fresh install on API 33: onboarding does not trap the user; deny -> Home
  works; first download asks again with rationale; after the next denial the
  settings card appears, with no silent loop.
- `askedBefore == false` + `rationale == false` is treated as a first ask, not a
  permanent denial.
- `askedBefore == true` + not granted + `rationale == false` is treated as
  permanent and opens app notification settings instead of re-prompting.
- API 26-28: deny storage -> download completes in app storage with an honest
  label; grant later -> optional republish works.
- Grant/revoke notifications in system settings -> UI reflects it on resume.
- Disable the Downloads channel while the permission is granted -> UI says
  alerts are off.
- Vault setup on a device with no lock -> either recovery-code-only or a clear
  block; never a silent open.
- Vault setup on a device with a lock but no enrolled biometric -> device
  credential path still works.

---

## 5. Vault logic

### 5.1 Invariants

Every vault operation must preserve these:

1. A task has exactly one canonical path; after any successful operation the
   Room row and the file agree.
2. A file is either public or vaulted, never both. A journal exists only while
   a move is in flight.
3. The vault directory is app-private, has no MediaStore row and is not
   Gallery-visible.
4. No plaintext Tink keyset, recovery code/passphrase or recovery KEK is
   written to disk or logs.
5. No source is deleted until the destination is written, flushed, verified and
   the Room row is committed.
6. The vault is gated on entry, re-locked on `ON_STOP`, and locked by an idle
   timeout measured with `elapsedRealtime`; `FLAG_SECURE` is set while vault
   content or setup is on screen.
7. Notifications and logs do not reveal titles for vault-only content.
8. Restore preserves the pre-vault `visibleInDownloads` value; it does not
   hard-code the row back to hidden.

### 5.2 File state model

```mermaid
stateDiagram-v2
    [*] --> PUBLIC
    PUBLIC --> ENCRYPTING: move to vault
    ENCRYPTING --> VAULTED: ciphertext verified + Room committed
    ENCRYPTING --> PUBLIC: cancel / write fail / commit fail
    VAULTED --> DECRYPTING: export or restore
    DECRYPTING --> PUBLIC: output verified
    DECRYPTING --> VAULTED: cancel / fail
    VAULTED --> DELETING: delete
    DELETING --> [*]
    VAULTED --> MIGRATING: V1 plaintext migration
    MIGRATING --> VAULTED: per-file verified
```

Session state is separate: `LOCKED` / `UNLOCKED`. A file can be `VAULTED` while
the session is locked; the list must not be readable until unlock.

### 5.3 Current V1 operations

#### Move in

1. `LibraryViewModel` rejects non-completed or already-vaulted tasks.
2. `moveToVault` runs on `Dispatchers.IO`, first `recoverJournals()`.
3. Missing source -> `MissingFile`; no row change.
4. `vaultDir()` creates `filesDir/vault`; `.nomedia` is written once.
5. `uniqueDestination()` keeps the original name unless occupied, then adds
   ` (2)`, ` (3)`, ...
6. `writeJournal()` stores id, source, destination and direction in
   `filesDir/vault_journals/<id>.move`.
7. `place()` tries `renameTo`; on failure it streams a copy, checks length,
   deletes the source only after the length matches.
8. Room is updated with `vaulted = true`, `visibleInDownloads = false`, the new
   name/path and `updatedAt`. Target V1.1: save the pre-vault value in a new
   `visible_in_downloads_before_vault` column (and in the journal) before
   setting it false.
9. If the Room commit fails, the file is moved back and the journal is left for
   reconciliation.
10. On success, the public MediaStore row is removed explicitly
    (`PublicMediaPublisher.remove(source.absolutePath)` deletes by `DATA` on API
    29+ and rescans the now-missing path on API 26-28), and only then is the
    journal deleted. The title-bearing completion notification is cancelled
    last. If the process dies between the Room commit and the journal delete,
    startup reconciliation retries the removal for the committed row.
11. Do not treat the filesystem move as proof that the row is gone. A rename or
    copy can leave the MediaStore row behind until an explicit delete/scan, and
    the result differs by API and provider. The explicit removal in step 10 is
    the contract; Gallery and MediaStore must be verified on API 26-28 and 29+
    separately (section 5.18).

Tests cover relocation, `.nomedia`, idempotency, missing file, copy fallback,
notification cancellation, and the journal crash cases, including retries of the
MediaStore side effect for an already-committed move or restore.

#### Restore

1. Row must exist and be vaulted; a public row is a no-op success.
2. Missing file -> `MissingFile`; no row change.
3. `publicRoot()` is `Movies/Nova` (or app-specific fallback if the public
   folder cannot be created).
4. `uniqueDestination()` avoids clobbering a newer public file.
5. Same journal/place/Room pattern, with `toVault = false`.
6. On success, `PublicMediaPublisher.scan(...)` re-indexes the public file so
   Gallery sees it, before the journal is deleted; reconciliation retries the
   reindex for a committed restore after a crash.
7. Current: `visibleInDownloads` is set to `false`; the row appears in Library
   but not in Downloads. Target V1.1: restore the value saved in
   `visible_in_downloads_before_vault` (journal fallback), defaulting to `true`
   only for legacy vault rows that have no saved value.

#### Delete

1. Row must be vaulted.
2. File is deleted best-effort; if it is already gone, the row is still
   deleted.
3. If the file delete fails, the row stays, so the vault does not silently lose
   track of a remaining file.
4. The completion notification is cancelled.

There is no secure-erase claim. Deleting a file on flash storage does not
guarantee the bytes are gone.

#### Startup reconciliation

`NovaApplication.onCreate` launches `vaultRepository.reconcile()`. It scans
`filesDir/vault_journals/*.move` and applies the three cases described in
section 2.1. This is the current crash-safety backbone and must be extended,
not replaced, for V2.

#### Lock lifecycle

- `unlocked` is `remember { mutableStateOf(false) }`: process death or a new
  screen entry starts locked.
- `ON_STOP` sets `unlocked = false` and clears `pendingDelete`.
- `ON_RESUME` re-reads the gate capability, because the user may have added or
  removed a lock while in system settings.
- `FLAG_SECURE` is added while `VaultScreen` is composed and cleared on exit if
  it was not already set.
- Current: there is no idle timeout while the screen stays resumed. Target:
  lock after a short idle window (for example 2 minutes) measured with
  `SystemClock.elapsedRealtime()`, not `System.currentTimeMillis()`, so a clock
  change cannot extend the session.
- In multi-window, `ON_STOP` may not fire when another window gains focus, so
  the unlocked vault can remain visible.

#### Listing, playback and thumbnails

- `LibraryViewModel.vaulted` comes from `observeVaulted()`; the Library filters
  vaulted rows out of its main list.
- The vault row shows a tinted glyph (`NovaThumbnail` with a play/music icon),
  not a decoded frame. That is good for privacy and should remain the default
  until encrypted thumbnails are designed.
- There is no play action in the vault. The user must restore to public
  storage first.
- `PlayerScreen` opens `File(item.localPath)` directly. It cannot play a
  vault-only item today.

### 5.4 Current V1 gaps

| Gap | Impact |
|-----|--------|
| Plaintext at rest | Tier B not met; root/forensic reads files |
| No export | Uninstall or a lost device means permanent loss. P1 for UX: files already restored to public `Movies/Nova` survive; V1.1 needs honest warning copy, V2 adds export |
| No playback from vault | Restore exposes the file publicly just to watch it |
| No progress for large moves | A 4 GB move looks stuck behind a spinner |
| No free-space preflight | A copy can fail halfway; the journal recovers, but the user sees a failure |
| No idle timeout | An unlocked vault left open stays open; use `elapsedRealtime` when added |
| Multi-window gap | `ON_STOP` is not guaranteed when another window is focused; add an idle timeout/`ON_PAUSE` grace period |
| Restore hard-codes `visibleInDownloads = false` | Library shows the row, Downloads does not; store and restore the pre-vault value |
| Delete is best-effort | If the file cannot be deleted, the row remains; there is no retry action |
| No V1->V2 migration | A future encrypted build cannot read `filesDir/vault` plaintext |
| No direct-to-vault | Private downloads always touch public storage first |
| No SAF export state | A future SAF picker will trigger `ON_STOP`; the export must re-auth/resume instead of holding keys across the picker |

### 5.5 Target V2 storage layout

Use Tink `StreamingAead` with
`PredefinedStreamingAeadParameters.AES256_GCM_HKDF_4KB` for the file stream.
The B1 skeleton pins `com.google.crypto.tink:tink-android:1.24.0`; in that
artifact `StreamingAead.newSeekableDecryptingChannel(SeekableByteChannel,
byte[])` exists and `StreamingAeadKeyTemplates` is deprecated, so use the
`PredefinedStreamingAeadParameters` form. Pin 1.24.0 or newer; do **not** use
Tink 1.0-1.3.x for streaming AEAD because of the segment-counter overflow
issue. Do **not** use the deprecated `androidx.security.crypto`
`EncryptedFile`/`MasterKey` APIs, and do not hand-roll AES-CTR. Those APIs used
the same `AES256_GCM_HKDF_4KB` primitive; only the wrapper library is
deprecated. If CTR is ever considered for a specific reason, it needs a
separate HMAC, constant-time tag verification, and seek/reopen tests before it
can be trusted.

```
noBackupFilesDir/
  vault/
    envelope.v1              # Keystore- and recovery-wrapped Tink keyset
    files/
      <task-id>.nova         # Tink StreamingAead ciphertext
    tmp/
      <task-id>.part         # encrypt/decrypt scratch, deleted on startup
    journal/
      <task-id>.move         # file <-> Room crash window
```

Why `noBackupFilesDir`:

- Auto Backup excludes `getCacheDir()`, `getCodeCacheDir()` and
  `getNoBackupFilesDir()`; this is stronger than a rules-file exclusion for the
  vault;
- it is still app-private, so other apps cannot list it;
- it keeps the vault separate from `filesDir/vault` during migration;
- both cloud backup and device-to-device transfer exist, and the config is
  version-split: keep `dataExtractionRules` (Android 12+) **and**
  `fullBackupContent` (Android 11 and below), otherwise one path can silently
  restore the vault;
- restore runs on every install, so the first-run marker belongs here too;
- it still needs an explicit device-transfer test because D2D behaviour varies
  by OEM and API level.

Do not put encrypted files in `cacheDir`: the OS can delete them under storage
pressure without telling the app.

### 5.6 V2 move-in transaction

1. User taps Move to vault. Ensure vault is `READY`; if not, run setup
   (section 1).
2. Ensure session is unlocked; if not, gate.
3. Reject if the task is not `COMPLETED`, already vaulted, or the source is
   missing.
4. Preflight free space: at least the plaintext size plus AEAD overhead plus a
   safety margin. For a copy, the source and ciphertext coexist until commit.
   (Migration is different: it needs the largest file plus a margin, not the
   whole vault size; see 5.7.)
5. Open the source read-only; create `tmp/<id>.part` in the vault.
6. Encrypt with Tink `StreamingAead.newEncryptingChannel(...)` using
   `AES256_GCM_HKDF_4KB`. Bind a stable AAD such as
   `nova-vault:v1:<task-id>` so a ciphertext cannot be swapped between rows.
7. Flush/fsync; close; verify the ciphertext can be opened and its plaintext
   length matches.
8. Write the journal with source, temp, final path, direction and the
   pre-vault `visibleInDownloads` value.
9. Rename temp -> `files/<id>.nova`.
10. Commit Room: `vaulted = true`, `visibleInDownloadsBeforeVault =` the saved
    value, `visibleInDownloads = false`, `destinationPath = ciphertext path`,
    `storageFormat = ENCRYPTED_V1`, `plaintextSize = source length`, `updatedAt`.
11. If the Room commit fails: delete the ciphertext, recreate the journal state
    for reconciliation, keep the plaintext, return `CopyFailed`.
12. On success: delete the plaintext, cancel the title-bearing completion
    notification, delete the journal, show "Moved to vault".
13. If plaintext deletion fails, keep the row pointing at the ciphertext and
    record the orphan plaintext in the journal; reconciliation deletes it after
    confirming the row is committed. Never leave both readable without a
    record.

Do not stream-encrypt directly over the source file. A crash would corrupt the
only copy.

### 5.7 V1 -> V2 migration

This is the first vault setup for existing users and the riskiest file
operation in the project.

1. On startup, if `filesDir/vault` contains media and no V2 envelope exists,
   enter `MIGRATING` and show a blocking wizard (the rest of the app can remain
   usable; the vault cannot).
2. Explain: "NOVA will encrypt the files already in your vault. Keep the app
   open and do not uninstall. You need free space equal to the largest vault
   file plus a safety margin; files are migrated one at a time, not the whole
   vault at once."
3. Run setup (section 1) to create the envelope. Do not reuse the plaintext
   directory as the ciphertext directory.
4. Write a migration marker listing the files and their states, including each
   file's pre-vault `visibleInDownloads` value and plaintext size. A per-file
   journal is safer than one global marker.
5. For each file:
   - verify the plaintext exists and the row is still vaulted;
   - preflight space;
   - encrypt to `tmp/<id>.part`;
   - verify by opening the ciphertext and comparing length;
   - rename to `files/<id>.nova`;
   - update Room to the encrypted path and `storageFormat`;
   - delete the plaintext only after the Room commit;
   - mark the file done.
6. On crash, resume from the marker:
   - ciphertext verified + Room committed -> delete plaintext, mark done;
   - ciphertext exists but Room not committed -> delete ciphertext, retry;
   - plaintext exists, no ciphertext -> retry;
   - neither -> report the loss; do not invent a file.
7. After all files are done, remove the old `.nomedia` and the empty
   `filesDir/vault` directory. Keep the old directory until it is empty.
8. Show progress and allow cancel between files. Cancelling leaves a valid
   mixed state only if every file has a per-file `storageFormat`; otherwise
   keep the wizard blocking.
9. Do not allow new moves, restore or playback of a file that is mid-migration.
10. A failed migration must not delete the only readable copy. If a file cannot
    be encrypted, leave it plaintext and leave the vault in `MIGRATING`/`BROKEN`;
    do not mark the whole vault encrypted.

Schema requirement: add `storage_format` (or `encryption_version`), a nullable
`plaintext_size` (needed to bound seekable playback reads; Media3's
`DataSource` has no `getLength()`) and a nullable
`visible_in_downloads_before_vault` column to `downloads`, with a Room
migration. Without `storage_format`, the app cannot tell a V1 plaintext path
from a V2 ciphertext path after a process restart. Without the saved visibility
value, restore has to guess.

### 5.8 V2 playback

Do not decrypt to a temp file. Use a Media3 custom `DataSource` backed by
Tink's **seekable** decrypting channel:

- `open(DataSpec)`: resolve the task id, open the ciphertext with
  `FileChannel.open(path, READ)`, call
  `streamingAead.newSeekableDecryptingChannel(channel, aad)`, then
  `position(dataSpec.position)`. Position must be in
  `0..plaintextLength`: exactly at the end succeeds and makes the first `read`
  return `C.RESULT_END_OF_INPUT`; greater than the end throws a
  `DataSourceException` with reason
  `ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE`. For a bounded request, `open`
  returns `dataSpec.length` even when the range extends past EOF; for an
  unbounded request it returns the remaining plaintext length.
- `read(buffer, offset, length)`: wrap the byte array in a `ByteBuffer` and read
  from the decrypting channel; return `C.RESULT_END_OF_INPUT` at EOF and at the
  end of a bounded range. Never return plaintext beyond `DataSpec.length` when
  it is set.
- `getUri()`: return `null` while the source is closed, and the opaque
  `nova-vault://<id>` URI only while it is open. Never a filesystem path.
- `close()`: must be safe even if `open()` threw, and must be idempotent. Close
  the decrypting channel (which closes the underlying `FileChannel`) and clear
  the buffers.
- Plaintext length: `DataSource` has no `getLength()` method. Pass
  `plaintextLength` from the Room row/vault header, expose it as a separate
  property, and use it to bound `open`/`read`. Never use the ciphertext file
  length.

Requirements:

- Use `StreamingAead.newSeekableDecryptingChannel(SeekableByteChannel, byte[])`;
  this exists in Tink Android 1.24.0 and supports `position(long)`. The
  non-seekable `newDecryptingChannel(ReadableByteChannel, byte[])` is **not**
  enough for Media3 seeking.
- AAD is stable per file, for example `nova-vault:v1:<task-id>`; it must match
  exactly at encrypt and decrypt. Do not put the mutable path in the AAD.
- Seek forward/backward, reopen after `close`, range requests, and EOF tests.
- No plaintext cache on disk; a small in-memory segment cache is acceptable.
- `FLAG_SECURE` on the player route when the item is vaulted.
- Pause and lock on `ON_STOP`; release the decrypting channel before locking.
- Resume position keyed by task id, not the absolute path (paths change on
  migration and restore).
- Screenshots and recents previews stay blocked.
- `VaultDataSource` is one-shot/thread-confined; create one per playback and do
  not share it across players.

### 5.9 V2 thumbnails

V2 requirement: vault thumbnails must never exist as plaintext in a shared
cache. There are two compliant designs:

- Default: keep the glyph (`NovaThumbnail` tint + icon), which stores no
  content at all.
- If a real frame is required, encrypt the thumbnail blob with the same Tink
  streaming keyset (AAD `nova-thumb:v1:<task-id>`) and store it inside the
  vault, or decode through an in-memory `MediaDataSource` that wraps the
  decrypting channel. Never write a decrypted JPEG to `cacheDir`, `filesDir`,
  or the public MediaStore.

Additional rules:

- Bound the in-memory cache by count and bytes; clear it on lock/`ON_STOP`.
- Do not put vault thumbnails in a shared image cache or the system photo
  picker.
- A thumbnail is content; the vault gate must cover it.

### 5.10 V2 export and restore

Two distinct actions:

1. **Export a copy (SAF).** `ACTION_CREATE_DOCUMENT` for one file, or
   `ACTION_OPEN_DOCUMENT_TREE` for "Export all". Stream-decrypt to the content
   resolver. On success, offer "Remove from vault after export" as an explicit
   checkbox, default off.
2. **Restore to public storage.** Insert into `Movies/Nova` / `Music/Nova`
   through MediaStore (`IS_PENDING=1`, copy, clear `IS_PENDING`) or the legacy
   path on API 26-28. Use a collision-safe name. On success, optionally keep
   the vault copy or remove it with confirmation.

**SAF must survive the `ON_STOP` re-lock.** The system picker is another
activity; opening it backgrounds NOVA, and the vault lock is expected to fire.
Do not hold the keyset or a decrypting channel across the picker. Use a
pending-export record plus re-authentication:

1. Before launching the picker, persist a `PendingExport` record:
   `taskId`, display name, MIME type, target URI (filled after the result),
   `createdAt`, and state. Keep it in `noBackupFilesDir/vault/export-pending/`
   or an encrypted app-private record.
2. Launch the picker. `ON_STOP` locks the vault and clears the session keys.
3. On the picker result, call `takePersistableUriPermission` when the provider
   grants it. If the session is locked, show "Unlock to finish export" and
   re-authenticate with the device credential or the recovery code.
4. Unwrap the keyset only after re-auth, open the ciphertext, and stream-decrypt
   to the URI. Close the channel, verify the output length, then clear the
   pending record. Only then offer to remove the vault copy.
5. If the user cancels, clear the pending record; the vault is unchanged.
6. If the process dies, resume from the pending record on next launch. If the
   URI grant did not survive, ask the user to pick the destination again; do
   not silently write to a different path.

For "Export all", open a tree once, re-authenticate once after returning, then
write each file with `DocumentsContract.createDocument`. If the app is
backgrounded mid-export, pause and require re-auth on return; do not keep the
keyset alive in a background service just to finish an export.

Rules:

- Verify the output length before deleting the vault copy.
- Cancelling the system picker leaves the vault unchanged.
- Do not export to a world-readable path automatically.
- Exporting plaintext is a deliberate privacy downgrade; say so.
- If a SAF document was partially written and the export fails, try
  `DocumentsContract.deleteDocument`; if that is not possible, tell the user
  and keep the vault copy.
- On API 26-28, restore/export to public storage needs the storage permission;
  fall back to SAF.
- Restore to MediaStore has no picker, so it can run while unlocked. If the app
  is backgrounded, cancel the copy, keep the vault copy, and re-auth/retry on
  resume. Restore writes the saved `visibleInDownloads` value, not `false`.

### 5.11 V2 delete

- Confirm with the file name and "This cannot be undone."
- Stop playback and close any decrypting channel first.
- Delete the ciphertext, then the Room row. If the file is already missing,
  delete the row and report "already removed" rather than crashing.
- Delete any temp file for the task.
- Do not claim secure erase. The Tink keyset remains in the envelope; deleting
  one file does not rotate it. If the threat model later requires crypto-erase,
  use per-file keys or rotate the vault keyset and re-encrypt survivors.
- A failed file delete keeps the row so the user can retry.

### 5.12 Direct-to-vault (B2, after the B1 skeleton)

- Add "Save to Vault" to the download sheet only when the vault is `READY`.
- The engine writes ciphertext to `vault/tmp` and never publishes to
  `Movies/Nova`.
- Room row is created with `vaulted = true`, `storageFormat = ENCRYPTED_V1`,
  `visibleInDownloads = false`, `plaintextSize` known from the response (or
  updated at completion).
- The progress/completion notification must not contain the title; say
  "Private download" and the generic progress.
- Cancel deletes the ciphertext/temp; resume semantics for encrypted partial
  files must be designed before shipping (HTTP range + AEAD segments).
- If the engine cannot support encrypted resume, direct-to-vault can restart
  from zero; do not silently corrupt a partial segment.

This is deliberately after B1. B1 is: setup + envelope + move-in + playback +
export + migration. B2 is: direct-to-vault and encrypted resume.

### 5.13 Concurrency, storage and lifecycle

- One vault mutex for mutating operations. Two moves, a move and a delete, or a
  move and a migration must not interleave.
- One operation per task; the UI shows a busy row and disables the action.
- Preflight free space; fail before writing if the estimate is impossible. For
  migration, estimate the largest file plus a margin, not the whole vault.
- Clean `vault/tmp` on startup; a temp file is never authoritative.
- If the player holds a decrypting channel, delete is blocked or stops playback
  first.
- `ON_STOP`: pause playback, close the channel, clear the session keyset
  reference, lock. A pending SAF export is not cancelled; it becomes a
  re-auth/resume record.
- Idle timeout: lock after a short period of no interaction measured with
  `SystemClock.elapsedRealtime()`, never wall-clock time. `ON_STOP` is the
  primary lock; the timeout covers multi-window and a screen that stays on.
- Multi-window: `ON_STOP` may not fire in split-screen; use the idle timeout
  and/or `ON_PAUSE` with a short grace period. Decide explicitly and test it.
- SAF: never hold the keyset across the system picker. Persist a pending-export
  token, re-auth on return, and resume from the recorded URI.
- Work profile / multi-user: each profile has its own app data and Keystore;
  never share an envelope across users.
- Removable storage: the vault lives in internal `noBackupFilesDir`, not on
  removable media, so ejection cannot orphan it.

### 5.14 Edge-case matrix

| Case | Expected behaviour |
|------|--------------------|
| No secure lock | V2 setup requires recovery-code-only access or blocks; never silently opens |
| Biometric enrolled after setup | An `AUTH_DEVICE_CREDENTIAL` time-bound key is not invalidated by enrolment; a biometric-bound key would be. Recovery-code rewrap is the fallback for any invalidation. |
| Screen lock changed | Same as above; recovery-code rewrap |
| Keystore key missing but envelope intact | Recovery-code unwrap; create new KEK; rewrap |
| Auth-bound key outside validity window | Credential confirmation, then retry; no new keyset |
| Both wrappers broken | `BROKEN`; reset only with typed confirmation |
| Process death during encrypt | Journal/temp cleanup; plaintext intact; retry |
| Process death during decrypt/export | Output temp/partial SAF document cleanup; vault copy intact; retry after re-auth |
| SAF picker returns after `ON_STOP` | Show re-auth; resume from `PendingExport`; never hold keys across the picker |
| Idle timeout while screen is on | Lock, close channels, clear keyset reference; re-auth to continue |
| Disk full during encrypt | Keep plaintext; delete partial ciphertext; error |
| Disk full during export | Keep vault copy; delete partial output; error |
| Duplicate file name | Suffix ` (2)`, never overwrite |
| Source missing before move | `MissingFile`; row untouched |
| Room commit fails | Roll back ciphertext/plaintext; keep journal state consistent |
| File locked by player | Stop playback or block delete; no half-delete |
| Corrupt ciphertext/tag | Fail that file; do not delete other files; report |
| V1 vault with plaintext | Blocking migration; no mixed state without per-file format |
| App update during migration | Resume marker; do not assume completion |
| Uninstall | Vault gone; files restored to public `Movies/Nova` survive; export is the only vault escape |
| Backup restore | Vault excluded; first-run marker in `noBackupFilesDir` is not restored; no stale skip |
| Clock change | Timestamps only; idle timeout uses `elapsedRealtime`; no key expiry tied to wall clock |
| Low-memory kill | Session lock; no plaintext leak; journal recovery on next start |

### 5.15 V2 acceptance tests

**Unit / Robolectric**

- envelope codec round-trip; truncated/short header; wrong magic/version;
  oversized length rejected before allocation; corrupt tag fails closed;
- Keystore wrapper and recovery wrapper unwrap the **same** serialized Tink
  keyset; no raw 32-byte DEK is accepted;
- generated code: Crockford encode/decode, normalization (I/L/O/U), wrong code,
  HKDF-SHA256 RFC 5869 test vector;
- advanced passphrase: PBKDF2 parameter round-trip; change rewraps but does not
  re-encrypt media;
- Tink streaming round-trip with `AES256_GCM_HKDF_4KB`; AAD mismatch fails;
  seekable channel seek/range/EOF/reopen;
- `VaultDataSource` position/length/EOF/`getUri`/`close` with Robolectric;
- journal recovery for encrypt, decrypt, export and migration;
- `visible_in_downloads_before_vault` save/restore, including legacy null;
- migration free-space estimate uses the largest file plus margin;
- permission `askedBefore` logic: false rationale before first ask is not
  permanent;
- first-run marker in `noBackupFilesDir` is not restored;
- unique names, missing source, commit failure rollback;
- `storage_format` migration and mixed-state detection;
- notification/log title suppression for vaulted and direct-to-vault rows.

**Instrumentation**

- Android Keystore round-trip on API 26/29/30/33/36;
- time-bound auth-bound key authorized by `createConfirmDeviceCredentialIntent`
  from the existing `ComponentActivity`; verify
  `setUserAuthenticationParameters` on API 30+ and
  `setUserAuthenticationValidityDurationSeconds` on API 26-29;
- `KeyPermanentlyInvalidatedException` and `UserNotAuthenticatedException`
  simulation, recovery-code rewrap;
- Media3 `DataSource` seek/range/EOF/reopen against a real ciphertext file;
- SAF export: picker causes `ON_STOP`; re-auth and resume from `PendingExport`;
- MediaStore restore preserves `visibleInDownloads`;
- `noBackupFilesDir` not present in backup output; D2D exclusion;
- migration of a seeded V1 plaintext vault across a process kill.

**Manual device**

- Move a large file, background the app, kill it, reopen: no corruption;
- change the screen lock, reopen the vault: recovery-code recovery;
- open a SAF export, let the vault lock, return: re-auth and finish;
- leave the vault idle in split-screen: idle timeout locks it;
- uninstall and reinstall: vault gone, public `Movies/Nova` restore survives,
  export survives;
- split-screen and recents: no content leak;
- 200% text, RTL, dark/AMOLED: setup and recovery screens remain usable.

### 5.16 Definition of done for B1

**Current status (2 Dec 2026): crypto skeleton only, not B1-complete.** The
envelope, wrappers, recovery code and `VaultDataSource` exist with 28 tests.
Everything below that mentions setup UI, encrypted move-in, playback wiring,
export or migration is still open.

- Envelope + Keystore wrap + generated recovery-code wrap, with tests.
- No plaintext Tink keyset anywhere.
- Setup cannot be skipped before the first encrypted byte.
- Move-in is transactional and journaled.
- Vault playback works through a seekable decrypting `DataSource`
  (`newSeekableDecryptingChannel`).
- Export/restore works; SAF export re-auths after `ON_STOP`; restore preserves
  `visibleInDownloads`; delete is safe.
- V1 plaintext vault migrates with per-file recovery and largest-file free-space
  planning.
- `noBackupFilesDir` + explicit transfer exclusion verified.
- V1.1 uninstall warning copy exists; V2 export-before-uninstall path exists.
- Notifications/logs hide vault titles.
- `FLAG_SECURE`, `ON_STOP` lock, `elapsedRealtime` idle timeout, and no-lock
  policy are tested.
- Gate: unit + lint + debug/release APK, and device evidence for the crypto
  paths.

### 5.17 B1 skeleton → UI integration order

The skeleton is deliberately unwired. Connect it in this order, keeping the V1
move path working until the encrypted path replaces it:

1. **Setup state machine.** `UNINITIALIZED / INITIALIZING / READY / MIGRATING /
   BROKEN` with the envelope as the source of truth. Unit tests only; no UI yet.
2. **Setup flow.** Threat-model intro, generated recovery-code display and
   acknowledgement, device check, envelope write, verify both wrappers before
   declaring success.
3. **Vault gate wiring.** Unlock with the time-bound KEK; recovery-code fallback;
   re-lock on `ON_STOP`; idle timeout with `elapsedRealtime`.
4. **Encrypted move-in.** Journaled `tmp/.part` encrypt → verify → Room commit →
   delete plaintext; explicit MediaStore row removal; add `storage_format` and
   `visible_in_downloads_before_vault`.
5. **Playback wiring.** Feed `VaultDataSource` from the player route; keep
   `FLAG_SECURE`; release the decrypting channel on lock/stop.
6. **Export/restore.** SAF pending-export record plus re-auth after `ON_STOP`;
   MediaStore restore that preserves the saved visibility.
7. **V1 → V2 migration.** Blocking wizard, per-file marker, largest-file free
   space, resume after process death.
8. **B2.** Direct-to-vault and encrypted resume only after steps 1-7 are proven.

The order is deliberate: state and setup before any encrypted byte, move-in
before playback, and migration before direct-to-vault.

### 5.18 Verify pass before merging the skeleton or V1.1

1. **MediaStore row.** Move a fresh file into the vault on API 26-28 and API
   29+; query Gallery and MediaStore before/after. Do not infer removal from the
   file rename. Keep the explicit `ContentResolver.delete`/scan in the move
   path. **Status:** API 33 verified for audio and video on 2 Dec 2026 (row
   removed, restore re-indexed it); API 26-28 still pending.
2. **`VaultDataSource` contract.** Open at exactly EOF succeeds; one byte past
   fails with position-out-of-range; a bounded request reports the requested
   length; the range end returns `RESULT_END_OF_INPUT`; `close` after a failed
   `open` is safe; `getUri` is null while closed.
3. **Lock removal → recovery → rewrap.** Remove/change the device lock on a real
   device, reopen with the recovery code, create a new KEK, rewrap, and reopen
   the same file (API 26/29/30/33/36).
4. **Tink and AAD pin.** Tink `1.24.0` or newer, no 1.0-1.3.x streaming AEAD,
   and the stable AAD `nova-vault:v1:<task-id>` at both encrypt and decrypt.
5. **Restore root by MIME.** Audio restores to `Music/Nova`, video to
   `Movies/Nova`, and the MediaStore row returns in the matching collection.
   API 33 verified on 2 Dec 2026; covered by
   `restore_places_audio_in_the_music_root`.

---

## 6. End-to-end timeline: current vs target

| Step | Current V1 | Target V2 |
|------|------------|-----------|
| Install | Onboarding (background setup) | Short onboarding + optional vault card |
| Permission | Notification auto-request; storage only in Settings | Notification at first download; storage before first legacy publish; honest fallbacks |
| Download | Public `Movies/Nova` / `Music/Nova` | Same by default; direct-to-vault is B2 |
| First vault action | Plaintext move, no setup | Setup + generated recovery code, then encrypted move |
| Vault at rest | `filesDir/vault` plaintext | `noBackupFilesDir/vault` ciphertext |
| Unlock | System credential; no-lock warning | Credential, recovery-code fallback, no-lock policy |
| Playback | Restore first | Seekable decrypting DataSource |
| Export | None | SAF / MediaStore export; SAF re-auths after `ON_STOP` |
| Delete | Best-effort file + row | Same, with channel cleanup and no secure-erase claim |
| Upgrade | N/A | Blocking, resumable V1->V2 migration |
| Uninstall | Data lost | Vault data lost; public `Movies/Nova` restore survives; export is the only vault escape; warning shown |
| Backup | Excluded | Excluded; first-run marker in `noBackupFilesDir`; D2D verified |

---

## 7. Open decisions

| ID | Question | Recommendation | Why it matters |
|----|----------|----------------|----------------|
| D1 | Force vault setup during onboarding or at first move? | Hybrid: optional in onboarding, mandatory at first move | Avoids a recovery-code wall while keeping the key before the first file |
| D2 | Auth-bound KEK or non-auth KEK + UI gate? | **Revised:** time-bound auth-bound KEK unlocked by `createConfirmDeviceCredentialIntent`; API 30+ `setUserAuthenticationParameters`, API 26-29 `setUserAuthenticationValidityDurationSeconds`; no `FragmentActivity` requirement for this path; fallback non-auth + UI gate | Stronger "key unusable without recent auth"; per-use `BiometricPrompt`/`CryptoObject` is a later option, not a B1 requirement |
| D3 | One vault keyset or per-file keys? | One Tink streaming keyset for B1 | Recovery-secret change rewraps the keyset; no media re-encryption. Per-file keys only if crypto-erase is required |
| D4 | Is a recovery secret mandatory? | **Revised:** yes, but the default is a generated 160-bit code; a custom passphrase is advanced | Without a recovery wrapper, Keystore invalidation is unrecoverable; a low-entropy passphrase is the weaker default |
| D5 | Allow setup with no secure lock? | Recovery-code-only, or block | Tier A must not silently degrade |
| D6 | Migration UX | Blocking wizard with per-file resume | Safest for the only copy of existing vault files |
| D7 | Direct-to-vault timing | B2, after B1 | Requires engine/encrypted-resume work |
| D8 | Real encrypted thumbnails or glyphs? | Glyph by default (zero content); real frames only as encrypted blobs or in-memory decodes | Thumbnails are content and a leak surface |
| D9 | Export scope | Single file + export all; SAF and MediaStore; SAF re-auths after `ON_STOP` | Uninstall is otherwise permanent loss; the picker locks the vault |
| D10 | SQLCipher / metadata encryption | Separate decision, not B1 | Titles in Room are a different threat |

D1, D3 and D5-D10 are accepted as written (with wording updates for the
generated code and Tink keyset). D2 and D4 are revised per the 2 Dec review.

---

## 8. Non-goals and claims

- **Tier C is out of scope.** Root, forensic extraction, chip-off and a
  compromised OS are not defended. Do not claim otherwise in UI, docs or store
  copy.
- **V2 file encryption does not encrypt metadata.** Room titles, file names and
  timestamps remain readable to anyone who can read app-private storage. That
  is a separate SQLCipher/metadata decision.
- **No secure erase.** Deleting a file does not guarantee the flash cells are
  wiped.
- **No automatic uninstall backup.** Android does not provide a reliable hook;
  a file already restored to public `Movies/Nova` survives, but the vault does
  not. Export is the only vault mitigation.
- **No raw DEK in the envelope.** Envelope v1 wraps a serialized Tink keyset.
  A future raw-DEK format needs its own version.
- **The recovery code is not a backup.** It only unwraps the keyset while the
  envelope exists; uninstall/clear-data removes it.
- **No 4-digit vault PIN.** It is offline-brute-forceable and weaker than the
  device credential.
- **No "download directly to vault" in B1.** B2 only, after the envelope and
  streaming path are proven.
- **No keys held across the SAF picker.** The vault locks on `ON_STOP`; export
  re-authenticates and resumes from a pending record.
- **No claim that the vault is invisible to a determined attacker with the
  unlocked phone** unless the gate is actually active; on a no-lock device, say
  so.

---

## 9. Code and test map

### Current code

| Area | File |
|------|------|
| Vault move/restore/delete/journal | `app/src/main/java/com/nova/downloader/core/vault/VaultRepository.kt` |
| Vault UI, gate, `FLAG_SECURE`, no-lock note | `app/src/main/java/com/nova/downloader/feature/vault/VaultScreen.kt` |
| Library vault pill, move action, result banner | `app/src/main/java/com/nova/downloader/feature/library/LibraryScreen.kt`, `LibraryViewModel.kt` |
| Onboarding route and deferred links | `app/src/main/java/com/nova/downloader/navigation/NovaNavHost.kt`, `OnboardingPolicy.kt` |
| First-run marker | `app/src/main/java/com/nova/downloader/core/common/FirstRunState.kt` |
| Background setup/permissions | `app/src/main/java/com/nova/downloader/feature/settings/BackgroundSetupScreen.kt` |
| Permission helpers (incl. optional all-files access) | `app/src/main/java/com/nova/downloader/feature/settings/SystemSettings.kt` |
| MediaStore row removal after move | `app/src/main/java/com/nova/downloader/core/vault/VaultRepository.kt` (`PublicMediaPublisher.remove`) |
| Settings entry to vault | `app/src/main/java/com/nova/downloader/feature/settings/SettingsScreen.kt` |
| Startup reconciliation | `app/src/main/java/com/nova/downloader/NovaApplication.kt` |
| Backup exclusions | `app/src/main/res/xml/backup_rules.xml`, `data_extraction_rules.xml` |
| Notifications | `app/src/main/java/com/nova/downloader/engine/downloader/DownloadNotifications.kt` |
| Public publishing | `app/src/main/java/com/nova/downloader/core/common/PublicMediaPublisher.kt` |
| Player | `app/src/main/java/com/nova/downloader/feature/player/PlayerScreen.kt` |

### Current tests

| Test | Coverage |
|------|----------|
| `VaultRepositoryTest` | Relocation, `.nomedia`, idempotency, missing file, copy fallback, restore collision, delete, notification cancel, explicit MediaStore removal/reindex, and the journal crash cases including committed-move/restore retries |
| `VaultGateDecisionTest` | No lock + no biometric -> `UNPROTECTED`; secure keyguard or biometric -> `LOCKED` |
| `VaultSecurityInstrumentedTest` | `FLAG_SECURE` set on entry and cleared on exit |
| `DownloadNotificationsTest` | Notification titles/actions; no vault title leakage |

### B1 crypto skeleton (implemented 2 Dec 2026; UI still last)

| Area | File |
|------|------|
| Envelope model + binary codec | `app/src/main/java/com/nova/downloader/core/vault/crypto/VaultEnvelope.kt`, `VaultEnvelopeCodec.kt` |
| Atomic envelope store | `app/src/main/java/com/nova/downloader/core/vault/crypto/VaultEnvelopeStore.kt` |
| Envelope create/open/rewrap | `app/src/main/java/com/nova/downloader/core/vault/crypto/VaultCrypto.kt` |
| Key wrapper interface | `app/src/main/java/com/nova/downloader/core/vault/crypto/VaultKeyWrapper.kt` |
| Android Keystore time-bound KEK | `app/src/main/java/com/nova/downloader/core/vault/crypto/AndroidKeystoreKeyWrapper.kt` |
| Generated recovery code + HKDF | `app/src/main/java/com/nova/downloader/core/vault/crypto/RecoveryCode.kt`, `Hkdf.kt` |
| AES-GCM recovery wrapper + PBKDF2 | `app/src/main/java/com/nova/downloader/core/vault/crypto/AesGcm.kt` |
| Stable per-file AAD | `app/src/main/java/com/nova/downloader/core/vault/crypto/VaultFileAad.kt` |
| Media3 seekable DataSource | `app/src/main/java/com/nova/downloader/feature/player/VaultDataSource.kt` |
| Tink dependency | `gradle/libs.versions.toml`, `app/build.gradle.kts` (`tink-android:1.24.0`) |

The skeleton proves the envelope, both wrappers, the Tink streaming round-trip
and the seekable read path. It is **not** B1-complete: it does not create a
setup state machine, does not encrypt a move, does not wire the vault UI and
does not start direct-to-vault. The Android Keystore wrapper still needs a real
device test on API 26/29/30/33/36 before the first encrypted move.

### B1 tests added

| Test | Coverage |
|------|----------|
| `HkdfTest` | RFC 5869 test vector 1; empty-salt equivalence |
| `RecoveryCodeTest` | 160-bit encode/decode, grouping, case/space/`I`/`L`/`O`/`U` normalization, wrong length, generated codes |
| `VaultEnvelopeTest` | Codec round-trip, magic/version/flags/truncation/trailing bytes, size caps, KDF pairing, per-wrapper AAD, atomic store |
| `VaultCryptoTest` | Keystore and recovery wrappers open the same keyset; wrong code/corrupt tag fail; recovery change keeps media and Keystore blob; custom passphrase; Keystore repair keeps recovery |
| `VaultDataSourceTest` | Full read, position/length range, bounded length past EOF, exact-EOF open, EOF, reopen, position-out-of-range, close after failed open, wrong AAD, missing file, opaque URI null while closed |

### Remaining V2 tests

- `VaultSetupStateTest`
- `VaultRecoveryTest`
- `VaultExportTest`
- `VaultMigrationTest`
- `VaultNotificationPrivacyTest`
- `VaultPermissionStateTest`
- Android Keystore instrumentation test (real `AndroidKeyStore`, auth-bound key,
  `createConfirmDeviceCredentialIntent`)

---

## 10. Change log

| Date | Change |
|------|--------|
| 2 Dec 2026 | Initial workflow analysis: V1 current state, V2 setup/recovery/onboarding/permissions/logic target, decisions and tests |
| 2 Dec 2026 | Revision 2: generated 160-bit recovery code default (D4), time-bound auth-bound Keystore KEK via `createConfirmDeviceCredentialIntent` (D2), wrapped Tink-keyset envelope, `newSeekableDecryptingChannel`, SAF re-auth after `ON_STOP`, `askedBefore` permission flag, `elapsedRealtime` idle timeout, restore visibility preservation, largest-file migration space, `noBackupFilesDir` first-run marker, uninstall severity P1 |
| 2 Dec 2026 | B1 crypto skeleton implemented: `tink-android:1.24.0`, envelope codec/store, generated code + HKDF, PBKDF2 advanced passphrase, Keystore wrapper, seekable Media3 `DataSource`; 28 new tests. Gate: 62 suites / 546 tests / 0 failures, 0 lint errors, debug 35,222,973 B, release 9,404,422 B. No vault UI, move or direct-to-vault change |
| 2 Dec 2026 | Correction pass: B1 marked skeleton-only, 3-layer build status, reconcile never completes an uncommitted move, biometric-enrolment clarification (`AUTH_DEVICE_CREDENTIAL`), explicit MediaStore removal with committed-journal retry and API-split device verification, `VaultDataSource` Media3 contract tests, Tink 1.24.0 pin, backup/D2D config note, B1 integration order, verify pass, optional all-files access request. Gate: 62 suites / 552 tests / 0 failures / 0 skipped, 0 lint errors, debug 36,607,312 B, release 9,406,250 B |
| 2 Dec 2026 | API 33 hardware pass (RMX3370): real-PIN system credential gate opens/re-locks the vault; fresh audio and video moves remove their MediaStore rows; restore re-indexes them. Found and fixed an audio restore bug: restore always used `Movies/Nova`, which API 29+ FUSE rejects for `audio/*`; `publicRoot()` now selects `Music/Nova`/`Movies/Nova` by MIME, with regression test. Gate: 62 suites / 553 tests / 0 failures / 0 skipped, 0 lint errors, debug 36,607,312 B, release 9,406,250 B. API 26-28 still pending |
| 2 Dec 2026 | V1.1 implemented: restore remembers the pre-vault Downloads visibility (Room v10 `pre_vault_visible_in_downloads`), persistent uninstall warning in both vault lock states, first-run marker moved to `noBackupFilesDir` with the legacy pref excluded from backup/D2D. Device: installed v9 DB migrated to v10; fresh move/restore preserved hidden state; warning rendered; restored video re-indexed. Gate: 63 suites / 559 tests / 0 failures / 0 skipped, 0 lint errors, debug 36,607,780 B, release 9,406,830 B |
| 2 Dec 2026 | B1 wired (uncommitted): Room v11 (`storage_format`, `plaintext_size`), `VaultSession` in-memory keyset, setup/recovery/setup-refusal UI, Tink encrypted move-in with journal recovery, seekable in-vault playback (`nova-vault://`), restore/delete, legacy plaintext migration, `BROKEN` for missing/corrupt envelopes, best-effort post-commit MediaStore calls, encrypted playback hides Share/Rename and sets `FLAG_SECURE`. Gate: 64 suites / 578 tests / 0 failures / 0 skipped, 0 lint errors / 204 warnings / 4 hints, debug 36,627,956 B, release 9,525,306 B. |
| 2 Dec 2026 | B1 API 33 device pass (RMX3370): v10→v11 migration; PIN setup with typed recovery code; encrypted video move (`ENC_V1`, public copy and MediaStore row removed); seekable playback with no plaintext on disk and Share/Rename hidden; background lock stopped playback and hid names/counts; recovery-code unlock rewrapped the envelope and PIN unlock still worked afterwards; restore returned the exact file to `Movies/Nova` with `is_pending=0`. Found and fixed a real API 33 restore bug: a hidden `.nova-restore` partial made FUSE insert `application/octet-stream` into `video/media` and failed restore; restore now decrypts straight to the final collision-safe name and cleans up failed decrypts. Gate: 64 suites / 579 tests / 0 failures / 0 skipped, 0 lint errors / 204 warnings / 4 hints, debug 36,627,956 B, release 9,525,306 B |
| 2 Dec 2026 | Pending Library→Vault hand-off covered on both sides: a locked or uninitialized vault keeps the task id in `VaultPendingMoves`, requests Vault navigation and leaves the public row untouched; the Vault completes the move after unlock, or clears the slot on a missing row or failed copy. Device instrumentation 2/2 (WebView iframe bridge, vault secure window). Gate: 65 suites / 584 tests / 0 failures / 0 skipped, 0 lint errors / 204 warnings / 4 hints, debug 36,627,956 B, release 9,525,306 B |

---

**Freeze note:** this document does not change the frozen V1 runtime. V1 stays
Tier A, unencrypted, with the system credential gate, and remains readable until
each file is migrated. B1 is built on top of that runtime in the working tree;
its setup, encryption and recovery flows are the Tier B behaviour described
above. Items marked Later stay out of B1.
