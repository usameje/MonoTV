# Task 21 🎨: Mobile — Search, Settings, Profiles & About

## Prerequisites
Tasks `14`, `15` and `18` done. Read `docs/ui-refactor-guide.md` ("Mobile adaptation"). Restyle the existing mobile screens in place, keeping their ViewModels; they must work in both mobile shells. Mockups: `docs/design/21-*-mobile.png`, or the approved TV mockups plus the adaptation rules.

## Search (same engine as TV Task 14)
- Search field in the top bar with the system keyboard (Arabic and English); results update as you type (debounced 300ms) in the same groups: Channels · Movies · Series · Programmes on now.
- Recent searches per profile before typing, with a clear option.

## Settings, Profiles & About (same sections and storage as TV Task 15)
- Phone: a single list of sections that opens each section as its own screen. Tablet/landscape: two-pane like TV.
- Appearance: the same theme picker with live previews, and the "New interface" switch (kept until Task 22).
- Profiles: picker and editor restyled; About with `MonoLogo` and "Based on OwnTV (GPL-3.0) by ahXN00".

## Verification
- Every setting saves and applies exactly as in the old mobile UI.
- Search returns the same results as on TV for the same query.
- Screenshots in `docs/design/after/21-*.png`.
- When the last step of this task is done, tell the owner Task `21` is ready to be marked `✅ منجز` in `ROADMAP.md`.
