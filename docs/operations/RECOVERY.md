# Recovery — NOVA

**Scope:** local app data, downloads, Room, Vault, and release recovery.
**RPO:** last successful Room/DataStore write (no server copy).
**RTO:** minutes for a reinstall; Vault recovery depends on the recovery code/export.

## Download interrupted / app killed

1. Relaunch; the coordinator reconciles Room.
2. Queued/interrupted tasks resume only through the verified Range/206 path.
3. If identity changed or the server ignores Range, the partial is discarded and the
   task restarts from zero.
4. Do not manually rename `.part` files into final media; they are not verified.

## Corrupt or missing completed file

1. Check the Downloads details path and storage permission.
2. If the file is missing, the row should not claim completion; remove/retry.
3. If the file is present but unplayable, verify MIME/container and the source; do
   not publish a fake extension.
4. Re-download from the original page; signed URLs may need "Refresh link".

## Storage full

1. Free space (the app cannot complete a write without it).
2. Retry is not useful until space changes; the failure kind is `STORAGE`.
3. Clear app cache/public duplicates deliberately; do not delete the Vault or
   unrelated user media to make a build pass.

## Room migration failure

1. Do not clear app data as a first response; capture the failure and DB version.
2. Reproduce on a copy/fixture; fix the migration forward.
3. A destructive fallback is not configured; adding one requires owner approval and
   a data-loss warning.

## Vault: Keystore key lost / device lock removed

1. Open Vault; choose the recovery-code path.
2. Enter the display-once code; unwrap, create a new Keystore slot, rewrite the
   envelope atomically, read back, then `READY`.
3. If the code is also lost: unrecoverable. Offer reset only; never fake repair.
4. If the envelope is corrupt: fail closed; preserve the file for diagnosis; do not
   overwrite it.

## Vault: crash during move/restore

1. Startup reconciliation reads the journal and Room row.
2. Uncommitted ciphertext → delete it; keep plaintext.
3. Committed ciphertext + plaintext delete failure → retry deletion; never report
   the move as failed when the ciphertext is valid.
4. Duplicate copy → keep the source, discard the duplicate per journal rules.

## Uninstall / device loss

- Public files in `Movies/Nova` / `Music/Nova` survive uninstall and may be restored
  by the OS/provider.
- App-private media and the Vault are removed on uninstall. Without an encrypted
  export, Vault data is unrecoverable.
- Device transfer/backup excludes the Vault, journals, Room and app-private media by
  design. Do not promise cloud restore.

## Release regression

- Keep the previous APK and source revision.
- Android cannot force a downgrade; ship a forward fix or a migration-compatible
  repair build.
- If a release corrupts data, stop rollout, preserve logs (sanitised), and publish a
  recovery note. Do not ask users to clear data before checking whether a forward
  migration can repair it.

## Verification drills

| Drill | Expected | Status |
|---|---|---|
| Kill process mid-transfer | Reconcile + verified resume | Verified on API 33 |
| Server ignores Range | Restart from zero | Unit-verified |
| Vault move crash before commit | Ciphertext removed, plaintext kept | Unit-verified |
| Keystore loss + recovery code | Rewrap + READY | Unit-verified; hardware not exercised |
| Uninstall/reinstall | Public files survive; Vault gone | Device evidence for publish; uninstall warning in UI |
| DB upgrade v9→v10/v10→v11 | No data loss | Device pass for v9→v10; v10→v11 unit/migration code |
