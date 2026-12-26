# Changelog

All notable changes to MonoTV are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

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
