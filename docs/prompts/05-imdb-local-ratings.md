# Task 05: Zero-Overhead Local IMDb Ratings Integration

## Allowed in `core/`
This task may change `core/` for: a Room migration **58 → 59** that adds new tables (no changes to existing tables), the Xtream parser change below, the IMDb import worker and repository, and the badge resources. Add the migration to `OwnTVDatabaseMigrationTest` like the existing ones.

## Architecture Requirements (Strict Low-RAM / Low-Storage Design)
1. **Official Dataset Streaming Parser:**
   - Fetch IMDb's official public dataset: `https://datasets.imdbws.com/title.ratings.tsv.gz`.
   - Stream-parse line-by-line directly through `GZIPInputStream` (zero full-file buffering in RAM).
   - Keep only entries with `>= 100` votes during streaming. (Do not add a "keep if in library" exception: most library items only get their `imdb_id` later, when TMDB details are fetched lazily, so that check would miss them.)
   - IMDb datasets are licensed for personal and non-commercial use only; keep MonoTV non-commercial.
2. **Compact Integer SQLite/Room Storage:**
   - Store `imdb_id` stripped of `"tt"` as `INTEGER PRIMARY KEY` (e.g., `tt0111161` -> `111161`).
   - Store `rating_x10` as `INTEGER` (`8.7` -> `87`) and `votes` as `INTEGER`.
   - Write into a staging table in batched transactions and perform an atomic swap so active UI reads never lock or stutter.
3. **Background Sync Policy:**
   - Schedule via `WorkManager` every **7–14 days** on Wi-Fi/unmetered network with low priority.
   - NEVER block app startup or foreground navigation; provide an optional manual "Refresh IMDb ratings" action in Settings.
4. **ID Resolution & Fallback:**
   - New table `media_external_ids` (`sourceId`, `contentType` MOVIE/SERIES, `streamId`, `tmdbId`, `imdbId`), keyed like the existing content tables; existing tables stay untouched.
   - **Provider IDs first:** `XtreamClient` currently skips the `tmdb` / `tmdb_id` fields that many panels send in `get_vod_streams` and `get_series`. Parse them (and `imdb` / `imdb_id` when present; Stalker already reads `rating_imdb`) and store them in `media_external_ids` during sync.
   - **Lazy TMDB:** when TMDB details are fetched for the detail screen, the provider already reads `external_ids.imdb_id`; save it to `media_external_ids`.
   - **Background resolver:** items with a `tmdbId` but no `imdbId` are resolved slowly in the background (TMDB `/external_ids`), **only when the user has their own TMDB key or self-host URL**, only on unmetered network while idle/charging-equivalent (TV: any time the app is in the background), max ~1 request per second and a daily cap of a few thousand. Never runs without a key; never runs through a shared worker.
   - **Fallback:** If no `imdb_id` match exists, fall back to the TMDB or provider rating.
   - Works for every source type (Xtream, M3U, Stalker, Jellyfin): code must not assume the owner's provider sends any particular field.
5. **UI Presentation (Monochrome Brand Badges — No Star Icons):**
   - **Reuse `RatingLabel` from `ui-shared/` (built in Task `08c`):** `RatingLabel` does not exist yet prior to `08c`. Task `08c` builds the shared plain-text `RatingLabel` component in `ui-shared/`, and this task reuses it across cards and detail screens rather than creating a second rating implementation in `tv/` or `mobile/`.
   - Replace star icons (`★`) on media cards and detail screens with a crisp, compact **monochrome vector IMDb badge** (rounded pill/tag matching the app's soft-corner UI and inheriting the active theme's foreground/accent color via tinting—never hardcode bright IMDb yellow).
   - Pair the monochrome `IMDb` vector mark directly beside the numeric score (e.g., `[IMDb] 8.4`).
   - **Honest Fallback Styling:** When falling back to a TMDB or provider score (no IMDb match), display a matching monochrome `TMDB` (or minimal source) pill instead—never attach the `IMDb` mark to non-IMDb ratings.
   - Keep the vector badge lightweight (static `VectorDrawable` tinted with theme color/alpha) with zero extra shadows or layout overhead on cards.

## Verification
- Confirm streaming import maintains low memory overhead and finishes cleanly in background.
- Confirm local lookups add zero visible frame drops during D-pad scrolling.
- When the last step of this task is done, tell the owner Task `05` is ready to be marked `✅ منجز` in `ROADMAP.md`.
