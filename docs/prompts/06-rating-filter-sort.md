# Task 06: SQLite-Backed Rating Filter & Sort (Movies & Series)

## Prerequisite
Requires Task `05` (`05-imdb-local-ratings.md`) to be completed.

## Allowed in `core/`
A Room migration **59 → 60** that adds `effective_rating_x10` (`INTEGER`) and `rating_source` (`TEXT`) to `movies` and `series` with composite indexes `(sourceId, effective_rating_x10, nameKey)` and `(categoryId, effective_rating_x10, nameKey)`, plus the DAO queries and the code that keeps the columns up to date. MonoTV is an independent fork, so adding columns here is preferred over a separate table: sorting through a JOIN would be slower on weak TVs. Add the migration to `OwnTVDatabaseMigrationTest`.

## Tasks
1. **Indexed Database Columns:**
   - Store each media item's resolved effective rating (`effective_rating_x10`) and rating source (`IMDB`, `TMDB`, `PROVIDER`, `NONE`) in the new columns.
   - Keep them synced whenever library items, `media_external_ids` or local IMDb ratings change, in batched background updates (never on the UI thread).
   - The existing provider `rating` column and its indexes stay as they are.
2. **Pure SQLite Filtering & Sorting:**
   - Perform all rating filtering (`WHERE effective_rating_x10 >= :minRating`) and sorting (`ORDER BY effective_rating_x10 DESC`) inside SQLite queries—NEVER filter or sort full libraries in RAM.
   - Push unrated items (`NULL` / `0`) to the bottom when sorting by highest rated.
3. **TV / D-Pad Friendly UI:**
   - Add a clean rating filter control (e.g., `All`, `6.0+`, `7.0+`, `7.5+`, `8.0+`) paired with the **monochrome IMDb vector icon** (no star icons) and a `Highest Rated` sort option on both Movies and Series screens.
   - Ensure seamless D-pad focus traversal, preserved focus state, and clear visual feedback when a filter is active (including an empty-state message with a one-click reset button if no items match).

## Verification
- Test filtering and sorting on large libraries with zero UI lag or D-pad stutter.
- When the last step of this task is done, tell the owner Task `06` is ready to be marked `✅ منجز` in `ROADMAP.md`.
