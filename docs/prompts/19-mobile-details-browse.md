# Task 19 🎨: Mobile — Details & Movies/Series Browse

## Prerequisites
Tasks `11`, `12` and `18` done. Read `docs/ui-refactor-guide.md` ("Mobile adaptation"). Restyle the existing mobile screens in place, keeping their ViewModels; they must work in both mobile shells. Mockups: `docs/design/19-*-mobile.png`, or the approved TV mockups plus the adaptation rules.

## Details (same content and actions as TV Task 11)
- Portrait: backdrop at the top fading into the background, then title or title logo, metadata line with rating badge, primary Play/Resume button full width, secondary actions (Start over, Favourite, Trailer) as icon buttons, overview with "More", then Cast and More like this rows.
- Series: season selector (pills or a dropdown sheet) and an episode list; scroll starts at the next unwatched episode.
- Landscape and tablets: two-column layout (artwork left, info right).

## Browse (same filters, sort and SQLite queries as TV Task 12)
- Category pills and a filter/sort button that opens a bottom sheet with the rating filter (IMDb badge) and sort options.
- Poster grid: 3 columns portrait, 5–6 landscape and tablets; paged from SQLite.
- Filter and sort remembered per tab and profile, shared with the same profile on TV where the settings storage allows.
- Empty result: `EmptyState` with "Reset filters".

## Verification
- Large libraries scroll smoothly; filters apply without jumps or lost scroll position.
- Opening details and going Back returns to the same grid position.
- Screenshots in `docs/design/after/19-*.png`.
- When the last step of this task is done, tell the owner Task `19` is ready to be marked `✅ منجز` in `ROADMAP.md`.
