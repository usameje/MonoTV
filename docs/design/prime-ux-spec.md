# MonoTV UX spec

TV UX reference for MonoTV on Android TV / Fire TV, taking the best patterns of Netflix and Prime Video into an IPTV player.
Borrow **interaction patterns**, never third-party branding, logos, fonts, icons, colours, or wording.
Sections 1–4 are the locked rules. Section 5 maps each pattern to what ships and what is missing; where they differ, 1–4 win.

## 1. Shell & Navigation
- **Top-tab `MonoShell` only (`TabBar`).** Explicitly **no left vertical icon dock**.
- Bar order (mirrored in RTL): `mono▸tv` logo, **For you · Live · Movies · Series · Sports · Library**, Search icon, Profile icon, then clock + weather aligned to the far end edge.
- Selection follows focus after ~300ms rest (OK selects immediately); leaving the bar downward selects the focused tab; returning lands on the selected tab. Search and Profile open on OK only.
- Back closes overlays first, then returns from rows to the selected tab, then previous tab, then For you (where Back confirms exit).
- Focus restores to the same row/item when returning from details, menus, or the player.

## 2. Visual System & Performance Budget
- **Themes & Tokens:** Use only `MonoThemeTokens` (`MonoColors`, `MonoTypography`, `MonoShapes`, `MonoSpacing`) across the 6 canonical palettes (`Midnight`, `Graphite`, `Violet`, `Emerald`, `Amber`, `Rose`, dark and light — `brand/themes.json` + `ui-shared/.../MonoColors.kt`).
- **Corner radius (one scale, `MonoRadii` / `MonoShapes` in `ui-shared/`):** `small` 6dp for every badge (age box, quality/tech badges, `MonoCountBadge`, rating badge, episode labels like `S1 E1`); `medium` 10dp for poster and 16:9 cards, buttons (`Play`, `More details`, hero buttons), pills (category, `Filter & sort`, `Search`, season picker, sort), chips, tabs, keyboard keys, rows inside panels and text fields; `large` 16dp for `MonoSidePanel`, dialogs and sheets. `circle` only for truly round things: icon-only buttons (bar Search and profile, voice, trailer) and avatar/cast photos, plus indicators (dots, toggles, progress tracks). A focus ring always uses its element's shape. No capsule buttons, no per-screen radii.
- **Typography:** Readex Pro via `MonoText` only (built on `BasicText` so Arabic descenders never clip). **Never** use `androidx.tv.material3.Text` or `StageColors` in new or restyled screens. TV floor is `13sp`; digits use `westernDigits`; times use `formatClock`.
- **RTL & Safe Area:** TV safe margins are `48dp` horizontal and `27dp` vertical. Layouts mirror naturally in RTL; directional scrims and progress bars respect `LayoutDirection.Rtl`.
- **60fps Fire TV Budget:** Zero live blur, zero `RenderEffect`, zero animated shadows, and zero animated size/padding/layout changes on focus. Use static backdrop art with drawn gradient scrims, `<= 2` decoded screen-sized backdrops, stable `key` + `contentType` on lazy lists, and `graphicsLayer` transforms only. A page that changes state on focus (the Details hero collapsing when focus enters its rows) swaps **two fixed layouts with fades only** (`graphicsLayer` alpha), never an animated height, padding or position.
- **One badge (`MonoTechBadge`, ui-shared):** every badge in the app — age rating, quality (`8K`, `4K`, `FHD` for 1080p, `HD` for 720p; `SD` is never shown on content — cards, heroes, Details; the player's Quality picker labels every height with its tier, `SD` included), HDR / Dolby Vision, audio (`5.1`, `Atmos`), subtitles (`CC`) — is the same box: one facts line tall, `shapes.small`, bold centred text, western digits, left to right. `AgeRatingBox` is a thin wrapper of it. On a focused row (`focusFill`) the box keeps its shape with a contrasting `onFocus` tint (14%) and `onFocus` ink (§3); a focused `MonoSidePanelRow` tells its badges so by itself (`LocalOnFocusFill`). A cinema recording (`CAM`, `TS`, `TC`, `SCR`, read from the provider's title) is shown, never hidden, as the same badge in the warning tone (the palette's `error` colour), and no quality badge is shown next to it. **Which quality a film's badge shows:** the real picture size when one is stored (core `video_resolution`, `VideoResolutionRules`), else the tier read from the title. Best first: the size the player really decoded (saved on playback by either engine, the largest size of that playback; zero sizes and repeats are not written), then the Xtream panel's own scan (`get_vod_info`, asked once in the background when Details opens on an Xtream film with no stored size; an empty answer is remembered; M3U and Stalker never ask), then the title text. A size counts by the higher of its width tier (≥ 3800 4K, ≥ 1900 FHD, ≥ 1260 HD) and its height tier (≥ 2100 4K, ≥ 1060 FHD, ≥ 700 HD), so 1920×800 and 1440×1080 are `FHD` and 3840×1600 is `4K`; 2560×1440 is `FHD` (no QHD badge). A real SD size means no quality badge even when the title says 4K, and a cinema recording still gets none. Details, its Related focus header, the hub header and the grid header read the stored value from one in-memory map (no request per card); sorting and version grouping still use the title's rank. Audio description is never shown (no data).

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
- **One overlay pattern: `MonoSidePanel` (ui-shared; TV window and Back in `MonoSidePanelHost`).** It is the only allowed pattern for a menu, picker or options panel in Movies and Series; a new or restyled overlay uses it and never draws its own card, popup or row. All categories, Filter & sort and the Hold-OK panel are built on it, so they read as one family:
  - **Card:** floating rounded `shapes.large` (16dp) card, `popupSurface` with a `1dp` `popupBorder`, `380dp` wide, inset by `tvSafeHorizontal` / `tvSafeVertical`, over a dimmed `colors.scrim` page. It never touches the screen edge and never grows past the safe area (long content scrolls inside it).
  - **Edge:** always the **end** edge: right in LTR, left in RTL. It slides in from that edge in `220ms` (no blur, no animated size).
  - **Header:** title in `heading` (1 line, 2 for a long film title) with an optional **count badge** at the end; nothing else.
  - **Section label:** `meta` SemiBold in `onBackground` (primary text, never muted), above a group of rows (`IMDb`, `Sort movies`), with an optional leading icon (sort icon, star for IMDb; a ring is only for the rating rows) in the same column as the rows' icons so label and rows line up. An optional hint under it stays `onSurfaceMuted`. The one style for every section label in `MonoSidePanel`.
  - **Row:** at least `48dp`, `shapes.medium` (10dp); label `label` weight Medium (SemiBold when focused or checked), an optional hint line in `meta` (up to 2 lines), optional leading icon, value, lock, check and count badge, in that order. **Focused:** `focusFill` with every ink on `onFocus` / `onFocusMuted` (§3). **Checked:** a check mark in `accent` on the panel and `onFocus` on the fill; the selection is shown by the check alone, never by another background. The score ring of a rating row keeps its band colour when focused, in the deeper shade made for the `focusFill` (`colors.ratingScaleOnFocus`, >= 4.5:1 on the fill).
  - **Count badge (`MonoCountBadge`):** the same `shapes.small` (6dp) badge in a panel, on a chip, inside the Level 2 category pill and on a `See all` card: tabular western digits, a soft `onBackground` tint fill so it shows on a `surfaceVariant` chip as well as on the panel, `onFocus` ink on a 12% fill when focused.
  - **Text input (`MonoTextInputPanel`):** a one-field prompt (grid `Search`, the category filter) is a `MonoSidePanel` too: title, the Search screen's field pill (`focusFill` in focus, accent border while typing), then two translucent `PillButton`s, Cancel and Search/OK. The keyboard's Search key confirms; Back cancels. Never a centred dialog with a filled accent button.
  - **Back** closes the panel and returns focus to what opened it. A panel is one scrolling list, never pages, but a row may open its own panel (Subtitles → Subtitle style → Size), and Back from it returns to that row.
  - **The one full-screen exception: the Details "More" overlay.** It is a reading page, not a menu: drawn in the Details page's own window over the page's own backdrop (the page dims it further; no second picture is loaded), full screen, never a side panel. Its only focus target is OK; Up/Down scroll it, OK and Back close it and focus returns to `More`. No other full-screen overlay may be added.
  - **Not migrated yet:** the series Details `⋯` / episode / sort menus (`MonoVodOptionsMenu`), Live TV menus and Settings popups still use `MonoPopupMenu`; they move to `MonoSidePanel` when their screen is restyled, and no new overlay may be added in the old style.
- **Toast: `MonoToast` (tv `ui/components/mono/MonoToast.kt`, driven by `InAppToastState`).** The one toast for new and restyled screens (Details, trailer player, Movies/Series hub so far): a short message (up to 2 lines, `label` in `MonoText`) on `popupSurface` with a `1dp` `popupBorder`, `shapes.medium`, max `560dp` wide, with an optional leading icon by kind: info (`onBackground`), error (warning glyph in `error`), success (check in `accent`).
  - **Place:** bottom centre, above the TV safe area and anything the screen keeps at the bottom (the player controls while they show). Never over the focused control: the screen tracks its focused bounds and the toast lifts above them when they meet.
  - **Motion and timing:** fades and slides `12dp` in and out in `200ms` (`graphicsLayer` only). It stays `3s` by default. One at a time: a new message replaces the shown one. It never takes focus.
  - **Not migrated yet:** other screens still use the old Stage `InAppToast`; they move to `MonoToast` when restyled (ROADMAP 15b).

## 4. Screen Specifications
- **Home & Browse Rows (`ForYou`):**
  - Full-bleed backdrop hero with directional + bottom gradient scrims, `~300ms` debounced top info panel (title/TMDB logo, metadata, clamped plot, primary Play/Resume + action pills).
  - Live-preview horizontal rows with crisp accent focus ring and subtle scale.
  - Home movie/series rows use clean 2:3 `PosterCard` (no caption below; fallback title on `surfaceVariant` when artwork is missing); Continue watching uses 16:9 `LandscapeCard` with progress bar and 1-line title; the Level 2 grid uses the same card (`MonoVodPosterCard`: no caption, stretched to fill its columns in the same 2:3 shape), the focused title's name, rating and year being in the hero text above it.
- **Movies & Series Browse (`MonoShell`, 2-Level, zero permanent side rail):**
  - **Level 1 — Prime Browse Hub (`MonoVodHubScreen`):** reuses `For You`'s `HeroPage` + `BackdropHero` + `HeroCarousel` + `HeroTrailer` (Compact on `TabBar`, Expanded with Play/Details + 3s trailer on hero focus, Browse mode with the auto-hiding `TabBar` and high-contrast dark scrim). 5–8 standout hero slides with clean titles, each strictly `0 < rating <= 10.0`; trailers come from the local TMDB cache only; artwork and facts are looked up on demand (no bulk network).
  - Rows, viewport-lazy, in this order: `Continue watching` (16:9 `LandscapeCard` with a progress bar: TMDB backdrop, else provider backdrop, else poster; only when non-empty), `My List` (the profile's favourites in their own order, 2:3 `PosterCard`, at most 20; only when non-empty; its last card is `See all`, which opens the Level 2 grid on Favorites, where manual reorder lives; Back returns to that card; hidden and PIN-locked categories are left out, and it is a view over the existing favourites, no new table), a `Categories` quick-access strip (`All categories ☰`, `All (N)`, top provider categories: no Filter & sort, no Favorites, no History), `Top rated` (SQLite `effective_rating_x10 DESC` among titles with IMDb ≥ 1,000 votes, or TMDB ≥ 100 when there is no IMDb rating; provider-only ratings are not ranked; one card per film; **the same vote floor applies to every `Highest rated` sort** — All, a category, a custom category and `See all` from Top rated — so a title with a handful of votes never tops a list: qualifying titles come first, best rating first, and the rest (a provider-only rating, too few votes, no vote count) are still listed after them, never hidden; only the `Top rated` row itself leaves them out; a minimum IMDb rating and search keep that order), `Recently added`, then up to 20 preview cards per provider category plus a `See all` card. Previews load through a bounded-concurrency (3) one-shot `PagingSource` `Refresh(limit = 20)` on IO, cached per active profile/sources (max 40 categories, cleared on profile/source/visibility changes), and hidden or PIN-locked/sealed categories are strictly excluded. 2:3 rows are `PosterCard`; a chip strip or row owns the `rowGap` below it.
  - **Artwork and facts:** a card with no working provider poster uses TMDB's. A visible card without a picture, the hero slides and the focused title are looked up on TMDB on demand (2 at a time, never the whole catalogue).
  - **Hero text (hub hero; Level 2 draws the same `BackdropHero` text, without buttons):** title/logo, then the shared facts block `HeroFacts`: the rating badge on its own line, then `genre · runtime or seasons · year · age rating` (only what is known; the age rating in card focus), then the badge line (quality, CAM, HDR, audio, CC from `DetailsFactsResolver`, as on Details), then a 2-line overview.
  - **Hold OK:** a `MonoSidePanel` (see "One overlay pattern") over a dimmed page: one scrolling list: the clean card title (normalized, no prefix/year/country tags), `More details`, favourite, `Hide`, `Delete subtitles` (only if any), then a divider and the section label `More options` with every other action. No second page; Back closes the panel. The first card ever focused shows `Hold OK for more options`.
  - **Filter & sort panel (`MonoFilterSortPanel`):** opened from one place only, the `Filter & sort` pill in the Level 2 toolbar (the hub has no entry). A `MonoSidePanel`, `Filter & sort` heading, a sort section (`Newest first`, `Highest rated`, `A–Z`, `Provider order`; each row has its own icon, a hint line that takes `onFocusMuted` on focus, a check on the current one) and an `IMDb` section (`All`, `6.0+`, `7.0+`, `7.5+`, `8.0+`; each row leads with its score ring in its band colour, the check marks the choice). Favorites has one fixed order, so its sort section is a single disabled `Newest first` row. Picking a row applies it and closes the panel; it never navigates. Opening it scrolls to the top so the first section label shows in full. Back closes the panel and returns to the pill; Back again returns to the hub.
  - **`See all` card:** the last card of every row that has one (Movies and Series hub, For you, Search), in the row's artwork size, on the card surface (focus shows by the border and lift, never a fill). Line 1: `See all` / `عرض الكل` alone, `cardTitle`, one line, centred. Line 2, only when the exact size of the list it opens is known: that count in a `MonoCountBadge` (unfocused style), centred, `sm` under the label. A category preview row and `Recently added` (the `All` count) show it, and so does a Search section; `My List`, `Top rated` (its vote floor makes the total wrong) and the For you rows show the label alone. The label never carries the number.
  - **What a choice keeps:** the **sort** is saved per profile (a "See all" from `Top rated` or `Recently added` borrows its sort for that visit and saves nothing; picking a sort or another category ends the borrowed one). The **minimum IMDb rating** lasts one visit to the grid: it starts at `All` every time the grid opens, survives Details and the player, ends when Back leaves the grid, is never saved, and **never changes the sort**: it only filters, so `Newest first`, `A–Z`, `Provider order` (a manual order included) and `Highest rated` (with its vote floor) list the same titles in the same order as without it, minus those below the minimum. While one is on, the pill reads `Filter & sort · 7.0+`. One owner holds the borrowed sort (the tab's view model); the grid level keeps only the key and the card it was opened from.
  - **Favorites and History:** Favorites are the `My List` row and its `See all` grid (hold OK on a card adds or removes one, as everywhere). History lives only in **Library → History**; Movies and Series have no History list, chip, picker entry or grid.
  - **Category picker (`MonoVodCategoryPicker`):** a `MonoSidePanel` on the end edge titled `All categories` with the shown count badge, instant filter, `All`, locked indicators and every provider/custom category (no Favorites or History); shared by Level 1 and Level 2.
  - **Level 2 — focused category grid (`MonoVodCategoryGridScreen`):** the hub's own page, not a screen of its own: full-width, no rail, the hub's `BackdropHero` in its card-focus state drawn full-bleed from the top end edge with the hub's page colour and scrims, and its hero text (title or TMDB logo, `MonoRatingBadge`, `genre · runtime or seasons · year` with the age rating as a box, a 2-line overview) at the hub's start padding, with no hero buttons, no carousel and no trailer. It follows the focused card after the hub's rest (`HERO_FOCUS_REST_MS`, 300 ms), shows the first card's title before focus, and shows only the page colour for an empty, loading-failed or locked list (never the previous category's picture). Top to bottom: the `TabBar`, always visible on this page (the hub keeps its auto-hiding bar); the hero text, its title slot `heroBarGap` under the bar (the hub hero's gap, so a logo never touches the tabs); `rowGap` (the hub's gap before a row title) from the text block to **one header row**, which never starts above the hub's first row and has no separate title line: at the start edge the category pill is the page title (`☰ [All movies / category / My List] [count] ⌄`, the count in a `MonoCountBadge` inside the pill, after the label in RTL and LTR, no badge for a locked category; a long name ellipsizes, the badge is never cut), at the end edge `Filter & sort` (with the active minimum rating, `· 7.0+`) and `Search`, `sm` apart; all three pills as tall as the tallest (the badge pill); `xl` from the pill row to the cards; then a 2:3 `LazyVerticalGrid` paged from SQLite of the hub's poster cards (`MonoVodPosterCard`) that fills the width edge to edge: `tvSafeHorizontal` start and end padding like the hub rows, `lg` gaps, the column count whose card comes closest to the hub card's width (`gridFit`; 8 at the default zoom, about 107dp wide), card width (width − paddings − gaps) / columns, hub card's 2:3 shape; a partial row (My List with 1–2 titles) stays start-aligned and reads as a short hub row, with the Hold-OK side panel and clean Empty/Reset states. When the pill row and one full focused card row would not fit, the hero gives way, never the gaps: first the title slot shrinks from 80dp to one text-title line (logos with it; the default zoom keeps the full 80dp slot and a 2-line overview), then the overview drops to 1 line, then none. Empty, locked and no-match lists keep the same single row right under the bar, with no picture.
  - **D-pad & Back:** Focus enters the first card; Up from grid row 0 goes to the pill nearest above (start half: the category pill; last column: `Search`; the rest: `Filter & sort`), Start from the first column goes to the category pill; Left/Right cross the empty middle of the pill row between the category pill and `Filter & sort`; Up from any pill goes to the `TabBar`, Down from any pill enters the grid at its first card. Back unwinds popup/picker/Filter & sort panel (focus returns to what opened it) -> Level 2 grid -> Level 1 hub, restoring the exact row/card focus (including a `See all` card); returning from Details or the player re-focuses the same row/card (hero Play, hub card, or grid card).
  - **Focus restore is event-driven, never polled:** the screen scrolls the target row or grid index into view once, and the target card itself asks for focus on the frame after it is first placed (`restoreFocusWhenPlaced`; the hero's Play waits for its own placement). A single timer (`RestoreGiveUp`, 1.5 s) covers a target that no longer exists (an unfavourited title, an emptied My List): focus then goes to the first card or the hero's Play, and the pending target is dropped.
  - Details from either level open the detached `ShellDetailsHost` (no tab flash, exact focus restore). `HeroTrailer` is stopped (`trailerAllowed = false`) while the picker or the Filter & sort panel is open, in Level 2, under `detailsFullBleed`, or on tab switch / app pause. Zero nested `MonoShellTheme`, `MonoText` + `MonoThemeTokens` only.
- **Movie & Series Details (Prime skeleton, MonoTV identity, mirrored in RTL):**
  - **One backdrop, two fixed states.** The full-bleed backdrop is decoded once for the page. Its scrim is a start-side fade behind the title and a full-width dark band (`DetailsHeroScrim`, >= 4.5:1 in every palette) under the hero's three columns, so no text sits on bright art.
  - **Full hero:** logo or title (the hub's title slot) at the top start. At the bottom, three top-aligned columns: **start** — an icon-action row (`My List`, `Trailer` when there is one, `Download`, `⋯`) above one wide `Play` / `Resume · time left` with its progress track (series: `Play S1 E1` / `Resume S2 E4`); **middle** — the overview (max 3 lines), a `More` pill, then the hub hero's facts block (`HeroFacts`, same spacing) in its Details form: one line, the rating badge first, `rating · genres · runtime · year` (genres joined by the language's list separator, `، ` in Arabic); when the line is too long only the genres are shortened, runtime and year always show in full (the hub keeps the rating on its own line); **end** — `Cast:` with one or two lines of names, then the tech badges (`MonoTechBadge`) on a line that is always one badge tall, so a quality badge arriving later (a measured or panel size) fills it in place and nothing moves. Facts are merged in one place, `DetailsFactsResolver` (ui-shared): the overview by metadata mode, the runtime from TMDB minutes when the provider has none, TMDB's certification, the badges and the More sections. **Where the facts come from:** Details loads a title's TMDB row the way the hub and the grid do (`MetadataRepository.browseDetails` / `completeDetails`): a row stored without runtime, age rating and vote count is fetched again once, in the same request as old trailer keys without languages (`MonoDetailsEnricher`, once per title per app run, never again when TMDB has none), and the open page updates in place; a copy kept in memory never wins over a newer stored row. A focused Related title's header is completed by the hub's own focus loader (`MonoVodFacts`). The series page loads the same way. **Running text** (the overview, the cast names, the More overlay's overview and sections, the collapsed header's overview) is the hub hero's `HeroBodyText`: the full width, lined up with the app language's start edge (right in Arabic, left in English) and read in the text's own direction, so an English overview in the Arabic app sits on the right and still reads left to right. The More overlay's badge line is one badge tall even empty, as on the hero.
  - **`⋯`** opens a `MonoSidePanel`: `Start over` (when there is a resume point), watched, remove from history, external player, then `More options` (TMDB refetch / name, TheIntroDB check, delete subtitles when any). Back returns focus to `⋯`.
  - **`More`** opens the "More" overlay (§3): start column — title, facts line, badges, the full overview, genres, `OK`; end column — one bold heading + text per section, only when we have the data: Audio languages, Subtitles, Starring, Supporting cast, Original title, Release date, Provider. Directors, Writers, Studio/Network, Country, TMDB's original title and its full release date wait for a later `core/` task and are not shown.
  - **Rows below, no tabs:** series first get the season picker and sort side by side in one row, the focused episode's info block, then the 16:9 episode row. Then `Related` (2:3 `PosterCard`, no captions), `Collection` (Task 25) and `More versions` (24g) when they have data, `Cast & crew` (round photos), `Trailers`. An empty row is never drawn.
  - **Collapse:** Down from `Play` or `More` swaps the full hero for a compact header (the focused card's title or logo, facts line, 2-line overview, fixed height) over the dimmed backdrop and moves focus to the first row; Up from the first row, or Back from any row, brings the full hero back with `Play` in focus. The hidden layer never takes focus by a D-pad search.
  - **Back:** overlay -> rows to hero -> leave the page.
- **Trailer player (`MonoTrailerScreen` on the shared `MonoPlayerControls`; films, series and Live get the same controls when the player moves to them):**
  - **Seeking:** Left goes back and Right goes forward in every language (physical keys; the timeline runs left to right). With the controls hidden, Left/Right seeks 10 s and shows the controls with the seek bar focused. On the focused seek bar, Left/Right seeks 10 s; holding the key speeds up (20 s, 30 s, then 60 s steps), and the target time floats above its point on the bar while the seek is pending; the player seeks once, on key up. On the button row Left/Right moves between buttons.
  - **Media keys (Fire TV remote):** Rewind / Fast-forward seek 10 s back / forward through the same seek as Left/Right (same steps, same speed-up while held, same target time, one real seek on release), but wherever the focus is: controls hidden (they appear with the seek bar focused), seek bar, button row, or an open side panel (the focus stays and the panel stays open). Play/Pause toggles playback, and the separate Play and Pause keys play and pause, in every one of those states without moving the focus. Rewind is always back and Fast-forward always forward, in every language. Each press acts once (the player takes the key down and up, so the system media session never sees it). If two seek keys (Left, Right, Rewind, Fast-forward) are pressed together, the first one held wins and the other does nothing.
  - **OK and other keys:** with the controls hidden, any other key (OK included) only brings them back. On the focused seek bar, OK (centre / Enter) toggles play / pause and the focus stays on the bar; held, it toggles once; while a seek key is still held it does nothing. On the button row OK presses the focused button, in a side panel the focused row.
  - **Trailer language:** the trailer keys keep their TMDB language (`key|lang` in the cache, `key|` for none; core `TrailerLanguages`). They are asked for in the metadata language, the film's original language, English and no-language, and ordered by language first (the metadata language, the original language, English, the rest, no-language last), then official trailer, trailer, teaser; the best key of every language is kept before any backup. The `Trailer language` button (globe icon, after Quality) shows only when the keys cover 2 or more languages (a key with no language is not one); its side panel names each language in the app's language, the playing one checked. Picking one plays that language's best key from its start; if it does not play, the trailer before it comes back at its position with the `MonoToast` "That didn't play. Back to what was playing.". The hero's background trailer and every older player play the first key, so the metadata language's best trailer. A film cached before languages were stored is fetched again once, in the background, when its Details page opens (never from a card or in bulk); an open trailer keeps the keys it started with.
  - **Back, one step per press:** open side panel -> close it (a nested panel returns to its parent row: a style setting -> Subtitle style -> Subtitles) -> controls shown -> hide them -> controls hidden -> leave the player.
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

## 5. Netflix + Prime Video pattern map

**From** names where the pattern is best known. **Data:** `TMDB`, `Provider` (playlist/EPG), `Local` (history, favourites, settings on the device). Paths are under `tv/app/src/main/java/tv/own/owntv/` unless another module is named. **Fit:** `Done` = ships, keep as is; a a bare number = proposed row; `Done (n)` = shipped by that task, `engine` = predates the ROADMAP (section 6).

**Never copy:** rent/buy badges, prices, "included with" labels, channel-subscription upsells, ads, sponsored heroes. Every title shown must be playable from the user's own sources.

### 5.1 Hero (For you, Movies, Series)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Full-bleed rotating billboard with title logo, short facts, Play + Details | Both | TMDB, Provider fallback | `ui/components/mono/HeroCarousel.kt` | Done (10, 12) |
| Trailer starts after focus rests on the hero; never on row cards | Netflix | TMDB trailer key | `ui/components/mono/HeroTrailer.kt`; timing and sound as in the refactor guide, "TV home page" | Done (10, 12) |
| Hero follows the focused card in rows (info panel, ~300ms) | Both | TMDB, Provider | §4 Home | Done (10, 12) |
| Play button says Resume with time left | Both | Local | §4 Home; details pages | Done (10, 12) |

### 5.2 Row types (For you)
Order: Continue watching, Top 10, My List, Because you watched, New movies, New series, Favourite channels. An empty row is not drawn.

| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Continue watching: 16:9, progress bar, newest first; series show the next episode | Both | Local | `features/home/foryou/ForYouRows.kt` | Done (10) |
| Top 10: large rank number beside each poster | Netflix | TMDB trending matched to Provider (`trending_items.trendingRank`) | Trending row exists, unnumbered | 10c |
| Because you watched *X*: titles close to the latest watched movie or series | Netflix | Local history + cached TMDB facts | Ranker exists (`features/details/Similar*Reader.kt`), no Home row | 10c |
| My List: favourite movies and series in one row, newest first | Both ("My List" / "Watchlist") | Local (`FavoriteEntity`) | Movies and Series hubs: a `My List` row per tab (§4). For you has favourite channels only; dock Home has separate rows | Done (Movies, Series hubs), 10d (For you) |
| New movies / New series | Both | Provider | Ships | Done (10) |

- **Top 10** means "trending on TMDB, among titles you have". Never claim "most watched" or "in your country". Hide it below 5 matches (kids filtering can leave very few). Numbers are drawn text in western digits, mirrored in RTL.
- **Because you watched:** one row, local only, no new network bulk calls. Skip already-watched titles, hidden categories and PIN-locked categories; hide below 5 results.
- **My List** is a view over existing favourites. No new table; existing favourites must survive.

### 5.3 Card shapes and focus
| Pattern | From | Screen | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-- | :-: |
| 2:3 posters for catalogue rows and grids | MonoTV (§4) | For you, Movies, Series | TMDB, Provider | `PosterCard.kt` | Done (08c) |
| 16:9 for anything in progress and for episodes | Both | Continue watching, Episodes | TMDB backdrop/still, Provider | `LandscapeCard.kt` | Done (08c) |
| Ranked poster (number + 2:3) | Netflix | Top 10 row | rank | New variant of `PosterCard` | 10c |
| Focus = accent ring + scale, no size change of the row | Both | All | — | §3, `FocusableCard.kt` | Done (08c) |

Netflix's card that expands into an inline video preview is **not** adopted: it breaks the no-animated-size rule and the Fire TV budget. The hero panel carries that information.

### 5.4 Long-press side panel
| Pattern | From | Screen | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-- | :-: |
| Hold OK: panel from the end edge with More details, favourite (My List), Hide, more | MonoTV / Google TV convention | Movies, Series | Local | `ui/components/mono/MonoVodSidePanel.kt` | Done (12) |
| Mark watched, remove from history (also clears resume) | Both | Movies, Series | Local | In `features/vod/mono/Mono*OptionsHost.kt` | Done (12) |
| Same panel on For you cards, incl. "Remove from Continue watching" | Both | For you | Local | Missing: cards accept long-press, For you passes none | 10e |
| Same panel on Search results | MonoTV | Search | Local | Missing | 10e |

One panel, same action order everywhere; only actions that apply are listed. Back closes it and restores the card.

### 5.5 Details page (movie and series)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Backdrop, logo, facts, age rating, short plot, full plot on demand | Both | TMDB, Provider | `features/details/` | Done (11) |
| Action row: Play/Resume, Start over, Favourite, Trailer, Download, more | Prime | Local, TMDB | §4 Details | Done (11) |
| Cast row | Prime (X-Ray, without the in-player layer) | TMDB | `DetailsSecondaryRows.kt` | Done (11) |
| More like this, from your own library only | Both | Local + cached TMDB | `Similar*Reader.kt` | Done (11) |
| Choose a version (quality, language) before playing | MonoTV | Provider | Not built | 24g, 24h |
| "Part of a collection" row | MonoTV / Google TV convention | TMDB `belongs_to_collection` (not stored) | Needs `core/` metadata change | 25 (later) |

### 5.6 Series: seasons and episodes (series details page)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Season switcher above a 16:9 episode strip | Prime | Provider seasons, TMDB stills | `SeriesEpisodesPane.kt` | Done (11) |
| Focused episode: number, title, runtime, air date, synopsis | Netflix | TMDB, Provider | §4 Details | Done (11) |
| Progress bar and watched check per episode | Both | Local | `SeriesEpisodeCards.kt` | Done (11) |
| Opens on the season and episode to play next; Play names it | Netflix | Local | Resume/Play label with episode code and time left | Done (11) |

### 5.7 Player: skip intro and next episode (VOD)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Skip intro / recap / credits / preview button | Netflix | TheIntroDB (by TMDB id), not the provider | `player-core` `SkipPlanner`, TV `player/PlayerHud.kt` | Done (engine), restyle 26 |
| Next-episode card with countdown, Play now, Cancel, at credits or last 30s | Netflix | TheIntroDB, Local queue, `autoPlayNext` setting | `PlayerHudChrome.kt` `NextEpisodeCard` | Done (engine), restyle 26 |

- Restyle only: Mono tokens, `MonoText`, §3 focus rules. Behaviour and settings do not change.
- The card sits over full-screen video in the bottom end corner. No shrinking the video into a corner, no blur.
- The skip button keeps its current focus rules. No data means no button.

### 5.8 Search
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Fixed keyboard beside live results | Netflix | Provider (local FTS) | §4 Search | Done (14) |
| Voice search | Prime | Device speech service | `features/search/VoiceSearch.kt` | Done (14) |
| Recent searches | Both | Local | `SearchLauncher.kt` | Done (14) |
| Results grouped by type, filter pills | Prime | Provider, TMDB art | §4 Search | Done (14) |
| Empty query offers trending titles you have | Netflix | TMDB matched to Provider | Not built | 14b |

### 5.9 Profiles (profile gate and Profile page)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| "Who's watching" picker with large avatars | Netflix | Local | `features/profiles/ProfileGate.kt` | Done (engine, 15) |
| Kids profile hides adult content | Both | Local rules on Provider categories | `ProfileEntity.isKids` | Done (engine, 15) |
| PIN lock per profile | Both | Local | Ships | Done (engine, 15) |
| History, favourites, resume and recommendations per profile | Both | Local | Ships; new rows (10c, 10d) must follow it | Done (engine, 15) |

### 5.10 Transitions and loading (all screens)
| Pattern | From | Data | Status | Fit |
| :-- | :-- | :-- | :-- | :-: |
| Skeletons shaped like the final cards; no full-screen spinner | Both | — | `HeroSkeleton`, `RowSkeleton`, `ChannelSkeleton` | Done (08c, 10) |
| Cached content first, network fills gaps without moving focus | Both | Local cache | Ships | Done (08c, 10) |
| Hero text fades out then in; backdrop crossfades | Netflix | — | Refactor guide, "TV home page" | Done (08c, 10) |
| Returning from details or player restores row and card | Both | — | §1 | Done (08c, 10) |

A skeleton mirrors the component it stands for, with the same radius token, size and place: card artwork `medium` (2:3 or 16:9 as the real row, same gap and padding), button placeholders `medium` at the real button's size, text lines and badges `small`. The hero skeleton follows `BackdropHero`'s state 1 part for part (title slot, rating chip, facts line, Play), so nothing moves when content arrives. Only progress tracks stay round.

No shared-element zoom from card to details: page changes are a plain short fade, off when system animations are off.

## 6. Proposed ROADMAP rows (not yet in `ROADMAP.md`)

| # | Task | Depends on | Size |
| :-: | :-- | :-: | :-- |
| 10c | For you: numbered Top 10 (from Trending) and "Because you watched" row | 10 | Medium |
| 10d | For you: "My List" row for favourite movies and series | 10 (24f later makes it title-level) | Small |
| 10e | Hold-OK side panel on For you and Search, with "Remove from Continue watching" | 12, 14 | Medium |
| 14b | Search: trending row when the query is empty | 14 | Small |
| 25 | Later: collections row on movie details (`core/` metadata and database change) | 24d | Large |
| 26 | VOD player: skip button, next-episode card and controls in the Mono style (looks only) | 08c | Medium |

10d extends Task 10's row list (owner approved): My List on For you, while Library keeps the full lists. Order of work: 10e, 10c, 10d, 14b, 26, then 25.

Mobile gets these through Tasks 18–21. Shared row logic for 10c and 10d belongs in a shared module from the start.
