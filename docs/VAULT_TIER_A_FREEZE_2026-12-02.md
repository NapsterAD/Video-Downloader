# Vault Tier A freeze — 2 Dec 2026

## Decision

V1 protects the vault against **Tier A: a nosy insider with the phone already
unlocked**. That means app-private bytes plus the system credential gate, not
file encryption. Tier B (encrypted media with a Keystore-wrapped DEK) is a
separate V2 migration. Tier C (root / forensic extraction) is explicitly out
of scope and is not claimed.

## What Tier A is, and is not

| Tier | Threat | V1 status |
|------|--------|-----------|
| A | Phone unlocked, someone opens Gallery / NOVA | Protected: app-private files, no MediaStore row, system credential gate, `FLAG_SECURE` |
| B | Other apps or file extraction read the bytes | **Not yet** — files are plaintext inside the app sandbox; V2 |
| C | Root / forensic / physical chip-off | Out of scope; no claim |

The vault is a privacy boundary, not at-rest encryption. Anyone who can read
the app's private data directory (root, forensic image, debuggable-device
extraction) can read the files. The UI and docs must not imply otherwise.

## Verified controls

| Control | Evidence |
|---------|----------|
| Files live in `filesDir/vault`, with `.nomedia` | `AndroidVaultRepository.vaultDir()`; `VaultRepositoryTest.move_to_vault_relocates_the_file_flags_the_row_and_writes_nomedia` |
| No vault path in Gallery / MediaStore | 2 Dec device pass on API 33: a fresh audio move removed its audio and file MediaStore rows, a fresh video move removed its video row, and restore re-indexed both. API 26-28 still needs the same check (provider behaviour differs); the move path keeps the explicit `PublicMediaPublisher.remove()` call |
| Vault move cancels the title-bearing completion notification | `VaultRepositoryTest.move_to_vault_clears_the_title_bearing_completion_notification` |
| Completion/extraction logs no longer print titles | `DownloadNotifications.showCompleted` and `BrowserViewModel` now log IDs/counts only |
| Thumbnails are decoded into a bounded **memory** cache, never a public folder | `VideoThumbnailLoader` `LruCache`; no `cacheDir`/external cache writes; device cache listing had no thumbnails |
| No secure keyguard means the vault reports itself open, with an explicit note | `vaultGateDecision` + `VaultGateDecisionTest`; `vault_no_lock_note` rendered by `NoLockNote` |
| A secure keyguard or enrolled biometrics locks the vault | `VaultGateDecisionTest` 3 cases |
| System credential gate works on hardware | 2 Dec RMX3370 (API 33): locked vault → `ConfirmDeviceCredentialActivity` → real PIN → vault opened; leaving re-locked it. The no-keyguard state cannot be exercised on this PIN-protected device (code-tested) |
| Vault screen sets `FLAG_SECURE` and clears it on exit | `VaultSecurityInstrumentedTest` |
| Vault re-locks on `ON_STOP` | `VaultScreen` lifecycle observer |
| Cloud backup and device transfer exclude vault, journals, DB and media | `backup_rules.xml`, `data_extraction_rules.xml` |
| Vault entry lives inside Library | Library `Vault` pill → `VaultScreen` |
| Restore puts the row back where Downloads had it | `VaultRepositoryTest.restore_moves_the_file_back_and_clears_the_flag` (visible), `restore_keeps_a_row_that_was_hidden_from_downloads_hidden`, `restore_keeps_a_legacy_vaulted_row_out_of_downloads`; Room v10 `pre_vault_visible_in_downloads` |
| Uninstall-loss warning while the vault is non-empty | `VaultScreen` `UninstallWarningNote`; shown in both lock states on the API 33 device pass |
| First-run state cannot ride a backup to a new device | `FirstRunState` marker in `noBackupFilesDir`; `FirstRunStateTest` 4 cases; legacy pref excluded in both backup rule files |
| Move/restore/delete keep files and Room consistent | Existing `VaultRepositoryTest` move, idempotency, missing-file, short-copy, restore-collision and delete cases |
| Crash between file move and Room commit is recoverable | New `reconcile_*` tests: uncommitted move rolls back, committed move keeps the file and drops the journal, duplicate copy returns to the public source |

## Deliberately not in V1

- **No file encryption / DEK / Keystore envelope.** That is Tier B.
- **No custom vault PIN.** The system credential sheet (biometric, PIN,
  pattern, passcode) is the gate. A 4-digit app PIN would be weaker than the
  device credential and would be replaced by B's recovery passphrase anyway.
- **No “download directly to vault”.** V1 only moves a completed public
  download. B needs an encrypted staging path, so building a plaintext
  direct-to-vault pipeline now would be rewritten.
- **No SQLCipher.** Room metadata is already excluded from backup; encrypting
  it is a separate metadata-confidentiality decision, not this tier.
- **No all-files access in the default path.** An optional
  `MANAGE_EXTERNAL_STORAGE` declaration plus a Settings special-access row is
  present for an advanced file-management capability. It is **not** used by
  MediaStore publishing or SAF export; shipping it requires a Google Play
  all-files-access declaration, so remove it if that capability is not
  productised.

## Known limits to state honestly

- On a device with no secure screen lock, the vault is open and shows the
  explicit warning. This is code-tested; the physical test device has a PIN, so
  the no-keyguard state was not exercised on hardware.
- MediaStore row removal and reindex were verified with fresh audio and video
  moves on API 33 (2 Dec). The API 26-28 band still needs the same hardware
  check because provider behaviour differs there.
- Thumbnail memory cache is app-process memory. Tier A does not defend against
  a memory dump; root/forensic is Tier C.
- Vault playback still reads the plaintext app-private file. B will replace
  this with a decrypting Media3 `DataSource`.

## Gate

| Gate | Result |
|------|--------|
| `:app:testDebugUnitTest` | 57 suites / 518 tests / 0 failures / 0 errors / 0 skipped |
| `:app:lintDebug` | 0 errors / 200 warnings / 0 hints |
| `:app:assembleDebug` | success — 35,090,605 bytes |
| `:app:assembleRelease` | success — 9,404,422 bytes |

> **Addendum (2 Dec 2026):** the B1 crypto skeleton landed after this freeze.
> It adds 28 tests (current gate 63 suites / 559 tests, 0 failures), and does
> not change V1 runtime behaviour. Envelope v1 now wraps a Tink keyset, not a
> raw DEK; the workflow analysis is the current source for the revised V2
> starting point. A later API 33 device pass also fixed V1 vault restore for
> audio: restore now targets `Music/Nova`/`Movies/Nova` by MIME.
>
> **V1.1 addendum (2 Dec 2026):** still Tier A, still no crypto. Restore now
> remembers the pre-vault Downloads visibility (Room v10), the vault shows a
> persistent uninstall-loss warning while non-empty, and the first-run marker
> moved to `noBackupFilesDir` with the legacy pref excluded from backup/device
> transfer.

## V2 starting point

Do not start the crypto skeleton from a UI screen. Start with the envelope and
the seekable stream:

1. Tink streaming keyset (`AES256_GCM_HKDF_4KB`); Keystore KEK wrap + generated
   recovery-code wrap; versioned envelope with salt/KDF parameters. No
   plaintext keyset and no raw DEK on disk.
2. Tink `StreamingAead` (AES-GCM-HKDF), not hand-rolled CTR. If CTR is ever
   used, add HMAC verification and seek tests.
3. `noBackupFilesDir/vault`, temp cleanup on startup, transactional migration of
   existing plaintext vault files.
4. Media3 custom `DataSource` with seek/reopen/range/EOF tests; thumbnails stay
   glyphs, encrypted blobs, or in-memory decodes, never a plaintext cache file.
5. Export/delete stream directly; never decrypt to a temp file; notifications
   hide titles for direct-to-vault downloads.

Root/forensic claims stay out. SQLCipher stays out until a separate metadata
threat decision is made.
