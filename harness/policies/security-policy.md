# Security Policy — Harness

## Secrets

- Never write a real token, keystore, password, recovery code or private URL into
  source, tests, docs, logs, screenshots or task evidence.
- `local.properties`, `*.jks`, `*.keystore` and signing material stay untracked.
- The release build currently uses the public Android debug keystore; this is a
  release blocker, not an accepted production posture (risk R-001).
- The secret scan in `scripts/check.ps1 -Profile security` is high-confidence only. A
  clean scan is not proof that no secret exists.

## Data handling

| Data | Rule |
|---|---|
| Vault ciphertext/keys/recovery code | Never copy to cache, MediaStore, logs or a plaintext temp file |
| Media titles/URLs | Sanitise logs; do not send to external tools |
| Room/DataStore | App-private; no ad-hoc export |
| Test fixtures | Synthetic or licensed; no personal media |
| Device screenshots | Redact personal content and notifications |

## Destructive actions

Delete, Vault move/restore/reset, migration changes, history rewrites and mass file
operations require explicit approval and a recovery path. A failed physical delete must
keep the Room row; a Vault move must never delete plaintext before the ciphertext is
verified and committed.

## Dependencies

No new dependency without a licence check, a security review and an owner decision.
NewPipeExtractor is GPL-3.0 and is covered by owner-supplied permission; obligations
remain in `docs/NEWPIPE_GPL_DECISION.md`.

## Release

Before distribution: replace debug signing, resolve `MANAGE_EXTERNAL_STORAGE`, complete
the threat-model review, run the secret/dependency scan, and verify the release artifact
on a physical device. See `docs/security/THREAT_MODEL.md`, `docs/security/RISKS.md` and
`RELEASE_CHECKLIST.md`.

## Incident signal

Stop and escalate on: Vault plaintext outside the sandbox, a tracked secret, an
unauthorized release artifact, corrupt resume appends, or a data-loss migration.
