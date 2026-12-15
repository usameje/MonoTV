# Task 08c: TV Components, `MonoLogo`, `RatingBadge`, Shared Formatters & Debug Gallery

## Prerequisites
Task `08` is done (`ui-shared/` tokens, themes, and font are wired into `tv/` and `mobile/`). Read `docs/ui-refactor-guide.md`.

## Step 1: Shared UI components & formatters (in `ui-shared/`)
1. `MonoLogo` (the `mono▸tv` vector from `brand/`, play triangle tinted by `accent`).
2. `RatingBadge` (monochrome IMDb/TMDB badges; move existing badge code here if it lives in one app, do not duplicate).
3. Move clearly shared, low-risk formatters (durations, dates, ratings) and small UI models into `ui-shared/` rather than duplicating existing ones in `tv/` and `mobile/`. Leave ViewModels where they are. One move per commit; both apps must build after each.

## Step 2: TV components (in `tv/`, package `tv.own.owntv.ui.components.mono`)
Stateless composables with previews, built on `ui-shared/` tokens and TV scaling:
1. `FocusableCard`: the shared focus treatment (`graphicsLayer` scale + accent border via `drawWithCache`).
2. `PosterCard` (2:3) and `LandscapeCard` (16:9) with title, year and rating badge; skeleton state.
3. `ChannelCard`: logo, channel name, current programme and progress bar.
4. `ContentRow`: titled `LazyRow` with stable keys, focus restore and a trailing "See all" card.
5. `BackdropHero`: static backdrop with a gradient scrim, title (or TMDB title logo), metadata line, primary and secondary pill buttons; debounced image changes.
6. `PillButton`, `TabBar`, `EmptyState`, `ErrorState`.

Mobile components are built in Task 18, on the same tokens.

## Step 3: Debug component gallery
A debug-only "Component gallery" screen in `tv/` (More → Developer) showing every component in every state, focusable with the remote.

## Verification
- `ui-shared/`, `tv/`, and `mobile/` build and pass tests/lint; existing screens look and behave as before (the new components are only used from Task 09 on).
- Gallery tested on the Fire TV: focus visible on every component, smooth scrolling in rows.
- Screenshots in `docs/design/after/08-gallery-*.png`.
- When the last step of this task is done, tell the owner Task `08c` is ready to be marked `✅ منجز` in `ROADMAP.md`.
