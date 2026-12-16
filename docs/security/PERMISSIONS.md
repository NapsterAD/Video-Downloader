# Permissions — NOVA

NOVA requests only what a capability needs, at the moment it is needed. Denial is a
supported state, not an error loop. The app never self-grants a battery exemption
or special app access.

| Feature | Permission / access | Request timing | If denied | If revoked |
|---|---|---|---|---|
| Browse/download | `INTERNET`, `ACCESS_NETWORK_STATE` | Install (normal) | App cannot function; explain | N/A (normal permission) |
| Foreground transfer | `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC` | Install (normal) | Transfers run only while app is foreground/eligible; Room recovery remains | N/A |
| Background audio | `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Install (normal) | Playback stops when leaving the app | N/A |
| Progress notification | `POST_NOTIFICATIONS` (13+) | When the first download starts | Download continues; in-app queue shows progress; explain how to enable | Stop posting; queue remains authoritative |
| Keep transfer alive | `WAKE_LOCK` | Install (normal) | Transfer may pause under Doze; verified resume recovers | N/A |
| Boot recovery | `RECEIVE_BOOT_COMPLETED` | Install (normal) | Queue reconciles on next app open; no data loss | N/A |
| Public publish API 26–28 | `READ/WRITE_EXTERNAL_STORAGE` (maxSdk 28) | First publish on legacy OS | Fall back to app-private storage + explain export | Re-request on next publish |
| Advanced file management | `MANAGE_EXTERNAL_STORAGE` (API 30+) | Only if the advanced capability ships | Default MediaStore/SAF path unaffected | Remove capability/row |
| Vault unlock | System credential (biometric/PIN/pattern/passcode) | Opening a locked Vault | Recovery-code path; no custom PIN fallback | Keystore slot dies; recovery code required |
| Battery optimisation | System special access (not a runtime permission) | User taps the Settings row | Honest copy; downloads rely on Room + resume | Re-check on return |

## Rules

1. Ask contextually; show a rationale before the system dialog when the reason is
   not obvious.
2. Never block the core download journey on notification permission.
3. Never request `MANAGE_EXTERNAL_STORAGE` from the default publish path.
4. Do not request background location, contacts, microphone, camera or SMS; NOVA
   has no feature that needs them.
5. If a permission is permanently denied, link to app settings and offer a safe
   fallback.
6. Vault setup requires a secure device lock; do not create an auth-bound Keystore
   key on a no-lock device.
7. Backup/device transfer excludes Vault, journals, Room and app-private media via
   `backup_rules.xml` and `data_extraction_rules.xml`.

## Verification

- Notification-denied download: device pass in `RELEASE_CHECKLIST.md`.
- Wi-Fi-only transition: `NetworkPolicyTest` + device pass.
- Vault credential gate: API 33 device pass (`VaultSecurityInstrumentedTest`).
- API 26–28 storage permission path: **not hardware-verified**.
