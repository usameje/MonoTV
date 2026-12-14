# Task 10 🎨: Home — "For you"

## Prerequisites
Tasks `06` and `09` done. Approved mockup `docs/design/10-home.png`. Read `docs/ui-refactor-guide.md`.

## Starting point
The current TV Home (`features/home`: `HomeScreen`, `HomePager`, `HomeViewModel`, `HomeGuideSlice`) already has a hero pager and rows (Continue movies/series, favourite channels/movies/series, recent channels, Now trending, On now) with per-profile row settings. **Restyle and extend it in place**; keep the per-profile row settings working.

## Layout
1. **Hero (`BackdropHero`):** rotates through up to 5 featured titles (recently added and highly rated movies/series that have a backdrop). Buttons: Play/Resume and More info. The backdrop follows the focused item in the rows below, debounced 200ms.
2. **Rows (`ContentRow`), default order, hidden when empty (existing per-profile row settings can still hide or reorder them):**
   - Continue watching (movies and episodes with saved progress; landscape cards with a progress bar)
   - Favourite channels (`ChannelCard` with the current programme)
   - Recently added movies
   - Recently added series
   - Top rated (uses `effective_rating_x10` from Task 06)
   - One row per favourite genre the profile watches most (max 2)
3. Every row ends with "See all", which opens the matching browse screen (Task 12) or the Live tab.

## Data
All rows come from local data (Room / existing repositories) plus cached TMDB metadata. No new network calls while scrolling. Extend the existing `HomeViewModel` so each row is its own flow and one slow row never blocks the others. Rows that need TMDB (hero backdrops, Now trending) must degrade gracefully when the user has no TMDB key: use provider artwork, or hide the row.

## States
Skeleton hero and rows while loading; a friendly empty state with a "Go to Live TV" button when the library is empty.

## Verification
- Holding Right in any row and Down through all rows stays smooth on the Fire TV.
- Resume from Continue watching starts at the saved position.
- Screenshots in `docs/design/after/10-*.png`.
- When the last step of this task is done, tell the owner Task `10` is ready to be marked `✅ منجز` in `ROADMAP.md`.
