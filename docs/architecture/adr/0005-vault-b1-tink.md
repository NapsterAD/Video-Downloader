# ADR-0005 — Vault B1: Tink streaming AEAD + dual-slot envelope

**Status:** Accepted for B1 (unreleased); V1 Tier A remains readable during migration
**Date:** 2026-12-02
**Owner:** Repository owner

## Context

V1 Vault hides files from Gallery but stores plaintext in the app sandbox. The next
tier must encrypt bytes at rest without inventing a custom PIN or claiming forensic
protection. The device credential is the gate; a recovery path is required if the
Keystore key is lost.

## Options

1. Keep Tier A plaintext — simplest, does not meet the encryption goal.
2. Hand-rolled AES-CTR + custom PIN — weak, easy to get wrong.
3. Tink `AES256_GCM_HKDF_4KB` + Keystore-wrapped keyset + recovery slot — standard
   AEAD, seekable, testable, no plaintext key on disk.

## Decision

Use a Tink streaming keyset wrapped in `envelope.v1` with two slots: an auth-bound
Android Keystore key and a 160-bit display-once recovery code. Item files are
`<taskId>.nova` with AAD bound to the item id. The Room commit is the point of no
return for a move; a journal bridges crash windows. Tier C (root/forensic) is out of
scope and must not be claimed.

## Consequences

- Vault bytes are encrypted at rest; metadata remains plaintext in Room.
- Keystore loss requires the recovery code; both lost means unrecoverable.
- Envelope format is versioned and fails closed on corruption.
- Migration from PLAIN_V1 is per-file and resumable.
- No custom PIN, no decoy UI, no cloud sync, no SQLCipher in B1.

## Verification

`VaultCryptoTest`, `VaultEnvelopeTest`, `HkdfTest`, `RecoveryCodeTest`,
`EncryptedVaultRepositoryTest`, `VaultDataSourceTest`; API 33 device credential and
move/restore pass. API 26–28 remains unverified.
