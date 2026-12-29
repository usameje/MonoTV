# MonoTV handoff

Written 2026-12-23 for the next coding agent. Read `AGENTS.md` first; its rules win. A point marked **[check]** is not confirmed yet; there is none at the moment.

## 1. Where the project stands

- **v0.2.0** is published (2026-12-23): the first release with only the new TV interface. The owner tested its release build on the TV.
- **v0.2.1** is published (2026-12-23, [PR 15](https://github.com/usameje/MonoTV/pull/15)): TMDB trending in the big pictures of Movies and Series, a daily refresh, and hub rows from TMDB's lists (Popular; In theatres or On air now; New on streaming; New on Netflix) with only the titles the playlists hold. Asked to look at the new rows on the TV, Usame answered that everything is fine (2026-12-23).
- **v0.2.2** is published (2026-12-24, PRs [17](https://github.com/usameje/MonoTV/pull/17) to [22](https://github.com/usameje/MonoTV/pull/22)): TMDB posters first on TV, TMDB texts and pictures (the For you hero too) follow a language or mode change without a restart, IBM Plex Sans Arabic as a subtitle font in both apps, Stalker continues into the next season, release dates always stored in ASCII digits. Usame tried the hero, the posters and the font in the debug build on the TV and confirmed them (2026-12-24).
- **v0.4.0** (2026-12-29, PRs 32 to 39): new windows, Library, Search, channel logos, Settings with the service check, profiles and the "Who is watching?" start screen. The weather is removed.
- **Started, not merged:** a skeleton for the first screen (For you, Movies and Series hubs first, then the grids and Details). Usame's rule: no page that fills in piece by piece; the skeleton stays until the pictures, logo and texts of the first screen are ready, at most 4 seconds once the lists are there (10 in all), and does not come back on return from Details or the player. Rows below load in the background. Only the gate class and its test are drafted.
- **Planned next:** step 1 of the player rewrite (section 5, item 3): structure only, one player interface and smaller files, same look and behaviour. Not merged before Usame has tried it on real channels and films.
- Database version: 64. v0.2.1 and v0.2.2 did not change it.

| Part of the TV app | State |
| :-- | :-- |
| Tabs and shell, For you, Live with Home, search and guide part 1, Movies and Series hubs and grids, Details pages, trailer player, Search, Hold-OK panels, toast | New |
| Settings with all its pages, Customize, profiles, adding a playlist, "Who is watching?" | New |
| General windows (exit, text input, move, reminder, update, ...) | Old content in the colours of the new popups, a stopgap |
| Player | New: controls, the two small panels, the one channel list, error screens, next-episode card. The television has no mini player, Multiview or audio only. The music player is old |
| First-run setup | Old |
| Library: My List, History, Downloads, Recordings, Files | New |
| Sports (its settings page is new) | Old |

Jellyfin and the old dock interface are removed. **Mobile** still has its old interface; it only has to build and pass its checks until its turn comes.

## 2. Build, test, install, release

Check commands and Gradle rules: `AGENTS.md`, "Checks". `core/`, `ui-shared/`, `tv/` and `mobile/` are four separate Gradle projects; the apps include the other two as composite builds. One shared version list: `gradle/libs.versions.toml`.

Debug build, run in `tv/`, with the log outside the repo:

```sh
./gradlew :app:assembleDebug --no-parallel > /path/outside/repo/build.log 2>&1; echo "exit $?"
```

- Result: `tv/app/build/outputs/apk/debug/app-debug.apk`, package `dev.usameje.monotv.debug`. It lives next to the release app and has its own data.
- Install without opening: `timeout 180 <sdk.dir>/platform-tools/adb install --no-streaming -r <apk>`. `adb` may not be on the PATH. Ask Usame for the TV's address if it is not connected; never write it down in the repo.
- **Pictures for Usame:** render composables in a Robolectric test (`GraphicsMode.NATIVE`, `captureToImage()`), as `tv/app/src/test/.../ui/components/mono/FocusedCardEdgesTest.kt` does, and save them outside the repo. Real layout size at 100% zoom is about 1185 x 667 dp (`MONO_TV_BASE_SCALE`).

Release, **only when Usame says so**:

1. Set `versionCode` and `versionName` defaults in `tv/app/build.gradle.kts` and `mobile/app/build.gradle.kts` (code = major × 10000 + minor × 100 + patch).
2. Merge to `main` and wait for green CI on that commit.
3. Usame tests the release build on the TV when the release is a big one.
4. Push the tag `vX.Y.Z` on that commit. `release.yml` reuses the green CI run, builds and signs both apps, checks the certificate and publishes. Never publish as a pre-release: the in-app updater skips those.

## 3. Where things are

Paths are under `src/main/java/tv/own/owntv/` of each module.

| What | Where |
| :-- | :-- |
| Database, sync, playlists, guide, metadata, settings, backup | `core/core/…/core/` (`database`, `sync`, `parser`, `stalker`, `epg`, `metadata`, `settings`, `backup`) |
| Live rules: names, headings, labels, plausible guide | `core/core/…/core/live/` |
| The one check before anything plays | `core/core/…/core/categorylock/PlaybackGate.kt` |
| Trending | `core/core/…/core/trending/`; TMDB lists `core/core/…/core/metadata/TmdbList.kt`, rows `tv/app/…/features/vod/mono/MonoTmdbRows.kt` |
| Player engines | `core/player-core/…/player/`: `OwnTVPlayer.kt` (6,480 lines), `LivePreviewEngine.kt` (4,327) |
| Shared look: colours, type, badges, side panel | `ui-shared/ui-shared/…/ui/shared/` |
| TV shell, tabs, global windows | `tv/app/…/features/shell/mono/`, `features/shell/host/` |
| TV pages | `tv/app/…/features/`: `home/foryou`, `live/mono`, `vod/mono`, `details`, `search`, `library`, `more` (Profile page), `settings`, `setup`, `profiles`, `epg`, `files`, `downloads` |
| TV components: new / old | `ui/components/mono/` / `ui/components/`, `ui/stage/` (`StagePopup.kt`) |
| Player on screen | `tv/app/…/player/` (`PlayerHud.kt`, `PlayerHudChrome.kt`) |
| Logo and icons | `brand/` (read `brand/README.md`) |

Longer reading, only when the task needs it: `docs/design/prime-ux-spec.md` (the look, every screen), `docs/live-rewrite-plan.md`, `docs/normalization-plan.md` (names, matching, versions), `docs/vod-performance.md`, `docs/old-ui-removal.md` (what stayed and why), `docs/design/settings-31.md`.

## 4. Known traps

- **Unused on purpose, do not delete:** in `EpgViewModel`, automatic and manual guide matching with its review list, and the catch-up helpers for days before yesterday; `ChannelDao.maxCatchupDays`. They wait for guide part 2. `SubtitleRepository.resolveForPlayback` has no caller; the player rewrite decides whether to connect it (it should bring back the last chosen subtitle) or remove it.
- **Everything that plays goes through `PlaybackGate`.** A new way to play must use it too.
- **New TV text:** `MonoText`, never `androidx.tv.material3.Text`, which cuts the bottom of Arabic letters.
- **Search fields on TV** use MonoTV's own keyboard, because the TV has no Arabic one.
- **Settings keys are shared with mobile.** Removing a row on TV must not remove the key in `core/`, and TV must ignore the stored value.
- **The FFmpeg audio decoder uses libraries from the mpv package.** Removing mpv would break it, so that part must be kept or packaged separately first.
- **Films start in mpv today, live channels in ExoPlayer** (`SettingsRepository`, the `VOD_ENGINE` and `LIVE_ENGINE` defaults).
- **Some older texts exist only in English and Arabic.** The rule is all translated languages (`AGENTS.md`); do not copy the shortcut.
- `verifyI18nLiterals` keeps a record of technical literals per module; new SQL or keys can make it fail (see `AGENTS.md`).
- Maven Central sometimes answers 429 in CI. One re-run is fine.
- An earlier trial of Qwen as reviewer gave eight remarks on PR 13, all wrong. Do not rely on it for reviews.
- Known bugs are listed in `ROADMAP.md`, "Known issues".

## 5. Next work, in order

Nothing here is started unless `git branch` or an open PR says so. Every page rewrite first shows Usame pictures. Take one item at a time.

1. **Redesign of the general windows** (exit, schedule a recording, text input, move, reminder, update). Design pictures first, no code before Usame's OK. Only four shapes: a side panel for options, a question in the middle, an input panel for text and PIN, one toast. Windows that belong to the player, setup, profiles, Library, Files or Settings change with their page, not here.
2. **TV guide part 2:** one day button, automatic matching with review, catch-up for older days, cancel a recording. The Hold-OK panel, the programme menu and the day page already have code to cancel one, so check on the TV what is missing. Then **external guide sources**: only ones whose owner clearly allows use in a free app, downloaded by the app directly, no scraping, no hosting; and the user's own XMLTV address. An uncertain match shows no guide: none is better than a wrong one.
3. **Player rewrite.** ExoPlayer first for live, films and series, with the FFmpeg audio decoder on for formats like DTS; mpv as a hidden fallback, each use logged with its reason. One player interface that does not know which engine runs. Split `OwnTVPlayer.kt`, `LivePreviewEngine.kt` and the HUD files. Then Usame tries it on real channels and films, 4K and DTS above all; only that result decides whether mpv goes. This replaces ROADMAP task 26.
4. **First-run setup and profiles.** After adding a playlist, the user chooses which categories to load; the rest is never downloaded or stored. A clear Skip loads everything. Group by prefix (AR, DE, US) only when the provider's prefixes are clear and repeated, otherwise a plain list in the provider's order; categories without a prefix go under "Other categories"; no groups for a short list. Profiles get the 20 approved expression avatars in the theme's colour (`docs/design/avatars/`); an own picture stays possible.
5. **Library**, including Files, Downloads and Recordings, and **Search**: rebuilt in `features/library/` and `features/search/`, which share their cards and rows; Usame still has to try both on the TV.
6. **Settings, from 114 rows to 31**, with one page for fixing problems and a service check page. The approved list: `docs/design/settings-31.md`. The service check page was agreed after that list and is described in the same file. Player options go only after the new player has proved itself.
7. **Performance measurements**, one round for all pages, right after the last page rewrite and before the core move; not earlier. Method: `docs/live-rewrite-plan.md`, "The one measuring round", and `docs/vod-performance.md`. An obvious slow spot in the code may be fixed earlier, without measuring.
8. **Core move, then filter, sort and versions.**
   - Move our own `core/` code into our own package, with no change in logic, tables or migrations. A report comes first.
   - One query builder for every filter and sort.
   - One card per title with all its versions on the Details page, films first (24f, 24g), then series (24h). Merge only with the same TMDB id, or the same name and year; without a year, never. The user chooses the version and can separate a wrong one.

**Later:** the remaining `ROADMAP.md` rows (10e, 10c, 10d, 14b, 25, 15b, 24d, 24i), then mobile, up to v1.0.0. Also a wish of Usame's (2026-12-23): hub rows with the newest films and series of Apple TV+, Prime Video and HBO Max, built like "New on Netflix" from PR 15. To check when it is built: services and ids differ by country, and the JustWatch credit, on the About page since v0.2.1, must still fit. Proposal, not decided: Usame picks the services, so that the hubs stay short.

## 6. Where the documents disagree

Ask Usame when a task reaches one of these; do not choose silently.

- **Series versions:** here they follow films in one block. `ROADMAP.md` has 24h as a separate, later row.
- **Catch-up player choice:** ROADMAP's guide row still lists it. The approved settings list removes it.
- **Task 26** in `ROADMAP.md` changes only the player's look. The decision of 2026-12-22 is a full rewrite.
- `ROADMAP.md` has no rows yet for the full player rewrite, the Library and Settings rewrites, external guide sources and the core move; and its version table is behind the real releases.
