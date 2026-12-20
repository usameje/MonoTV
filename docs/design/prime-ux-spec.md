# MonoTV — Prime Video TV UX Specification

Locked UX reference for MonoTV on Android TV / Fire TV (Tasks 11, 14, 15, and follow-up passes).
Borrow **interaction patterns**, never third-party branding, logos, fonts, icons, colours, or wording.

## 1. Shell & Navigation
- **Top-tab `MonoShell` only (`TabBar`).** Explicitly **no left vertical icon dock**.
- Bar order (mirrored in RTL): `mono▸tv` logo, **For you · Live · Movies · Series · Sports · Library**, Search icon, Profile icon, then clock + weather aligned to the far end edge.
- Selection follows focus after ~300ms rest (OK selects immediately); leaving the bar downward selects the focused tab; returning lands on the selected tab. Search and Profile open on OK only.
- Back closes overlays first, then returns from rows to the selected tab, then previous tab, then For you (where Back confirms exit).
- Focus restores to the same row/item when returning from details, menus, or the player.

## 2. Visual System & Performance Budget
- **Themes & Tokens:** Use only `MonoThemeTokens` (`MonoColors`, `MonoTypography`, `MonoShapes`, `MonoSpacing`) across the 6 canonical palettes (`Midnight`, `Graphite`, `Violet`, `Emerald`, `Amber`, `Rose`, dark and light — `brand/themes.json` + `ui-shared/.../MonoColors.kt`).
- **Typography:** Readex Pro via `MonoText` only (built on `BasicText` so Arabic descenders never clip). **Never** use `androidx.tv.material3.Text` or `StageColors` in new or restyled screens. TV floor is `13sp`; digits use `westernDigits`; times use `formatClock`.
- **RTL & Safe Area:** TV safe margins are `48dp` horizontal and `27dp` vertical. Layouts mirror naturally in RTL; directional scrims and progress bars respect `LayoutDirection.Rtl`.
- **60fps Fire TV Budget:** Zero live blur, zero `RenderEffect`, zero animated shadows, and zero animated size/padding/layout changes on focus. Use static backdrop art with drawn gradient scrims, `<= 2` decoded screen-sized backdrops, stable `key` + `contentType` on lazy lists, and `graphicsLayer` transforms only.

## 3. Focus Contrast & Popup Surfaces (Strict Rule)
- **Solid Focus Controls** (buttons, pills, tabs, keyboard keys, chips, compact settings/nav rows, menu items):
  - Fill with `colors.focusFill` (`#F2F2EE` dark / `#17181B` light).
  - **Every** foreground element inside — primary label, subtitle/description, leading/trailing icons, arrows, checkmarks, toggle/radio indicators, and value badges — **must** switch to `colors.onFocus` (`>= 14:1` contrast, hard minimum `>= 7:1`) or `colors.onFocusMuted` (`>= 7:1` composited over `focusFill`).
  - Zero light/white text or pale accents on white, bright, or cream focus fills.
  - Because `MonoText` paints an unclipped `MultiParagraph` for ellipsis truncation, `MonoText` must always pass `merged.color` (or `brush`) explicitly at draw time so draw-only focus color changes never render stale unfocused text.
- **Large Rows & Media Cards:**
  - Use a dark elevated surface (`colors.surface` / `colors.surfaceVariant`) with a crisp `2dp` `colors.accent` focus ring (plus subtle `graphicsLayer` scale `1.05–1.08` on media cards) and `colors.onBackground` text.
- **Popups, Dialogs & Dropdown Menus:**
  - Use near-opaque `colors.popupSurface` (`alpha >= 0.96f`, currently `0.97f`) with a crisp `1dp` `colors.popupBorder` over `colors.scrim`, so underlying text never bleeds through.
  - Focused menu items, choice pills, and checkbox rows obey the exact same `colors.focusFill` / `colors.onFocus` / `colors.onFocusMuted` rule.

## 4. Screen Specifications
- **Home & Browse Rows (`ForYou`):**
  - Full-bleed backdrop hero with directional + bottom gradient scrims, `~300ms` debounced top info panel (title/TMDB logo, metadata, clamped plot, primary Play/Resume + action pills).
  - Live-preview horizontal rows with crisp accent focus ring and subtle scale.
  - Home movie/series rows use clean 2:3 `PosterCard` (no caption below; fallback title on `surfaceVariant` when artwork is missing); Continue watching uses 16:9 `LandscapeCard` with progress bar and 1-line title; grids show caption, year, and monochrome rating label (`IMDb`/`TMDB`, no star icons).
- **Movies & Series Browse (`MonoShell`, 2-Level, zero permanent side rail):**
  - **Level 1 — Prime Browse Hub (`MonoVodHubScreen`):** reuses `For You`'s `HeroPage` + `BackdropHero` + `HeroCarousel` + `HeroTrailer` (Compact on `TabBar`, Expanded with Play/Details + 3s trailer on hero focus, Browse mode with the auto-hiding `TabBar` and high-contrast dark scrim). 5–8 standout hero slides with clean titles, each strictly `0 < rating <= 10.0`; trailers come from the local TMDB cache only; artwork and facts are looked up on demand (no bulk network).
  - Rows, viewport-lazy, in this order: `Continue watching` (16:9 `LandscapeCard` with a progress bar: TMDB backdrop, else provider backdrop, else poster; only when non-empty), a `Categories` quick-access strip (`All categories ☰`, `Filter & sort` which opens the All grid with the sort menu open, `All (N)`, `Favorites`, `History`, top provider categories), `Top rated` (SQLite `effective_rating_x10 DESC` among titles with IMDb ≥ 1,000 votes, or TMDB ≥ 100 when there is no IMDb rating; provider-only ratings are not ranked; one card per film), `Recently added`, then up to 20 preview cards per provider category plus a `See all (N) →` card. Previews load through a bounded-concurrency (3) one-shot `PagingSource` `Refresh(limit = 20)` on IO, cached per active profile/sources (max 40 categories, cleared on profile/source/visibility changes), and hidden or PIN-locked/sealed categories are strictly excluded. 2:3 rows are `PosterCard`; a chip strip or row owns the `rowGap` below it.
  - **Artwork and facts:** a card with no working provider poster uses TMDB's. A visible card without a picture, the hero slides and the focused title are looked up on TMDB on demand (2 at a time, never the whole catalogue).
  - **Hero text (both levels):** title/logo, then `genre · runtime or seasons · year · age rating` (only what is known), then a 2-line overview, then the rating.
  - **Hold OK:** a side panel slides in from the end edge over a dimmed page: title, `More details`, favourite, `Hide`, `Delete subtitles` (only if any), and `More options` for every other action. The first card ever focused shows `Hold OK for more options`.
  - **Category picker (`MonoVodCategoryPicker`):** near-opaque `MonoMenuPanel` with instant filter, `All`/`Favorites`/`History`, locked indicators and every provider/custom category; shared by Level 1 and Level 2.
  - **Level 2 — focused category grid (`MonoVodCategoryGridScreen`):** full-width, no rail. A top `~32%` live preview header (strong directional scrim, TMDB logo over the feathered radial contrast halo or cleaned title, one metadata line, 2-line `TextDirection.Content` synopsis), a compact horizontal toolbar (`☰ [Category] ⌄`, the Task 06 IMDb `RatingFilterRow`, Task 06 sort pill + `MonoVodSortMenu`, `🔍` search) and a full-width 6-column 2:3 `LazyVerticalGrid` paged from SQLite, with the Hold-OK side panel and clean Empty/Reset states.
  - **D-pad & Back:** Up from grid row 0 lands on the toolbar, Up from the toolbar goes to the `TabBar`, Down from the toolbar enters the grid. Back unwinds popup/picker -> Level 2 grid -> Level 1 hub, restoring the exact row/card focus; returning from Details or the player re-focuses the same row/card (hero Play, hub card, or grid card).
  - Details from either level open the detached `ShellDetailsHost` (no tab flash, exact focus restore). `HeroTrailer` is stopped (`trailerAllowed = false`) while the picker is open, in Level 2, under `detailsFullBleed`, or on tab switch / app pause. Zero nested `MonoShellTheme`, `MonoText` + `MonoThemeTokens` only.
- **Movie & Series Details:**
  - 3-column full-bleed Details architecture (backdrop + info/action column + rich metadata) with action pill row (`Play`/`Resume`, `Start over`, `Favorite`, `Trailer`, `Download`, `⋯` options).
  - Series Details features a **horizontal 16:9 episode strip** with a **focused-episode header** above the strip (episode number/title, air date/runtime/progress, and synopsis) plus season switcher pills, sort/view controls, and near-opaque `⋯` / episode / sort menus.
  - Secondary rows below for Cast and More Like This; full overview opens in a near-opaque Mono dialog with D-pad Up/Down scrolling.
- **Global Search:**
  - **Two-column fixed-keyboard** layout: a fixed on-screen keyboard column alongside a **live-preview** results column.
  - Locale-matched keyboard layouts (auto-selecting EN QWERTY or AR layout from app locale with quick language toggle; key grid locked to LTR so physical positions never mirror in RTL).
  - Separate filtered result rows for **Series**, **Movies**, **Live TV** (channels & on-now programmes), plus quick filter pills (`All`, `Live TV`, `Movies`, `Series`, `Programmes`), recent searches, and empty/loading states.
- **Live TV (Unified `MonoLiveScreen` — Zero OwnTV Stage Reuse):**
  - Under `MonoShell`, tapping the **Live** (`مباشر`) tab opens **one unified screen** combining a true fullscreen ExoPlayer live preview, wide start-side category rail, and compact Prime Video EPG grid — dropping `LiveStage`, `GuideStage`, `GuideCore`, and Stage pill/hint bars completely.
  - **TRUE Fullscreen Live Preview (`Modifier.fillMaxSize()`, center-crop / `RESIZE_MODE_ZOOM`):** Full-bleed ExoPlayer video fills the entire screen behind `MonoLiveScreen` with zero black pillarboxes or letterbox edges (`~300ms` debounced tuning). Layered directional dark scrims keep the top `~35–38%` bright and edge-to-edge while smoothly fading into `colors.background` over the lower EPG grid and behind the start-side rail (zero blur / `RenderEffect`).
  - **Auto-Hiding Top Tab Bar:** The Mono `TabBar` hides cleanly when focus moves down into Live TV content (matching `For You` Browse mode) and restores when pressing Up from the top channel row / top of the category rail or pressing Back.
  - **Start-Side Category Rail (`216dp`, RTL-aware):** Compact `33dp` vertical items (`13sp`, `focusFill`/`onFocus` pill on focus, subtle active surface when selected, ~9–10 visible) wide enough to read full provider category names without premature truncation, topped by a compact `🔍` search/filter trigger.
  - **Compact Unified EPG Grid (90-minute visible window, 5–6 visible rows on 960×540dp at `MONO_TV_BASE_SCALE = 0.90f`):**
    - **Slim header (`26dp`):** `220dp` active category label (`13sp` medium) aligned directly over the channel column + proportional 90-minute time axis (`11.5sp` muted, 30-min ticks, `westernDigits`, LTR-isolated) + crisp `2dp` vertical accent now-line.
    - **Unfocused row (`54dp`):** `220dp` channel tile showing compact `36dp` logo + `13sp` channel name (`maxLines = 1`, `TextDirection.Content`, `TextAlign.Start`, subtle favourite heart if favourited) + rounded programme cells (`13sp` title, `11sp` muted time, dimmed past/catch-up slots, start-aligned next to the channel column in both LTR and Arabic RTL). Channels render **immediately** even with zero EPG entries (clean empty-EPG slot, never blocking on a spinner).
    - **Focused row (Prime Video inline expansion, discrete `104dp` height — zero height/layout animation):** Highlighted `220dp` channel tile (`focusFill`/`onFocus` >= 7:1 contrast, crisp logo + `maxLines = 2` channel name), crisp `2dp` bright focus border around the focused cell, and start-aligned inline details (channel name `12sp` bold, programme title + 2-line synopsis `11.5–12sp`, `X min left` + compact live tag `11sp`).
  - **Playback Engine Defaults & IPTV Power Features:** Default routing uses **ExoPlayer for Live TV** (preview, fullscreen live, and catch-up/timeshift) and **MPV for Movies & Series (VOD)** while preserving all manual Settings / per-playlist / per-item overrides. Short `OK` plays live/catch-up or prompts recording/reminder on future slots; `CH±` pages fast; **Hold `OK` or Menu** opens a near-opaque `MonoPopupMenu` (`popupSurface`) with all IPTV actions. Bottom hint (`11sp` muted `"Hold OK for options"`) stays cleanly inside `tvSafeHorizontal` / `tvSafeVertical` padding.
  - **In-Player Overlays:** `ChannelListOverlay`, `ChannelBrowserOverlay`, `CategoryBrowserOverlay`, and `LiveEpgCard` match the same compact Prime TV scale (`50dp` rows, `13sp` titles, directional dark video scrim, zero blur, zero giant badge pills).
- **Settings & More:**
  - **Two-pane Settings:** scrollable left section rail + right options column paired with a contextual help/editor pane (including live Mono theme picker with icon and banner previews).
  - **More hub:** profile header + Switch pill, optional near-opaque **Show playlist** switcher anchored beside its trigger, settings group launcher cards, Backup & Restore, Local Sync, Playback Error Log, About, and Developer tools.
