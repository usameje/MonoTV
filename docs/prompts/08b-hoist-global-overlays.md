# Task 08b: Hoist Global Overlays Above the Shell Boundary

## Goal
Move the global overlays, playback surface, and playback/overlay coordination out of `OwnTVShell.kt` and above the shell boundary so both the existing dock shell (`OwnTVShell`) and the new Task `09` top-tab shell (`MonoShell`) can run under the same overlay host.

- **Pure refactor:** zero visual or behavioral change.
- **Out of scope:** `koinInject()` cleanup (tracked in [07-remaining-extractions.md](../reports/07-remaining-extractions.md)), restyling, `MonoTheme`, `mobile/`, `core/`.

---

## Part 1 — Report (Current Code)

All line numbers below refer to the current files in `tv/app/src/main/java/tv/own/owntv/` (`OwnTVShell.kt` = `features/shell/OwnTVShell.kt`).

### 1. Inventory of Overlays in `OwnTVShell`

Overlays split into two runtime categories:
- **Separate `Dialog` window** (`OwnTVPopup` / `StagePopup` / `StageConfirm` / `StageNotice` / `Dialog`): renders above the Activity window in its own Android window and intercepts Back/focus before in-tree composables.
- **In-tree overlay** (composed inside `OwnTVShell`'s root `Box` or browse `Column`): shares the Activity window and participates in Compose z-order and `OnBackPressedDispatcher` LIFO ordering.

| Overlay | Location (`file:line`) | Window type | State read | State owner | What opens it | What closes it |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| `DownloadDestinationDialogs` | `OwnTVShell.kt:151`, `DownloadDestinationDialogs.kt:50` | `Dialog` (`StagePopup`) | Current destination prompt/step | `DownloadDestination` singleton | Download action when destination selection is needed | `destination::back` / selection / Back |
| `DownloadWatchPrompt` | `OwnTVShell.kt:656`, `DownloadWatchPrompt.kt:32` | `Dialog` (`StagePopup`) | Guarded 1-stream download pause state; `playerMode` | `DownloadWatchGuard` singleton + `ShellViewModel.playerMode` | Starting playback on a 1-stream playlist with active download | User action / `onClosePlayer` → `exitPlayer()` |
| `AudioNowPlayingBar` | `OwnTVShell.kt:1224-1254`, mounted in `StageStatusCluster` (`1621`), `AudioNowPlayingBar.kt:120` | In-tree (browse top-right cluster) | `playerMode == AUDIO`, `liveOnExo`, `player.isLiveContent`, `zapSource`, `liveCanZap`, `audioEngine.nav`, `favActive`, `audioEntryFocus` | `ShellViewModel`, `LiveViewModel`, `OwnTVPlayer`, `OwnTVShell` | `toAudioMode()` (`OwnTVShell.kt:730-737`) or Back from `AUDIO_HUD` when `audioBackKeepsPlaying` (`1054`) | `onExpand` → `expandPlayer()`, `onClose` → `exitPlayer()`, or `stopForSleep()` (`690-698`) |
| `SolidAmbientBackdrop` | `OwnTVShell.kt:1671-1675` | In-tree (browse `Column` sibling) | `ambientGlowEnabled`, `ambientGlowPulse`, `shellAnimationLevel` | `SettingsRepository` (`OwnTVShell.kt:207-209`) | Browse UI visible + `ambientGlowEnabled` (non-glass Stage aura) | `playerMode == FULLSCREEN` or `AUDIO_HUD` (browse branch hidden); stays in `OwnTVShell` (Stage-only, not hoisted to `MonoShell`) |
| `SyncStatusPill` | `OwnTVShell.kt:1680-1682`, `SyncStatusPill.kt:58` | In-tree (`Alignment.BottomCenter`) | `playerMode != FULLSCREEN`; core activity trackers (`Sync`, `Epg`, `Trending`, `Download`, `Recording`, `Sports`) | `ShellViewModel.playerMode` + core tracker singletons | Any active sync/EPG/trending/download/recording/sports rebuild | Work completes (plus completion toast delay) or `playerMode == FULLSCREEN` |
| `MultiviewScreen` + `CategoryBrowserOverlay` / `ChannelListOverlay` | `OwnTVShell.kt:1690-1760`, `MultiviewScreen.kt:81`, `CategoryBrowserOverlay.kt:51`, `ChannelListOverlay.kt:75` | In-tree (`fillMaxSize()`) | `multiview`, `multiviewPickFor`, `showCategoryBrowser`, `browserRailItems`, `browserRailCounts`, `zapChannels`, `zapOverlayTitle`, `directTuneEnabled`, `overlayProgrammes`, `overlayFavoriteIds`, `overlayPlaylistMarks` | `OwnTVShell` (`multiview`, `multiviewPickFor` at `357-358`), `LiveViewModel`, `LiveEnginePool`, `OpenStreamRegistry` | `PlayerHud.onMultiview` (`1906-1907`) or `multiviewSelection` `LaunchedEffect` (`709-719`) | Tile `onFullscreen` (`1698-1704`), `MultiviewScreen.onExit` → `exitPlayer()` (`1712-1717`), `stopForSleep()` (`691-695`), `DisposableEffect` (`377-379`); pickers close via `onSelect`/`onDismiss`/Back |
| `AudioPlayerHud` | `OwnTVShell.kt:1762-1764`, `AudioPlayerHud.kt:89` | In-tree (`fillMaxSize()`) + internal `Dialog`s (`SpeedDialog`, `SleepTimerDialog`, `TrackDialog` at `AudioPlayerHud.kt:377-383`) | `playerMode == AUDIO_HUD`, `player` flows, `SleepTimer`, `SettingsRepository` | `ShellViewModel.playerMode`, `OwnTVPlayer`, `SleepTimer`, `SettingsRepository` | `FilesScreen` audio callbacks (`1533-1568`), `localMedia` `LaunchedEffect` (`740-748`), or `expandPlayer()` (`623-624`) | `onMinimize` → `toAudioMode()`, `onClose` → `exitPlayer()`, or shell `BackHandler` (`1054`) |
| **Video Player Container** (`ExoPreviewSurface` / `MpvVideoSurface`) | `OwnTVShell.kt:1765-2225` | In-tree (`fillMaxSize()` when `isFull \|\| inPip`, else corner-docked `Box`) | `multiview == null && (playerMode == FULLSCREEN \|\| playerMode == MINI)`, `liveOnExo`, `inPip`, `pipSource`, `miniPos`, `miniSizePct`, AFR settings | `ShellViewModel.playerMode`, `LiveViewModel`, `OwnTVPlayer`, `SettingsRepository`, `PictureInPicture` | `openFullscreen()`, `expandPlayer()`, `dockPlayer()`, deep links (`987-1007`), startup modes (`491-569`), `watchReminder` (`2114-2119`) | `exitPlayer()`, `toAudioMode()`, `openMultiview()`, `SealedPlaybackEffect`, `DownloadWatchPrompt.onClosePlayer`, `movieVm.openFailed`, `stopForSleep()` |
| `AudioOnlyBadge` | `OwnTVShell.kt:1797-1804` | In-tree (inside player `Box`) | `audioOnlyMedia`, `inPip`, `isFull` | Active engine (`liveVm.previewEngine` or `player`) + `PictureInPicture` | Engine reports audio-only media while not in PiP | Video track present, PiP entered, or player closed |
| `SubtitleOverlay` | `OwnTVShell.kt:1808-1817` | In-tree (inside player `Box`) | `!liveOnExo && !inPip`, `miniSizePct`, `isFull` | `LiveViewModel.liveOnExo`, `PictureInPicture`, `OwnTVPlayer` | Playing mpv media outside PiP | `liveOnExo`, PiP entered, or player closed |
| `AutoFrameRatePrompt` | `OwnTVShell.kt:1821-1843`, `AutoFrameRatePrompt.kt:38` | `Dialog` (`StageConfirm`) | `isFull && !inPip && !autoFrameRate && !afrPrompted`, `activeFps` | `SettingsRepository`, active engine (`videoFps`) | Stream FPS settles with a better refresh rate available | `onEnable`, `onDismiss`, or `fps` / mode change |
| `PlayerHud` + internal `PlayerHudDialogs` | `OwnTVShell.kt:1893-2034`, `PlayerHud.kt:126` | In-tree (`fillMaxSize()`) + internal `Dialog`s | `isFull && !inPip`, `inert` (`1900`), active engine, `liveVm`, `zapSource`, `timeshiftOffsetState`, `watchingWallState`, `subtitleContext`, `sportsPlayback`, `favActive` | `LiveViewModel`, `MovieViewModel`, `SeriesViewModel`, `SubtitleController`, `SportsPlayback`, `OwnTVPlayer` | `isFull && !inPip` | `onBack` → `exitPlayer()`, `onPip` → `dockPlayer()`, `onAudioMode` → `toAudioMode()`, `onMultiview` → `openMultiview()`, or `inPip` |
| `GoalToast` | `OwnTVShell.kt:1874-1876,2035-2037`, `SportsPlayerParts.kt:148` | In-tree (`TopEnd` inside `if (isFull && !inPip)`) | `goalToast`, `isTunedLive` | `OwnTVShell` (`goalToast` at `1874`), `SportsPlayback.goals()` | Goal event on `sportsPlayback.goals()` while `isTunedLive` | Auto-clears after `GOAL_TOAST_MS` (`8_000L`) or `switchToMatch` |
| `ProgrammeDayPage` | `OwnTVShell.kt:1871-1873,2038-2049`, `ProgrammeDayPage.kt:148` | `Dialog` (`OwnTVPopup`) | `archiveFor`, `archiveFocusMs`, `epgVm`, `directTuneEnabled`, `timeshifted`, `catchupActive` | `OwnTVShell` (`archiveFor`/`archiveFocusMs`), `EpgViewModel`, `LiveViewModel` | `PlayerHud.onOpenArchive` (`1932-1939`) | `onDismiss` (`archiveFor = null`) / Back |
| `OtherChannelsPanel` | `OwnTVShell.kt:1866,2050-2059`, `SportsPlayerParts.kt:89` | `Dialog` (`OwnTVPopup`) | `showOtherChannels`, `matchSession`, `previewChannel?.id` | `OwnTVShell` (`showOtherChannels`), `SportsPlayback` | `PlayerHud.onOtherChannels` (`2025`) | `onSwitch`, `onDismiss`, `matchSession == null` (`2052`) / Back |
| `SubtitleSearchScreen` | `OwnTVShell.kt:255,2062-2067`, `SubtitleSearchScreen.kt:40` | `Dialog` (`StagePopup`) | `showSubtitleSearch`, `SubtitleSearchViewModel` | `OwnTVShell` (`showSubtitleSearch`) + `SubtitleSearchViewModel` | `PlayerHud.onSearchSubtitles` (`1971-1973`) | `vm.applied`, `onDismiss` (`showSubtitleSearch = false`) / Back |
| `StorageBrowser` (local subtitle file) | `OwnTVShell.kt:257,2071-2087`, `StorageBrowser.kt:54` | `Dialog` (`StagePopup`) | `showLocalSubPicker` | `OwnTVShell` (`showLocalSubPicker`) | `PlayerHud.onSelectLocalSubtitle` (`1975-1977`) | `onPick` (applies file via `subtitleController`), `onDismiss` / Back |
| `FolderSubtitleScreen` | `OwnTVShell.kt:260,2088-2094`, `FolderSubtitleScreen.kt:42` | `Dialog` (`StagePopup`) | `showFolderSubs`, `subtitleFolder` | `OwnTVShell` (`showFolderSubs`), `SettingsRepository.subtitleFolder` | `PlayerHud.onFindSubtitleInFolder` when `subtitleFolder != null` (`1980`) or `showSubFolderPicker.onPick` (`2103`) | `onChangeFolder` (switches to `showSubFolderPicker`), `onDismiss` / Back |
| `StorageBrowser` (subtitle folder) | `OwnTVShell.kt:261,2095-2108`, `StorageBrowser.kt:54` | `Dialog` (`StagePopup`) | `showSubFolderPicker` | `OwnTVShell` (`showSubFolderPicker`) | `PlayerHud.onFindSubtitleInFolder` when `subtitleFolder == null` (`1980`) or `FolderSubtitleScreen.onChangeFolder` (`2090`) | `onPick` (persists folder and opens `showFolderSubs`), `onDismiss` / Back |
| `ReminderPrompt` | `OwnTVShell.kt:2111-2138`, `GuideStage.kt:840` | `Dialog` (`OwnTVPopup`) | `dueReminder`, `reminderMode`, `activeProfileId` | `ReminderManager`, `SettingsRepository.reminderMode` | Due reminder arrives while composed (**note current quirk:** composed inside `if (isFull && !inPip)` despite comment at `2110` saying "over whatever is on screen") | `onWatch` (`reminderManager.dismiss` + `openFullscreen`), `onDismiss`, or `SWITCH`/`NOTIFY` mode |
| `TimeshiftResumeDialog` | `OwnTVShell.kt:2140-2146`, `TimeshiftResumeDialog.kt:13` | `Dialog` (`StageConfirm`) | `isFull && timeshiftResumeAt != null` | `LiveViewModel.timeshiftResumeAt` | Returning to a live channel with a kept timeshift copy | `liveVm::resumeTimeshift`, `liveVm::dismissTimeshiftResume` / Back |
| `ChannelBrowserOverlay` (in-player Left×2) | `OwnTVShell.kt:2148-2171`, `ChannelBrowserOverlay.kt:63` | In-tree (`fillMaxSize()`) | `showChannelList && isLiveChannel && showCategoryBrowser`, `browserRailItems`, `browserRailCounts`, `peekKey`, `peekChannels`, `peekTitle`, `previewChannel?.id`, `overlayNowPlaying`, `overlayProgrammes`, `overlayFavoriteIds`, `overlayPlaylistMarks`, `directTuneEnabled` | `OwnTVShell` (`showChannelList` at `345`) + `LiveViewModel` (`showCategoryBrowser`, `peek*`, `nowPlaying`, etc.) | `ChannelListOverlay.onOpenCategories` → `liveVm.openChannelBrowser()` (`2187`) | `onWatch` (`watchFromPeek` + `showChannelList = false`), `onDismiss` (`hideCategoryBrowser()` + `showChannelList = false`), `exitPlayer()` (`640-642`) |
| `ChannelListOverlay` (in-player Left×1) | `OwnTVShell.kt:2172-2190`, `ChannelListOverlay.kt:75` | In-tree (`fillMaxSize()`) | `showChannelList && isLiveChannel && !showCategoryBrowser && zapChannels.isNotEmpty()`, `previewChannel?.id`, `zapOverlayTitle`, `overlayNowPlaying`, `overlayProgrammes`, etc. | `OwnTVShell` (`showChannelList`) + `LiveViewModel` (`zapChannels`, etc.) | `PlayerHud.onOpenChannelList` (`1903`, Left while HUD hidden) | `onSelect` (`ensurePlaying` + `showChannelList = false`), `onDismiss` (`showChannelList = false`), `exitPlayer()` (`640`) |
| `ChannelListOverlay` (in-player Right history) | `OwnTVShell.kt:2193-2210`, `ChannelListOverlay.kt:75` | In-tree (`fillMaxSize()`) | `showHistoryList && isLiveChannel && historyChannels.isNotEmpty()`, `historyEntries`/`historyChannels`/`historyWatchedAt`, `historyNowPlaying`, `previewChannel?.id`, `directTuneEnabled` | `OwnTVShell` (`showHistoryList` at `347`, `historyEntries` `produceState` at `472-475`) + `LiveViewModel` | `PlayerHud.onOpenHistoryList` (`1919`, Right while HUD hidden) | `onSelect` (`ensurePlaying` + `showHistoryList = false`), `onDismiss` (`showHistoryList = false`), `exitPlayer()` (`641`) |
| `MiniPlayer` | `OwnTVShell.kt:2211-2223`, `MiniPlayer.kt:58` | In-tree (inside corner-docked `Box`) | `multiview == null && playerMode == MINI && !inPip`, `liveOnExo`, `miniSizePct`, `miniPos`, `miniEntryFocus` | `ShellViewModel.playerMode`, `SettingsRepository`, `OwnTVShell` (`miniHasFocus` at `251`) | `dockPlayer()` (`721-727`) or `openShortcutSection` / profile/playlist shortcut while `FULLSCREEN` (`846,935,939,945`) | `onExpand` → `expandPlayer()`, `onClose` → `exitPlayer()`, `onAudioMode` → `toAudioMode()`, `inPip`, `openMultiview()`, `stopForSleep()` |
| `MenuChangeGateHost` | `OwnTVShell.kt:2228`, `MenuChangeGate.kt:42` | `Dialog` (`PinPrompt`) | `gate.pending` | `MenuChangeGate` singleton | Long-press guarded settings/menu action | `gate::unlocked`, `gate::dismiss` |
| `TheIntroDbCheckHost` | `OwnTVShell.kt:2230`, `TheIntroDbCheckPopup.kt:42` | `Dialog` (`StagePopup`) | `TheIntroDbCheckRequests.pending` | `TheIntroDbCheckRequests` singleton | Long-press "Check TheIntroDB" on film/series/episode | `TheIntroDbCheckRequests.pending.value = null` / Back |
| `ExitDialog` | `OwnTVShell.kt:2231-2233`, `ExitDialog.kt:14` | `Dialog` (`StageConfirm`) | `showExit` | `OwnTVShell` (`168`) | Root `BackHandler` when `focusedLayer == SIDEBAR` (`1068`) | `onConfirm` (`onExitApp`) or `onDismiss` (`showExit = false`) / Back |
| `AvatarPickerDialog` | `OwnTVShell.kt:2234-2243`, `AvatarPickerDialog.kt:31` | `Dialog` (`StagePopup`) | `showAvatarPicker`, `avatarId`, `avatarPath` | `OwnTVShell` (`169`) + `ShellViewModel` | `StageRail.onPickAvatar` (`1646`) or `MoreScreen.onPickAvatar` (`1322`) | `onSelect`, `onPickCustom` (switches to `showAvatarChooser`), `onClearCustom`, `onDismiss` / Back |
| `ProfilePictureChooser` | `OwnTVShell.kt:2244-2251`, `ProfilePictureChooser.kt:28` | `Dialog`s (`BackgroundImageChooserDialog` / `RemoteBackgroundDialog`) | `showAvatarChooser`, `avatarPath` | `OwnTVShell` (`170`) + `ShellViewModel` | `AvatarPickerDialog.onPickCustom` (`2239`) | `onPicked`, `onClear`, `onDismiss` / Back |
| `StagePlaylistMenu` (in `OwnTVPopup`) | `OwnTVShell.kt:2252-2264`, `PlaylistPickerDialog.kt:38` | `Dialog` (`OwnTVPopup`) | `showPlaylistPicker`, `playlists`, `activePlaylistId`, `playlistLabel`, `playlistPillBounds` | `OwnTVShell` (`171,250`) + `ShellViewModel` | `StageStatusCluster.onPlaylistClick` (`1624`) or `OPEN_PLAYLIST_SWITCHER` shortcut (`938-941`) | `onSelect`, `onDismiss` (`showPlaylistPicker = false`) / Back |
| `InAppToast(epgMatchToast)` | `OwnTVShell.kt:2270-2287`, `InAppToast.kt:59` | In-tree (`BottomCenter`) | `epgMatchToast`, `epgVm.matchFinished`, `guideOnScreen` | `OwnTVShell` (`finishedMatch` at `2276`) + `EpgViewModel` | `epgVm.matchFinished` emits while `!guideOnScreen` | `EPG_MATCH_TOAST_MS` (`6_000L`) timer in `InAppToast` |
| `InAppToast(localSubToast)` | `OwnTVShell.kt:262,267-276,2294-2308`, `InAppToast.kt:59` | In-tree (`BottomCenter`) | `localSubToast`, `metadataBudget.refusedAt`, `liveVm.catchupUnavailable`, `movieVm.openFailed`, `ReminderMode.NOTIFY`, shortcuts, subtitle errors, `STARTUP` unavailable channel | `OwnTVShell` (`localSubToast`, `budgetNoticeShown`) + `MetadataBudget`, `LiveViewModel`, `MovieViewModel` | Any of the above events/errors (`271-275,571,881,892-896,905,915,2081,2091,2126,2296,2305`) | Auto-dismiss timer in `InAppToast` |
| `IncompleteRestoreDialog` | `OwnTVShell.kt:2318-2329`, `IncompleteRestoreDialog.kt:16` | `Dialog` (`StageNotice`) | `incompleteRestore`, `restoreNoticeDismissed` | `OwnTVShell` (`2318-2319`) + `SettingsRepository.restoreMarkerAtLaunch()` | Non-null launch restore marker not yet dismissed | `onDismiss` (sets `restoreNoticeDismissed = true` and clears launch marker) / Back |
| `UpdateDialog` | `OwnTVShell.kt:2345-2353`, `UpdateDialog.kt:56` | `Dialog` (`StagePopup`) | `showChangelog`, `UpdateManager` state | `OwnTVShell` (`2333`) + `UpdateManager` singleton | `UpdateStatusToast.onViewChangelog` (`2358`) | `dismissChangelog` (clears `showChangelog`, `showStartupToast`, calls `updateManager.reset()`) / Back |
| `UpdateStatusToast` | `OwnTVShell.kt:2354-2361`, `UpdateStatusToast.kt:42` | In-tree (`Alignment.TopEnd`) | `showStartupToast`, `!showChangelog`, `selectedSection != SETTINGS`, `playerMode == NONE`, `shellVm.startupUpdateCheckDone`, `updateCheckOnStart`, `UpdateManager` state | `OwnTVShell` (`2332-2335`), `ShellViewModel.startupUpdateCheckDone`, `UpdateManager` | `updateCheckOnStart == true` after 5s delay once per launch (`2336-2344`) | `onDone` (`showStartupToast = false`, `updateManager.reset()`), `onViewChangelog`, or `BackHandler` (`UpdateStatusToast.kt:82`) |

---

### 2. Order of All `BackHandler`s and Key Handlers, and Which Wins in Each State

#### 2.1 Window & Key Event Dispatch Order
1. **Separate `Dialog` windows** (`OwnTVPopup` / `StagePopup` / `StageConfirm` / `StageNotice` / `Dialog`): when open, the Dialog window owns input and intercepts Back before the Activity's `OnBackPressedDispatcher` or `OwnTVShell`'s key modifiers.
2. **`MainActivity.kt:351` `BackHandler`**: `BackHandler(enabled = switchProfileRequested && !addingProfile)` — only active when `ProfileGate` is displayed (not while `OwnTVShell` is composed).
3. **`OwnTVShell` root `onPreviewKeyEvent` (`OwnTVShell.kt:1104-1132`)** (runs top-down before child key handlers):
   - On `KeyDown` of `DirectionLeft`/`DirectionRight`: stamps `railKeyAt = uptimeMillis()` (`1106`).
   - If `railHasFocus` on `KeyDown`: sets `railFocused = true` (`1108`).
   - On `Key.Back`: if `longPressBackArmed` (`playerMode == MINI && !showExit && !showAvatarPicker && !showPlaylistPicker`, line `1087`), `KeyDown` starts a 600ms delay job calling `toggleNowPlayingFocus()` (`1113-1121`) without consuming `KeyDown`; `KeyUp` cancels the job and returns `fired` (`true` only if long-press fired, preventing normal Back from running twice, `1123-1129`).
4. **Child `onPreviewKeyEvent` / `onKeyEvent` handlers** (closest focused descendant wins before bubbling to root `onKeyEvent`):
   - `PlayerHud` (`PlayerHud.kt:524-627`): consumes any key during 3s auto-next notice (`526-529`); consumes digit keys & OK during `onTuneToNumber` direct tune (`536-570`); consumes `ChannelUp`/`ChannelDown` when `canZap` (`575-580`); handles configured `remoteShortcuts` (`583-625`). Also `onKeyEvent` (`691`, `862`) wakes/navigates controls.
   - `AudioPlayerHud` (`AudioPlayerHud.kt:187-199`): wakes from ambient mode on any `KeyDown`, handles `MediaPlayPause`/`MediaNext`/`MediaPrevious`.
   - `AudioNowPlayingBar` (`AudioNowPlayingBar.kt:215`): when `active`, traps D-pad focus within bar slots.
   - `MultiviewScreen` (`MultiviewScreen.kt:169`), `ChannelListOverlay` (`208`), `ChannelBrowserOverlay`, `CategoryBrowserOverlay`: handle in-overlay navigation/paging shortcuts.
   - `StageRail` (`StageRail.kt:257`): moves focus out of rail to content on ▶ (or ◀ in RTL).
   - Content `Box` (`OwnTVShell.kt:1301-1308`): on `KeyDown` of back-direction (◀ in LTR, ▶ in RTL), tries `contentFocusManager.moveFocus(...)` and falls back to `focusRail()`.
5. **`OwnTVShell` root bubbling `onKeyEvent` (`OwnTVShell.kt:1133-1200`)** (runs only if no focused descendant consumed the key):
   - Non-paging `remoteShortcutBindings` (`1134-1174`): short/long-press handling (`RemoteShortcutAction.OPEN_*`, `OPEN_PLAYLIST_SWITCHER`, `ENTER_MINI_PLAYER`, etc.).
   - `Key.Back` fallback (`1185-1188`): on `KeyUp` (when `!isCanceled`), explicitly calls `backDispatcher?.onBackPressed()` and returns `backDispatcher != null`. **Crucial reason (`1175-1184`):** prevents Compose's default `FocusDirection.Exit` from silently consuming the first Back press before Activity `OnBackPressedDispatcher` receives it (the "Settings Back looked dead until second press" fix).
   - `PlayerMode.MINI` media & channel keys (`1189-1199`): `MediaPlayPause`, `MediaPlay`, `MediaPause`, `ChannelUp`, `ChannelDown` (via `dockedZap`).

#### 2.2 In-Tree `BackHandler` Registration Order (LIFO — Later-Composed Wins)
1. **Lowest priority — Shell root `BackHandler` (`OwnTVShell.kt:1051-1071`):**
   ```
   AUDIO_HUD -> audioBackKeepsPlaying ? toAudioMode() : exitPlayer()
   FULLSCREEN -> exitPlayer()
   showAvatarPicker -> showAvatarPicker = false
   showPlaylistPicker -> showPlaylistPicker = false
   showExit -> showExit = false
   selectedSection == SETTINGS -> restoreFocus = true; onSelectSection(MORE)
   searchReturn == selectedSection && focusedLayer != SIDEBAR -> returnToSearch()
   focusedLayer == SIDEBAR -> showExit = true
   else -> focusRail()
   ```
2. **Browse content `BackHandler`s** (composed inside `Column` `1204-1676` when `playerMode != FULLSCREEN && playerMode != AUDIO_HUD`):
   - Active section screens (`SettingsScreen`, `LiveScreen`, `EpgScreen`, `SeriesScreen`, `MoviesScreen`, `SearchScreen`, `SportsScreen`, `DownloadsScreen`, `FilesScreen`) — e.g., `SettingsScreen` sub-pages win over shell root `SETTINGS -> MORE` because they compose deeper (`1063-1065`).
   - `AudioNowPlayingBar` (`AudioNowPlayingBar.kt:204`): `if (active) BackHandler { pendingReturn = true; active = false }` (only active while focus is trapped inside the bar).
3. **`MultiviewScreen` stack (`OwnTVShell.kt:1690-1760`):**
   - `MultiviewScreen` (`MultiviewScreen.kt:93`): `BackHandler(enabled = menuFor == null) { onExit() }` (and tile menu popup when `menuFor != null`).
   - Tile pickers (composed after `MultiviewScreen` at `1722-1759`): `CategoryBrowserOverlay` (`CategoryBrowserOverlay.kt:84`: `onDismiss()`) or `ChannelListOverlay` (`ChannelListOverlay.kt:101`: `onDismiss()` → back to categories).
4. **Video player stack (`OwnTVShell.kt:1765-2225`):**
   - When `isFull && !inPip`:
     1. `PlayerHud` controls (`PlayerHud.kt:319`): `BackHandler(enabled = controlsVisible && !forceShow) { controlsVisible = false }`
     2. `PlayerHud` direct-tune digits (`PlayerHud.kt:467`): `BackHandler(enabled = digitsActive) { digitBuffer = ""; tuneOsd = null }`
     3. In-player `ChannelBrowserOverlay` (`2152` → `ChannelBrowserOverlay.kt:108`) or `ChannelListOverlay` left (`2175` → `ChannelListOverlay.kt:101`)
     4. In-player `ChannelListOverlay` history (`2194` → `ChannelListOverlay.kt:101`)
   - When `playerMode == MINI && !inPip`:
     - `MiniPlayer` (`MiniPlayer.kt:86`): `if (focused && onBack != null) BackHandler { onBack() }` (returns focus to `shellContentFocus`).
5. **Highest in-tree priority — `UpdateStatusToast` (`OwnTVShell.kt:2356` → `UpdateStatusToast.kt:82`):**
   - Composed last (`2354-2361`) when `showStartupToast && selectedSection != SETTINGS && playerMode == NONE`; `BackHandler { onDone() }` is registered only once `UpdateManager.State.Available` is active.

#### 2.3 State → Winner Matrix

| Current State | Winning Back / Key Handler | Result |
| :--- | :--- | :--- |
| Any `Dialog` window open (`ExitDialog`, `AvatarPickerDialog`, `StagePlaylistMenu`, `SubtitleSearchScreen`, `ProgrammeDayPage`, `TimeshiftResumeDialog`, `ReminderPrompt`, `AutoFrameRatePrompt`, `UpdateDialog`, `IncompleteRestoreDialog`, `MenuChangeGateHost`, `TheIntroDbCheckHost`, `Download*`, `OtherChannelsPanel`, `StorageBrowser`, `FolderSubtitleScreen`) | That `Dialog` window's `BackHandler` / `onDismissRequest` | Dismisses that dialog (or steps up inside `StorageBrowser` / exits edit mode in `SubtitleSearchScreen`) |
| `UpdateStatusToast` visible with `State.Available` (and no Dialog open) | `UpdateStatusToast.kt:82` `BackHandler` | Dismisses update card (`onDone()`); note: while in `Available` state this beats shell Back until dismissed |
| `playerMode == AUDIO_HUD` (no internal `HudDialog` open) | Shell root `BackHandler` (`OwnTVShell.kt:1054`) | Minimizes to `AUDIO` if `audioBackKeepsPlaying`, else `exitPlayer()` |
| `FULLSCREEN` + `ChannelListOverlay` / `ChannelBrowserOverlay` open | Overlay's `BackHandler` (`ChannelListOverlay.kt:101` / `ChannelBrowserOverlay.kt:108`) | Closes the overlay (`showChannelList = false` or `showHistoryList = false`) |
| `FULLSCREEN` + direct-tune digits pending | `PlayerHud.kt:467` `BackHandler(enabled = digitsActive)` | Clears `digitBuffer` and `tuneOsd` |
| `FULLSCREEN` + HUD controls visible (not `forceShow`) | `PlayerHud.kt:319` `BackHandler(enabled = controlsVisible && !forceShow)` | Hides HUD controls (`controlsVisible = false`) |
| `FULLSCREEN` + HUD hidden (or `forceShow`, no overlay/digits) | Shell root `BackHandler` (`OwnTVShell.kt:1055`) | Calls `exitPlayer()` |
| `Multiview` + `CategoryBrowserOverlay` / `ChannelListOverlay` picker open | Picker `BackHandler` (`CategoryBrowserOverlay.kt:84` / `ChannelListOverlay.kt:101`) | `ChannelListOverlay` returns to categories; `CategoryBrowserOverlay` closes picker |
| `Multiview` open (no picker, `menuFor == null`) | `MultiviewScreen.kt:93` `BackHandler` | Calls `onExit()` → releases grid and `exitPlayer()` |
| `MINI` + long-press Back (600ms) | `OwnTVShell.kt:1113-1129` `onPreviewKeyEvent` | Calls `toggleNowPlayingFocus()` (`miniEntryFocus` ↔ `shellContentFocus`) |
| `MINI` + short Back while `MiniPlayer` focused | `MiniPlayer.kt:86` `BackHandler` | Focuses `shellContentFocus` (`OwnTVShell.kt:2220`) |
| `MINI` + short Back while browse content focused | Screen `BackHandler` or Shell root `BackHandler` (`1065-1069`) | Navigates back within browse UI / focuses rail / opens `ExitDialog` |
| `AUDIO` + `AudioNowPlayingBar` active (focused inside bar) | `AudioNowPlayingBar.kt:204` `BackHandler` | Deactivates bar and returns focus to its pill (`pillFocus`) |
| `SETTINGS` root (`playerMode == NONE`) | Shell root `BackHandler` (`1065`) + root `Key.Back` dispatcher (`1185-1188`) | Sets `restoreFocus = true`, navigates to `MainSection.MORE` |
| `searchReturn == selectedSection && focusedLayer != SIDEBAR` | Shell root `BackHandler` (`1067`) | Calls `returnToSearch()` (`MainSection.SEARCH`, `searchTakesFocus = true`) |
| Browse content focused (`focusedLayer == CONTENT`) | Active screen's `BackHandler` if enabled, else Shell root `BackHandler` (`1069`) | Screen sub-state back, or `focusRail()` |
| Rail focused (`focusedLayer == SIDEBAR`) | Shell root `BackHandler` (`1068`) | Opens `ExitDialog` (`showExit = true`) |

---

### 3. Focus Behavior When Each Overlay Opens and Closes

- **Dialog windows** (`ExitDialog`, `AvatarPickerDialog`, `StagePlaylistMenu`, `UpdateDialog`, `IncompleteRestoreDialog`, `TimeshiftResumeDialog`, `ReminderPrompt`, `OtherChannelsPanel`, `ProgrammeDayPage`, `SubtitleSearchScreen`, `FolderSubtitleScreen`, `StorageBrowser`, `DownloadWatchPrompt`, `TheIntroDbCheckHost`): each renders in its own Android `Dialog` window (`OwnTVPopup` / `StagePopup` / `StageConfirm`) and runs a `LaunchedEffect` to call `requestFocus()` on its initial target (e.g., Cancel in `ExitDialog`, selected item in `AvatarPickerDialog`/`StagePlaylistMenu`, first/OK control in others; several use a 60ms delay). Because the underlying shell stays in composition behind the `Dialog` window, closing the `Dialog` restores focus to the Activity window's previously focused node.
- **Fullscreen player (`playerMode == FULLSCREEN`):**
  - **Open** (`openFullscreen` `594-610` / `expandPlayer` `618-629`): sets `restoreFocus = false`; browse UI (`1203`) leaves composition; `PlayerHud`'s `LaunchedEffect` (`PlayerHud.kt:491-504`) focuses `nextFocus`, `retryFocus`, `seekFocus`, `playFocus`, `skipFocus`, or `catchFocus`.
  - **Sub-overlays while fullscreen:** `PlayerHud` receives `inert = showChannelList || showHistoryList || showCategoryBrowser || showSubtitleSearch || showLocalSubPicker || showFolderSubs || showSubFolderPicker || showOtherChannels || archiveFor != null` (`1900`), preventing HUD hide/error focus grabs from stealing focus. `ChannelListOverlay` requests `focusTarget` (`ChannelListOverlay.kt:201`); `ChannelBrowserOverlay` requests `categoryFocus` (`ChannelBrowserOverlay.kt:104`); `CategoryBrowserOverlay` requests `listFocus` (`CategoryBrowserOverlay.kt:79`).
  - **Close** (`exitPlayer` `632-653`): sets `playerMode = PlayerMode.NONE`, clears `showChannelList`/`showHistoryList`/`liveVm.hideCategoryBrowser()`, sets `epgVm.focusPlayingOnLoad` (`648-649`), sets `restoreFocus = true` (`650`), and calls `focusRail()` when `selectedSection != MainSection.FILES` (`651`). When browse UI recomposes, `shellContentFocus` (`.focusRestorer().focusGroup()`) and the section's `restoreFocus` handler restore item focus (or rail focus).
- **Mini-player (`playerMode == MINI`):**
  - **Open** (`dockPlayer` `721-727`): sets `playerMode = PlayerMode.MINI`, `restoreFocus = true`, and calls `focusRail()`. Browse UI recomposes behind the floating `MiniPlayer` box.
  - **Enter / Exit mini-player focus:** `enterNowPlaying()` (`816-823`) calls `miniEntryFocus.requestFocus()` (from rail "Now Playing" item, `EXPAND`/`FOCUS` shortcut, or 600ms long-press Back via `toggleNowPlayingFocus()` `825-828`). Pressing Back on `MiniPlayer` (`MiniPlayer.kt:86`) or toggling long-press Back calls `shellContentFocus.requestFocus()` (`2220`, `826`), landing on the last-focused browse control via `.focusRestorer().focusGroup()` (`1208-1210`).
  - **Expand** (`expandPlayer` `618-629`): switches to `FULLSCREEN` (or `AUDIO_HUD` for `FILES` audio) and clears `restoreFocus`.
- **`AudioPlayerHud` (`playerMode == AUDIO_HUD`) and `AudioNowPlayingBar` (`playerMode == AUDIO`):**
  - **Open `AUDIO_HUD`:** `AudioPlayerHud` (`AudioPlayerHud.kt:165-171`) focuses `ambientFocus` when ambient, or `dialogReturnFocus ?: playFocus`.
  - **Minimize (`toAudioMode` `730-737`):** switches to `PlayerMode.AUDIO`, sets `restoreFocus = true`, calls `focusRail()` (unless coming from `FILES` local audio).
  - **Enter / Exit `AudioNowPlayingBar`:** `enterNowPlaying()` (`819`) focuses `audioEntryFocus` (`pillFocus` inside `AudioNowPlayingBar`). Expanding the bar traps focus inside its slot `requesters`; Back (`AudioNowPlayingBar.kt:204`) returns focus to `pillFocus`.
- **`MultiviewScreen` + tile pickers (`1690-1760`):**
  - **Open:** `MultiviewScreen` focuses `focusRequesters[state.focused]` (`MultiviewScreen.kt:92`). Opening a tile picker focuses `CategoryBrowserOverlay` (`listFocus`) or `ChannelListOverlay` (`focusTarget`).
  - **Close:** `onFullscreen` switches to `PlayerMode.FULLSCREEN` (HUD takes focus); `onExit` calls `exitPlayer()` (`restoreFocus = true`, `focusRail()`).
- **`UpdateStatusToast` (`2354-2361`):** when `UpdateManager.State.Available`, requests `focus.requestFocus()` (`UpdateStatusToast.kt:52`) on the action card; on dismiss (`onDone`), focus returns to the shell.
- **Non-focusable overlays:** `SyncStatusPill`, `InAppToast`, `GoalToast`, `AudioOnlyBadge`, `SubtitleOverlay`, and `SolidAmbientBackdrop` never take or alter focus.

---

### 4. How `LiveViewModel` and `EpgViewModel` Are Shared Between Shell and Player

There is **no `NavHost`** on TV. `MainActivity` is the single `ViewModelStoreOwner` for the entire app, so every `koinViewModel<LiveViewModel>()` and `koinViewModel<EpgViewModel>()` call resolves the **same Activity-scoped singleton instance** (`AppModule.kt:82,188`):
- **Call sites:**
  - `OwnTVShell.kt:289` (`liveVm: LiveViewModel = koinViewModel()`) and `OwnTVShell.kt:295` (`epgVm: EpgViewModel = koinViewModel()`)
  - `LiveScreen.kt:116` (`vm: LiveViewModel = koinViewModel()`) and `948` (`epgVm: EpgViewModel = koinViewModel()`)
  - `EpgScreen.kt:207` (`vm: EpgViewModel = koinViewModel()`) and `209` (`liveVm: LiveViewModel = koinViewModel()`)
  - `SportsScreen.kt:57` (`liveVm: LiveViewModel = koinViewModel()`) and passed to `SportsMatchScreen.kt:102`
  - `SearchScreen.kt:159` (receives `liveVm` from `OwnTVShell.kt:1431`)
  - `SealedPlaybackEffect.kt:28` (receives `liveVm` from `OwnTVShell.kt:654`)
  - `ProgrammeDayPage` (`OwnTVShell.kt:2040`, receives `epgVm`)
- **What `OwnTVShell` coordinates on `LiveViewModel`:**
  - Holds `previewEngine` (ExoPlayer live engine) when promoted to fullscreen/mini (`liveOnExo`, `368`, `752`, `1782`, `1894`, `2213`) and sets `playbackSession.livePrevious = { liveVm.previousChannel() }` (`291-294`).
  - Syncs `playerMode` changes via `LaunchedEffect(playerMode)` → `liveVm.onPlayerMode(...)` (`631`) and `expandPlayer()` (`621`), and calls `liveVm.onFullscreenExited()`, `liveVm.hideCategoryBrowser()`, `liveVm.clearLiveOnExo()` in `exitPlayer()` (`642-646`) and `openFullscreen()` (`600`).
  - Stops preview when leaving Live/Guide (`1024-1027`), when opening `FilesScreen` audio/video (`1535,1541,1549,1563`), or in `stopForSleep()` (`697`).
  - Drives `PlayerHud` zapping/timeshift/catch-up/recording/channel-browser/compat-mode/EPG-card/multiview (`1901-2032`), in-player overlays (`463-480`, `2148-2210`), `MultiviewScreen` tile pickers (`1697,1722-1759`), startup actions (`491-569`), deep links (`1000-1007`), remote shortcuts (`834-835,871,887-900,948-949`), and `catchupUnavailable` toast (`2295-2297`).
- **What `OwnTVShell` coordinates on `EpgViewModel`:**
  - Background pre-warm 1.2s after shell mount (`586-589`).
  - Startup `LAST_CHANNEL_GUIDE` category placement and `focusPlayingOnLoad` (`514-528`), plus `exitPlayer()` `epgVm.focusPlayingOnLoad` (`648-649`).
  - Archive `ProgrammeDayPage` (`2039-2048`) and `epgVm.matchFinished` toast (`2276-2286`).

---

### 5. What Depends on `railDockedReserve` and `contentStart`

- **`railDockedReserve(size: NavSize)`** (defined at `StageRail.kt:113-114`):
  - Used at **exactly one site**: `OwnTVShell.kt:1293-1297` as `Modifier.padding(start = ...)` on the inner content `Box` when `navStyle == NavStyle.DOCKED`.
- **`contentStart: Dp`** (`64.mpx` when `NavStyle.DOCKED`, `150.mpx` when floating, computed inside `OwnTVShell.kt`):
  - Passed to **exactly four screens** inside `OwnTVShell.kt`:
    1. `HomeScreen` (`OwnTVShell.kt:1425` → `HomeScreen.kt:168,365-677`)
    2. `DownloadsScreen` (`OwnTVShell.kt:1520` → `DownloadsScreen.kt:124,252,291,347`)
    3. `FilesScreen` (`OwnTVShell.kt:1525` → `FilesScreen.kt:107,138,182,317`)
    4. `SportsScreen` (`OwnTVShell.kt:1578` → `SportsScreen.kt:52` and its sub-screens `SportsHubScreen`, `SportsLeaguesScreen`, `SportsMatchScreen`, `SportsTeamScreen`)
- **Overlay independence:** **Zero** global overlays (fullscreen player, `MiniPlayer`, `AudioPlayerHud`, `AudioNowPlayingBar`, `MultiviewScreen`, `SyncStatusPill`, `InAppToast`, `UpdateStatusToast`, `ExitDialog`, pickers, or modal hosts) depend on `railDockedReserve` or `contentStart`. Both belong exclusively to `OwnTVShell`'s Stage dock layout; `MonoShell` will keep its own `48.dp` safe-area layout in Task `09`.
- **Minor coordinate coupling:** `StageStatusCluster` reports `onPlaylistPillBounds = { playlistPillBounds = it }` (`OwnTVShell.kt:250,1631`) so `StagePlaylistMenu` anchors near the top-right pill (and falls back cleanly when `playlistPillBounds` is `null`).

---

### 6. Exact Z-Order of Layers (Bottom → Top)

1. **`MainActivity` root `Box` (`MainActivity.kt:427-517`):**
   - Base page fill (`LocalStagePalette.current.page`, `430`)
   - `BackgroundLayer` (`437`, when `background.showsPicture`)
   - Foreground `Box` (`439`) hosting `Onboarding` / `ProfileGate` / `OwnTVShell`
2. **`OwnTVShell` root `Box` (`OwnTVShell.kt:1102-2363`), bottom to top:**
   1. **Browse UI `Column` (`1203-1676`)**, composed only when `playerMode != FULLSCREEN && playerMode != AUDIO_HUD`:
      - `OfflineBanner` (`1212`)
      - Content `Box` (`1287-1598`) with `.stageBackground(...)` (`1266`) and active `MainSection` screen
      - `StageStatusCluster` (`1601-1633`, aligned `TopEnd`, includes `audioBarContent` slot when `playerMode == AUDIO`)
      - `StageRail` (`1634-1665`, floats over content or sits beside `railDockedReserve`)
      - `SolidAmbientBackdrop` (`1671-1675`, non-interactive Stage aura drawn after browse surfaces)
   2. **`SyncStatusPill` (`1680-1682`)**, composed when `playerMode != FULLSCREEN`, aligned `BottomCenter`
   3. **`MultiviewScreen` + tile pickers (`1690-1760`)**, composed when `multiview != null` (`fillMaxSize()`):
      - `MultiviewScreen` (`1691`)
      - `CategoryBrowserOverlay` (`1727`) or `ChannelListOverlay` (`1736`) when `multiviewPickFor != null`
   4. **`AudioPlayerHud` (`1762-1764`)**, composed when `playerMode == AUDIO_HUD` (`fillMaxSize()`)
   5. **Video Player `Box` (`1765-2224`)**, composed when `multiview == null && (playerMode == FULLSCREEN || playerMode == MINI)`:
      - When `isFull` (`playerMode == FULLSCREEN`):
        - `ExoPreviewSurface` or `MpvVideoSurface` (`1781-1793`)
        - `AudioOnlyBadge` (`1802-1804`, if `audioOnlyMedia && !inPip`)
        - `SubtitleOverlay` (`1808-1817`, if `!liveOnExo && !inPip`)
        - `PlayerHud` (`1893-2034`, if `!inPip`)
        - `GoalToast` (`2035-2037`, `TopEnd`, if `!inPip`)
        - `ChannelBrowserOverlay` (`2152`) or `ChannelListOverlay` left (`2175`, if `!inPip`)
        - `ChannelListOverlay` right history (`2194`, if `!inPip`)
      - When `playerMode == MINI && !inPip`:
        - Corner-docked `Box` (`1773-1775`) containing surface + `AudioOnlyBadge` + `SubtitleOverlay` + `MiniPlayer` (`2212-2222`)
   6. **`InAppToast(epgMatchToast)` (`2287`)**, `BottomCenter`
   7. **`InAppToast(localSubToast)` (`2308`)**, `BottomCenter`
   8. **`UpdateStatusToast` (`2354-2361`)**, `TopEnd` (when `showStartupToast && selectedSection != SETTINGS && playerMode == NONE && !showChangelog`)
3. **Separate Android `Dialog` windows (above everything in-tree, independent of `Box` child order):**
   - `DownloadDestinationDialogs` (`151`), `DownloadWatchPrompt` (`656`), `AudioPlayerHud` internal dialogs (`AudioPlayerHud.kt:377-383`), `AutoFrameRatePrompt` (`1829`), `PlayerHud` internal dialogs, `ProgrammeDayPage` (`2039`), `OtherChannelsPanel` (`2053`), `SubtitleSearchScreen` (`2063`), `StorageBrowser` (`2072,2096`), `FolderSubtitleScreen` (`2089`), `ReminderPrompt` (`2133`), `TimeshiftResumeDialog` (`2142`), `MenuChangeGateHost` (`2228`), `TheIntroDbCheckHost` (`2230`), `ExitDialog` (`2232`), `AvatarPickerDialog` (`2235`), `ProfilePictureChooser` (`2245`), `StagePlaylistMenu` (`2253`), `IncompleteRestoreDialog` (`2325`), `UpdateDialog` (`2353`).

---

## Part 2 — Plan

### 1. New Host Composable, State Holder, Location, and Shell Interface

Create package `tv.own.owntv.features.shell.host`:
- **`ShellOverlayState.kt`:**
  - `internal class ShellOverlayState` (created via `rememberShellOverlayState(...)`, backed by `ShellViewModel` for `playerMode`/`zapSource`/`startupUpdateCheckDone` plus Compose state for local overlay visibility: `showExit`, `showAvatarPicker`, `showAvatarChooser`, `showPlaylistPicker`, `playlistPillBounds`, `showChannelList`, `showHistoryList`, `multiview`, `multiviewPickFor`, `restoreFocus`, `showSubtitleSearch`, `showLocalSubPicker`, `showFolderSubs`, `showSubFolderPicker`, `showStartupToast`, `showChangelog`, `restoreNoticeDismissed`, `goalToast`, `archiveFor`, `archiveFocusMs`, `showOtherChannels`, etc.).
  - Pure policy functions for unit testing (`resolveBackAction`, `isLongPressBackArmed`, `resolveWatchingSourceId`, `shouldShowBrowseContent`, `shouldShowSyncPill`, `isGuideOnScreen`, `resolveExpandMode`, `resolveOpenFullscreenMode`, `isPlayerHudInert`).
  - `ShellHostScope` and `ShellNavigationHooks` interfaces/data classes.
- **`ShellOverlayHost.kt`:**
  - `internal fun ShellOverlayHost(...)` mounted in `MainActivity.kt` when `shellReady` is true, wrapping `content: @Composable ShellHostScope.() -> Unit`.
  - Owns:
    - Root `CompositionLocalProvider` (`LocalRemoteShortcuts`, `LocalShowChannelNumbers`, `LocalClockWeather`)
    - Root `onPreviewKeyEvent` (600ms long-press Back for mini-player focus toggle + `railKeyAt` / `onChromeKeyActivity` hook) and root bubbling `onKeyEvent` (global `remoteShortcutBindings`, `Key.Back -> backDispatcher?.onBackPressed()`, `MINI` media/channel keys)
    - Host `BackHandler(enabled = isHostOverlayActive)`, registered before `content(...)` (see "Back handling" below)
    - Startup action `LaunchedEffect(Unit)`, `pendingDeepLink` `LaunchedEffect`, EPG 1.2s pre-warm, `PlaybackSession` attach/detach, `WatchSession` open/close, `SealedPlaybackEffect`, `SleepTimer.stopPlayback`, `shellVm.leavePlayback`, `EpgLogoStore.start`, `MetadataBudget` toast, `DownloadDestinationDialogs`, `DownloadWatchPrompt`, `SyncStatusPill`, `MultiviewScreen` + pickers, `AudioPlayerHud`, `ShellPlayerOverlay`, `MenuChangeGateHost`, `TheIntroDbCheckHost`, `ExitDialog`, `AvatarPickerDialog`, `ProfilePictureChooser`, `StagePlaylistMenu`, `InAppToast` (`epgMatchToast` + `localSubToast`), `IncompleteRestoreDialog`, `UpdateDialog`, `UpdateStatusToast`.
- **`ShellPlayerOverlay.kt`:**
  - Extracted composable hosting the single-call-site `ExoPreviewSurface` / `MpvVideoSurface` box (preserving identical `Box` call site across `FULLSCREEN <-> MINI` and `inPip`), `AudioOnlyBadge`, `SubtitleOverlay`, `AutoFrameRatePrompt`, `PlayerHud` + sub-overlays (`GoalToast`, `ProgrammeDayPage`, `OtherChannelsPanel`, `SubtitleSearchScreen`, `StorageBrowser`, `FolderSubtitleScreen`, `ReminderPrompt`, `TimeshiftResumeDialog`, `ChannelBrowserOverlay`, `ChannelListOverlay`s), and `MiniPlayer`.

#### Host parameters and who owns them
`MainActivity` collects all of these from the Activity-scoped `ShellViewModel` (and friends) and owns them. The host never stores a copy.

| Parameter | Owner / use in the host |
| :--- | :--- |
| `selectedSection` | Owned by `MainActivity`'s `ShellViewModel`. The host only reads it (update card, Guide check) and never writes it; changes go through `onSelectSection`. |
| `onSelectSection` | Same owner; used by the shell, and by the host once startup actions and deep links move (Stage 2). |
| `avatarId`, `avatarPath`, `onSetAvatar`, `onSetCustomAvatar`, `onClearCustomAvatar` | Active profile; avatar dialogs. The shell still gets `avatarId`/`avatarPath` for the rail. |
| `playlists`, `activePlaylistId`, `sourceSummary`, `onSelectPlaylist` | Playlist menu and `playlistLabel`. |
| `weatherInfo`, `weatherFahrenheit` | `LocalClockWeather`. |
| `onExitApp` | `ExitDialog`. |

The six content ViewModels are **not** in `ShellHostScope`: they are Activity-scoped, so the shell keeps getting them with `koinViewModel()`.

#### Exact Shell Interface

As built in Stage 1 (members are added when something uses them):

```kotlin
internal class ShellNavigationHooks(
    val onPreviewKey: (KeyEvent) -> Boolean,   // the shell's root key handlers, applied by the host's
    val onKey: (KeyEvent) -> Boolean,          // root Box so they also cover the hoisted overlays
    val onRemoteShortcut: (RemoteShortcutAction) -> Unit,
    val onClosePlayer: () -> Unit,             // temporary, until playback moves (commit 11)
)

internal interface ShellHostScope {
    val isHostOverlayActive: Boolean
    val showExit: Boolean
    val showAvatarPicker: Boolean
    val showPlaylistPicker: Boolean
    val playlistLabel: String
    fun openExitDialog()
    fun openAvatarPicker()
    fun openPlaylistPicker()
    fun updatePlaylistPillBounds(bounds: Rect)
    fun showToast(message: String)
    fun showGuideMatchToast(message: String, durationMs: Long)
    fun registerNavigationHooks(hooks: () -> ShellNavigationHooks): () -> Unit  // returns unregister
}
```

Stage 2 adds what belongs to the code it moves: `openFullscreen`, `openAudioHud`, `exitPlayer`, `dockPlayer`, `enterNowPlaying`, `continueLastWatched`, restore-focus handling, `nowPlayingRail`, `audioBarContent`, `shellContentFocus`, and the chrome hooks `onFocusChrome`, `onShortcutSectionSelected`, `isChromeFocused`.

Hook rules: the hooks always call the latest lambdas; they are unregistered on dispose; the host treats "not registered yet" as a no-op (keys not consumed); startup actions and deep links must not run before registration (they stay in the shell until Stage 2).

#### Back handling across host and shell
- One pure function, `resolveBackAction`, gives the winner of today's `when`, in today's order.
- `isHostOverlayActive` = the winner is an action the host owns. Once everything has moved that means `AUDIO_HUD`, `FULLSCREEN`, or a host picker / exit dialog open. **`MINI` and `AUDIO` do not count**, so browsing Back still works.
- The host registers `BackHandler(enabled = isHostOverlayActive)` **before** `content()`; the shell's handler uses `enabled = !isHostOverlayActive`. Exactly one of the two is enabled at any time. Neither is ever composed conditionally.
- In every intermediate commit the host handler covers only states that have already moved; the shell keeps the rest. In Stage 1 that is the avatar picker, playlist menu and exit dialog, and never while `FULLSCREEN`/`AUDIO_HUD` (the player still wins there).
- There is **no** "final fallback" in the host.

#### Wrappers around the overlays
All of these wrap the shell today. The host is mounted at the same `shellReady ->` branch in `MainActivity`, so all still apply:
1. `OwnTVTheme` (colours, accent, typography, focus highlight, animation level, popup font and size)
2. `LocalDensity` (UI zoom and font scale), `LocalUiFontScaleFactor`
3. `LocalGlass`, `LocalBlurredBackdrop`, `LocalBackground`
4. `LocalizedContent`: `LocalResources`, `LocalContext`, `LocalConfiguration`, `LocalLayoutDirection`
5. The page-colour `Box` and foreground `Box` in `MainActivity`

`OwnTVShell`'s own `CompositionLocalProvider` (`LocalRemoteShortcuts`, `LocalShowChannelNumbers`, `LocalClockWeather`) moves to the host and wraps both `content()` and the overlays. `DownloadDestinationDialogs` and `DownloadWatchPrompt` are composed outside those three today and stay outside them.

---

### 2. Files to Add or Change (One Line Each)

- **Add** `tv/app/src/main/java/tv/own/owntv/features/shell/host/ShellOverlayState.kt` — State holder, `ShellHostScope`, `ShellNavigationHooks`, and pure overlay/Back/playback policy functions.
- **Add** `tv/app/src/main/java/tv/own/owntv/features/shell/host/ShellOverlayHost.kt` — Top-level overlay host composable (modal hosts, global toasts/updates, multiview, audio HUD, video player container, root key/Back wiring).
- **Add** `tv/app/src/main/java/tv/own/owntv/features/shell/host/ShellPlayerOverlay.kt` — Hoisted single-call-site video surface, `PlayerHud` + sub-overlays, and `MiniPlayer`.
- **Add** `tv/app/src/test/java/tv/own/owntv/features/shell/host/ShellOverlayPolicyTest.kt` — Unit tests for host overlay/Back/focus/PiP/player policy functions.
- **Change** `tv/app/src/main/java/tv/own/owntv/MainActivity.kt` — Wrap `OwnTVShell(...)` inside `ShellOverlayHost(...)` when `shellReady` is true.
- **Change** `tv/app/src/main/java/tv/own/owntv/features/shell/OwnTVShell.kt` — Consume `ShellHostScope` and register `ShellNavigationHooks`, removing all hoisted overlays and player surfaces.

*(No changes needed in `ShellViewModel.kt`, `core/`, `ui-shared/`, or `mobile/`.)*

---

### 3. Commits

Run `./gradlew assembleDebug testDebugUnitTest lintDebug` inside `tv/` after **every** commit, one Gradle build at a time; `./gradlew --stop` at the end.

**STAGE 1**
1. Pure policy functions + `ShellOverlayPolicyTest`, used by the current `OwnTVShell` (includes the Back winner in every `PlayerMode`, with and without pickers).
2. Scaffold the host and state holder.
3. `ExitDialog`.
4. Avatar dialogs.
5. Playlist menu.
6. Global modal hosts.
7. Update dialog/toast and in-app toasts. `SyncStatusPill` stays in the shell for now: moved early, it would draw above the player layers.

**Stage 1 status: done** on `refactor/08b-overlay-host`; not yet checked on a TV.

Left in the shell by Stage 1, to move with their Stage 2 commit:
- The guide-match collector (needs `multiview`, commit 9) and the `movieVm.openFailed` collector (needs `exitPlayer`, commit 11). Both already show their toast through the host.
- `SyncStatusPill` (commit 13) and `onClosePlayer` in the hooks (remove at commit 11).

`OwnTVShell` is at the JVM's 64 KB method limit: removing a composable content lambda around the root `Box` broke the build, so `ShellFrame` keeps that boundary. Expect the same when moving code in Stage 2.

**STAGE 2** (only after the owner's OK)

8. `AudioPlayerHud` and the `AudioNowPlayingBar` slot.
9. Multiview and its pickers.
10. Extract `ShellPlayerOverlay.kt` in place, still called from `OwnTVShell`.
11. Move playback functions and session effects (`PlaybackSession`, `WatchSession`, `SealedPlaybackEffect`, `SleepTimer`) into the host.
12. Move startup actions, deep links and remote shortcuts.
13. Mount `ShellPlayerOverlay` in the host, with PiP, `MiniPlayer` and `SyncStatusPill`. The final z-order must match section 6 of the report.

**Stage 2 status: done** (commits `2c90cf7`..`819d6a7`); approved on a TV. Notes under "Stage 2 as built" below.

Rules: move code as it is (no cleanup, renames or fixes); keep the `ReminderPrompt` quirk; move Stalker/Jellyfin parts unchanged; a closing dialog returns focus where it did before; no changes to `core/`, `mobile/`, `ui-shared/` or the 08c components.

---

### Stage 2 as built

This replaces the "Exact Shell Interface" above, which describes Stage 1.

```kotlin
internal class ShellNavigationHooks(
    val onFocusChrome: () -> Unit,               // focus the shell's navigation (the rail)
    val onChromeKey: (KeyEvent) -> Unit,         // every key that passes the root
    val onShortcutSection: (MainSection) -> Unit, // a remote shortcut is about to open a section
)

internal interface ShellHostScope {
    val isHostOverlayActive: Boolean
    val showExit: Boolean
    val showAvatarPicker: Boolean
    val showPlaylistPicker: Boolean
    val playlistLabel: String
    val mpvEngine: MpvPlaybackEngine
    val audioBarContent: (@Composable () -> Unit)?
    val shellContentFocus: FocusRequester        // the shell attaches it to its browse UI
    val playback: ShellPlayback
    var restoreFocus: Boolean
    fun enterNowPlaying()
    fun openExitDialog()
    fun openAvatarPicker()
    fun openPlaylistPicker()
    fun updatePlaylistPillBounds(bounds: Rect)
    fun registerNavigationHooks(hooks: () -> ShellNavigationHooks): () -> Unit
}

internal class ShellPlayback(
    val openFullscreen: (MainSection) -> Unit,
    val expandPlayer: () -> Unit,
    val exitPlayer: () -> Unit,
    val dockPlayer: () -> Unit,
    val toAudioMode: () -> Unit,
    val continueLastWatched: () -> Unit,
)
```

`nowPlayingRail(host)` is a composable function, not a scope member. There is no `openAudioHud`, `onShortcutSectionSelected` or `isChromeFocused`.

Files in `tv/app/src/main/java/tv/own/owntv/features/shell/host/`:

| File | Holds |
| :-- | :-- |
| `ShellOverlayHost.kt` | The host: order of layers, Back handler, dialogs, toasts, update card |
| `ShellOverlayState.kt` | State, `ShellHostScope`, `ShellNavigationHooks`, policy functions |
| `ShellPlayback.kt` | `ShellPlayback` and the playback and session effects |
| `ShellPlayerOverlay.kt` | Video surface, HUD and its overlays, mini player, PiP |
| `ShellRemoteKeys.kt` | Root key handlers, long-press Back, remote shortcuts |
| `ShellStartup.kt` | Startup actions and deep links; both wait for the hooks |
| `ShellMultiview.kt` | Multiview grid and tile pickers |
| `ShellAudio.kt` | Full audio player and the now-playing bar |
| `ShellGuideMatchToast.kt` | Guide auto-match toast |
| `ShellSyncPill.kt` | Sync status pill |
| `NowPlaying.kt` | What a shell's navigation shows while docked or in Audio Mode |
| `PlayingFavorite.kt` | Favorite toggle for what is playing |
| `ListTitles.kt` | Headings of the built-in channel lists |

The extra files keep each composable clear of the JVM's 64 KB method limit. `tv/tools/i18n/safe_literals.txt` follows the literals that moved. `OwnTVShell.kt` went from 2393 to 833 lines.

Still in the shell, and why:

- Screen wiring by section, the Stage rail, the top-right cluster, browse focus state, offline banner, ambient backdrop: they are this shell's own look.
- Navigation Back (More, Search return, exit dialog, focus the rail): it depends on the shell's focus and sections.
- Guide logo start, guide pre-warm, Setup's "add a TV guide" request, preview stop and Home refresh: not playback or overlays, and outside the Stage 2 commit list. A second shell must do these too (Task `09`).
- Guide and Files callbacks still write `playerMode` and `zapSource` directly: moved code only, no rewrite.

---

### 4. Invariants That Must Stay Identical

- **Back behavior:** Every `BackHandler` layer and window priority stays unchanged; `Key.Back` KeyUp still calls `backDispatcher?.onBackPressed()` so Settings root Back works on the first press; 600ms long-press Back still toggles `miniEntryFocus` ↔ `shellContentFocus` only when `longPressBackArmed`.
- **Focus restore:** `shellContentFocus` (`.focusRestorer().focusGroup()`) remains on the shell browse root; `restoreFocus`, `focusRail()`, `epgVm.focusPlayingOnLoad`, and `PlayerHud.inert` behave identically; `UpdateStatusToast` does not change when it takes focus.
- **Player surface never recreated:** `ExoPreviewSurface` / `MpvVideoSurface` remains at a single Compose call site inside `ShellPlayerOverlay` across `FULLSCREEN <-> MINI` (only its modifier switches between `fillMaxSize()` and corner-docked `Box`), so playback never blips.
- **Playback uninterrupted:** `ShellViewModel` stays Activity-scoped (`playerMode`, `zapSource`); `PlaybackSession`, `WatchSession`, `SealedPlaybackEffect`, `SleepTimer`, and `MainActivity`'s `FLAG_KEEP_SCREEN_ON` continue operating identically.
- **Mini / Fullscreen / Audio transitions:** Ordering of `movieVm.saveProgressNow()`, `seriesVm.saveEpisodeProgressNow()`, `resumeVideo()`, `liveVm.onPlayerMode(...)`, `liveVm.onFullscreenExited()`, `player.stop()`, `enterAudioOnly()`, and `exitAudioOnly()` stays exact.
- **PiP:** `rememberShellPictureInPicture` stays attached to the single video container (`pipSource` modifier), hides HUD/subtitles/mini chrome when `inPip` is true, and calls `expandPlayer()` on return from PiP.

---

### 5. Verification Plan

#### 5.1 Unit Tests (`ShellOverlayPolicyTest.kt`)
Pure policy logic extracted to `ShellOverlayState.kt` and tested without Compose/Android UI dependencies:
- `resolveBackAction`: `AUDIO_HUD` with `audioBackKeepsPlaying` true vs false, `FULLSCREEN`, `showAvatarPicker`, `showPlaylistPicker`, `showExit`, none active.
- `isLongPressBackArmed`: `MINI` with no modals vs any modal open (`showExit`, `showAvatarPicker`, `showPlaylistPicker`) vs `FULLSCREEN`/`NONE`.
- `resolveWatchingSourceId`: `NONE` → `null`, `LIVE_TV` → `previewChannel.sourceId`, `MOVIES` → `playingMovie.sourceId`, `SERIES` → `playingSeries.sourceId`.
- `shouldShowBrowseContent`: false for `FULLSCREEN` and `AUDIO_HUD`, true for `NONE`, `MINI`, `AUDIO`.
- `shouldShowSyncPill`: false only for `FULLSCREEN`.
- `isGuideOnScreen`: false when `FULLSCREEN` or `multiview != null`; true on `EPG` or `LIVE_TV` with `LiveView.GUIDE`.
- `resolveExpandMode`: `FILES` + `MediaKind.AUDIO` → `AUDIO_HUD`, otherwise `FULLSCREEN`.
- `resolveOpenFullscreenMode`: stays `MINI` if already `MINI`, otherwise `FULLSCREEN`.
- `isPlayerHudInert`: true if any of the 9 sub-overlays (`showChannelList`, `showHistoryList`, `showCategoryBrowser`, `showSubtitleSearch`, `showLocalSubPicker`, `showFolderSubs`, `showSubFolderPicker`, `showOtherChannels`, `archiveFor != null`) is open.

#### 5.2 Short Manual Test Checklist (Fire TV Remote)
1. **Exit & Pickers:** Press Back on rail → `ExitDialog` opens with Cancel focused; open/close `AvatarPickerDialog`, `ProfilePictureChooser`, `StagePlaylistMenu` (via pill and remote shortcut).
2. **Fullscreen ↔ Mini ↔ Audio:** Play Live + Movie + Series; dock to `MINI` (verify no video surface blip), long-press Back to enter/exit `MINI`, Back inside `MINI` returns to exact browse focus; switch to `AUDIO` and `AUDIO_HUD` (local audio in Files + live/VOD audio mode) and verify Back behavior.
3. **In-player Overlays & Keys:** Open Left channel list, Left×2 category browser, Right history list, subtitle search/folder/local pickers, programme archive (`ProgrammeDayPage`), direct-tune digits + Back cancel, `CH+`/`CH-` zapping, and **Settings root Back works on first press**.
4. **Multiview:** Enter Multiview from HUD and from `multiviewSelection`; pick channel into tile via category → channel picker, step Back through picker, exit Multiview cleanly.
5. **PiP & Profile Switch:** Enter PiP during fullscreen/mini and return to fullscreen; switch profile from rail/More and confirm playback/overlays tear down cleanly (`leavePlayback`).
6. **Toasts & Startup:** Trigger `InAppToast` (Favorite/Record shortcut, `epgVm.matchFinished` off-Guide) and confirm `SyncStatusPill` hides during fullscreen only.

---

### 6. Risks

- **Accidental `SurfaceView` recreation across `FULLSCREEN <-> MINI`:** If `ExoPreviewSurface`/`MpvVideoSurface` is placed in separate `if (isFull) ... else ...` branches instead of one call site with a conditional `Modifier`, docking/expanding will tear down and recreate the surface.
- **`BackHandler` LIFO ordering regression:** Registering the host's base `BackHandler` after `content()` or without `enabled = isHostOverlayActive` would shadow screen-level `BackHandler`s (e.g., `SettingsScreen`, `SeriesScreen`, `LiveScreen`).
- **Bubbling `Key.Back` / `FocusDirection.Exit` regression:** Moving `onKeyEvent` out of `OwnTVShell` must preserve `backDispatcher?.onBackPressed()` on `Key.Back` `KeyUp` and keep `onPreviewKeyEvent` wrapping `content()` so focus exit never swallows the first Back press.
- **Focus loss on `MiniPlayer` Back or fullscreen exit:** `shellContentFocus` (`.focusRestorer().focusGroup()`) must remain attached to the browse container inside the shell, and `restoreFocus` must flow cleanly back through `ShellHostScope`.
- **Recomposition churn:** Reading ticking `StateFlow`s (`timeshiftOffsetState.value`, `watchingWallState.value`) in `ShellOverlayHost`'s top scope instead of passing lambdas into `PlayerHud` would recompose the entire host and shell every second.
- **Preserving `ReminderPrompt` gating quirk:** Today `ReminderPrompt` (`OwnTVShell.kt:2111-2138`) is composed inside `if (isFull && !inPip)` even though its comment (`2110`) says "over whatever is on screen". Keep the existing condition during `08b` (pure refactor), and note any widening as a separate follow-up if desired.
- **Profile-switch teardown parity:** When `shellReady` becomes `false` in `MainActivity.kt` (profile switch), `ShellOverlayHost` leaves composition and its `DisposableEffect`s (`currentMultiview?.releaseAll()`, `watchSession.close`, `playbackSession.livePrevious`, `sleepTimer.stopPlayback`, `shellVm.leavePlayback`) must run identically.
- **Conditional `stringResource` group-structure trap (`OwnTVShell.kt:388-395`):** Keep `favoritesTitle` / `historyTitle` / `catchupTitle` / `allChannelsTitle` read unconditionally in `ShellOverlayHost` so toggling the channel browser heading never shifts Compose group structure around the player.
