# Screen Inventory — NOVA

**Source of truth:** `NovaNavHost.kt` route table and the feature screens. This is a
contract inventory, not a promise that every site/media type succeeds.

| ID | Route | Screen | Purpose | Entry | Exit |
|---|---|---|---|---|---|
| SCR-HOME | `home` | Home | Paste/grab a link; one live transfer card | App launch; bottom bar | Browser, options sheet, Downloads |
| SCR-BRW | `browser` | Browser | Browse; detect media; select a source | Bottom bar; shared link; notification | Options sheet, browser settings, preview |
| SCR-BRW-SET | `browser_settings` | Browser settings | Desktop UA, ad block, bookmarks, clear data | Browser menu | Back to Browser |
| SCR-DL | `downloads` | Downloads | Observe/control queued, active, failed, completed tasks | Bottom bar; Home card; notification | Details, player, options |
| SCR-DL-DETAIL | `download_details/{taskId}` | Download details | One task's metadata, path and state-specific actions | Downloads row | Player, back |
| SCR-LIB | `library` | Library | Completed public media; search/filter/sort; Vault entry | Bottom bar | Player, Vault, options |
| SCR-SET | `settings` | Settings | Theme, downloads, permissions, storage/privacy | Bottom bar | Drill-downs |
| SCR-SET-APPEAR | `settings_appearance` | Appearance | Theme mode | Settings | Back |
| SCR-SET-DL | `settings_downloads` | Downloads settings | Wi-Fi-only, concurrency, notification detail | Settings | Back |
| SCR-SET-PERM | `settings_permissions` | Permissions | Notification/battery/background guidance | Settings | System settings, background setup |
| SCR-SET-PRIV | `settings_storage_privacy` | Storage & privacy | Storage usage, clear data, Vault entry | Settings | Vault, system settings |
| SCR-BG | `background_setup` | Background setup | Honest explanation of Android limits | Permissions | System settings, back |
| SCR-FIRST | `first_run_setup` | First-run setup | Notification/background onboarding | First launch | Home/Browser |
| SCR-NOTIF | `notification_settings` | Notification settings | Channel/detail controls | Permissions | Back |
| SCR-VAULT | `vault` | Vault | Setup, unlock, recovery, list, restore/delete | Library/Settings | Player, back |
| SCR-PLAYER | `player` | Player | Local/stream playback; background audio | Library/Downloads/details | Back |
| SCR-OPTIONS | modal sheet | Download options | Source/quality/container/profile selection | Grab FAB/Home | Confirm enqueue or dismiss |
| SCR-ONBOARD | overlay | Onboarding/permission rationale | Contextual permission explanation | First use of a capability | Grant/deny/back |

## Screen groups

- **Persistent destinations:** Home, Browser, Downloads, Library, Settings.
- **Full-screen routes (bar hidden):** Player, Vault (Library parent), settings
  drill-downs, first-run/background setup.
- **Modal surfaces:** download options, sort menu, file action menu, confirmations,
  permission rationale.
- **Transient surfaces:** clipboard grab banner (Home/Browser only), link-grab
  banner, snackbar/toast, notification actions.

## Navigation rules

1. Bottom bar selection is derived from the route, including detail/settings
   children (`NovaDestination.fromRoute`).
2. Player hides the bar and both grab banners; back restores the previous surface.
3. Notification/shared-link routes are consumed once; they do not create a loop.
4. First-run setup is shown once per install, tracked in `noBackupFilesDir`.
5. Destructive actions stay on the current screen and confirm; they do not navigate
   away silently.
6. Back from a detail route returns to its parent tab with state restored.
