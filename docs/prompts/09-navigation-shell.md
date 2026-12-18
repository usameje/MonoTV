# Task 09 🎨: Navigation Shell & "New interface" Switch

## Prerequisites
Task `08` done. Approved mockup `docs/design/09-navigation.png`. Read `docs/ui-refactor-guide.md`.

## Split
The task is done in two parts. The **Tasks**, **Navigation map** and **Verification** below describe the whole of it.

### 09a — top tabs in debug builds (built on `feature/09a-mono-shell`)
- `MonoShell` with `TabBar` over the existing screens, mounted under `ShellOverlayHost`. No screen is restyled.
- The screens' wiring is shared by both shells (`features/shell/ShellContent.kt`); the navigation rules are pure functions with tests (`features/shell/mono/MonoNavRules.kt`).
- Switch: More › Developer › "New navigation (preview)", debug builds only, off by default, stored in `tv/`. A release always shows the dock.
- Library holds Downloads and Files. Favourites and History stay in More.
- Profile icon opens the existing More screen, with the playlist switch above it.
- Back from a tab's bar goes straight to For you; there is no "previous tab" step.
- No mockup: the `TabBar` of Task 08c is the approved design.
- Focus rule for the bar: its items accept focus only while the bar has it, while the user is on it by intent (Back, the chrome hook, app start, a tab chosen there) or while Up moves focus (`barMayTakeFocus`). When a page is swapped or still loading, focus waits unseen in the content, so Android cannot drop it on the bar.
- The bar's far end is one block of two lines, the time over the weather, as in `docs/ui-refactor-guide.md`.

### 09b — the rest
**Done** (`feature/09b-library-profile`), tested on the TV. What is listed below as later or not built stays open.

- Favourites and History in Library (Library then stays when Downloads and Files are hidden). Library's pills are Favourites, History, Downloads, Files; the last one used is kept while the app runs.
- The profile page: profile picker, playlist switch, Settings and the rest of More.
- Hidden-section rules in full.
- The date in the EPG guide.
- No room kept under the bar for the old clock and pills.
- The clock colour setting is removed with the old shell, in the cutover task (16).
- The "New interface" setting for release builds is done (10b): `useNewUi` in `SettingsRepository` and Settings › Appearance.
- "Remember the last tab" is dropped: the startup setting already decides where the app opens.
- The now-playing pill inside the top bar, as described below: **not built in 09b, still open, no task assigned yet.**

## Tasks
1. **Switch (done in 10b):** add `useNewUi` to settings (DataStore, default `false`) and a "New interface" toggle in the current Settings screen. Switching restarts into the chosen UI cleanly. (After the new Home screen; see the split.)
2. **Shell:** when on, the app opens `MonoShell` (package `tv.own.owntv.features.shell.mono`) instead of `OwnTVShell`:
   - Top bar: `TabBar` as built in Task 08c and described in the UI guide: logo, **For you · Live · Movies · Series · Sports · Library**, search, profile, weather, clock. There is no settings icon.
   - Content below the tabs hosts the **existing** screens with their existing ViewModels. They are restyled later, one per task.
   - Where everything goes is the map below. Nothing the current app reaches may become unreachable.
   - Clock and weather come from the existing `LocalClockWeather` and the current settings.
   - Hidden sections: the current app can hide menu sections (chosen by the user, or by what the playlist has: `MainSection.staticVisible` / `dynamicVisible`). **For you is always visible**: if Home is hidden today, ignore that. Every other tab disappears only when all of its content is hidden: Live = `LIVE_TV` + `EPG`; Sports = `SPORTS`; Movies = `MOVIES`; Series = `SERIES`; Library = `DOWNLOADS` + `FILES` + Favourites + History. Favourites has no hide switch, so Library stays.
   - The bar shows the time only. Show the date in the EPG guide.
   - The clock colour setting goes with the old shell, in the cutover task (16).
   - No "Continue / Last channel" pill: Continue watching is a row in For you.
   - Reuse `ShellViewModel` and the shell's pending-request / playback handling; do not copy them.

## Navigation map

### Tabs and icons
| Place | Holds |
|---|---|
| For you | Home, Now trending, Continue watching |
| Live | Live channels and the EPG guide |
| Movies | Movies |
| Series | Series |
| Sports | Today's `SportsScreen` with team and league selection and all its sub-screens |
| Library | Favourites, History, downloads, files |
| Search icon | Search |
| Profile icon | Profiles, playlist switch, Settings and the rest of More |

### Sections (`MainSection`)
| Today | New place |
|---|---|
| `SEARCH` | Search icon |
| `HOME` | For you (cannot be hidden) |
| `LIVE_TV` | Live |
| `EPG` | Live, the guide |
| `SPORTS` | Sports |
| `MOVIES` | Movies |
| `SERIES` | Series |
| `DOWNLOADS` (Recordings, Movies, Series) | Library → downloads (recordings stay a tab of it) |
| `FILES` | Library → files |
| `SETTINGS` | Profile icon → Settings |
| `MORE` | Profile icon |

### More screen and sub-screens
| Today | New place |
|---|---|
| Profile row: switch profile, pick avatar | Profile icon |
| Settings and all its pages (language, sources, EPG sources, backup, local sync, customize, home rows, network, DNS, metadata, TheIntroDB, OpenSubtitles, weather, channel navigation, panel width, guide width, glass effect, content menus, fonts, browsing lists, subtitle style, sports, video player, recording) | Profile icon → Settings |
| Favourites | Library → favourites |
| History | Library |
| Backup & restore | Profile icon |
| Local sync | Profile icon |
| Playback error log | Profile icon |
| About, update check | Profile icon → About |
| Developer (component gallery) | Profile icon (debug builds only) |
| Customize (categories and items) | Profile icon → Settings → Customize |
| Sports: calendar, leagues, match, team, filters | Sports |
| Multiview (long-press a channel → Add to multiview) | Unchanged: the channel menu, with no entry of its own in Live. It has no remote shortcut today |
| Category rails, context menus, details screens, players | Unchanged, inside their section |
| Exit dialog, update dialog, offline banner, sync status, PIN locks, profile picker, database recovery | Unchanged overlays |

### To be removed (after Task 09, in their own task)
Stalker and Jellyfin still exist during Task 09. They stay reachable through the old screens and get no new design. No new place is planned for these.
| Item | State |
|---|---|
| Stalker: "Add source" option and fields, its entries in Manage sources | to be removed |
| Jellyfin: "Add source" option and fields, Files → Jellyfin tab, Jellyfin music screen | to be removed |

### Remote shortcuts (`RemoteShortcutAction`)
| Action | New target |
|---|---|
| `OPEN_HOME` | For you |
| `OPEN_LIVE_TV` / `OPEN_GUIDE` | Live / Live, the guide |
| `OPEN_MOVIES` / `OPEN_SERIES` | Movies / Series |
| `OPEN_DOWNLOADS` | Library → downloads |
| `OPEN_SEARCH` | Search |
| `OPEN_SETTINGS` | Settings |
| `OPEN_PROFILE_SWITCHER` / `OPEN_PLAYLIST_SWITCHER` | The same switchers, opened over the current tab |
| `CONTINUE_LAST_WATCHED` | Unchanged |
| `FOCUS_NOW_PLAYING` / `EXPAND_NOW_PLAYING` | The now-playing pill / the full player |
| `ENTER_MINI_PLAYER`, `ENTER_AUDIO_MODE`, `PLAY_PAUSE`, `RETURN_TO_LIVE`, `PREVIOUS_CHANNEL` | Unchanged |
| `OPEN_SUBTITLE_CONTROLS`, `OPEN_AUDIO_CONTROLS`, `OPEN_ASPECT_CONTROLS`, `TOGGLE_PLAYBACK_INFO` | Unchanged (player) |
| `PAGE_TOWARD_FIRST/LAST`, `JUMP_TO_FIRST/LAST` | Unchanged (lists and guide) |
| `TOGGLE_FAVORITE`, `RECORD_OR_DOWNLOAD` | Unchanged (focused or playing item) |

### Status cluster (`StageStatusCluster`)
| Item | New place |
|---|---|
| Continue pill (resume / last channel) | Removed. For you → Continue watching; `CONTINUE_LAST_WATCHED` and `PREVIOUS_CHANNEL` stay |
| Audio now-playing bar | Now-playing pill, below |
| Playlist pill | Profile icon → playlist switch |
| Clock | Top bar, far end |
| Weather | Top bar, beside the clock |
| Date | EPG guide |
| Clock colour setting | Removed with the old shell (task 16) |

### Now-playing pill (`AudioNowPlayingBar`)
**Not built in 09b. Still open, no task assigned yet.**

Shown only while audio is playing.
- **Featured mode:** in the top bar between the tabs and search. It takes focus (Right from Library), OK opens its controls, Down returns to the hero. It is never selected like a tab. If space is short the weather goes first.
- **Browse mode:** the bar fades but the pill stays visible at the top, far end, over the panel. It is not in the D-pad path; `FOCUS_NOW_PLAYING`, or Back to the tabs, reaches it.

### Left for later
Phone navigation, including where Sports goes, is decided in Task 18. Nothing changes on mobile in this task.

3. **Navigation rules** from the guide: Up from the top row of a tab focuses the tab bar (on For you, the hero's Play button first); search and profile are reached by moving along the bar; Back closes overlays, then goes from a row to the selected tab, then to the previous tab, then to For you; Back on For you asks before exiting.
4. **Profiles:** the profile icon opens a page with the profile picker (restyled with the new components), the playlist switch, Settings and the rest of More.

## Verification
- With the switch off, the current dock shell works exactly as before. With it on, every feature the dock offered is still reachable.
- With it on: every tab reachable with the remote, focus restored when coming back to a tab, Back behaves as specified.
- Screenshots in `docs/design/after/09-*.png`.
- When the last step of this task is done, tell the owner Task `09` is ready to be marked `✅ منجز` in `ROADMAP.md`.
