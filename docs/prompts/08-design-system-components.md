# Task 08: Shared Design System (`ui-shared/`) & TV Components

## Prerequisites
Tasks `04b` and `07` are done. Read `docs/ui-refactor-guide.md` and `docs/reports/07-ui-architecture-audit.md`.

## Step 1: Preparatory extractions
Apply the small extractions listed at the end of the 07 report, one commit each. Behaviour of both old UIs must not change.

## Step 2: Create `ui-shared/`
1. New Gradle project at the repo root: `ui-shared/` (Android library, Kotlin, Compose). Wire it into `tv/settings.gradle.kts` and `mobile/settings.gradle.kts` with `includeBuild("../ui-shared")`, the same way `core/` is wired. Keep its versions aligned with `tv/` and `mobile/` (same Kotlin, AGP and Compose BOM).
2. Add it to the release workflow so CI builds it before both apps.
3. Move into it only clearly shared, low-risk code from the 07 report's list: formatters (durations, dates, ratings) and small UI models. Leave ViewModels where they are for now. One move per commit; both apps must build after each.

## Step 3: Tokens & theme (in `ui-shared/`, package `tv.own.owntv.ui.shared.theme`)
- `MonoColors` read from the active theme (background, surface, surfaceVariant, accent, onBackground, onSurfaceMuted).
- `MonoType` with Readex Pro and **two scales** (`MonoType.Tv`, `MonoType.Mobile`) from the guide.
- `MonoShapes` (8/12/16/24/pill) and `MonoSpacing` (4-point scale; `tvSafeArea`, `mobileMargins`).
- `MonoTheme(formFactor) { }` wrapper providing all of the above.
- `MonoLogo` (the `mono▸tv` vector, play triangle tinted by accent) and `RatingBadge` (reuse Task 05's IMDb/TMDB badges; move them here if they live in one app).

## Step 4: TV components (in `tv/`, package `tv.own.owntv.ui.components.mono`)
Stateless composables with previews:
1. `FocusableCard`: the shared focus treatment (graphicsLayer scale + accent border via `drawWithCache`).
2. `PosterCard` (2:3) and `LandscapeCard` (16:9) with title, year and rating badge; skeleton state.
3. `ChannelCard`: logo, channel name, current programme and progress bar.
4. `ContentRow`: titled `LazyRow` with stable keys, focus restore and a trailing "See all" card.
5. `BackdropHero`: static backdrop with a gradient scrim, title (or TMDB title logo), metadata line, primary and secondary pill buttons; debounced image changes.
6. `PillButton`, `TabBar`, `EmptyState`, `ErrorState`.

Mobile components are built in Task 18, on the same tokens.

## Step 5: Gallery
A debug-only "Component gallery" screen in `tv/` (Settings → Developer) showing every component in every state, focusable with the remote.

## Verification
- Both apps build and look and behave as before (the new components are only used from Task 09 on).
- Gallery tested on the Fire TV: focus visible on every component, smooth scrolling in rows.
- Screenshots in `docs/design/after/08-gallery-*.png`.
- When the last step of this task is done, tell the owner Task `08` is ready to be marked `✅ منجز` in `ROADMAP.md`.
