# Task 18 🎨: Mobile — Components, Navigation Shell & Home

## Prerequisites
Tasks `08`, `09` and `10` done (TV shell and Home exist). Read `docs/ui-refactor-guide.md`, especially "Mobile adaptation". Mockup: `docs/design/18-home-mobile.png`, or the approved TV mockups plus the adaptation rules.

## Step 1: Mobile components (in `mobile/`, package `tv.own.owntv.mobile.ui.components.mono`)
Built on the `ui-shared/` tokens with `MonoTheme(Mobile)`, stateless, with previews:
`PressableCard` (ripple + subtle press scale), `PosterCard`, `LandscapeCard`, `ChannelCard`, `ContentRow` (horizontal, snapping), `BackdropHero` (swipeable pager), `PillButton`, `BottomNavBar`, `MonoTopBar`, `EmptyState`, `ErrorState`. Same names and parameters as the TV components where possible.

## Step 2: Shell
- No switch and no `useNewUi` setting: the new shell replaces the old navigation when this task is finished. Until then it is built and tested on its branch.
- `MonoShell`: `MonoTopBar` (logo, avatar, settings) + content + `BottomNavBar` with **For you · Live · Movies · Series · Library**, search icon in the top bar. Tabs host the **existing** mobile screens; Library and Live group the other sections exactly like TV Task 09, so nothing becomes unreachable.
- Edge-to-edge with correct system insets; Back follows Android rules (previous tab, then For you, then exit).

## Step 3: Home "For you"
Restyle the existing mobile Home (`HomeScreen`, `TrendingHero`, `HomeViewModel`) in place to match TV Task 10: same rows, order and data. Share the row logic with TV through `ui-shared/` only if the two ViewModels really do the same thing:
- Hero pager at the top (16:9), then Continue watching, Favourite channels, Recently added movies, Recently added series, Top rated, favourite genres.
- Pull-to-refresh; skeletons while loading; same empty state.

## Verification
- Both apps build; TV Home is unchanged.
- On a phone: portrait and landscape, touch only, smooth horizontal and vertical scrolling, Continue watching resumes at the saved position.
- Screenshots in `docs/design/after/18-*.png`.
- When the last step of this task is done, tell the owner Task `18` is ready to be marked `✅ منجز` in `ROADMAP.md`.
