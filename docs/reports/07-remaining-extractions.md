# Remaining UI Extractions & Refactors (Outside Task 08b)

> **Rule:** Do each extraction **only** inside the roadmap task that restyles that screen or component. Do not perform speculative extractions ahead of time (Task `08b` handles hoisting global overlays out of `OwnTVShell.kt` separately).

All paths below are under `tv/app/src/main/java/tv/own/owntv/` unless noted otherwise.

## 1. Remove `koinInject()` and business logic from composables

| File (and lines) | What to extract | Roadmap task |
| :--- | :--- | :--- |
| [AddSourceScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/setup/AddSourceScreen.kt#L187-L230) (`187–188`, `203–205`, `220`, `227–230`) | Injects `SettingsRepository`, `ProfileDao`, `XtreamClient`, `ChannelDao`, `SourceDao`, `SourceTester`, `ConnectionLimits`, `OwnTVPlayer`, `LivePreviewEngine`, and `LiveEnginePool` directly in the composable. Move setup/test/save orchestration into a ViewModel or use case. | Task `15` (Settings & profiles / sources) |
| [FilesScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/files/FilesScreen.kt#L120-L237) (`120`, `125`, `150–151`, `194`, `237`) | Injects `SettingsRepository`, `SourceDao`, `DownloadServerProfileStore`, `FilePlacePicker`, `LocalFileProgressStore`, and `OkHttpClient` directly in the composable. Extract into `FilesViewModel`. | Task `09` (Library tab hosts Files; extract when Files screen is restyled) |
| [PlaylistPickerDialog.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/shell/components/PlaylistPickerDialog.kt#L47-L49) (`47–49`, under `features/shell/components/`) | `StagePlaylistMenu` injects `ChannelDao`, `MovieDao`, and `SeriesDao` directly to compute per-playlist item counts. Move counts into `ShellViewModel` or a playlist-counts ViewModel. | Task `09` (if reused/restyled in `MonoShell`) or Task `16` (if replaced at cutover) |
| [AudioPlayerHud.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/player/AudioPlayerHud.kt#L101-L110) (`101`, `105`, `110`) | Injects `SleepTimer`, `SettingsRepository`, and `OkHttpClient` and runs tags/artwork/lyrics/waveform/streamInfo loading directly inside the composable. Extract into an audio-player state holder / ViewModel. | Player overlay restyle (when `AudioPlayerHud` is restyled) |
| [AudioNowPlayingBar.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/player/AudioNowPlayingBar.kt#L140-L141) (`140–141`) | Injects `OkHttpClient` and `SettingsRepository` inside the composable for cover-art lookup. Feed cover state from a ViewModel / state holder. | Task `09` (when integrating the audio bar into `MonoShell`) or player overlay restyle |
| [RecordingConflict.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/player/RecordingConflict.kt#L39-L41) (`39–41`) | Injects `RecordingActivityTracker`, `RecordingManager`, and `RecordingDao` directly inside the dialog composable. Move conflict resolution into `LiveViewModel` / recording controller. | Task `13` (Live TV & EPG) |
| [DownloadWatchPrompt.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/downloads/DownloadWatchPrompt.kt#L32) (`32`) | Injects `DownloadWatchGuard` directly in the dialog composable. Route prompt state through a ViewModel or host state. | Task `09` (Library / Downloads entry) or when Downloads UI is restyled |
| [HomeScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/home/HomeScreen.kt#L184) (`184` `HeroPreviewEngine`, plus `1179–1284`; also `787` `DownloadDestination`) | Injects `HeroPreviewEngine` for inline hero video playback (`184`, `1179–1284`) and `DownloadDestination` (`787`). Drop inline hero video preview per [docs/ui-refactor-guide.md](../ui-refactor-guide.md) and remove direct `koinInject()`. | Task `10` (Home / "For you") |
| [MorePages.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/more/MorePages.kt#L630) (`630`) | Injects `UpdateManager` directly in the composable. Route update state through `SettingsViewModel` / `MoreCountsViewModel`. | Task `15` (Settings, Profiles & About; `More` replaced by Library in Task `09` and removed in Task `16`) |

## 2. Split monolithic screens / cards

| File (and lines) | What to extract | Roadmap task |
| :--- | :--- | :--- |
| [SeriesScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/series/SeriesScreen.kt#L161) (`161` `SeriesScreen`, `1247` `EpisodeView`, 2,026 lines) | Separate the series browse grid from `EpisodeView` so the browse grid and dedicated details/episodes screen are cleanly decoupled. | Task `11` (Details screen) and Task `12` (Movies & Series browse) |
| [VodStage.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/shell/components/VodStage.kt#L350) (`350` `VodDetailsCard`) | Decouple the Stage side-card from the dedicated details screen and browse grids. | Task `11` (Details screen) and Task `12` (Movies & Series browse) |

## 3. Replace multi-frame focus-retry loops

| File (and lines) | What to extract | Roadmap task |
| :--- | :--- | :--- |
| [FocusTrap.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/ui/components/FocusTrap.kt#L66-L115) (`66–115` `restoreAfterDialogClose`, 10-frame `withFrameNanos` loop) | Replace the 10-frame scroll/focus retry loop with deterministic focus restoration (`focusRestorer` / target item keys) as screens migrate off Stage dialogs. | Task `08c` (focus foundations) and Tasks `10`–`15` (screen by screen) |
| [MoviesScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/movies/MoviesScreen.kt#L407-L412) (`407–412`, `repeat(40)` `withFrameNanos` focus-reclaim loop) | Replace the 40-frame focus-reclaim loop with deterministic focus restore. | Task `12` (Movies & Series browse) |

## 4. Collapse top-level multi-flow collection into single UI state objects

| Area / Files | What to extract | Roadmap task |
| :--- | :--- | :--- |
| Top-level screen composables (`HomeScreen.kt`, `LiveScreen.kt`, `EpgScreen.kt`, `MoviesScreen.kt`, `SeriesScreen.kt` / `EpisodeView`, `SearchScreen.kt`, `SettingsScreen.kt`) | Consolidate scattered top-level `collectAsStateWithLifecycle()` calls into a single immutable UI state object (or scoped sub-states) per screen to avoid broad recomposition churn. | Each screen's restyle task: Tasks `10`, `11`, `12`, `13`, `14`, `15` (and `04b` for any remaining hotspots) |

## 5. Do not inherit per-draw shadow allocations in new components

| File (and lines) | What to extract / avoid | Roadmap task |
| :--- | :--- | :--- |
| [StageDraw.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/ui/stage/StageDraw.kt#L57-L82) (`57–82` `drawBoxShadow`, allocating `android.graphics.Paint` + `setShadowLayer` and path clipping per draw) | New Mono components must **not** call `drawBoxShadow` / `stageFocusDecor`. Use `graphicsLayer` scale + `drawWithCache` accent border per [docs/ui-refactor-guide.md](../ui-refactor-guide.md). | Task `08c` (`FocusableCard` & TV components) and Tasks `09`–`15` (legacy Stage draw removed in Task `16`) |
