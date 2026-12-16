# MonoTV UI Refactor Guide

Read this before any task in Phase 4, Phase 5 or Phase 6. These rules override your own defaults.

## Goal
A content-first, Google TV–style experience on top of the existing OwnTV engine: a home screen of rows with a large backdrop hero, rich details pages, and fast navigation.
**One product, two form factors:** MonoTV (`tv/`) and MonoTV Mobile (`mobile/`) have the same screens, the same structure, the same look and the same behaviour. Only layout, input (D-pad vs. touch) and sizes adapt to the screen. MonoTV is used by other people with their own sources, so nothing may assume one provider, one language or one device.
Borrow **patterns**, never **branding**: no Google logos, colours, fonts, icons or wording.

## What already exists (from reading the code)
- The TV app is large (~82k lines of Kotlin, ~90 ViewModels); mobile ~60k lines, ~70 ViewModels. ViewModels live in each app, not in `core/`.
- TV Home already has a hero pager and rows (Continue movies/series, favourite channels/movies/series, recent channels, Now trending, On now) with per-profile row settings. Search already runs on SQLite FTS (`unicode61`) with per-profile recent searches. Navigation is a side dock (`OwnTVShell`).
- So the refactor is mostly a **new look and a new navigation shell on top of screens that already have the right structure**, not new features.

## Architecture rules
1. **`core/` is the engine and stays as it is.** Change it only when a prompt says so (each prompt lists what is allowed), and only to expose data the new UI needs.
2. **Restyle in place, screen by screen.** Keep each existing screen's ViewModel and data flow; replace its composables with versions built on the new tokens and components. Do not build a second copy of a screen next to the old one. Safety comes from small commits, git and the `0.x` releases.
3. **Only the navigation shell is new.** The Google TV–style top-tab shell (Task 09 on TV, Task 18 on mobile) is built next to the current dock/shell behind a `useNewUi` setting (DataStore, default `false`, "New interface" in Settings), because changing navigation touches every screen at once. Restyled screens must work inside both shells until the cutover tasks (16 TV, 22 mobile) remove the old shell and the switch.
4. **Shared UI module:** `ui-shared/` (a new Gradle project at the repo root, included in `tv/` and `mobile/` with `includeBuild("../ui-shared")`, created in Task 08) holds the design tokens, theme, `MonoLogo`, rating labels, formatters and image-loading settings. Move a ViewModel or model there only when a task touches the same screen in both apps and the two copies really do the same thing; sharing ViewModels is not a goal on its own (TV and mobile versions often differ a lot, e.g. Live).
5. **No duplicated logic in new code.** If a composable needs business logic that sits inside another composable or Activity (see the Task 07 report), extract it into the ViewModel, a use case or a repository first, in its own small commit.
6. **Strings:** all new text goes into string resources; follow the repo's i18n rules (`tools/i18n`, `verifyI18nLiterals`) so the 26 languages keep building.
7. Small commits, one screen per task. The build of **both** apps must stay green after every commit.

## Design tokens (Task 08 creates them in `ui-shared/`)
- **Colours:** come from the active theme only: `background`, `surface`, `surfaceVariant`, `accent`, `onBackground`, `onSurfaceMuted`. No hard-coded colours in screens. Both apps offer the same themes. (`brand/themes.json` is canonical for the 6 dark themes' `background` and `accent`; `MonoColors` in `ui-shared/` is the source for the derived dark surface/muted/error/scrim values and light-mode values.)
- **Type:** Readex Pro for all UI text, one scale per form factor:
  - TV (10-foot, body never below 16sp): `display 40`, `title 28`, `heading 22`, `body 18`, `label 16`.
  - Mobile: `display 28`, `title 22`, `heading 18`, `body 16`, `label 14`.
- **Radius:** `8 / 12 / 16 / 24 / pill` on both. Cards 16, buttons pill, dialogs and sheets 24.
- **Spacing:** 4-point scale. Safe area: TV 48dp left/right and 27dp top/bottom (overscan); mobile 16dp side margins plus system insets (edge-to-edge).
- **Logo:** the `mono▸tv` vector from `brand/`, with only the play triangle tinted by `accent`.

## Mobile adaptation (applies to every mobile task)
- **Navigation:** the phone's tabs and bars are decided when mobile's turn comes (Task 18). Until then nothing changes on mobile.
- **Touch:** targets at least 48dp; ripple plus a subtle scale on press instead of D-pad focus; pull-to-refresh where data can refresh.
- **Layout:** portrait first, landscape supported. Grids: 3 poster columns in portrait, 5–6 in landscape and on tablets. Hero: 16:9 backdrop at the top of Home, swipeable, with no automatic rotation while the user is scrolling.
- **Live TV:** portrait shows a channel list with now/next and progress; landscape and tablets show the full EPG grid. Same data and same actions as TV.
- **Player:** keep the existing mobile gestures (volume, brightness, seek); restyle overlays with the shared tokens.
- **Same behaviour:** favourites, Continue watching, filters, sort, search and settings work and save exactly like on TV (per profile).

## Focus & navigation (D-pad)
- Every focusable element shows focus clearly. There are two kinds:
  - **Image cards:** scale 1.05–1.08 through `graphicsLayer`, plus a 2dp `accent` ring drawn with `drawWithCache`.
  - **Text controls** (tabs, `PillButton`, icon buttons): a solid fill, no ring and no scale. The fill is `onBackground`, the text or icon is the `background` colour.
- `PillButton` not focused: primary is filled with `accent`, secondary with `surfaceVariant`.
- Never animate size, padding or layout on focus.
- Focus is restored when returning to a screen or row (same row, same item).
- Left/right move inside a row, up/down move between rows. Up from the top row moves to the tabs; on For you it goes to the hero's Play button first.
- Back: closes overlays first; from a row it goes to the selected tab; from the tabs it returns to the previous tab, then to For you; Back on For you asks before exiting.
- No focus traps; every screen is fully usable with the remote alone.

## TV top bar (`TabBar`)
- Order: logo, **For you · Live · Movies · Series · Sports · Library** (Arabic: لك · مباشر · أفلام · مسلسلات · رياضة · المكتبة), then search, profile, weather and clock at the far end. Mirrored in RTL.
- No underline, no ring, no accent-coloured text. Tab widths and positions are the same in every state.
- Selection follows focus: resting on a tab for about 300ms selects it, OK selects at once, passing quickly selects nothing. Leaving the bar downwards first selects the focused tab; coming back lands on the selected tab. Search and profile open only with OK and are never selected.
- While the bar has focus only the focused item has a pill; otherwise the selected tab has a quiet `surfaceVariant` pill.
- Weather and clock: `onSurfaceMuted`, label size, not focusable. When space is short the weather is hidden first. Weather off leaves no gap.
- The bar shows the time only; the date is shown in the EPG guide. Clock and weather have no colour setting of their own (the old one goes in Task 09).
- **For you** is always there and cannot be hidden. Any other tab disappears only when all of its content is hidden. Library stays while Favourites is available. History is in Library.
- There is no "Continue" or "Last channel" pill: Continue watching is a row in For you, and the remote shortcuts for it stay.
- Multiview has no entry of its own in Live: it stays in the channel menu.

## TV home page (`HeroPage`, `HeroCarousel`)
The backdrop starts at the top of the screen and fades into the page at the bottom and on the text side.
- **Featured mode** (focus in the bar or on the hero buttons): 5–7 slides, crossfade, every 8 seconds, looping. No advance while a button has focus, in the background or with animations off. One press past the last button or before the first shows the next or previous slide, focus on Play. Dots are not focusable; one slide has none.
- **Browse mode** (focus in a row): bar, dots and buttons fade out and the hero becomes the focused card's info panel: title (2 lines), year · rating · duration · genre (only what exists), 2 lines of description. Channels: name, programme, times, progress. Continue watching: also time left. No backdrop: plain page.
- The panel is about half the screen and its height does not change while browsing. The focused row sits directly under it; rows never go behind the text. The featured hero also holds the bar and buttons, so it may reach a little lower, pushing the rows down until one takes focus.
- The focused card and its title are always fully visible, and panel text is never clipped (`HeroLayout`). When UI Zoom or font size leaves little space: the description goes to one line, then none, then the next row stops showing, and last the title keeps to one line.

## Performance budget (from the 04a report)
- 60fps while holding a D-pad arrow on the weakest supported device (the Xiaomi Fire TV).
- No live blur, no `RenderEffect`, no animated shadows. Use a static backdrop image with a gradient scrim instead.
- The TV info panel changes after focus has rested for about 300ms; moving quickly changes nothing. Other backdrop and metadata updates are debounced 150–250ms.
- At most 2 decoded backdrops, each no larger than the screen. A panel change recomposes no row.
- Images are decoded at the exact card size; no crossfade while scrolling fast.
- Lazy rows and grids always have stable `key`s and `contentType`.
- No trailer autoplay, no video previews in rows.

## Screen rules
- **Live TV stays EPG-first.** The guide grid is the core of the Live tab; the new UI restyles it, it does not replace it with rows.
- Rows show at most ~20 items before a "See all" card.
- Ratings use the monochrome rating labels from Task 05; no star icons.
- Empty, loading and error states are designed for every screen (skeleton cards while loading, a clear message plus Retry on error).
- Text from providers can be Arabic or English: use `TextDirection.Content` and let titles truncate with an ellipsis.
- **TV text (`MonoText`, never `androidx.tv.material3.Text`):** New TV components and restyled TV screens must not use `androidx.tv.material3.Text`, because it wraps text in `CompositingStrategy.Offscreen` and clips Readex Pro Arabic descenders. Task `08c` adds `MonoText` built on `BasicText`, and all new TV components use it.

## Cards and rows
- Home movie and series rows use `LandscapeCard` (16:9). `PosterCard` (2:3) is for the Movies, Series and Search grids.
- Under a card in a home row there is only the title, on one line; it does not scroll, because the info panel shows it in full. Year and rating are in the panel. Grids have no panel, so they keep title, year, rating and the scrolling title.
- A title with only a portrait poster: the whole poster, uncropped, at the start side on `surfaceVariant`, the title beside it (up to 3 lines) and no second title under the card. No picture at all: only the title on `surfaceVariant`. Card and row height stay the same.
- 24dp from the end of one row to the next row's title, on every page (`MonoSpacing.rowGap`).

## Design gate
Tasks marked 🎨 need an approved mockup in `docs/design/<task-number>-<screen>.png` (TV) or `docs/design/<task-number>-<screen>-mobile.png` (mobile), or `.pdf`. Mobile tasks may also follow the approved TV mockup of the same screen plus the Mobile adaptation rules above when no mobile mockup exists. Match its layout, sizes and spacing. If something in the mockup is impossible or would break the performance budget, stop and report it instead of improvising.

## Done means (every task)
- Builds cleanly; existing unit tests pass.
- Tested on the Fire TV with the remote: navigation, focus restore, Back, and the empty/error states.
- The restyled screen works inside both the old and the new navigation shell (until the cutover task of that app).
- If the task touched `ui-shared/`, **both** apps build and still work.
- Mobile tasks: tested on a phone in portrait and landscape, with touch only.
- Screenshots of the new screen added to `docs/design/after/`.
- Task badge updated in `ROADMAP.md`.
