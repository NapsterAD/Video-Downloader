# Error Handling — NOVA

## Principles

1. **Fail honestly.** A failed task is better than a corrupt or mislabeled file.
2. **Typed reasons, not bare strings.** Persist an error code/message that
   `FailureKind` can classify, including rows written by older versions.
3. **Action follows cause.** Retry is not the default action for storage-full or
   junk responses.
4. **No secrets in errors/logs.** Never log media titles for Vault items, signed
   query tokens, cookies, recovery codes or file contents.
5. **Bounded retries.** 1 s / 3 s / 8 s backoff, capped attempts; after the budget,
   stop and show the reason.
6. **State survives.** Room/DataStore hold the durable truth; a crash or process
   death must not fabricate completion.

## Failure taxonomy

| Kind | Typical cause | Retryable | Primary action | User copy |
|---|---|---|---|---|
| `NETWORK` | timeout, DNS, socket, offline, TLS | Yes | Retry | "Network problem. Retry when connected." |
| `HTTP` | 4xx/5xx, forbidden, gone, 429 | Yes (except 4xx auth/expiry) | Retry / Refresh link | "Server refused the request." |
| `MANIFEST` | HLS/DASH parse, segment, variant, DRM/live | Yes if transient; blocked if policy | Retry / choose another source | "This stream can't be downloaded." |
| `MERGE` | mux/transcode/audio-track failure | Yes (bounded) | Retry / original container | "Couldn't combine the streams." |
| `JUNK` | HTML/JSON login/error page, too small | **No** | Remove | "The link returned a web page, not media." |
| `STORAGE` | ENOSPC, read-only, permission | **No** until space changes | Free space / change destination | "Not enough storage." |
| `UNKNOWN` | unclassified | Yes (bounded) | Retry | "Download failed." |

Classification lives in `FailureKind.from(task)` and is unit-tested
(`FailureKindTest`, 7 cases).

## HTTP handling

| Response | Behaviour |
|---|---|
| `200` on a fresh transfer | Normal download; capture identity/total if present |
| `200` on resume | Discard partial, restart from zero |
| `206` with matching offset/identity | Append |
| `206` with wrong offset/identity | Restart; never append |
| `416` with complete local file | Treat as complete after validation |
| `4xx` | Fail with HTTP reason; offer refresh for signed links |
| `5xx` | Retry with backoff; bounded |
| Redirect | Follow safely; re-evaluate scheme/host policy; preserve request context |
| HTML/JSON body with media URL | Junk guard fails the task |

## Retry policy

- Coordinator backoff: 1 s, 3 s, 8 s; then fail with the last reason.
- Worker-level transient I/O may retry within the same bounded budget.
- Non-idempotent requests are not blindly retried; the persisted request contract
  is replayed only to the original origin.
- HLS/DASH child failure cancels the rest of that batch before any final file is
  published.
- After three failed repair attempts in an agent session, stop and escalate with
  evidence (harness budget).

## Storage and file errors

- Preflight free space where possible; otherwise fail at write with `STORAGE`.
- Never publish a truncated file; `.part`/`.source` files are not library items.
- A failed physical delete keeps the Room row so the UI does not claim removal.
- A Vault move/restore failure keeps the source or ciphertext according to the
  journal; never both claimed and never silently discarded.

## Vault-specific errors

| State | Behaviour |
|---|---|
| No secure lock | Block encrypted setup; explain and link to security settings |
| Keystore unwrap fails | Offer recovery code; do not create a new key silently |
| Recovery code wrong | Show an error; UI backoff only, no offline-attacker claim |
| Corrupt envelope | Fail closed; offer reset/export path; never overwrite |
| Item corrupt | Fail that item only; keep the rest of the vault |
| Missing ciphertext for an ENC row | `BROKEN` state; no fake playback |

## Logging

- Structured, ID/count based. No titles, URLs with tokens, cookies, headers,
  recovery codes or vault bytes.
- Debug logs are not shipped as a security feature; release logging stays minimal.
- Crash/ANR evidence is local; there is no telemetry upload.

## User-visible error contract

Every error surface must include: what failed, whether retry can help, and one next
action. A spinner that never resolves, a silent failure, or a completed row with a
missing file is a defect.
