# Vision UI Fix Spec — from live screenshots (8 screens reviewed)

Source: screenshots in `C:\Users\AD\Desktop\NOVA_Screenshots` (latest build), reviewed with image vision
on 2026-11-20. Fix every item below. Repo: `C:/Users/AD/Desktop/Android_video_downloader`.

## P0 — real bugs

1. **Mojibake `Failed Â· 1080p MP4`, `Completed Â· 422.9 KB`** in Downloads/Library rows.
   Search ALL of `app/src/main/res/values/*.xml` and `app/src/main/java/**/*.kt` for `Â` and
   double-encoded `Â·`; replace with plain `·` (or remove stray `Â`). Verify with a grep that
   returns zero `Â` characters. Root cause is likely a string written with UTF-8 bytes decoded
   as Latin-1 at some earlier edit.
2. **Home filter chip shows "Trendin"** — third chip label is clipped. In `feature/home/HomeScreen.kt`,
   widen that chip (and any other too-narrow chip) or reduce its horizontal padding so
   "Trending" renders fully. Check every chip label for clipping; maxLines=1 with ellipsis is
   only acceptable for genuinely long dynamic text, never for fixed labels.
3. **Floating bottom bar covers the last list card** in Downloads and Library (last card's
   Retry/Cancel buttons hidden; Library "HTML Video" card occluded). Add sufficient bottom
   scroll padding/inset (floating pill height + 16-24dp + system inset) to the lazy lists in
   `feature/downloads/DownloadsScreen.kt` and `feature/library/LibraryScreen.kt`. Verify by
   scrolling to the very end: last row fully visible and tappable.
4. **False-positive "Video detected" chip + active download FAB on a DNS-error page**
   (`net::ERR_NAME_NOT_RESOLVED`). In `feature/browser/BrowserScreen.kt` and
   `feature/browser/BrowserViewModel.kt`, clear the media candidate and hide the FAB/chip when
   the WebView reports a load error for that tab (add an `onReceivedError`/`onReceivedHttpError`
   hook or equivalent, keyed by tab URL; never show detection for a page that failed to load).
   A stale detection from a previous URL must not survive navigation either.
5. **Detection chip label occluded by the circular menu button** on the browser overlay
   ("Video dete..." visible). Re-layout the browser overlay so chip and menu/FAB do not overlap:
   chip on its own row or shortened with full text visible, or move the menu button. Keep 48dp
   touch targets.

## P1 — concrete UX defects

6. **Options sheet** (`feature/download/DownloadOptionsSheet.kt`):
   - Title "Download video" contradicts the MP3 format option → use "Download media" or a
     dynamic title that changes with format.
   - Source card truncates mid-path (`cdn...mediael...`) hiding the filename → show the
     basename (e.g. `big_buck_bunny.mp4`) prominently with the host on a second line.
   - Redundant metadata "MP4 · Video · MP4" → replace with meaningful `format · quality · size`.
   - CTA label generic "Download" → make it specific, e.g. "Download 1080p MP4 · 5.3 MB"
     when the size is known.
   - Add a visible close action (X or Cancel) in addition to the drag handle.
   - Selected chips rely on colour alone → add a checkmark or radio dot to selected chips.
   - White text on 1080p/selected orange chip ≈3:1 → use deep-orange text on a light selected
     chip OR a darker orange fill; must reach AA for small text.
7. **Library** (`feature/library/LibraryScreen.kt`):
   - Long title "Big Buck Bunny 60fps 4K - Offi..." truncated to one line → allow two lines
     (or a detail view) so the full name is reachable.
   - A 0 B HLS file is shown as playable → render invalid/empty files with an "Empty file"
     or "Unavailable" state and disable the play action.
   - Circular settings pill and the tab pill are vertically misaligned → align centres/heights.
   - Thumbnail placeholder colours are random (blue/peach/gray/lavender) → one neutral
     placeholder or a clear semantic mapping.
8. **Background Setup** (`feature/settings/BackgroundSetupScreen.kt`):
   - Title appears twice (toolbar + page heading) → show once.
   - Step markers inconsistent (checkmark, 2, 3) → number all steps or use consistent status
     icons with a legend (e.g. done = check + "Granted").
   - "Optional" vs "Recommended setup" vs the big battery CTA contradict each other → pick
     one priority signal and make copy consistent.
   - No Continue/Done/Skip action → add one with sane behaviour (pop back / mark setup seen).
   - Vague copy ("when supported", "requires your approval", "OS time limits") → specific
     instructions such as "Turn off battery optimization for NOVA"; fix the awkward
     "Long / downloads" line break.
   - Storage row has no visible affordance despite being numbered → add chevron/Change or
     mark it complete.

## P2 — polish (do if iterations allow)

9. Settings screen: switches and chevrons end on different right rails → align to one rail;
   secondary text/section labels/version pill/chevrons too light for AA → darken; last card is
   too close to the gesture bar → add bottom inset; "Wi-Fi only / Use mobile data when disabled"
   reads contradictory → clearer copy; faint card borders → slightly darken; selected theme tile
   border changes its apparent width → transparent border for unselected tiles.
10. Home: duration badge inconsistent (card 1 plain text, card 2 white pill) → one component
    with identical inset/style for all cards; equalize card info heights; settings circle sits
    crowded against nav pill → give clear gap and align centres; nav labels a touch bigger/brighter.
11. Background-setup / notification screens: remove repeated explanatory cards where they
    offer no choice; place explanation beside the action it affects.

## Hard rules
- UI layer only: `feature/**`, `core/designsystem/**`, `app/src/main/res/**`. Adding a ViewModel
  method for the browser error-clearing fix is allowed. `engine/**`, Room, navigation signatures,
  gradle files: DO NOT TOUCH. Keep existing public composable signatures unchanged.
- No new dependencies. No new strings with non-ASCII unless UTF-8 correct; no `Â` anywhere.
- Keep 48dp touch targets and confirm dialogs. Keep the existing brand discipline (one orange
  accent, near-white canvas).
- Start editing within your first 5 tool calls; no more than 10 read_file calls before the
  first write. Apply fixes in the order P0 → P1 → P2. Do not re-derive this spec.
- Final gate: `:app:assembleDebug` and `:app:testDebugUnitTest` both green, then commit.
