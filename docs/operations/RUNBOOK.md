# Runbook — NOVA

**On-call model:** solo owner. There is no server, pager or remote telemetry. Alerts
are local/user reports and CI/build failures. This runbook is the operations document
for the current scope; a separate `OPERATIONS.md` would duplicate it, so it is
deliberately consolidated here.

## Routine checks

| When | Check | Action |
|---|---|---|
| Every change | `scripts/check.ps1 -Profile fast` | Fix failures; record evidence |
| Before release | `scripts/verify.ps1` + device smoke | Block on failure |
| Weekly | Dependency/licence review, open risks | Update `RISKS.md` |
| Monthly | Restore/recovery drill, stale docs/links | Record result |
| Quarterly | Threat model + permission review | Update or accept residual risk |

## Incident severity

| Severity | Definition | Response |
|---|---|---|
| S1 | Data loss/corruption, Vault disclosure, unable to launch | Stop release; preserve evidence; owner immediately |
| S2 | Core download/playback broken for a common path | Fix before next release; workaround documented |
| S3 | Single site/format/device failure, cosmetic | Backlog with reproduction |
| S4 | Documentation/telemetry/process gap | Schedule |

## Common symptoms

| Symptom | Likely cause | First action |
|---|---|---|
| Download stuck at 0% | DNS/network/manifest; Wi-Fi-only | Check wait reason, connectivity, retry |
| Intentional LAN download refused | SSRF guard blocks private hosts by default | Enable Settings → Local network access only if the source is trusted |
| Download fails at completion | Storage/full or junk guard | Check free space and response type |
| Resume restarts | Server ignored Range/identity changed | Expected; verify final file |
| HLS saved as `.ts` | Remux codec unsupported | Expected fallback; do not rename |
| DASH merge failed | Codec/muxer mismatch | Report merge reason; try original/another source |
| Vault won't unlock | Keystore invalidated | Use recovery code; check lock change |
| Vault recovery code lost/leaked | Code no longer trustworthy | While unlocked, regenerate in Manage recovery; old code is revoked |
| Vault shows BROKEN | Missing/corrupt ciphertext | Do not delete; capture state; restore/export path |
| Notification missing | Permission denied/channel off | Download continues; enable in settings |
| App killed in background | OS FGS limits | Expected; Room resumes on next launch |
| Build fails after cache clear | Dependencies re-download/network | Re-run with network; check JDK 21 |

## Debug capture (sanitised)

- Revision, device/API, build type, exact command, exit code.
- Room schema version and task status (no titles/tokens).
- Sanitised logcat filtered to `com.nova.downloader`; remove URLs/tokens/titles.
- Screenshot/video for UI issues; redact personal media.
- Never attach a Vault recovery code, keystore, `local.properties` or private media.

## Release incident

1. Stop promotion; keep the artifact and revision.
2. Classify S1/S2; preserve sanitised evidence.
3. If data is at risk, publish a precise workaround; do not ask users to clear data
   until a forward migration is ruled out.
4. Fix forward, re-run the full gate, update the release record.
5. Write a blameless post-incident note with corrective actions and owners.

## Maintenance backlog

- Production signing and Play policy (R-001/R-002).
- API 26–28 matrix (R-005).
- Performance budgets (R-008).
- Encrypted Vault export/restore (NOVA-018).
- Real-site extractor drift and fixture provenance (R-006).
- Dependency/licence review (R-007/R-016).
- Encrypted Vault export/restore and idle auto-lock (NOVA-018).

## Escalation

The agent must stop after three failed repair attempts, on a protected-path change,
or on any S1 signal, and report: what changed, exact failing command/output,
hypotheses tested, current workspace state and the next safe action.
