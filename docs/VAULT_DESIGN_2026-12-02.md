# NOVA Vault — Complete Design (V1 frozen → B1 → B2)

> Stored 2 Dec 2026 as the design of record. The detailed evidence and
> rationale remain in `docs/VAULT_WORKFLOW_ANALYSIS_2026-12-02.md`; this file
> governs scope, phasing and target behaviour.
>
> Status basis: V1 (Tier A) frozen at `78c0120`; the B1 crypto skeleton exists
> in the working tree but is not wired to the UI or to move-in.

Design spec, 2 Dec 2026. Basis: V1 (Tier A) frozen at 78c0120; B1 crypto skeleton exists in the working tree but is not wired to the UI or to move-in. This document merges the earlier workflow analysis, the review corrections, and what the open-source vault apps taught us (Aegis, Photok, Pionen, CalcPro, Cryptomator). Items marked (verify) are from general knowledge or docs not yet checked on-device.

## 1. Goals, tiers and non-goals

- **Tier A (shipped, frozen):** hides files from Gallery and other apps; gated by the system credential. Plaintext at rest.
- **Tier B (this design):** files encrypted at rest with keys that never touch disk in plaintext; unlock still uses the system credential; a generated recovery code is the only way back if the lock or Keystore key is lost.
- **Tier C (out of scope):** root, forensic image, compromised OS. No UI or store copy may claim otherwise.
- Honest limits, stated in the product: metadata (titles, names, timestamps) stays in Room and is readable by anyone who can read app-private storage; deletion is not secure erase; uninstall deletes the vault.

## 2. Feature catalogue

Phase tags: **V1.1** = non-crypto patch, **B1** = encrypted vault core, **B1.5** = convenience and portability, **B2** = direct-to-vault, **Later** = deferred.

### 2.1 Security core

- Envelope with key slots: Keystore slot and Recovery slot (B1). Slot type ids and a format version so a Passphrase slot can be added later (Later).
- Generated 160-bit recovery code shown once at setup, with a typed confirmation step (B1).
- Verify recovery code without changing anything (B1.5). Regenerate recovery code, which invalidates the old one (B1.5).
- Unlock with the system credential through a time-bound, auth-bound Keystore key (B1).
- Auto-lock: on ON_STOP, on onUserLeaveHint, on screen off, and after an idle timeout (B1).
- FLAG_SECURE on every vault screen including setup and recovery; Recents preview blocked (V1 shipped; extend to B1 screens).
- Honest no-lock policy (B1). Wrong-code handling with UI backoff that makes no offline-attacker claim (B1).

### 2.2 Content in

- Move to vault from Library, encrypted in one journaled transaction (B1).
- Import from the system picker (multi-select), encrypting straight from the input stream with no plaintext temp file (B1.5).
- Share-to-vault from other apps: opens locked, imports after unlock (B1.5).
- Optional "delete original after import" through a MediaStore delete request, always user-confirmed (B1.5).
- Download directly to vault (B2).

### 2.3 Content use

- Vault list with grid or list, sort, filter, name search over in-memory metadata, multi-select (B1).
- In-vault playback for video and audio with seek, through a custom Media3 DataSource (B1).
- Thumbnails: glyph by default; optional encrypted thumbnail blobs (B1.5).
- Rename item (B1). Storage meter: vault size and free space (B1.5).

### 2.4 Content out

- Restore to Library and public storage, with the pre-vault Downloads visibility value put back (V1.1 fix, B1 encrypted).
- Export a copy through the system document picker (B1).
- Export all, as an encrypted backup bundle restorable on another device with the recovery code (B1.5).
- Delete with confirmation; no secure-erase claim (B1).

### 2.5 Lifecycle

- V1 plaintext to V2 migration: blocking wizard, per-file, resumable (B1).
- Vault integrity check on demand (B1.5). Repair after Keystore invalidation using the recovery code (B1).
- Reset vault with typed confirmation (B1). Persistent uninstall warning while the vault is non-empty (V1.1).

### 2.6 Privacy surfaces

- Vaulted titles never appear in notifications or release logs; direct-to-vault uses a generic "Private download" notification (B1, B2).
- No share or open-with from vault paths; FileProvider paths exclude the vault (verify in V1.1).
- Vault audio plays in the foreground only; no media notification with a title; no PiP or cast from the vault player.

### 2.7 Considered and rejected or deferred

- Custom 4 or 6 digit app PIN (standalone without Keystore binding): deferred in B1 because a standalone PBKDF2-only PIN is offline brute-forceable (`10^6` combinations). In `NOVAENV3` (upgraded from `NOVAENV2`), NOVA binds the 6-digit PIN through a non-exportable hardware Android Keystore `HmacSHA256` key (`nova_vault_pin_hmac_v1` -> `PBKDF2WithHmacSHA256` @ 150,000 iterations) plus outer Keystore AES-256-GCM wrapping, enforces backoff and a **10-attempt hard lock** requiring L1 (optional parallel OS screen-lock slot) or L2 (160-bit recovery code), and supports L3 zero-knowledge `.novabak` bundles (`NOVABAK1`) via SAF plus direct Gallery import (`PickMultipleVisualMedia`).
- Decoy PIN, disguise icon, calculator front, intruder photo, Tor browser (seen in CalcPro, Pionen, Stealth Vault): not NOVA's product. Revisit only if the product becomes privacy-first.
- Cloud sync: out of scope. SQLCipher and encrypted titles: a separate decision (section 12).
- Hand-rolled AES-CTR: no authentication. Deprecated androidx.security.crypto EncryptedFile: not used; same primitive through Tink directly.

## 3. Architecture

### 3.1 Layers

- `core/vault/crypto`: `VaultEnvelope`, `VaultEnvelopeCodec`, `VaultCrypto`, `AndroidKeystoreKeyWrapper`, `RecoveryCode`, `Hkdf`, `AesGcm`, `VaultEnvelopeStore`. All pure Kotlin except the Keystore wrapper; JVM-testable.
- `core/vault/data`: `VaultRepository` (move-in, restore, export, delete, migrate), `VaultJournal`, Room DAO changes.
- `core/vault/session`: `VaultSession` holds the unwrapped Tink keyset in memory only, an unlocked flag and a lock reason. Single vault mutex for all mutating operations.
- `core/vault/media`: `VaultDataSource` and its factory, thumbnail provider.
- `feature/vault`: setup wizard, unlock gate, list, player route, settings, migration wizard, broken-state screen.

### 3.2 State machines

- **Vault state** (derived from the envelope file, never from a DataStore flag): `UNINITIALIZED`, `INITIALIZING`, `READY`, `MIGRATING`, `BROKEN`.
- **Session state** (independent): `LOCKED`, `UNLOCKED`. `READY` can be either.
- **Item state:** `PUBLIC`, `ENCRYPTING`, `VAULTED`, `DECRYPTING`, `DELETING`, `MIGRATING`. Each item carries a `storage_format` so a mixed vault is always interpretable.

### 3.3 Invariants

1. No plaintext key (DEK, recovery key, code) on disk or in logs.
2. No destructive step until the replacement is written, flushed, verified and the Room row is committed.
3. File and Room row agree after every completed operation; a journal exists only while an operation is in flight.
4. Vault bytes are app-private, outside MediaStore, outside backup.
5. Locked means: keyset cleared (best effort), player released, thumbnails cache cleared, list hidden.

## 4. Crypto design

### 4.1 Keys

- **DEK:** a Tink keyset for AES-GCM-HKDF streaming with 4 KB segments (`AES256_GCM_HKDF_4KB`). One DEK per vault in B1, so changing or regenerating the recovery code only rewraps the DEK and re-encrypts no media.
- **Keystore KEK:** AES-256-GCM key in Android Keystore, auth-bound and time-bound. API 30+: `setUserAuthenticationParameters` with the device-credential authenticator; API 26 to 29: the older validity-duration setter. Authentication is the existing confirm-device-credential flow, so `MainActivity` does not have to become a `FragmentActivity`. StrongBox when available, fallback to TEE.
- **Recovery key:** 160 random bits shown as Crockford Base32 in 8 groups of 4, plus a check character to catch typos. Because the secret is already high entropy, derive the wrapper key with HKDF-SHA256 (salt per envelope, info string with the format version) and no password-stretching KDF.

### 4.2 Envelope (`envelope.v1`)

- `NOVAENV1` (version 1): auth-bound Keystore slot + 160-bit recovery slot (B1 original).
  - `NOVAENV2` (version 2, 2026-12-03): PIN+Keystore slot (`PBKDF2WithHmacSHA256` @ 150,000 iterations inner wrap + non-auth-bound `nova.vault.kek.pin.v2` Android Keystore AES-256-GCM outer wrap with independent AAD `WRAPPER_PIN_INNER` / `WRAPPER_PIN_KEYSTORE`) + 160-bit recovery slot (`WRAPPER_RECOVERY`). Allows setup & daily unlock on phones without an OS screen lock while requiring the hardware TEE key + PIN together and keeping the 160-bit recovery code usable across Keystore loss or forgotten PIN.

### 4.3 Item files

- One file per item: Tink streaming ciphertext, with associated data = item id plus format version, so a ciphertext cannot be swapped between items undetected.
- Plaintext length stored in Room. For 32-byte derived keys the header is 40 bytes and each segment adds a 16-byte tag, so the first segment carries 4040 plaintext bytes and every later segment 4080; the same arithmetic backs the playback tests.
- Use a current Tink release; older 1.0 to 1.3.x lines had a segment-counter overflow issue on very large streams.

### 4.4 Key-loss paths

- **Secure lock removed or reset:** Keystore key is gone. Prompt for the recovery code, unwrap, create a new Keystore key, rewrap, write a new envelope. A key with device-credential authentication is not invalidated by biometric enrollment changes, so enrollment is not a loss path in this design.
- **Recovery code lost and Keystore key gone:** unrecoverable. Offer reset only, never a fake repair.
- **Both slots intact but one item corrupt:** fail that item only.

## 5. Storage layout and data model

```
noBackupFilesDir/vault/
  envelope.v1
  files/<itemId>.nova
  thumbs/<itemId>.thumb.nova      (B1.5, optional)
  tmp/<itemId>.part               (cleaned at startup; never authoritative)
  journal/<itemId>.op
```

- `noBackupFilesDir` is excluded from Auto Backup by the platform; keep explicit exclusions for both `dataExtractionRules` (Android 12+) and `fullBackupContent` (11 and lower), and test device-to-device transfer. Never use `cacheDir` for vault bytes: the OS may delete it.
- V1 locations (`filesDir/vault`, `filesDir/vault_journals`) stay readable until migration finishes.
- Room changes (migrations with defaults): `storage_format` (`PLAIN_V1` or `ENC_V1`), `plaintext_size`, `pre_vault_visible_in_downloads` (nullable), `vaulted` and `visible_in_downloads` as today.
- First-run marker moves to `noBackupFilesDir` so a restored backup cannot skip onboarding by accident.

## 6. Flows

### 6.1 Setup (state UNINITIALIZED to READY)

1. Entry from first Move to vault (mandatory), onboarding card (optional), Settings (optional), or V1 upgrade with plaintext files (mandatory wizard).
2. Device check: secure lock present? If not, stop with a button to security settings (see 6.9).
3. One-screen explanation: hidden vs encrypted, what is not protected, recovery code is the only way back, uninstall deletes the vault.
4. Generate DEK keyset in memory, create Keystore KEK, derive recovery wrapper, write envelope atomically.
5. Show the recovery code once, with copy marked sensitive, and require typing back one or two random groups.
6. Read back and unwrap through both slots. Only then READY. On any failure: delete temp or envelope, stay UNINITIALIZED, move no file.
7. Create directories. Setup success does not move any file; the first move is its own transaction.

### 6.2 Unlock

1. User opens the vault entry in Library.
2. System credential confirmation; the time-bound key window is short, just enough to unwrap once.
3. Unwrap the keyset with the Keystore slot, hold it in `VaultSession`, show the list.
4. On Keystore failure or missing key: offer the recovery code path (4.4).

### 6.3 Move in (encrypted)

1. Preconditions: READY, UNLOCKED, task COMPLETED and not already vaulted, source present.
2. Free-space preflight: plaintext size plus per-segment overhead plus margin.
3. Encrypt source to `tmp/<id>.part` with AAD bound to the item id; flush, close, reopen and verify length.
4. Write journal (source, temp, final, direction); rename temp to `files/<id>.nova`.
5. Commit Room (`vaulted`, `storage_format`, `plaintext_size`, remember pre-vault Downloads visibility).
6. Delete plaintext source, then prune its MediaStore row (explicit scan or delete; behaviour differs by API, verify), cancel the title-bearing notification, delete journal.
7. If Room commit fails: delete ciphertext, keep plaintext, return a clear error. If plaintext delete fails: record the orphan in the journal and let startup reconciliation remove it after confirming the row is committed.
8. Never encrypt in place over the source.

### 6.4 Playback

- `VaultDataSource` opens `files/<id>.nova` through a seekable decrypting channel; `uri` is an opaque scheme with the item id, never a path; length is the stored plaintext size.
- Honour the `DataSource` contract: position equal to length opens and reads end-of-input; position past length fails; a length beyond the end is clipped; `close` is always safe, including after a failed `open`; `getUri` is null when closed.
- Player route sets `FLAG_SECURE`, disables PiP and casting, stops and releases on lock. Resume position keyed by item id.

### 6.5 Export and restore

- **Export a copy:** create-document picker, stream-decrypt into it, verify length, optional "remove from vault" checkbox default off. Cancelling the picker changes nothing.
- **Restore to Library:** MediaStore insert with pending flag, decrypt into it, clear pending, restore the saved pre-vault Downloads value. Collision-safe names.
- Picker launches move the vault screen to the background: hold an in-flight token so the ON_STOP lock does not drop the operation, then require re-auth on return before the result is shown.

### 6.6 Delete

Confirm with the name; stop playback and close channels; delete ciphertext, thumbnail and temp, then the row. If the file is already gone, remove the row and say so. If delete fails, keep the row for retry.

### 6.7 Migration (V1 plaintext to V2)

1. Detect media under `filesDir/vault` with no envelope: enter `MIGRATING` with a blocking, resumable wizard (rest of the app stays usable).
2. Run setup first. Do not reuse the plaintext directory for ciphertext.
3. Per file: verify source and row, preflight space (largest file plus margin, not the whole vault), encrypt to temp, verify, rename, commit Room with `storage_format`, delete plaintext, mark done.
4. Resume rules: ciphertext verified and committed means delete plaintext; ciphertext without a commit means delete it and retry; plaintext without ciphertext means retry; neither means report the loss.
5. A failed file stays plaintext and the vault stays `MIGRATING`; never mark the vault encrypted while any file is plaintext.
6. Remove the old directory only when empty.

### 6.8 Recovery code operations

- **Verify (B1.5):** user types the code; unwrap the recovery slot; show success without touching the envelope.
- **Regenerate (B1.5):** requires UNLOCKED; new random code; rewrap; atomic envelope write; read back; show the new code once; old code is dead.
- A "recovery not verified" chip appears until the user verifies once.

### 6.9 No secure lock policy

Auth-bound Keystore keys can only be created when a secure lock exists, so encrypted setup is blocked on a no-lock device with an honest explanation and a shortcut to security settings. Existing V1 plaintext vaults keep opening with the current warning until the user sets a lock and migrates. If a lock is removed later, the Keystore slot dies and the recovery path applies.

### 6.10 Encrypted backup bundle (B1.5)

- A single file created through the document picker: magic, version, a copy of the envelope, an encrypted manifest (item ids, names, sizes, formats) and the item ciphertexts.
- Restore on any device: enter the recovery code, unwrap, create a new Keystore slot, install the envelope, copy items, insert rows. Security equals the recovery code strength, which is 160 bits.
- This is the real answer to "uninstall deletes the vault": the user keeps the bundle plus the code.

## 7. Screens and UX

- **Entry:** locked section inside Library (as today). States: not set up, locked, unlocked, migrating, broken.
- **Intro and threat model:** one screen, plain language, no "military-grade" or "unbreakable".
- **Recovery code screen:** grouped code, copy (marked sensitive), "I saved it", then type-back check. `FLAG_SECURE` on.
- **Unlock gate:** system credential sheet; on failure show recovery code entry with paste allowed.
- **Vault list:** grid or list toggle, sort, search, multi-select bar (restore, export, delete), busy rows, storage meter, empty state, uninstall warning banner.
- **Item action sheet:** play, rename, restore to Library, export a copy, delete.
- **Operation progress:** determinate progress for large moves, cancel between files, clear result banner.
- **Migration wizard:** explanation, space check, per-file progress, resume after kill, no way to skip silently.
- **Settings, Vault section:** auto-lock after leaving (immediately default, 30 s, 1 min, 5 min), idle lock (off, 1, 2, 5 min), verify and regenerate recovery code, export all, integrity check, reset vault.
- **Broken and reset screen:** explains data loss, requires a typed confirmation.
- **Accessibility:** 48 dp targets, screen-reader labels, paste allowed, 200% font scale, RTL, landscape, no custom keypad that blocks password managers.
- **Notifications:** progress and completion for vault operations use generic text; vaulted titles never shown.

## 8. Platform matrix (minSdk 26)

- **API 26 to 28:** legacy storage permission needed to publish and to prune public files; no scoped storage; legacy Keystore validity-duration API; MediaStore rows may need an explicit scan after a path delete. Run the full crypto suite here: Cryptomator hit a pre-Android-10 decrypt failure on larger payloads, so do not assume parity.
- **API 29:** scoped storage; legacy Keystore authentication API still applies.
- **API 30+:** `setUserAuthenticationParameters`; MediaStore delete requests available.
- **API 33+:** `POST_NOTIFICATIONS` runtime permission; track an own "asked before" flag because the rationale API alone cannot distinguish never asked from permanently denied.
- **Battery:** keep the generic battery-settings shortcut rather than the direct exemption request if the app ships on Play.

## 9. Failure and edge matrix

- Kill during encrypt: temp cleaned at startup, plaintext intact, retry.
- Kill during export: output temp removed, vault copy intact.
- Disk full during encrypt or export: keep the source, delete partials, clear error.
- Room commit fails: roll back ciphertext, keep plaintext, journal consistent.
- Corrupt ciphertext or tag: fail that item only.
- Duplicate names: suffix, never overwrite.
- Item playing when delete tapped: stop playback first.
- Lock removed while unlocked: next unwrap fails, recovery path.
- Envelope corrupt: BROKEN, reset only, never silently re-create.
- App update mid-migration: resume from per-file state.
- Work profile or multi-user: separate app data and Keystore, separate vaults.
- Process death while unlocked: session starts locked.

## 10. Test plan

- Unit and Robolectric: envelope round-trip, wrong code, corrupt header and tag, both slots, no plaintext key in files or logs, rewrap on regenerate, journal recovery for each operation, name collisions, `storage_format` migration, notification and log title suppression.
- DataSource contract: open at position equal to and past length, clipped length, close after failed open, `getUri` after close, reopen at a new position, random seeks around segment boundaries (plaintext offsets 4039, 4040, 4041 and 8119, 8120, 8121).
- Instrumented: Keystore round-trip on API 26, 29, 33 and the latest; lock removal then recovery then rewrap; time-bound key window behaviour; SAF export and MediaStore restore; backup extraction proves vault and envelope are absent; `kill -9` fault injection at every journal step; migration across a process kill.
- Manual device: large move with the app backgrounded and killed; split-screen and Recents leak check; MediaStore row query after move on an old and a new API level; uninstall and reinstall proves the vault is gone and the backup bundle restores it.

## 11. Phasing

- **V1.1 (no freeze change) — implemented 2 Dec 2026:** uninstall warning copy,
  restore keeps the pre-vault Downloads value (Room v10), MediaStore prune
  verified and fixed, FileProvider paths checked, onboarding marker moved out
  of backup.
- **B1:** setup and recovery UI, envelope wired, encrypted move-in, in-vault playback, export and restore, delete, migration wizard, `storage_format` column, auto-lock suite, notification privacy, settings basics.
- **B1.5:** import and share-to-vault, export all as encrypted bundle, verify and regenerate recovery code, integrity check, storage meter, optional encrypted thumbnails.
- **B2:** direct-to-vault download. Start with restart-from-zero on resume; a chunked container (independent encrypted chunks) is the resumable option if users need it.
- **Later:** encrypted titles or SQLCipher, collections, per-file keys, passphrase slot as an advanced option.

## 12. Open decisions

1. No-lock devices: block encrypted setup (default here) or allow a recovery-code-every-session mode.
2. Metadata: ship B1 with plaintext titles in Room and an honest note, or add SQLCipher or field encryption first.
3. B2 resume: restart-from-zero first, or build the chunked container.
4. Recovery code display: type-back confirmation (default here) versus a simple acknowledge checkbox.
5. Per-file keys instead of one DEK, only if crypto-erase becomes a requirement.

## 13. Sources

- Aegis docs/vault.md (key slots, biometric slot, AEAD integrity, versioning); Tink AES-GCM-HKDF streaming spec and the streaming AEAD overflow advisory; Android Keystore and `KeyGenParameterSpec` docs; Android Auto Backup docs; Media3 `DataSource` reference; AOSP MediaProvider and CTS changes on file deletion and scanning.
- Open-source references: Photok, Pionen (MIT), CalcPro (MIT), Stealth Vault, Cryptomator Android, AIO Video Downloader (idea only; licence unclear).
- Licence rule: read GPL, AGPL and unclear-licence projects for design only; no code copied.

---

## 14. Repo reconciliation (2 Dec 2026)

Checked against the working tree after the API 33 hardware pass.

| Item | Status |
|------|--------|
| B1 crypto skeleton | **Wired (2 Dec 2026):** envelope v1, Tink `AES256_GCM_HKDF_4KB` keyset, Keystore/recovery wrappers, generated 160-bit recovery code, seekable `VaultDataSource`, setup/recovery UI, encrypted move-in, in-vault playback, restore/delete and legacy migration. Export, idle auto-lock, recovery verify/regenerate remain B1.5. |
| `storage_format` / `plaintext_size` / `pre_vault_visible_in_downloads` | **Fixed (B1):** Room v11 adds `storage_format` (`PLAIN_V1`/`ENC_V1`) and `plaintext_size` with `MIGRATION_10_11`; `pre_vault_visible_in_downloads` stays from v10. |
| Encrypted playback | `VaultSession` holds the unwrapped keyset; `VaultDataSource` decrypts through `newSeekableDecryptingChannel`; the player uses `nova-vault://vault/<taskId>`, writes no plaintext and sets `FLAG_SECURE`. Lock stops the service player and clears every handle. |
| Lock policy | Global lock in `MainActivity.onStop` (background, credential sheet, screen off) plus `VaultViewModel.onCleared` when the Vault route is left. Idle timeout is not wired yet. |
| Corrupt or missing envelope | Encrypted rows without an envelope, or a corrupt envelope, report `BROKEN`; setup refuses to create a new envelope over them. Reset deletes encrypted files and rows; legacy plaintext rows survive. |
| FileProvider exposure | **Verified:** vault is not exposed. `file_paths.xml` maps only `files/downloads/`, `Movies/Nova/` and `Music/Nova/`; `filesDir/vault` has no mapping. |
| MediaStore prune | Explicit `PublicMediaPublisher.remove()` on move and `scan()` on restore, with committed-journal retry. Fresh audio and video move/restore verified on API 33 (2 Dec 2026). API 26-28 pending. |
| Restore visibility | **Fixed (V1.1):** move saves `preVaultVisibleInDownloads`; restore puts that value back and clears the saved field. Legacy rows fall back to hidden. `VaultRepositoryTest` covers visible, hidden and legacy rows. |
| Recovery code check character | **Decided:** keep the simpler 32 Crockford symbols; the AES-GCM tag rejects a mistyped code. Setup requires typing the full code back once. |
| First-run marker | **Fixed (V1.1):** the marker lives in `noBackupFilesDir`; `FirstRunState` migrates and removes the legacy SharedPreferences value, and both backup rule files exclude `nova_install_state.xml`. |
| Uninstall warning | **Fixed (V1.1):** persistent non-dismissible warning in the vault while it holds files, in both locked and unlocked states. |
| No-lock policy | **Fixed (B1):** encrypted setup is refused with the honest no-lock note and a security-settings shortcut; legacy plaintext vaults keep opening until migration. |
| Current gate | 65 suites / 584 tests / 0 failures; 0 lint errors / 204 warnings / 4 hints; debug 36,627,956 B; release 9,525,306 B. |

---

## 15. V1.1 implementation (2 Dec 2026)

| Change | Where |
|--------|-------|
| Remember and restore Downloads visibility | `DownloadTask.preVaultVisibleInDownloads`, `DownloadEntity` column, `NovaDatabase` v10, `DatabaseModule.MIGRATION_9_10`, `AndroidVaultRepository.moveToVault`/`restore` |
| Uninstall-loss warning | `VaultScreen` (`UninstallWarningNote`), `vault_uninstall_warning` |
| First-run marker out of backup | `FirstRunState` (`noBackupFilesDir` marker + legacy migration), `backup_rules.xml`, `data_extraction_rules.xml` |
| Tests | `VaultRepositoryTest` visible/hidden/legacy restore cases, `FirstRunStateTest` 4 cases, migration chain now reaches v10 with a null `preVault` backfill assertion |

Device evidence (RMX3370, Android 13/API 33): an installed Room v9 database
migrated to v10 on launch; the vault warning rendered while locked and unlocked
with one file inside; a fresh move/restore kept the row out of Downloads because
it was hidden before the move; the restored video returned to `Movies/Nova` with
its MediaStore row (`is_pending=0`). The visible-before-move case is covered by
`restore_moves_the_file_back_and_clears_the_flag`, which asserts the row returns
visible.

## 16. B1 implementation (2 Dec 2026)

| Change | Where |
|--------|-------|
| Encrypted engine | `EncryptedVaultRepository` composes `AndroidVaultRepository` for `PLAIN_V1` rows; `VaultStorage` owns `noBackupFilesDir/vault/{envelope.v1,files,tmp,journal}`, fsynced journals, partial cleanup and encrypted-payload reset |
| Envelope/session wiring | `VaultCrypto` keyset creation/recovery unlock/Keystore repair; `VaultSession` holds the `StreamingAead` in memory and a playback registry keyed by task id |
| Room v11 | `VaultStorageFormat`, `DownloadTask.storageFormat/plaintextSize`, `DownloadEntity` columns, `MIGRATION_10_11`, `DownloadDao.vaultedNow()` |
| Move/restore/delete | encrypt→verify→rename→Room commit→delete plaintext; decrypt straight to the final collision-safe public name, re-index MediaStore and clean up a failed decrypt; ciphertext delete works while locked; committed-journal recovery for all four kill points |
| Library hand-off | `VaultPendingMoves` carries the id when the vault is locked or uninitialised; `LibraryViewModel` opens the Vault and `VaultViewModel` finishes the move after unlock/setup |
| Vault UI | `VaultViewModel` state machine and rewritten `VaultScreen`: setup/no-lock, locked/unlock, typed recovery-code confirmation and entry, migration progress, broken/reset, legacy list plus upgrade card, play/restore/delete, persistent uninstall warning, `FLAG_SECURE` |
| Playback | `NovaSchemeDataSource`/`VaultDataSource`, opaque `nova-vault://vault/<id>`, seekable decrypting channel, no poster extraction from ciphertext, no Share/Rename on encrypted rows, service stop on lock, `FLAG_SECURE` on encrypted playback |
| Tests | `EncryptedVaultRepositoryTest` (setup, no-lock refusal, move, locked move, recovery repair, restore + collision + failed-decrypt cleanup, migration, pre-setup legacy restore, broken/missing envelope, reset preserves legacy, journal recovery, locked delete/restore, playback registry, scanner-failure durability), `DownloadDaoTest` v10→v11, existing `VaultDataSourceTest` |

Device evidence (RMX3370, Android 13/API 33, 2 Dec 2026): the installed Room v10
database migrated to v11; PIN setup wrote `envelope.v1` and showed the recovery
code once with a typed confirmation; moving a video produced an `ENC_V1` row with
`plaintext_size`, deleted the public copy and pruned its MediaStore row; playback
through `nova-vault://` decrypted in place, hid Share/Rename, wrote no plaintext
to disk, and backgrounding stopped the player and dropped the session; the next
Vault visit showed the locked face with no names or counts; recovery-code unlock
rewrapped the envelope and a later PIN unlock still worked; restore wrote the
exact 2,848,208-byte file to `Movies/Nova` with `is_pending=0` and returned the
row to `PLAIN_V1`.

The pass found one real API 33 bug: restoring through a hidden
`.nova-restore` partial inside `Movies/Nova` made FUSE try to insert an
`application/octet-stream` row into `video/media`, which failed the restore.
Restore now decrypts straight to the final collision-safe public name, and a
corrupt ciphertext test proves the failed path deletes the destination and keeps
the ciphertext and Room row.

Not in this pass: encrypted-bundle export, SAF import/share-to-vault, idle
auto-lock, recovery-code verify/regenerate, encrypted thumbnails, SQLCipher
titles. API 26–28, the no-keyguard path, and Keystore behaviour on API 29/30/36
still need device coverage.
