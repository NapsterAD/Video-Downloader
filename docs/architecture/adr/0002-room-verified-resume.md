# ADR-0002 — Room-backed durable queue with verified resume

**Status:** Accepted
**Date:** 2026-11-20 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

Android may kill the process, lose the network, or throttle background work. A
download that appends bytes without proving remote identity can silently corrupt a
file. The app needs durable state and a safe resume rule.

## Options

1. In-memory queue + restart from zero — simple, loses progress.
2. Room queue + blind Range append — fast, corrupts on identity change.
3. Room queue + verified Range/206 identity gate — durable, safe, more code.

## Decision

Persist every task in Room before network work. Resume only when a `206` starts at
the exact local offset and the ETag/Last-Modified identity matches; otherwise
discard the partial and restart. Parallel ranges use the same gate per sidecar.

## Consequences

- Progress survives process death and reboot (best-effort FGS).
- Some servers cannot resume; the app restarts honestly.
- Room migrations are append-only and must be tested.
- Extra metadata (`etag`, `last_modified`, `total_bytes`, sidecars) is required.

## Verification

`ResumeValidatorTest` (10), `HttpDownloadWorkerTest` (17), device pause/resume and
process-kill MD5 passes.
