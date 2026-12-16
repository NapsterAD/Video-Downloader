# Acceptance Criteria — NOVA

These are the observable contracts used by implementation, review and release
gates. Requirement IDs map to `docs/product/REQUIREMENTS.md`; test evidence maps in
`docs/quality/TRACEABILITY.md`.

## AC-NAV-001 — Five destinations

```gherkin
Feature: Navigation shell
  Scenario: Every destination is reachable and labelled
    Given the app is launched at Home
    When the user taps Browser, Downloads, Library and Settings
    Then each destination opens with its visible label and selected state
    And the Library route remains distinct from Settings
    And the player route hides the bottom bar and grab banners
```

## AC-HOME-001 — Link grab and duplicate handling

```gherkin
Feature: Link grab
  Scenario: A safe direct media URL opens options
    Given a valid http(s) URL to a supported media file
    When the user pastes or shares it into NOVA
    Then NOVA resolves a media candidate and opens the options sheet
    And no download starts before the user confirms

  Scenario: An unsafe scheme is rejected
    Given a javascript:, file:, data: or intent: URL
    When it is submitted to NOVA
    Then it is rejected before navigation or download
    And no file is written

  Scenario: A duplicate does not silently create a second copy
    Given a completed or active task with the same media URL and output profile
    When the user submits the same URL again
    Then NOVA offers open, resume or retry as appropriate
    And only an explicit "download again" creates a new task
```

## AC-DET-002 — Multi-video play-first

```gherkin
Feature: Play-first selection
  Scenario: Feed noise is ignored until playback
    Given a page with two or more media elements
    When the page loads without a real playing event
    Then passive feed URLs do not arm the Grab button
    When the user plays one video
    Then only that element's observations are captured for 20 seconds
    And a different played video replaces the previous selection
```

## AC-DL-001 — Durable enqueue and process death

```gherkin
Feature: Queue durability
  Scenario: Process death during a transfer
    Given a task is persisted in Room and bytes are in progress
    When the process is killed and the app relaunches
    Then the task is reconciled without user action
    And it resumes only through the verified-resume path
    And the final file matches the source content
```

## AC-DL-002 — Resume identity mismatch

```gherkin
Feature: Verified resume
  Scenario: Remote content changed
    Given a partial file and a stored ETag/Last-Modified identity
    When the server returns a 206 for a different identity or a 200
    Then NOVA discards the incompatible partial and restarts from zero
    And it never appends mismatched bytes
    And the final file is either complete or explicitly failed
```

## AC-DL-003 — Parallel part resume

```gherkin
Feature: Parallel ranges
  Scenario: Pause and resume a multi-part transfer
    Given a fresh transfer large enough for parallel ranges
    And the server proves Range support with a 206 probe
    When the transfer is paused and later resumed
    Then every part resumes from its own verified offset
    And parts concatenate only after all identities verify
    And no sidecar remains after successful finalization
```

## AC-DL-005 — HLS AES-128

```gherkin
Feature: HLS download
  Scenario: AES-128 VOD playlist
    Given a master playlist with a best variant and EXT-X-KEY AES-128
    When the download runs
    Then the key is fetched once, segments are decrypted in order
    And the output is remuxed to MP4 when safe, otherwise published as .ts
    And a failed remux never leaves TS bytes under an MP4 name
```

## AC-DL-006 — DASH merge failure

```gherkin
Feature: DASH download
  Scenario: Video and audio cannot be merged
    Given a segmented MPD with separate video and audio representations
    And the platform muxer rejects the codec combination
    When the merge fails
    Then the task is marked failed with a merge reason
    And no partial output is published as a completed MP4
```

## AC-DL-008 — Public publish

```gherkin
Feature: Public storage
  Scenario: Completed video appears in Gallery
    Given a completed video task
    When publishing succeeds
    Then a MediaStore row exists in Movies/Nova with is_pending=0
    And the file is readable after app uninstall
    And an audio item publishes to Music/Nova, not Movies/Nova
```

## AC-DL-009 — Wi-Fi-only transition

```gherkin
Feature: Network policy
  Scenario: Wi-Fi disappears during a transfer
    Given Wi-Fi-only is enabled and a transfer is running on Wi-Fi
    When the device moves to metered data
    Then the worker stops safely and keeps resumable partials
    And the task enters Waiting for Wi-Fi
    And it requeues when an allowed network returns
```

## AC-VLT-001 — Vault setup and recovery

```gherkin
Feature: Encrypted Vault
  Scenario: First setup
    Given the device has a secure lock and the Vault is uninitialized
    When the user completes setup
    Then an envelope with Keystore and recovery slots is written atomically
    And the recovery code is shown once and typed back
    And the Vault reaches READY without moving any file

  Scenario: Keystore key is lost
    Given a READY Vault whose Keystore slot no longer unwraps
    When the user enters the correct recovery code
    Then the keyset is unwrapped, a new Keystore slot is created
    And the envelope is rewritten and read back before READY
```

## AC-VLT-002 — Journaled move

```gherkin
Feature: Vault move
  Scenario: Crash after encryption but before Room commit
    Given a plaintext source and a verified ciphertext temp
    When the process dies before the Room commit
    Then startup reconciliation removes the uncommitted ciphertext
    And keeps the plaintext source and its row
    And the Vault remains consistent

  Scenario: Plaintext delete fails after commit
    Given the Room row is committed as vaulted and encrypted
    When deleting the public plaintext fails
    Then the journal records the orphan for retry
    And the UI never reports the move as failed when the ciphertext is valid
```

## AC-SEC-001 — Junk, traversal and SSRF

```gherkin
Feature: Input and response safety
  Scenario: Login wall served with HTTP 200
    Given a media URL that returns text/html with a login page
    When the downloader receives the response
    Then the task fails as junk and no media file is published

  Scenario: Filename traversal
    Given a media URL whose filename contains ../ or an absolute path
    When the destination is resolved
    Then the file is confined to the allowed media root
    And the original path is not escaped

  Scenario: Page supplies a private or metadata address
    Given Local network access is disabled (the default)
    And a page supplies a URL for loopback, RFC1918, CGNAT, link-local or IPv6 ULA
    When an app HTTP client fetches it, by hostname or literal IP
    Then the request is refused before bytes are read
    And enabling Local network access is the only way to allow it

  Scenario: WebView browsing is not an app fetch
    Given the user types a router address in the browser
    Then the WebView may load it as a normal browser page
    And download/probe/extraction clients still refuse it unless opted in
```

## AC-A11Y-001 — Large text

```gherkin
Feature: Accessibility
  Scenario: 200% system font scale
    Given the system font scale is 200%
    When the user visits Home, Library, Downloads, Settings, Vault and Player
    Then labels do not clip or overlap
    And controls keep a 48dp touch target
    And status is not conveyed by colour alone
    And TalkBack exposes the full destination/control name
```
