# Task 09 🎨: Navigation Shell & "New interface" Switch

## Prerequisites
Task `08` done. Approved mockup `docs/design/09-navigation.png`. Read `docs/ui-refactor-guide.md`.

## Tasks
1. **Switch:** add `useNewUi` to settings (DataStore, default `false`) and a "New interface" toggle in the current Settings screen. Switching restarts into the chosen UI cleanly.
2. **Shell:** when on, the app opens `MonoShell` (package `tv.own.owntv.features.shell.mono`) instead of `OwnTVShell`:
   - Top bar: `TabBar` as built in Task 08c and described in the UI guide: logo, **For you · Live · Movies · Series · Sports · Library**, search, profile, weather, clock. There is no settings icon.
   - Content below the tabs hosts the **existing** screens with their existing ViewModels. They are restyled later, one per task.
   - Where everything goes is the map below. Nothing the current app reaches may become unreachable.
   - Clock and weather come from the existing `LocalClockWeather` and the current settings.
   - Hidden sections: the current app can hide menu sections (chosen by the user, or by what the playlist has: `MainSection.staticVisible` / `dynamicVisible`). A hidden section has no tab; a tab with none of its sections visible is not shown.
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
| Library | Favourites, downloads, files |
| Search icon | Search |
| Profile icon | Profiles, playlist switch, Settings and the rest of More |

### Sections (`MainSection`)
| Today | New place |
|---|---|
| `SEARCH` | Search icon |
| `HOME` | For you |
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
| History | Question 1 |
| Backup & restore | Profile icon |
| Local sync | Profile icon |
| Playback error log | Profile icon |
| About, update check | Profile icon → About |
| Developer (component gallery) | Profile icon (debug builds only) |
| Customize (categories and items) | Profile icon → Settings → Customize |
| Sports: calendar, leagues, match, team, filters | Sports |
| Multiview (long-press a channel → Add to multiview) | Unchanged, from Live; see question 3 |
| Category rails, context menus, details screens, players | Unchanged, inside their section |
| Exit dialog, update dialog, offline banner, sync status, PIN locks, profile picker, database recovery | Unchanged overlays |

### To be removed (before Task 09, in their own task)
No new place is planned for these.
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
| Continue pill (resume / last channel) | For you → Continue watching, and the shortcut; see question 4 |
| Audio now-playing bar | Now-playing pill, below |
| Playlist pill | Profile icon → playlist switch |
| Clock | Top bar, far end |
| Weather | Top bar, beside the clock |
| Date | Question 5 |

### Now-playing pill (`AudioNowPlayingBar`)
Shown only while audio is playing.
- **Featured mode:** in the top bar between the tabs and search. It takes focus (Right from Library), OK opens its controls, Down returns to the hero. It is never selected like a tab. If space is short the weather goes first.
- **Browse mode:** the bar fades but the pill stays visible at the top, far end, over the panel. It is not in the D-pad path; `FOCUS_NOW_PLAYING`, or Back to the tabs, reaches it.

### Questions for the owner
1. Where does History go: Library, or the profile icon?
2. Sports makes six tabs. Does mobile's bottom bar get a Sports item too, or does Sports sit elsewhere there?
3. Multiview has no entry of its own today besides the channel menu. Should Live also offer one?
4. Is the Continue pill still wanted outside For you, for example on Live ("Last channel")?
5. The bar shows the time only. Drop the date, or keep it somewhere?
6. Clock colours are a setting today; the new bar draws clock and weather muted. Keep the setting?
7. If Home or Live is hidden today, should For you and Live disappear too? And if every section of Library is hidden, does Library stay for Favourites?
8. Where do reminders and the "Sports" on/off switch surface: unchanged in Settings?

3. **Navigation rules** from the guide: Up from the top row of a tab focuses the tab bar (on For you, the hero's Play button first); search and profile are reached by moving along the bar; Back closes overlays, then goes from a row to the selected tab, then to the previous tab, then to For you; Back on For you asks before exiting.
4. **Profiles:** the profile icon opens a page with the profile picker (restyled with the new components), the playlist switch, Settings and the rest of More.
5. Remember the last tab per profile.

## Verification
- With the switch off, the current dock shell works exactly as before. With it on, every feature the dock offered is still reachable.
- With it on: every tab reachable with the remote, focus restored when coming back to a tab, Back behaves as specified.
- Screenshots in `docs/design/after/09-*.png`.
- When the last step of this task is done, tell the owner Task `09` is ready to be marked `✅ منجز` in `ROADMAP.md`.
