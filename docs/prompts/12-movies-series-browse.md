# Task 12 🎨: Movies & Series Browse

## Prerequisites
Tasks `06` and `11` done. Approved mockup `docs/design/12-browse.png`. Read `docs/ui-refactor-guide.md`. Restyle the existing screen in place, keeping its ViewModel; it must work in both shells.

## Layout
- Top: category pills (provider categories) and the filter bar from Task 06 (`All · 6.0+ · 7.0+ · 7.5+ · 8.0+` with the IMDb badge) plus sort (`Recently added · Highest rated · A–Z · Year`).
- Below: a `LazyVerticalGrid` of `PosterCard`s (5–6 columns at 1080p), paged from SQLite.
- The focused card's title, year and rating show in a small info strip above the grid (debounced).

## Rules
- All filtering and sorting stay in SQLite (Task 06); never sort the full library in memory.
- Filter and sort choices are remembered per tab and per profile.
- Empty result: `EmptyState` with a one-click "Reset filters" button.
- Up from the first grid row goes to the filter bar, then to the tabs.

## Verification
- Libraries with 10,000+ items: holding Down stays smooth, focus never gets lost after changing a filter.
- Screenshots in `docs/design/after/12-*.png`.
- When the last step of this task is done, tell the owner Task `12` is ready to be marked `✅ منجز` in `ROADMAP.md`.
