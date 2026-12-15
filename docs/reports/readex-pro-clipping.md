# Readex Pro Arabic Descender Clipping — Risky UI Text Locations

> **Rule:** Do **not** fix the old screens now. Each screen gets fixed when it is rebuilt in its roadmap task (using `MonoText` built on `BasicText` in `tv/`, and `MonoType` line heights `>= 1.473 × fontSize`).
>
> **Fixed separately (outside UI rebuilds):** TV `SubtitleOverlay.kt` and `SubtitlePreview` (`VideoPlayerSettingsScreen.kt`), plus Mobile `SubtitleOverlay` (`VideoStage.kt`).

## Why Readex Pro clips in legacy UI
`readex_pro_variable.ttf` declares `hhea`/`OS/2 sTypo` ascent `+1000` and descent `-250` (`UPM = 1000`), while Arabic final/isolated glyphs reach `yMin = -473` (`ي` dots) and `-456` (`ج`/`ح`/`ع`), and tashkeel reaches `-664..-987`. Because Compose defaults to `includeFontPadding = false` and `LineHeightStyle.Trim.Both`, single/last-line layout bounds end at `+0.250 em` below the baseline. Any offscreen layer, `clipToBounds()`, `.clip(...)`, `basicMarquee()`, or tight fixed height at or near the text bounds cuts off Arabic descenders.

## TV (`tv/app/src/main/java/tv/own/owntv/`)

- **Systemic across `tv/`:** **117 files** import `androidx.tv.material3.Text`, which appends `.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }` directly around `BasicText`'s layout box (`descent = 0.250 em`). Replacing `androidx.tv.material3.Text` with `MonoText` (`BasicText`) during each screen's Phase 4 rebuild removes that offscreen clip.

| File (`file:line`) | Risk / Mechanism | Roadmap task |
| :--- | :--- | :--- |
| [HomeScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/home/HomeScreen.kt#L1000-L1010) (`1000–1010`) | `stageText(112)` with `lineHeight = 112.mpxSp` (`1.00×`) and `LineHeightStyle.Trim.Both` + `tv.material3.Text` offscreen layer | Task `10` |
| [VodStage.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/shell/components/VodStage.kt#L229) (`229`, `268`, `336`, `353`) | `stageText(92)` with `lineHeight = 1.02.em`, cast caption `1.25×`, `Column(...clipToBounds())` + `tv.material3.Text` | Tasks `11` / `12` |
| [StageStatus.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/shell/components/StageStatus.kt#L188) (`188`) | `stageText(40)` with `lineHeight = 40.mpxSp` (`1.00×`) | Task `09` / `16` |
| [AudioNowPlayingBar.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/player/AudioNowPlayingBar.kt#L290) (`290`) | `basicMarquee(...)` (clips vertically to layout bounds) + `tv.material3.Text` | Task `09` / player restyle |
| [MiniPlayer.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/player/MiniPlayer.kt#L128) (`128`) | `basicMarquee(...)` (clips vertically to layout bounds) + `tv.material3.Text` | Player restyle |
| [StageRail.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/shell/components/StageRail.kt#L272) (`272`) | `.clipToBounds()` on rail container + `tv.material3.Text` | Task `16` (removed at cutover) |
| [Type.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/ui/theme/Type.kt#L18-L71) (`18–71`) | `displayLarge` `40/48` (`1.20×`), `headlineLarge` `30/36` (`1.20×`), `titleLarge` `22/28` (`1.27×`), `labelLarge` `14/18` (`1.29×`) | Replaced by `MonoType` in Tasks `09`–`15` |
| [ContentMenuSettingsScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/settings/ContentMenuSettingsScreen.kt#L110) (`110`) | Tight fixed `Row(Modifier.height(36.mpx))` + `tv.material3.Text` | Task `15` |
| [SportsCalendarScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/sports/SportsCalendarScreen.kt#L304) (`304`, `466`) | Fixed `Row(Modifier.height(50.mpx))` / `Row(Modifier.height(36.mpx))` + `tv.material3.Text` | Task `13` / Sports restyle |
| [SettingsStage.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/settings/SettingsStage.kt#L359) (`359`, `556`) | Fixed `Row(Modifier.height(44.mpx))` / `Box(Modifier.height(56.mpx))` + `tv.material3.Text` | Task `15` |
| [GuideWidthSettingsScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/settings/GuideWidthSettingsScreen.kt#L128) (`128`) | Fixed `Row(Modifier.fillMaxWidth().height(52.mpx))` + `tv.material3.Text` | Task `15` |
| [JellyfinMusicScreen.kt](file:///home/usameje/Work/MonoTV/tv/app/src/main/java/tv/own/owntv/features/files/JellyfinMusicScreen.kt#L307) (`307`, `318`) | Fixed `Row(Modifier.height(56.mpx))` + `tv.material3.Text` | Task `09` / Files restyle |

## Mobile (`mobile/app/src/main/java/tv/own/owntv/mobile/`)

| File (`file:line`) | Risk / Mechanism | Roadmap task |
| :--- | :--- | :--- |
| [MoviePage.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/library/MoviePage.kt#L169) (`169`) | `stageText(36f, ..., lineHeight = 1.02f)` (tight multi-line Arabic title spacing) | Task `19` |
| [SeriesPage.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/library/SeriesPage.kt#L452) (`452`) | `stageText(36f, ..., lineHeight = 1.02f)` | Task `19` |
| [TrendingHero.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/home/TrendingHero.kt#L209) (`209`, `373`) | `lineHeight = 1.05f` / `1.1f` on hero titles | Task `18` |
| [StageChrome.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/shell/StageChrome.kt#L233) (`233`, `445`) | `lineHeight = 1.2f` / `1.05f` | Task `18` / `22` |
| [StageMedia.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/stage/StageMedia.kt#L189) (`189`) | `lineHeight = 1.2f` | Task `18` |
| [SettingsScreen.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/settings/SettingsScreen.kt#L139) (`139`) | `lineHeight = 1.25f` | Task `21` |
| [GuideGrid.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/screens/guide/GuideGrid.kt#L198) (`198`) | `.clipToBounds()` on programme cells | Task `20` |
| [MobileShell.kt](file:///home/usameje/Work/MonoTV/mobile/app/src/main/java/tv/own/owntv/mobile/ui/shell/MobileShell.kt#L734) (`734`, `744`) | `.clipToBounds()` on shell containers | Task `18` / `22` |
