# ADR-0006 — Foreground service mirrors Room; OS limits are accepted

**Status:** Accepted
**Date:** 2026-11-21 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

Downloads need to continue when the screen is off, but Android 12+ restricts starting
foreground services from the background, Android 15+ limits `dataSync` runtime, and
Android 16 adds job quotas. Pretending to bypass these rules creates crashes and
store-policy risk.

## Options

1. Keep a process alive with hacks/abuse exemptions — brittle, policy risk.
2. Use WorkManager only — subject to quotas, not ideal for long transfers.
3. `dataSync` FGS for active transfers + Room as the durable recovery mechanism.

## Decision

Run a `dataSync` foreground service while work is active, mirroring Room state with
pause/resume/retry/cancel actions. Do not self-grant battery exemption. On process
death/reboot, reconcile Room and resume safely; boot recovery is best-effort.

## Consequences

- Transfers may pause after OS limits; verified resume recovers.
- Notification permission denial does not block downloads.
- The service is a mirror, not a second queue.
- The UI explains limits honestly instead of promising uninterrupted downloads.

## Verification

`DownloadNotificationStateTest`, `DownloadNotificationsTest`,
`PlaybackServiceManifestTest`; device FGS/notification pass in
`RELEASE_CHECKLIST.md`.
