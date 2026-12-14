# MonoTV brand assets

Final logo: `mono▸tv` wordmark and `m▸` app icon. Letters are Nunito ExtraBold (800) converted to outlines, so no font is needed to render them. The play triangle is an equilateral triangle with strongly rounded corners, raised to the middle of the x-height so it reads as a play button, not a full stop.

**Launcher:** use the Midnight files only (one fixed icon and banner). The other themes are for in-app use and previews.

## Colours
- Letters: `#F2F2EE` on dark backgrounds, `#17181B` on light ones.
- Play triangle: the theme accent (Graphite uses silver `#A3A8B3`, so it stays distinct from the letters).
- Icon and banner backgrounds: the theme's dark base.
- Per-theme values: `themes.json` (Midnight, Graphite, Violet, Emerald, Amber, Rose).

## Files
| Path | What it is |
| --- | --- |
| `svg/icon-foreground-<theme>.svg` | Adaptive icon foreground, 108×108, transparent, artwork inside the 66 safe zone |
| `svg/icon-<theme>.svg` | Full square icon with background (artwork fills ~70% of the width), for legacy PNG mipmaps |
| `svg/wordmark-<theme>-on-dark.svg` | Wordmark, tight bounds, off-white letters |
| `svg/wordmark-on-light.svg` | Wordmark for light backgrounds |
| `svg/banner-<theme>.svg` | Fire TV banner source, 1280×720 |
| `png/banner/banner-<theme>-320x180.png` | Banner for `drawable-xhdpi` |
| `png/banner/banner-<theme>-640x360.png` | Banner for `drawable-xxxhdpi` |
| `png/banner/banner-<theme>-1280x720.png` | Large banner for README or store use, not for the APK |
| `png/icon/icon-<theme>-512.png` | 512 px icon preview |
| `Nunito-OFL.txt` | Nunito font licence (SIL OFL 1.1) |

## Recolouring
Every SVG has named paths: `play` takes the accent; `letters` (wordmark) and `m` (icon) take the letter colour. Change those `fill` values to make a new theme.
