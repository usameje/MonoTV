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
- **Home & Browse Rows (`ForYou`, `Movies`, `Series`):**
  - Full-bleed backdrop hero with directional + bottom gradient scrims, `~300ms` debounced top info panel (title/TMDB logo, metadata, clamped plot, primary Play/Resume + action pills).
  - Live-preview horizontal rows with crisp accent focus ring and subtle scale.
  - Home movie/series rows use clean 2:3 `PosterCard` (no caption below; fallback title on `surfaceVariant` when artwork is missing); Continue watching uses 16:9 `LandscapeCard` with progress bar and 1-line title; grids show caption, year, and monochrome rating label (`IMDb`/`TMDB`, no star icons).
- **Movie & Series Details:**
  - 3-column full-bleed Details architecture (backdrop + info/action column + rich metadata) with action pill row (`Play`/`Resume`, `Start over`, `Favorite`, `Trailer`, `Download`, `⋯` options).
  - Series Details features a **horizontal 16:9 episode strip** with a **focused-episode header** above the strip (episode number/title, air date/runtime/progress, and synopsis) plus season switcher pills, sort/view controls, and near-opaque `⋯` / episode / sort menus.
  - Secondary rows below for Cast and More Like This; full overview opens in a near-opaque Mono dialog with D-pad Up/Down scrolling.
- **Global Search:**
  - **Two-column fixed-keyboard** layout: a fixed on-screen keyboard column alongside a **live-preview** results column.
  - Locale-matched keyboard layouts (auto-selecting EN QWERTY or AR layout from app locale with quick language toggle; key grid locked to LTR so physical positions never mirror in RTL).
  - Separate filtered result rows for **Series**, **Movies**, **Live TV** (channels & on-now programmes), plus quick filter pills (`All`, `Live TV`, `Movies`, `Series`, `Programmes`), recent searches, and empty/loading states.
- **Live TV (Unified `MonoLiveScreen` — Zero OwnTV Stage Reuse):**
  - Under `MonoShell`, tapping the **Live** (`مباشر`) tab opens **one unified screen** combining a full-bleed live preview, compact start-side category rail, and compact Prime Video EPG grid — dropping `LiveStage`, `GuideStage`, `GuideCore`, and Stage pill/hint bars completely.
  - **Full-Bleed Top Live Preview (~36–38% viewport height):** Full-bleed live video preview of the focused channel (`~300ms` debounced tuning so rapid D-pad scrolling never spams the server) with smooth dark gradient scrims fading into `colors.background` on the bottom and start edges — zero floating preview card and zero giant `1080p`/`LIVE` badge clutter.
  - **Auto-Hiding Top Tab Bar:** The Mono `TabBar` hides cleanly when focus moves down into Live TV content (matching `For You` Browse mode) and restores when pressing Up from the top channel row / top of the category rail or pressing Back.
  - **Compact Start-Side Category Rail (~148dp, ~15–16% width, RTL-aware):** Compact `32–34dp` vertical items (`13sp`, `focusFill`/`onFocus` pill on focus, subtle active surface when selected, ~9–10 visible) with a compact top `🔍` search/filter trigger directly alongside the EPG grid (zero horizontal toolbar eating vertical space).
  - **Compact Unified EPG Grid (~84–85% width, 5–6 visible rows on 960×540dp at `MONO_TV_BASE_SCALE = 0.90f`):**
    - **Slim header (~24–26dp):** Active category label (`13sp` medium) + slim time axis (`11–12sp` muted, `westernDigits`, LTR-isolated) + crisp `1.5–2dp` vertical accent now-line.
    - **Unfocused row (`52–56dp`):** Compact `88–96dp` centered channel logo tile (plus tiny favourite heart if favourited — no oversized channel numbers or giant `3840P`/`4K` pills) + rounded programme cells (`13sp` title, `11sp` muted time, dimmed past/catch-up slots with subtle catch-up icon). Channels render **immediately** even with zero EPG entries (clean empty-EPG slot, never blocking on a spinner).
    - **Focused row (Prime Video inline expansion, discrete `102–106dp` height — zero height/layout animation):** Crisp `2dp` bright focus border, high-contrast channel logo tile at row start, and focused programme details inside the focused cell (channel name `12sp` bold, programme title + 2-line synopsis `11.5–12sp`, `X min left` + compact live/catch-up tag `11sp`), with upcoming programmes continuing smoothly on the timeline.
  - **IPTV Power Features & Overlays Without Clutter:** Short `OK` plays live/catch-up or prompts recording/reminder on future slots; `CH±` pages fast; **Hold `OK` or Menu** opens a near-opaque `MonoPopupMenu` (`popupSurface`) with Programme details / Full day guide, Favourites, Catch-up jump, Schedule recording / Reminder, Multiview, Day picker, Sort, EPG match / Offset, Rename / Hide channel, and Playlist switcher. Bottom of screen shows only one subtle `11sp` muted hint (`Hold OK for options`).
  - **In-Player Overlays:** `ChannelListOverlay`, `ChannelBrowserOverlay`, `CategoryBrowserOverlay`, and `LiveEpgCard` match the same compact Prime TV scale (`48–52dp` rows, `13sp` titles, directional dark video scrim, zero blur, zero giant badge pills).
- **Settings & More:**
  - **Two-pane Settings:** scrollable left section rail + right options column paired with a contextual help/editor pane (including live Mono theme picker with icon and banner previews).
  - **More hub:** profile header + Switch pill, optional near-opaque **Show playlist** switcher anchored beside its trigger, settings group launcher cards, Backup & Restore, Local Sync, Playback Error Log, About, and Developer tools.
