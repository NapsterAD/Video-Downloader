# Risk Register — NOVA

**Owner:** Repository owner
**Review:** before every release candidate; at least quarterly.
**Scale:** impact/likelihood High/Medium/Low with justification. Status: Open,
Mitigated, Accepted, Closed.

| ID | Risk | Impact | Likelihood | Mitigation | Status |
|---|---|---|---|---|---|
| R-001 | Release APK is signed with the public Android debug keystore | High — anyone can republish | Certain | Generate an upload key, store it outside the repo, gate signing by env/property; do not distribute until done | Open |
| R-002 | `MANAGE_EXTERNAL_STORAGE` declared but unused; Play requires an all-files declaration | High — store rejection/policy removal | High | Remove the permission, or ship the advanced capability plus declaration; decide before submission | Open |
| R-003 | Cleartext HTTP permitted globally for media compatibility | Medium — network interception | Medium | Prefer HTTPS; document; consider per-domain cleartext allow-list | Accepted (documented) |
| R-004 | No SSRF/private-address guard; a user-supplied URL can target LAN/metadata hosts | Medium – local network exposure | Medium | Default-deny guard for DNS answers (DoH + system fallback) and literal-IP hosts; explicit Settings opt-in for LAN; negative tests cover RFC1918/CGNAT/link-local/IPv6 ULA | Mitigated (2026-12-03) |
| R-005 | API 26–28 public storage/Vault paths unverified | Medium — data loss/privacy on old devices | Medium | Hardware/emulator matrix; provider-specific tests | Open |
| R-006 | Real sites change markup/APIs; extractors drift | Medium — detection failures | High | Fixture corpus, preflight, honest failure, no universal-coverage claim | Accepted |
| R-007 | NewPipeExtractor GPL-3.0 obligations/owner permission | High — legal/distribution | Medium | Keep written permission, notices and source offer; legal review before release | Open |
| R-008 | No approved startup/frame/battery budgets; no measurement | Medium — unknown UX regressions | High | Define owner-approved budgets; benchmark cold/warm start and a representative transfer | Open |
| R-009 | Large uncommitted working tree (B1 Vault) can be lost or mixed with unrelated work | High — lost work | Medium | Commit in coherent slices after owner review; never reset/stash; keep evidence docs | Open |
| R-010 | Vault metadata (titles/URLs/timestamps) remains plaintext in Room | Medium — privacy leak on extraction | Certain | Documented; SQLCipher/encrypted titles is a separate decision | Accepted |
| R-011 | Keystore key loss with recovery code also lost = unrecoverable Vault | High – permanent data loss | Low–Medium | Display-once code + typed confirmation; unlocked-session verify/regenerate (old code revoked); encrypted export planned (NOVA-018). Losing both the Keystore key and all saved codes remains unrecoverable | Mitigated (2026-12-03) |
| R-012 | Android 15+ `dataSync` limits / Android 16 quotas pause transfers | Medium — delayed downloads | High | Room + verified resume; honest UI; no bypass | Accepted |
| R-013 | Platform muxer cannot handle some codecs; merge/remux fails | Medium — failed task or TS fallback | Medium | Honest failure; `.ts` fallback; document codec limits | Accepted |
| R-014 | Test blind spots: DataStore persistence, conversion publish/restart, API 26–28, real-site extraction | Medium – escaped defects | Medium | DataStore restart, conversion SOURCE_READY resume/re-download and v1→v11 migration matrix now covered; API 26–28 and real-site drift remain (NOVA-012/006) | Partially mitigated (2026-12-03) |
| R-015 | Agent changes scope, weakens tests or touches protected paths | High — integrity | Medium | `AGENTS.md`, protected paths, diff review, deterministic checks | Mitigated (process) |
| R-016 | Dependency/build supply chain (Gradle plugins, Tink, Media3) | High — code execution | Low–Medium | Version catalog, review, lockfiles where available, no untrusted repos | Open |
| R-017 | Uninstall destroys app-private media/Vault; users may not understand | High — data loss | Medium | Uninstall warning in Vault; public publish for normal media; encrypted export planned | Mitigated (warning) |

## Release-blocking risks

R-001, R-002, R-007 and R-009 must be resolved or explicitly waived by the owner
before any distribution. R-005 and R-008 block a claim of broad device/performance
support, not a local debug build.

## Waiver format

A waiver must record: risk ID, owner, rationale, compensating control, expiry date and
the artifact/revision it applies to. An agent cannot waive a release blocker.
