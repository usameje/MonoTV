# Changelog

All notable changes to MonoTV are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [0.4.0] - 2026-12-29

### Added
- **Service check on TV:** "Fix problems" in Settings asks the playlists, guides, film details, trailers, subtitles and skip times, and looks at the free space. A problem comes first, with what to do about it.
- **"Who is watching?" is a new start screen on TV:** the profiles are a list of round pictures with an edit button, beside a film or series from your playlists that you can open right after choosing a profile. It shows only titles that are safe to show before a profile is chosen.
- **20 new profile pictures** in the colours of the theme, on TV and phone. On TV the picture of the profile in use stands in the top bar.
- **12 or 24 hour clock on TV,** as you choose in Settings. The clock in the bar is larger.
- **Channel logos on TV** come from the public iptv-org list first, when the name and country match. The country comes from the channel's or its category's name, and small differences in writing do not matter. The provider's logo is next, then the picons collection, then the channel's name. A missing or broken picture gives way to the next source by itself. A "+1" channel has the logo of its channel, and a coloured badge that is readable by itself gets no white box. A general picture the provider gave many channels comes after a channel's own picons logo, and a small logo in a large empty picture fills its place.
- **Provider labels on TV are badges:** a word like "VIP:" that a provider puts in front of many channel names is a small badge beside the clean name. Inside a category whose title already says it, the badge is left out. A colon that belongs to a real name stays.

### Changed
- **New Settings on TV:** a menu at the side, rows in cards with their value under the name, and an explanation of the row you are on beside them. Everything that opens inside is a page of the same design, and Back returns to its row. The person icon opens Settings directly.
- **Playlists and guides on TV:** the facts of a playlist or guide stand in order beside the list. Adding one asks only for what is needed, with an explanation for every field; the rest is under Advanced options.
- **Categories and hidden** is one page in the TV Settings. One press on a hidden category, channel, film or series shows it again.
- **Colours on TV** show a live preview of each theme before you choose it, and the start screen has the colour of your theme.
- **Changing the app's language on TV** happens in place, without a flicker.
- **New Library on TV:** My List, History, Downloads, Recordings and Files are pages of one design, chosen from a menu at the side. Films and series are posters without text; the title, facts and description of the one you are on stand above the rows, over its picture. History also holds the channels you watched, Downloads shows progress on the poster and pauses or resumes with OK, and holding OK opens every other action.
- **One order for a title's facts on TV:** Films and series show the year, the length or seasons and the genres in this order on every page. The badges stand side by side: rating and quality on their own line above the facts, rating and age at the start of the line in Library and Search. They all have one height, and For you shows the quality as well. Genres are one list with commas, and a dot stands only between two different facts.
- **Files on TV** is one list: your folders and servers at the side, the open folder beside them. Back goes up a folder, OK continues a video where you left it, and holding OK offers starting over, another app, downloading and deleting.
- **New Search on TV:** results are the Library's cards, films and series as posters without text, and the title, facts and description of the one you are on stand under the keyboard, with its picture behind the page. Before you type, your recent searches and what is trending are there. The buttons over the results show one kind at a time, OK on a channel plays it, and holding OK opens the options.
- **Windows on TV have one look:** an icon, a title and a short line that explains what the window does, for leaving the app, reminders, adding and syncing a source, scheduling a recording, catch-up times, moving channels and categories, choosing folders and typing names.
- **One set of icons** in the TV app, with the same line everywhere.
- **Names on TV are typed with the app's own keyboard.** The keys for space, delete and clear show only an icon.
- **App updates on TV** download in the background without interrupting what you watch. When one is ready, a window says what is new and what happens next, then Android's own install screen opens; its Open button brings you back.

### Removed
- **Weather** is gone from the TV app.
- **Engine and decoder settings on TV:** the app chooses by itself. The choice in the player for one film or channel stays.
- **The Quick group of the TV Settings,** the developer page, and settings that are now a fixed value.

### Fixed
- **Audio and subtitle language lists in the TV Settings** open at once.
- **Files on TV** says when Android's storage permission is missing, and asks for it.
- **The player's tabs and labels on TV are readable over a bright picture:** the bottom of the picture is darker behind the controls, the live tabs and the episodes.

## [0.3.2] - 2026-12-28

### Added
- **Favorite categories:** hold OK on a category in Live TV, Movies or Series to add it to the favorites. Favorite categories lead the list and carry a small white heart, the same one as on favorite channels, for each profile. Favorites in Live TV shows only them and your favorite channels, the first three get a row on the Live TV home page, and in Movies and Series they come first in the row of categories. Move in a category's menu changes their order, and so does the Customize page in Settings, where favorites come first too.

### Changed
- **Simpler TV player:** a small options panel takes the place of the long side menu. For a channel it holds sources, favorite, picture size, recording and sleep timer; for a film or an episode speed, quality, picture size and sleep timer.
- **Audio and subtitles** share one button and one panel in the TV player, with subtitle style and sync inside it.
- **One channel list in the TV player:** the arrow toward the edge opens the channels, and once more the categories in their place; the opposite arrow or Back returns the same way. Recently watched is one of the categories. The list lies on the darkened video, with a white card on the row you are on.
- **Player direction:** texts, panels and lists of the TV player follow the app's language. The timeline and the buttons stay left to right.
- **Player badges** on TV show picture quality, HDR, frame rate and surround sound, no longer codecs. A live channel's frame rate appears within about a second of steady video.
- **Category lists** in the TV guide and in the category picker of Live TV, Movies and Series have the look of the player's list: a white card on the category you are on, and the others fade a little around it.
- **Watched** counts from 90% of a film or episode instead of 95%.
- **Picture quality on channel cards** is a smaller badge. It appears after about 2 seconds of watching instead of 10, and corrects itself when the channel's picture gets better.
- **Larger posters:** a row of films or series shows larger posters with more room between them, seven across instead of nine.
- **Favorite channels on the home page** use the same cards as Live TV, with the heart and the picture quality.
- **See all** ends a row only when its list has more than the 20 cards the row shows.
- **Recently watched in Live TV** is a row on the Live TV home page, with See all for the whole list, and no longer a button above the channels.
- **Channels without a guide** keep their place in the guide's list, and their row says "No guide". The separate row for them is gone.

### Removed
- **Multiview, the mini player and audio only** are gone from the TV app. The phone app keeps them.
- **From the TV player:** the previous-channel button (the remote shortcut stays), the switch to a match's other channels, the engine switch (the engine is still chosen in Settings), the manual report button, and favorite for films.

### Fixed
- **Programmes in the player:** a gap in the stored guide is filled from the provider's own guide, and the next programme shows as soon as it starts.
- **Next-episode button:** fills evenly instead of once a second.
- **First screen:** For you, Movies and Series wait for their first pictures even when the lists take long to load, for 4 seconds at most, and a card keeps its picture until a better one has loaded.
- **Audio and subtitle panel:** Down now enters the language and track lists, for films, episodes and Live TV, and the lists follow the next episode or channel.
- **Guide button in the player:** opens the guide on the channel that was playing, instead of the page the channel was started from.
- **Up/Down in Live TV:** follows the choice in the player button settings again.
- **Similar series:** no longer show the title and picture of a film that shares the same TMDB number.
- **Related titles:** cards ask for their missing pictures and ratings once they are on screen.
- **Movies and Series hero:** every slide can show its trailer, not only the first.
- **Player shelves:** Down returns to the last card even after the row was scrolled, and the schedule loads for the new channel after CH+/CH-.

## [0.3.1] - 2026-12-26

- **Bottom-only Live TV HUD:** Made the Live TV HUD bottom-only with an empty top frame.
- **Strict LTR player chrome in Arabic:** Kept the player left-to-right in Arabic.
- **Live TV D-pad Up/Down zap:** Added Live TV channel zapping with Up/Down without opening the full HUD.
- **Back closes the zap banner:** Closed the zap banner without leaving the player.
- **Live frame preview while scrubbing films:** Added a live frame preview while scrubbing films.
- **One channel shelf progress bar style:** Unified channel shelf cards on one progress bar style.

## [0.3.0] - 2026-12-26

### New TV Player HUD (Mono HUD v2)
- **Frameless cinema player HUD:** Redesigned the TV playback overlay with a clean, edge-to-edge layout featuring theme-colored translucent scrims and panels with zero blur.
- **Always-present LTR timeline:** Added a unified, theme-colored progress bar that stays strictly left-to-right for both VOD scrubbing and Live TV (including live channels without EPG programme metadata), alongside a live pulse indicator.
- **Stream quality & FPS tech badges:** Display detected resolution, HDR/codec, and frame-rate metadata using `MonoTechBadge` chips with automatic FPS appending and deduplication.
- **2-column Audio & Subtitles panel:** Rebuilt track selection into a dedicated two-column panel for faster D-pad switching between audio tracks, subtitle tracks, and subtitle styling options.
- **Borderless circular controls & silent quick seek:** Refined transport controls with borderless circular focus buttons, a streamlined buffering spinner, silent quick-seek feedback, and an in-player Episodes drawer with season switcher and episode thumbnail playing badge.
- **Redesigned Audio-Only stage:** Updated the Audio-Only playback screen and minimized top-bar pill to match the Mono editorial style.
- **Cross-season Next Episode queue & Season Premiere card:** Fixed season-finale auto-advance to queue the first episode of the next season and styled the Season Premiere next-episode prompt.

### Live TV & In-Player EPG
- **Live TV bottom shelf (`On now` / `Info` / `Schedule`):** Added a tabbed in-player Live TV shelf so you can browse what is airing across channels, inspect the current programme details, and view the upcoming schedule without leaving playback.
- **Zap banner & EPG resolution fixes:** Polished the channel-zapping EPG banner and fixed `On now` card programme resolution for live channels.
- **Cleaned channel & programme titles:** Stripped noisy provider tags such as `F:`, `UK:`, `AR:`, and `RAW` / `ᴿᴬᵂ` / `[RAW]` / `(RAW)` from Live TV channel and EPG titles while preserving real names and release years.

### Player Architecture & Playback Reliability
- **ExoPlayer primary for VOD + FFmpeg audio default:** Switched VOD playback to ExoPlayer by default (with a one-time settings migration and a direct scan-out subtitle guard) and enabled the FFmpeg audio decoder by default for broader format support such as DTS.
- **Structured hidden mpv fallback logging:** Added structured `MpvFallback` reason logging whenever playback automatically falls back to mpv.
- **Unified `PlaybackEngine` & `PlayerVideoSurface`:** Completed the player-core refactor across `core/`, `tv/`, and `mobile/`, replacing engine-specific call sites with a unified `PlaybackEngine` interface and `PlayerVideoSurface`, and decomposing `OwnTVPlayer`, `LivePreviewEngine`, and the TV HUD into focused, maintainable collaborators.

### Visual Polish & Bug Fixes
- **Audio-only & concurrency fixes:** Resolved deferred audio-only state handling, concurrency edge cases, and playback report labels across TV and mobile.
- **Test stability:** Fixed a DataStore-to-Looper race condition in `MpvConfiguratorTest` and added unit/Robolectric test coverage for cross-season queues, HUD key handling, Live TV EPG shelves, themes, and tech badges.

### Localization & RTL
- **28-locale coverage:** Added and translated all new Mono Player HUD v2, Live TV EPG shelf, and subtitle style strings across all 28 supported locales.
- **Strict LTR playback chrome in RTL locales:** Kept the player HUD timeline, action bar, bottom shelf cue, and audio transport controls strictly left-to-right in RTL languages such as Arabic and Central Kurdish.
