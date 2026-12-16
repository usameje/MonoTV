# Task 08c: TV Components, `MonoLogo`, `RatingLabel`, Shared Formatters & Debug Gallery

## Prerequisites
Task `08` is done (`ui-shared/` tokens, themes, and font are wired into `tv/` and `mobile/`). Read `docs/ui-refactor-guide.md`.

## Step 1: Shared UI components & formatters (in `ui-shared/`)
1. `MonoLogo` (the `mono▸tv` vector from `brand/`, play triangle tinted by `accent`).
2. `MonoText` (lives in `ui-shared/` because `RatingLabel` needs it): see the text rule in Step 2.
3. `RatingLabel` (one plain line, "2025 · IMDb 8.9": no border, background, brand logo or star icons). **`RatingLabel` does not exist yet in either app** — Task `08c` builds it in `ui-shared/`, and Task `05` reuses it.
4. Move clearly shared, low-risk formatters (durations, dates, ratings) and small UI models into `ui-shared/` rather than duplicating existing ones in `tv/` and `mobile/`. Leave ViewModels where they are. One move per commit; both apps must build after each.

### Existing code to move or reuse
- **Wordmark (`MonoLogo`):**
  - `tv/app/src/main/java/tv/own/owntv/ui/components/BrandLockup.kt` (`BrandMark`, `Wordmark`, `BrandLockup`)
  - `mobile/app/src/main/java/tv/own/owntv/mobile/ui/components/Brand.kt` (`BrandMark`, `Wordmark`)
  - `tv/app/src/main/res/drawable/monotv_wordmark.xml`
  - `mobile/app/src/main/res/drawable/monotv_wordmark.xml`
- **Formatters:**
  - `tv/app/src/main/java/tv/own/owntv/features/home/HomeRowText.kt` (`durationText`, `timeLeftText`)
  - `tv/app/src/main/java/tv/own/owntv/features/shell/components/VodStage.kt` (`vodRating`)
  - `tv/app/src/main/java/tv/own/owntv/ui/format/NumberFormat.kt` (`localizedInteger`, `localizedDecimal`, etc.)
  - `tv/app/src/main/java/tv/own/owntv/ui/format/TimeFormat.kt` (`formatSystemTime`, `formatBestDate`, `formatBestDateTime`, etc.)
  - `tv/app/src/main/java/tv/own/owntv/ui/components/CountFormat.kt` (`formatCount`)
  - `mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/home/HomeText.kt` (`durationText`, `timeLeftText`, `formatCount`, `formatYear`, `formatRating`, etc.)
- **RatingLabel:** Does not exist yet; built in `ui-shared/` here in `08c` and reused by Task `05`.

## Step 2: TV components (in `tv/`, package `tv.own.owntv.ui.components.mono`)
Stateless composables with previews, built on `ui-shared/` tokens and TV scaling.

> **Text rule:** New TV components must **not** use `androidx.tv.material3.Text` — it unconditionally appends `CompositingStrategy.Offscreen`, which hard-clips Readex Pro Arabic descenders (dots under final `ي`, bowls of `ج`/`ح`/`ع`/`م`) and shadows at `0.250 em` below the baseline. Build `MonoText` on `androidx.compose.foundation.text.BasicText` (`overflow = TextOverflow.Visible`) and use `MonoText` in every new TV component.

1. `MonoText` (in `ui-shared/`, not this package): `BasicText` wrapper wired to `MonoTheme` typography and colors, `TextOverflow.Visible` by default, no line-height trimming, used by all new TV components.
2. `FocusableCard`: the shared focus treatment (`graphicsLayer` scale + accent border via `drawWithCache`).
3. `PosterCard` (2:3) and `LandscapeCard` (16:9) with title, year and rating label; skeleton state.
4. `ChannelCard`: logo, channel name, current programme and progress bar.
5. `ContentRow`: titled `LazyRow` with stable keys, focus restore and a trailing "See all" card.
6. `BackdropHero`: static backdrop with a gradient scrim, title (or TMDB title logo), metadata line, primary and secondary pill buttons; debounced image changes.
7. `PillButton`, `TabBar`, `EmptyState`, `ErrorState`.

Mobile components are built in Task 18, on the same tokens.

## Step 3: Debug component gallery
A debug-only "Component gallery" screen in `tv/` (More → Developer) showing every component in every state, focusable with the remote.

## Verification
- `ui-shared/`, `tv/`, and `mobile/` build and pass tests/lint; existing screens look and behave as before (the new components are only used from Task 09 on).
- Gallery tested on the Fire TV: focus visible on every component, smooth scrolling in rows.
- Screenshots in `docs/design/after/08-gallery-*.png`.
- When the last step of this task is done, tell the owner Task `08c` is ready to be marked `✅ منجز` in `ROADMAP.md`.

## Design round after the first TV test
Where this differs from the steps above, this wins. The full rules are under "TV home page" in `docs/ui-refactor-guide.md`.
- One row per screen; the backdrop fills the screen.
- Smaller type set in `MonoTypography`: title 24sp bold, description 14sp light, metadata 13sp, row title 16sp, card title 13sp, tabs and buttons 14sp.
- More space in the hero; old and new panel text never on screen together.
- Western digits, the device's clock format, alignment by layout direction.
- Gallery backdrops are CC0 photos (`docs/design/gallery-photos.md`).
- 08c stays not done until the owner confirms.
