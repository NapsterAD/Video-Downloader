# ADR-0003 — Publish completed media through MediaStore

**Status:** Accepted
**Date:** 2026-12-01 (retrospective), recorded 2026-12-02
**Owner:** Repository owner

## Context

App-specific storage is removed on uninstall and invisible to Gallery. Users expect
saved media to survive and be shareable. Android 10+ scoped storage forbids arbitrary
public paths; API 26–28 uses legacy permissions.

## Options

1. Keep everything app-private — simple, poor UX, data loss on uninstall.
2. Raw public file paths — works on old APIs, breaks scoped storage.
3. MediaStore publish into `Movies/Nova` / `Music/Nova` — platform-correct.

## Decision

Publish completed files through MediaStore, choosing the collection by MIME. Use a
pending insert, collision-safe names, and clear pending on success. API 26–28 uses
legacy storage permission; API 29+ uses scoped MediaStore. Vault paths are excluded.

## Consequences

- Files survive uninstall and appear in Gallery.
- MediaStore row/file consistency must be maintained on rename/delete/restore.
- `MANAGE_EXTERNAL_STORAGE` is not needed for the default path.
- API 26–28 provider differences remain a verification gap.

## Verification

`DownloadFilesTest` (7); API 33 device MediaStore/Gallery pass in
`RELEASE_CHECKLIST.md`; audio restore to `Music/Nova` regression test.
