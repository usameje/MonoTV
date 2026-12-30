# MonoTV handoff

Updated 2026-12-30 for the next coding agent. Read `AGENTS.md` first; its rules win. A point marked **[check]** is not confirmed yet.

## 1. Where the project stands

- **Latest release on `main`:** **v0.4.0** (`5b082811`, 2026-12-29, PR #39). Released history: `v0.1.0`–`v0.1.2`, `v0.2.0`–`v0.2.3`, `v0.3.0`, `v0.3.1`, `v0.3.2`, `v0.4.0`.
- **Completed between v0.2.2 and v0.4.0 (PRs #23–#39):**
  - **First-screen & visual polish (#23, #24, #28, #30):** Dark TMDB title logos turned white on TV (`DarkLogoTransformation`); `FirstScreenGate` for For you, Movies, and Series hubs (no piece-by-piece loading, 4 s cap); 7 larger posters per row; watched threshold at 90%; faster channel quality badges; Movies/Series hero trailers on all slides; Related row fetches missing posters/ratings.
  - **Full player rewrite & simplification (v0.3.0–v0.3.2, #26, #29, #36):** Unified `PlaybackEngine` and `PlayerVideoSurface` across `core/`, `tv/`, and `mobile/`; decomposed `OwnTVPlayer`, `LivePreviewEngine`, and TV HUD into `< 600`-line collaborators; **ExoPlayer primary for Live & VOD** with FFmpeg audio decoder on by default and hidden mpv fallback logging (`MpvFallbackLog`); Mono Player HUD v2 with readable bottom scrims, LTR timeline/controls, live frame-preview VOD scrubbing, unified Audio & Subtitles panel, single channel/category list, and Live `On now` / `Info` / `Schedule` shelf. Multiview, mini player, and audio-only are removed from TV (mobile keeps them).
  - **Favourite categories (#27):** Hold-OK favourite categories across Live TV, Movies, and Series.
  - **General windows (#32):** Unified look, icon set, app on-screen keyboard, and background app updates.
  - **Library & Search (#33, #34):** Rebuilt in `features/library/` (My List, History incl. channels, Downloads, Recordings, Files) and `features/search/` (shared cards/rows, recent searches + trending before typing).
  - **Channel logos & provider badges (#35):** Automatic resolution (`iptv-org` → provider → `picons` → channel name) and clean provider colon-prefix badges.
  - **Settings, Profiles & Start Screen (#37, #38, #39):** Instant in-place app language switch (zero flicker); rebuilt TV Settings with side menu, Service check ("Fix problems"), unified Categories & hidden page (one-press unhide), theme live preview, 12/24h clock; Weather and TV engine/decoder settings removed; 20 theme-coloured profile avatars (TV + mobile) and "Who is watching?" start screen.
- **Active branch in progress (`feature/sports-redesign`, off `main` `5b082811`):**
  - ✅ Step 1 (`core/sports/`, `52a73bf8`): `Team.color`, `alternateColor`, `Match.leagueLogoUrl` (dark preferred), `StandingsRow.noteColor`, cache + `EspnVisualFieldsTest`.
  - ✅ Step 2 (`ui-shared/sports/`, `f0626f60`): `SportsCardColors.kt` + `SportsVisualsTest`.
  - 🟡 Step 3A (`tv/features/sports/mono/`, `ad7b2dd3` + local fixes): Mono Sports hub, hero, diagonal matchup cards, tiles, and match side panel — undergoing TV visual verification before commit.
  - ⬜ Step 3B (`tv/`): `MonoSportsLeagueScreen` (with Top 6 standings & `noteColor`), full standings table, `SportsMatchScreen`, `SportsTeamScreen`, `SportsCalendarScreen`, `SportsFilterPanel`, `SportsPlayerParts`.
- **Database version:** 64 (unchanged since v0.2.0).

| Part of the TV app | State |
| :-- | :-- |
| Tabs & shell, For you, Live (Home, search, guide part 1, favourite categories), Movies & Series hubs & grids, Details, Trailer player, Hold-OK panels, One Toast | **New** |
| Player engine (`PlaybackEngine`, ExoPlayer primary + FFmpeg audio + hidden mpv fallback) & TV Player HUD | **New** (Multiview, mini player, and audio-only removed from TV; music player still old) |
| General windows (exit, reminder, add/sync source, schedule recording, catch-up times, move, folders, text/PIN input, updates) | **New** |
| Library (My List, History, Downloads, Recordings, Files) & Search (with Trending/Recent) | **New** |
| Settings (all pages, Service check, Categories & hidden, Customize), Profiles (20 avatars), "Who is watching?" | **New** |
| Channel logos (`iptv-org` → provider → `picons`) & provider prefix badges | **New** |
| Sports (settings page is new; main screens on `feature/sports-redesign`) | **In progress** |
| First-run setup (category picker on adding playlist) | **Old** |
| TV guide part 2 (day sheet, auto-match review, older catch-up, external XMLTV) | **Not built yet** |

Jellyfin and the old TV dock interface are removed. **Mobile** still uses its old UI (internally migrated to `PlaybackEngine`, `EXO_FIRST`, and 20 avatars); it only has to build and pass its checks until Phase 5.

## 2. Build, test, install, release

Check commands and Gradle rules: `AGENTS.md`, "Checks". `core/`, `ui-shared/`, `tv/` and `mobile/` are four separate Gradle projects; the apps include the other two as composite builds. One shared version list: `gradle/libs.versions.toml`.

Run Gradle **sequentially** with capped heap and stop daemons between modules and at the end:

```sh
./gradlew --no-parallel -Dorg.gradle.jvmargs=-Xmx2g :app:assembleDebug :app:testDebugUnitTest --console=plain
./gradlew --stop
```

(For `assembleRelease` / `lintRelease` in `tv/`, run them as separate invocations with `-Xmx3g` if needed.)

- Result: `tv/app/build/outputs/apk/debug/app-debug.apk`, package `dev.usameje.monotv.debug` (coexists beside the release app with separate data).
- Install without opening: `timeout 180 <sdk.dir>/platform-tools/adb install --no-streaming -r <apk>`. Ask Usame for the TV's address if it is not connected; **never write it down in the repo**.
- **Pictures for Usame:** render composables in a Robolectric test (`GraphicsMode.NATIVE`, `captureToImage()`), as `FocusedCardEdgesTest.kt` does, and save them outside the repo. Real layout size at 100% zoom is ~1185 × 667 dp (`MONO_TV_BASE_SCALE`).

Release, **only when Usame says so**:

1. Set `versionCode` and `versionName` defaults in `tv/app/build.gradle.kts` and `mobile/app/build.gradle.kts` (code = major × 10000 + minor × 100 + patch), and update `CHANGELOG.md`.
2. Merge to `main` and wait for green CI on that commit.
3. Usame tests the release build on the TV for major releases.
4. Push tag `vX.Y.Z` on that commit. `release.yml` reuses the green CI run, signs both apps, and publishes as a normal GitHub Release (never pre-release: the in-app updater skips pre-releases).

## 3. Where things are

Paths are under `src/main/java/tv/own/owntv/` of each module.

| What | Where |
| :-- | :-- |
| Database, sync, playlists, guide, metadata, settings, backup, logos | `core/core/…/core/` (`database`, `sync`, `parser`, `stalker`, `epg`, `metadata`, `settings`, `backup`, `logos`, `sports`) |
| Live rules: names, headings, labels, plausible guide | `core/core/…/core/live/` |
| Single playback check | `core/core/…/core/categorylock/PlaybackGate.kt` |
| Trending & TMDB lists | `core/core/…/core/trending/`, `core/core/…/core/metadata/TmdbList.kt`, `tv/app/…/features/vod/mono/MonoTmdbRows.kt` |
| Player engines (`PlaybackEngine`) | `core/player-core/…/player/` (`OwnTVPlayer`, `LivePreviewEngine`, `VodExoBridge`, `MpvFallbackLog`, decomposed `< 600`-line collaborators) |
| Shared look: colours, type, badges, side panel, sports colours | `ui-shared/ui-shared/…/ui/shared/` (`theme`, `text`, `components`, `sports`, `epg`) |
| TV shell, tabs, global windows | `tv/app/…/features/shell/mono/`, `features/shell/host/` |
| TV pages | `tv/app/…/features/`: `home/foryou`, `live/mono`, `vod/mono`, `details`, `search`, `library`, `settings`, `profiles`, `sports/mono`, `setup`, `epg` |
| TV components | `ui/components/mono/` (new) / `ui/components/`, `ui/stage/` (legacy remnants) |
| Player HUD | `tv/app/…/player/` (`PlayerHud.kt` and split HUD files) |
| Logo and icons | `brand/` (read `brand/README.md`) |

Longer reading when needed: `docs/design/prime-ux-spec.md`, `docs/live-rewrite-plan.md`, `docs/normalization-plan.md`, `docs/vod-performance.md`, `docs/old-ui-removal.md`, `docs/design/settings-31.md`.

## 4. Known traps

- **Unused on purpose, do not delete:** in `EpgViewModel`, automatic and manual guide matching with its review list and older catch-up helpers; `ChannelDao.maxCatchupDays` (waiting for guide part 2). `SubtitleRepository.resolveForPlayback` still has 0 callers — decide whether to wire it (restore last chosen subtitle) or remove it.
- **Everything that plays goes through `PlaybackGate`.**
- **New TV text:** `MonoText` only — never `androidx.tv.material3.Text` (clips Arabic descenders). Use `TextDirection.Content` and `.westernDigits()`.
- **File size limits:** keep new/rewritten `.kt` files `< 600` lines and functions `< 60` lines (`PlayerHud.kt` is near 600 lines — extract before adding).
- **Search & text input on TV:** use MonoTV's own keyboard (TV has no Arabic keyboard).
- **Settings keys are shared with mobile:** removing a row on TV must not remove the key in `core/`; TV ignores unused keys.
- **FFmpeg audio decoder uses `.so` libraries packaged with `libmpv`:** do not remove `libmpv` until those native libraries are packaged independently.
- **Translations:** every new user-visible string must cover all shipped locales (28 locales in `tv/app/src/main/res/values*/strings.xml`), not EN/AR only. Keep `hardcoded_baseline.txt` clean and pass all 4 Python i18n scripts in `tv/` plus `:core:verifyI18nLiterals` when touching `core/`.
- **Both apps are dark-only**; remaining light-theme code goes away as legacy screens are retired.
- Known bugs and maintenance items are tracked in `ROADMAP.md`.

## 5. Next work, in order

Take one item at a time. Every new/redesigned screen shows Usame pictures (or TV debug verification) before merging.

1. **Finish Sports redesign on TV (`feature/sports-redesign`):** verify Phase 3A visual fixes on TV and commit, then build Phase 3B (`MonoSportsLeagueScreen` + Top 6 standings with `noteColor`, full standings table, `SportsMatchScreen`, `SportsTeamScreen`, `SportsCalendarScreen`, `SportsFilterPanel`, `SportsPlayerParts`), test on TV, and merge.
2. **First-run setup & remaining TV gaps:**
   - First-run category picker after adding a playlist (only selected categories are downloaded/stored; clear Skip loads all; group by repeated prefixes like AR/DE/US with "Other categories", plain list if no clear prefixes or short list).
   - Audit remaining `StagePopup` remnants (part 3b), Task 02 About text/credits check, and legacy music player (if still needed).
3. **TV guide part 2 & external XMLTV sources:** one day button, automatic matching with review, older catch-up, confirm cancel-recording flow on TV, and direct legal XMLTV sources + user's own XMLTV URL (no scraping, no hosting; uncertain match shows no guide).
4. **Optional For you / Details UX polish (before or after `core/`):** `10e` (Hold-OK parity on For you), `10c` (numbered Top 10 + "Because you watched"), `10d` ("My List" row on For you), `25` ("Collections" row on movie details), `15b` (design system consolidation & screenshot tests), and streaming-service hub rows (Apple TV+, Prime Video, HBO Max — proposal, undecided).
5. **The one performance measuring round (`04a`, `04b`):** run right after the last TV page rewrite and before the `core/` move, following `docs/live-rewrite-plan.md` and `docs/vod-performance.md` (and extend `FirstScreenGate` to Level 2 grids & Details if needed).
6. **Core move, Query Builder, Versions & EPG accuracy:**
   - Move MonoTV's `core/` code into its own package (report first; zero logic/table/migration changes).
   - Unified Query Builder for every filter and sort (fixes slow "All", custom-category Date added sort, and in-category search sort).
   - Title versions: one card per title with version picker & "Separate" — films (`24f`, `24g`) then series (`24h`), plus unified channel key (`24i`) and remaining `24d` items (`0.8` no-year cap, lazy re-validation).
   - EPG accuracy (`docs/epg-logo-investigation`): automatic Xtream `xmltv.php`, guide auto-refresh on by default, `server_info.timezone` fallback, prefer short EPG when stored guide > 1 day old, apply guide shift to Sports and recordings, duplicate `epg_channel_id` warning.
   - Address open bugs: TV ↔ Mobile local sync (`sync error`), `resolveForPlayback`, rename `owntv-backup.own`, decide on keeping/removing `mpv` based on `MpvFallbackLog` field testing.
7. **Phase 5 & 6 — Mobile App (`18`–`21`, `22`) & `v1.0.0` (`17`):** move `MonoVodHubViewModel` logic to a shared place first, build the matching Mono UI for Mobile, remove the old mobile UI, run final performance audit, and ship **v1.0.0**.
