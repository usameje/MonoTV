# Task 11 🎨: Details Screen (Movies & Series)

## Prerequisites
Task `09` done. Approved mockup `docs/design/11-details.png`. Read `docs/ui-refactor-guide.md`. Restyle the existing screen in place, keeping its ViewModel; it must work in both shells.

## Movie
- Full-screen static backdrop with a left-to-right gradient scrim.
- Title (TMDB title logo when available, otherwise text), metadata line: year · runtime · genres · rating badge · age rating.
- Overview (max 4 lines, "More" opens the full text in a dialog).
- Buttons: **Play / Resume** (shows remaining time), **Start over** (only when progress exists), **Favourite**, **Trailer** (only if a trailer URL exists; opens externally, never autoplays).
- Rows below: Cast (TMDB, photos), More like this (same genre from the local library only).

## Series
- Same header, with **Resume S1 E3**-style primary button.
- Season pills + episode list (landscape cards: still image, number, title, runtime, progress bar, watched mark).
- Focus starts on the next unwatched episode.

## Data & rules
- Reuse existing repositories; TMDB details fetched lazily and cached (Task 05 already stores `imdb_id`).
- Works without TMDB data (no key): fall back to provider poster, title and plot, and hide Cast.

## Verification
- Opening details from Home and from browse screens, Back returns to the same focused card.
- Series with 10+ seasons and 50+ episodes scroll smoothly.
- Screenshots in `docs/design/after/11-*.png`.
- When the last step of this task is done, tell the owner Task `11` is ready to be marked `✅ منجز` in `ROADMAP.md`.
