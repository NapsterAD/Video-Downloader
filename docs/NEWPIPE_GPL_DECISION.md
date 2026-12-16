# NewPipeExtractor GPL Decision

## Status

**Owner authorization recorded; not an engineering blocker.** The project owner confirmed on
2026-11-22 that NOVA has permission from the relevant reference owners for the audited use. The
codebase currently ships `org.schabi.newpipe:NewPipeExtractor` (`app/build.gradle.kts` ->
`libs.newpipe.extractor`). Release engineering must archive the written grants with the release
records and retain all applicable third-party licence texts/notices; this decision record is not a
substitute for those source documents.

## Facts

- NewPipeExtractor upstream license: **GPL-3.0-or-later**.
- NOVA currently depends on it directly in the main app artifact.
- NOVA also has site parsers and direct extraction paths, but NewPipeExtractor remains a product capability for supported services.

## Allowed release postures

1. **GPL-compliant release (recommended if keeping dependency)**
   - Treat NOVA release as GPL-compatible for the distributed artifact containing NewPipeExtractor.
   - Provide complete corresponding source, license text, notices, and build/reproduce instructions for the distributed version.
   - Ensure no incompatible proprietary dependency/license term is bundled into that artifact.
   - Add CI/release checklist gate: no APK/AAB release unless GPL notice/source package is attached.

2. **Isolate into optional GPL flavour / separate process**
   - Move NewPipeExtractor to a separate optional module/app/process with explicit user install/enable flow.
   - Main NOVA artifact must have no GPL code/linking dependency.
   - Requires architecture work: service boundary, IPC/HTTP bridge, feature gating, failure UX.

3. **Remove/replace dependency**
   - Remove `newpipe.extractor` from `build.gradle.kts` and catalogs.
   - Replace supported-service extraction with NOVA-owned parsers or permissively licensed alternatives.
   - Update docs/tests/feature matrix; expect coverage regression until replacements mature.

## Non-options

- Shipping NewPipeExtractor in a proprietary/closed app artifact without GPL compliance.
- Copying yt-dlp/NewPipe code into NOVA without preserving required license obligations.
- Leaving the dependency/docs contradiction unresolved.

## Selected release posture

Engineering may keep the current dependency under the owner-supplied authorization. Before a
public APK/AAB ships, the release checklist must verify that the permission archive, corresponding
licence/notice bundle, source/build obligations applicable to that release, and every referenced
project's attribution are present. If that evidence cannot be attached to a release, fall back to
posture 2 or 3 above rather than silently shipping.
