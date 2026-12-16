# Glossary — NOVA

| Term | Meaning |
|---|---|
| **Adaptive stream** | Media delivered as a manifest + segments (HLS or DASH) rather than one progressive file. |
| **AVD** | Android Virtual Device; an emulator profile. Not used by NOVA at runtime. |
| **B1 / Tier B** | Encrypted Vault generation: Tink streaming ciphertext + Keystore/recovery envelope. |
| **Candidate** | A media URL plus metadata observed by detection, before the user selects it. Not yet proven downloadable. |
| **Capture window** | The 20-second period after a real `playing` event in which play-first detection accepts observations. |
| **DEK** | Data encryption key. In NOVA, a Tink AES-GCM-HKDF streaming keyset. |
| **DASH** | Dynamic Adaptive Streaming over HTTP; MPD manifest + segments. |
| **Dedup** | Collapsing repeated observations of the same media identity (normalised URL + output profile). |
| **Envelope** | `envelope.v1`, the versioned file holding the DEK keyset wrapped by the Keystore slot and recovery slot. |
| **FGS** | Android foreground service. NOVA uses `dataSync` for transfers and `mediaPlayback` for audio. |
| **HLS** | HTTP Live Streaming; M3U8 playlist + segments, optionally AES-128 encrypted. |
| **Identity** | The remote file's ETag or Last-Modified value plus total size, used to decide whether resume is safe. |
| **Junk guard** | `MediaResponseGuard`; rejects HTML/JSON error/login responses instead of saving them as media. |
| **KEK** | Key-encryption key; the auth-bound Android Keystore key that wraps the DEK keyset. |
| **Manifest preflight** | Fetching and inspecting an HLS/DASH manifest before enabling download (VOD, DRM, layout, variant). |
| **MediaStore** | Android's public media index. NOVA publishes completed files through it. |
| **MSE** | Media Source Extensions; blob-based playback that may require the explicit recording fallback. |
| **NOVA Vault** | App-private, encrypted (B1) storage for selected media, gated by the system credential. |
| **Output profile** | Original, Compatible MP4, Smaller HEVC, or Audio M4A. Part of duplicate identity. |
| **Play-first** | On pages with multiple media elements, NOVA waits for the user to play one item instead of offering feed noise. |
| **Preflight** | See manifest preflight. |
| **Recovery code** | Display-once 160-bit Crockford Base32 secret that can unwrap the Vault if the Keystore slot is lost. |
| **Resume validator** | The pure gate that accepts a `206` only when range start and identity match persisted state. |
| **Sidecar** | Per-part `.pN.part` file used by parallel downloads; independently resumable. |
| **Tier A / V1** | Plaintext app-private Vault (legacy); hidden from Gallery, not encrypted at rest. |
| **Tier C** | Root/forensic/compromised-OS threat; explicitly out of scope. |
| **TOCTOU** | Time-of-check/time-of-use race; relevant to queue and file-move state. |
| **VOD** | Video on demand; the only adaptive stream class NOVA accepts (live is rejected). |
