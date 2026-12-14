# Task 13 🎨: Live TV — EPG Grid & Player Overlay

## Prerequisites
Task `09` done. Approved mockup `docs/design/13-live.png`. Read `docs/ui-refactor-guide.md`. Restyle the existing screen in place, keeping its ViewModel; it must work in both shells.

## Principle
Live TV stays **guide-first**. This task restyles the existing EPG grid and live overlays with the new design system; it does not replace them with rows, and it does not change the EPG engine in `core/`.

## Live tab
- Left: category list (Favourites and Recent first).
- Right: the EPG grid (channels × time) using the new tokens: channel logo + number + name, programme cells sized by duration, a "now" line, past programmes dimmed, catch-up marked with a small icon.
- A small preview strip at the top shows the focused programme's title, time and description (debounced).
- OK on a current programme plays the channel; OK on a past programme with archive plays catch-up.

## Player overlays
- **Info bar** on channel change: logo, number, now/next with progress.
- **Channel list overlay** (OK during playback): translucent panel on the left with category switcher and current programme per channel; Up/Down zaps when the overlay is hidden.
- No blur: translucent fill + scrim only.

## Verification
- Scrolling the grid quickly across 500+ channels and 24h stays smooth on the Fire TV.
- Zapping releases the previous stream before starting the next (one connection limit).
- Screenshots in `docs/design/after/13-*.png`.
- When the last step of this task is done, tell the owner Task `13` is ready to be marked `✅ منجز` in `ROADMAP.md`.
