# Task 08: Shared Design System (`ui-shared/`)

## Prerequisites
Task `07` is done. Read `docs/ui-refactor-guide.md`.

## Scope
Build the shared `ui-shared/` Gradle project, design tokens, themes, and bundled Readex Pro font.
Global shell overlay extraction is tracked in Task `08b`; TV components, `MonoLogo`, `RatingBadge`, shared formatters, and the debug gallery are tracked in Task `08c` (`docs/prompts/08c-tv-components-gallery.md`).

## Step 1: Create `ui-shared/`
1. New Gradle project at the repo root: `ui-shared/` (Android library, Kotlin, Compose). Wire it into `tv/settings.gradle.kts` and `mobile/settings.gradle.kts` with `includeBuild("../ui-shared")`, the same way `core/` is wired. Keep its versions aligned with `tv/` and `mobile/` (AGP `9.4.0`, Kotlin `2.4.20`, Compose BOM `2026.08.00`).
2. Wire `ui-shared/` into `.github/workflows/ci.yml` and `.github/workflows/release.yml` so CI and release test it before both apps.

## Step 2: Tokens, themes & font (in `ui-shared/`, package `tv.own.owntv.ui.shared.theme`)
- Bundle Readex Pro variable font once as `mono_readex_pro_variable.ttf` (weights 400–700 only; leave existing TV/mobile font copies untouched until cutover).
- `MonoThemeId` (`Midnight`, `Graphite`, `Violet`, `Emerald`, `Amber`, `Rose`).
- `MonoColors` (background, surface, surfaceVariant, accent, onBackground, onSurfaceMuted, and light mode — reconciled against `brand/themes.json` and existing app palettes before implementation).
- `MonoType` with Readex Pro and **two raw scales** (`MonoType.Tv`, `MonoType.Mobile`) from `docs/ui-refactor-guide.md` (TV `mpx` scaling stays in `tv/`).
- `MonoShapes` (8/12/16/24/pill) and `MonoSpacing` (raw 4-point scale; `tvSafeHorizontal`, `tvSafeVertical`, `mobileMargin`).
- `MonoTheme(formFactor, ...)` wrapper providing all of the above, plus unit tests (`MonoThemeTokensTest`).

## Verification
- `ui-shared/` unit tests and lint pass.
- Both `tv/` and `mobile/` build in debug and release, existing tests pass, and TV's resolved Compose versions remain unchanged.
- No existing screen uses `MonoTheme` yet; nothing visible changes.
- When the last step of this task is done, tell the owner Task `08` is ready to be marked `✅ منجز` in `ROADMAP.md`.
