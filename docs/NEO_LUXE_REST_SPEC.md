# Neo-Luxe Editorial — remaining screens (wave 2)

Extends `docs/NEO_LUXE_REVAMP_SPEC.md` (applied to Home/Browser/Downloads/Library in `ae2b1bf`).
Design system: `stitch_dribbble_ui_revamp/stitch_dribbble_ui_revamp/neo_luxe_mobile_editorial/DESIGN.md`.
Dark accents pattern: the kit's `files_private_vault` / `video_quality_format_selector_*`
screens (obsidian `#121316` hero cards) — use sparingly as inverted focal cards.

## Shared target (all screens)

- Root canvas `novaBoneCanvas()` `#FBF9F5`; cards `NovaGhostCard` (white `#FFFFFF`, 1dp
  ghost border, soft warm shadow, 20dp padding); wells `novaClayWell()` `#F4EFEA`.
- Display titles use `NovaSerifDisplay`, which resolves to Google Sans 28sp on the
  shared display token (the historical name is retained; no serif font is bundled).
- Section labels `NovaMicroCaptionText` (10sp, 600, uppercase, 0.06em).
- Papaya `#FF5A1F` only for fills/icons/large glyphs; small accent TEXT uses
  `novaAccentText()` `#AE3200`; text on papaya fills uses `novaPapayaInk()` `#541400`.
- Obsidian `#121316` for inverted hero/focal cards with light text.
- 28dp section gap, 20dp module padding, 48dp touch targets, floating dock clearance intact.

## Ownership (8 screens / 5 agents, disjoint)

1. `feature/settings/SettingsScreen.kt` — full Settings: display title, sectioned white ghost
   cards with micro-caption headers, clay icon wells, real DataStore switches, theme/system
   selector, extraction + concurrency rows, battery/folder rows. Keep every existing row.
2. `feature/browser/BrowserSettingsScreen.kt` AND `feature/settings/NotificationSettingsScreen.kt`
   — display headers, search-engine radio rows, browser switches, privacy/app rows; notification
   four toggles + note card. All switches stay bound to real DataStore.
3. `feature/settings/BackgroundSetupScreen.kt` AND `feature/vault/VaultScreen.kt`
   — setup: numbered step checklist + real background-downloads Switch + battery CTA;
   vault: obsidian warning hero, honest lock state, clay empty-state well, Go-to-Downloads CTA.
4. `feature/player/PlayerScreen.kt` — bone page around a dark obsidian cinematic hero,
   micro-caption queue label, single primary Play, papaya Share/Rename/Delete with safe ink,
   real thumbnail/metadata. Keep rename/delete/share behavior.
5. `feature/downloads/DownloadDetailsScreen.kt` AND `feature/download/DownloadOptionsSheet.kt`
   — details: white metadata cards + obsidian status card, papaya action pills, full local
   path with copy, sanitized source (never raw IP:port); sheet: rounded white sheet on scrim,
   ghost-border format rows, quality badges, papaya CTA with `#541400` ink.

## Guardrails

- Working tree clean at `9fb7823`; a collaborator may edit concurrently — no stash/reset/revert.
- New strings ONLY in a new `values/neo_rest_<area>_strings.xml` owned by that agent; never
  shared `strings.xml`. No new dependencies, no gradle, no ViewModel/nav/engine/Room changes.
- Preserve all real data, 48dp targets, confirm dialogs, keyboard/IME behavior, sort/share/rename,
  and the real persisted switches. Parent builds, installs, captures and verifies.
- Vision is available again — parent will run visual QA on all screens after integration.
