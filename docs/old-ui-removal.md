# Removing the old TV interface (ROADMAP Task 16, brought forward)

**Done: merged into main and tested on the TV (PR #11, 2026-12-23), see section G.** Sections A to F are the plan as it was written before the deletion.

Report of 2026-12-22 with the owner's decisions. Findings come from reading the code (callers, not names); the compiler has the last word. Line numbers are from commit `eff1ae8` and move. Checked again on 2026-12-23, after the Live rewrite: the files in section A were all still there and still built.

## Owner's decisions

1. The gaps of section C that had to be closed before the deletion are closed, merged into main and tested on the TV (PR #10, 2026-12-23). Gaps 5 and 6 are decided for after v0.2.0 and do not hold it up. Gaps 7, 13 and 16 are dropped by the owner (2026-12-23).
2. Lock items 1–3 (section D) and the reminder/recording bug are fixed on `feature/details-rewrite`, before its merge (done).
3. Dropped for good: list view, Cinematic / Separate, panel widths, the saved rating filter, Home row order.
4. The Resume row (Always / Ask / Never) goes on TV. The stored value stays: mobile and downloads read it.
5. 100% is the default UI zoom on TV (done on `feature/details-rewrite`). Saved values and mobile are unchanged.
6. Clock colours go.
7. Recent channels on For you: later, with 10d.

Decisions 3, 4 and 6 are carried out (section G).

## A. Delete

33 whole files, 14,724 lines (about 400–500 of them move out first), about 730 lines of settings pages, 8 test files (367 lines) and parts of about 12 more files.

| Group | Files (lines) |
| :-- | :-- |
| Shell | OwnTVShell 423, StageRail 520, RailCountsViewModel 130, NowPlaying 35, BrandLockup 110 |
| Home | HomeScreen 1650, HomePager 13, HomeStill 31, LiveSportsRow 73 |
| Movies, Series | MoviesScreen 1241, SeriesScreen 1244, VodStage 666 |
| Live, Guide | LiveScreen 1606, LiveStage 672, PreviewOnOk 16, EpgScreen 1035, GuideStage 884, GuideCore 380 |
| Details | MovieDetailsScreen 375, MovieDetailsOverlays 447, SeriesDetailsScreen 589, SeriesDetailsOverlays 373, SeriesDetailsMenus 346, SeriesEpisodesPane 463, DetailsComponents 366, DetailsHeroLayout 170, MediaDetailsScreen 272, TrailerPlayerScreen 361 |
| Helpers | CategoryEmptyState 48, ListPinFocus 96, SheetBackFocus 28, PanelWidthState 19, DpadLeftPress 16, GridFocus 26 |

`SeriesEpisodeCards.kt` stays: the new episode strip uses it.

### Move out first

| From | What | Suggested place |
| :-- | :-- | :-- |
| OwnTVShell | `PlayerMode`, `LocalShowChannelNumbers` | `shell/host/` |
| StageRail | `StageContentTop` | settings |
| VodStage | `vodRuntime`, `cinematicQualityBadges`, `VodGroup*` | `ui/format`, `vod/mono` |
| LiveStage | `LivePlate`, `minutesLeft`, `progressOf`, `rememberMinuteClock`, `edgeScrollSpec` | `ui/components`, `ui/format` |
| LiveScreen | `reminderLeadText`, `liveEpgShiftLabel` | `live/` |
| GuideStage | `GuideVideo` (Sports), `guideProgrammeActions` and its class, `guideDayLabel`, `localMidnight`, `ReminderPrompt`, `reminderEyebrow` | `epg/` |
| EpgScreen | `epgMatchSummaryText` | `epg/` |
| HomeScreen | `relativeLastWatchedLabel` | `ui/format` |

### Parts of files that stay

- `ShellContent`: 5 old branches. `ShellHome`: the old half. `ShellDetailsReturn`: the `monoSeries` switch and `SeriesBulkDownloadConfirmHost`.
- `MainActivity`, `ShellViewModel`, `SettingsScreen`: the `useNewUi` parts. `StageStatus`: all but `StageClock`.
- `DetailsTrailerRow`, `HomeLiveRow`, `ResumeDialog`, `WatchedProgress`, `MonoVodOptionsMenu`, `StageSheetItem`, `StageStill`, `StageSpecChip`, `backdropLeftWash`.
- View models: `lock` / `unlock`, `viewMode`, the saved rating filter, category search, `revealMovie`, the old Home hero state. `HeroPreviewEngine` in player-core also loses its only screen.

### Settings, strings, tests

- Settings that go: `useNewUi`; rail style, size, length, widen and hide delay; Movies/Series layout, Live layout, panel widths, guide widths; clock colours.
- Keep in `core/`, mobile uses them: `liveView`, `vodViewMode`, guide sort, guide preview, `resumeMode`, trending style, catch-up player, zoom.
- **Menu items** (which tabs show) lives in the same window as the rail settings and still works: it must stay reachable.
- 33 strings are used only by these files and 13 more were unused already; more follow with the settings pages. No drawable becomes unused.
- Delete the tests of ListPinFocus, SheetBackFocus, GuideRowFocusArgs, HomeRules, PreviewOnOk, tv PanelWidths, VodRating, DetailsScrimContrast. Edit MonoTvScaleAndDetails and SettingsBackupCoverage.

## B. Keep for now

| Old-style code | Used by | Replaced in |
| :-- | :-- | :-- |
| Player HUD, mini player, audio player, channel overlays | all playback | 26 (looks); audio and Live parts have no task |
| `ProgrammeDayPage`, `ReminderPrompt` | the player | Live / player rewrite, no task number |
| Sports, Files, Downloads, Recordings, Multiview | tabs, Library, player | no task |
| More pages | Profile, Library | 15b |
| Setup wizard, add source | first run | no task |
| Settings sub-pages, pickers, Customize | Settings | 15b |
| `MoveOrderOverlay`, `MoveToCategoryDialog`, `TextInputDialog`, `CategoryContextMenu` | Movies/Series, Live | 15b |
| Stage components and theme, `OwnTVPopup` | all of the above | 15b, last |

## C. What the new interface cannot do yet

Sizes: S small, M medium, L large. Old lines are in `LiveScreen.kt` unless named.

| # | Missing | Where | Size | Decision |
| :-: | :-- | :-- | :-: | :-- |
| 1 | Reorder a channel, move it to a category, remove it from a custom one | 1075–1088 | M | **Done** (windows shared with Movies/Series) |
| 2 | Live categories: reorder and restore | 1169 | S | **Done** (same steps as Movies/Series) |
| 3 | Play one channel in an external player | 1057 | S | **Done**, then changed by the owner: the row left the short Hold-OK panel, the external player is a setting |
| 4 | Remove a channel from history | 1087 | S | **Done** (Recently watched on Home, in the list, the cards and the guide) |
| 5 | Auto-match EPG, one channel or all, with the review list | EpgScreen 612, 825 | M–L | After v0.2.0 |
| 6 | Catch-up older than yesterday (the new sheet shows yesterday to +2 days) | new: MonoLiveDialogs | M | After v0.2.0 |
| 7 | "Catch-up player" setting (Ask / External) is ignored | EpgScreen 437 | S | **Dropped by the owner**; the setting is gone from TV |
| 8 | Search "Go to channel" and start-up do not focus the channel | 464 | M | **Done** (Live stage 3) |
| 9 | A locked category shows "no channels", without Enter PIN | new: MonoLiveEpgGrid 150 | S | **Done** in the card page (Live stage 3) |
| 10 | No guide: no "Add EPG" button | EpgScreen 626 | S | **Done** (Live stage 6) |
| 11 | Multiview ignores its on/off and tile settings; no confirmation | new: MonoLiveOverlays 69 | S | **Done**, then changed by the owner: channels are added in the player only |
| 12 | Record every showing from the guide (only from the player now) | GuideStage 390 | S | Later |
| 13 | "Preview on OK" and the one-stream notice | 149, 916 | S | **Dropped by the owner** |
| 14 | Channel numbers | 836 | S | Later |
| 15 | Guide order: favourites or catch-up first; hide empty channels | EpgScreen 809 | M | Later |
| 16 | The user's own order of the Live long-press menu | 1293 | S | **Dropped by the owner** |
| 17 | Search categories by name | 517 | S | **Done** (Live stage 4) |
| 18 | "Recording scheduled" message for a manual recording | 1103 | S | Later |
| 19 | Movies/Series hub rows ignore hidden, renamed and moved titles | new: MonoVodHubViewModel 418 | M | **Done** (one rule with the grid, `TitleRules`) |
| 20 | Watched tick and progress bar on grid posters | MoviesScreen 690 | S | **Done** (`WatchedProgress`, no tick) |
| 21 | List view, Cinematic / Separate, panel widths, saved rating filter, History list | – | – | Dropped |
| 22 | Playlist mark on titles and categories | – | S | Later |
| 23 | Hold OK on Trending: trailer, favourite, download | HomeScreen 743 | M | Later (10e) |
| 24 | Favourite movies and series rows on For you | – | S | Later (10d) |
| 25 | Recent channels and Live sports rows on For you | – | M | Later (with 10d) |
| 26 | "All versions" search | – | S | Later (24g) |
| 27 | Home row order, trending style, Continue pill, video preview on cards | – | – | Dropped |

No loss: old and new Details offer the same actions (apart from the episode list view and the Resume question). Search, Files, Downloads and Sports are the same screens. The offline banner is in both. All source types use the same play code.

Settings that already do nothing in the new interface: layouts, widths, rail look, clock colours, "Live opens in", "Remember last category" for Movies/Series, guide preview and most Home row settings.

## D. Locks

Playing a film, an episode or a channel, Continue watching, launcher links and the start-up channel all check the PIN lock and the kids profile. Seven places around them were weaker; the open ones are described only in general terms until fixed.

| # | Area | Status |
| :-: | :-- | :-- |
| 1 | Live preview | **fixed** on `feature/details-rewrite` |
| 2 | Sports channel lists | **fixed** on `feature/details-rewrite` |
| 3 | Live category menu | **fixed** on `feature/details-rewrite` |
| 4 | Series page state after a refused play | **fixed** on `feature/live-rewrite` |
| 5 | Player state after a refused play | **fixed** on `feature/live-rewrite` |
| 6 | Library lists and Details pages | **fixed** on `feature/live-rewrite` |
| 7 | Catch-up jump and Multiview | **fixed** on `feature/live-rewrite` |

**One shared check, `PlaybackGate` in `core/`:** asked by every play, preview, tile and Details entry before any state changes; a refusal shows one `MonoToast`. It replaces about 15 copies of the same condition.

## E. People upgrading

- `useNewUi` stored as off is ignored: they land in the new interface. Old rail, width and layout values stay unread in storage.
- Restoring an old backup reads only the keys the app knows; removed keys are skipped. Playlists, favourites, history and locks are not touched.
- Hidden Movies, Series, Live or Sports stay hidden as tabs.
- Start on the TV Guide opens the timetable on the last channel (gap 8, done).
- No database change is needed.

## F. Commit plan for the new branch

Every commit builds; undo newest first.

1. `PlaybackGate` with tests, then all callers (lock items 4–7).
2. The gaps of section C: Live channels and categories, external player, Multiview; hub hidden titles and poster marks (done: merged into main and tested on the TV, PR #10, 2026-12-23). EPG matching and older catch-up (5, 6) follow after v0.2.0; 7 is dropped.
3. Move the shared helpers out, no behaviour change.
4. Always start `MonoShell`; remove the switch and `OwnTVShell`. Test on the TV here.
5. Delete old Home, then Movies/Series and Details, then Live/Guide (one commit each).
6. Remove dead settings and view-model code (decisions 3, 4, 6); keep "Menu items".
7. Restyle the last old windows with `MonoSidePanel` / `MonoToast`: download destination, "download paused", TMDB name and delete subtitles on the hub, the TheIntroDB result.
8. Fix the two `core/tools` tests: one looks for a workflow file that does not exist, the other fails because the tool misses `%1$s` in two IMDb strings.
9. Remove unused strings in all languages.
10. Docs: ROADMAP, UX spec, `CLAUDE.md`.

## G. What was done, and where it differs from the plan

Steps 3 to 6 and 8 to 10 of section F are done, one commit each. Step 7 (restyling the last old windows) was left out: the pop-ups get their own rewrite, in two parts. Part 1 (`feature/new-popups`): one spacing scale, short Hold-OK panels, the menus of the new pages as `MonoSidePanel`, the film and series error screen. The toasts are one toast now. Part 2, open: the remaining `StagePopup` windows.

**Kept although section A or the plan named it**

- `PreviewOnOk` with its test and `WatchedProgress`: the new interface uses them.
- "Remember last category" for Movies and Series: section C says it does nothing, but it does.
- The stored Resume value: mobile reads it. Its settings row on TV is gone, because the new pages offer Resume and Start over themselves, and a stored "Never" has no effect there any more.

**Kept without a user, for gaps 5 and 6**

- `EpgViewModel`: automatic and manual guide matching (all channels or one), the review list with accept, dismiss and clear, the match summary, the "include guide logos" choice.
- `EpgViewModel` catch-up helpers for days before yesterday, and `ChannelDao.maxCatchupDays`.

**Settings that are gone on TV**

- New interface, rail style, size, length, widen and hide delay, menu labels, Movies/Series layout, Live layout, "Live opens in", "TV Guide follows Live", panel and guide widths, clock colours, catch-up player, Resume playback.
- Home rows: order, trending layout, hero preview, Recent channels, Favourite movies, Favourite series, Live sports, Keep watching.
- The "Long-press menus" page, with its search entry: the Hold-OK panels have a fixed, short list of rows. The stored keys stay in `core/` for mobile; TV never reads them, also after a backup is restored.
- The TheIntroDB check with its window. Skipping intros itself stays.

A value stored for one of them is not read, and restoring an old backup skips it (`RemovedOldInterfaceSettingsTest`). "Menu items" stays under Navigation.
