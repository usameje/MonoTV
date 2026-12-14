# Task 20 🎨: Mobile — Live TV & Player Overlays

## Prerequisites
Tasks `13` and `18` done. Read `docs/ui-refactor-guide.md` ("Mobile adaptation"). Restyle the existing mobile screens in place, keeping their ViewModels; they must work in both mobile shells. Mockup: `docs/design/20-live-mobile.png`, or the approved TV mockup plus the adaptation rules.

## Live tab
- Category pills at the top (Favourites and Recent first).
- **Portrait:** channel list; each row shows logo, number, name, now/next titles and a progress bar. Tapping plays the channel; a long press opens favourite and "Guide for this channel" actions.
- **Landscape and tablets:** the full EPG grid (channels × time) with the same rules as TV Task 13: now line, past programmes dimmed, catch-up icon, tap a past programme with archive to play catch-up.
- Uses the same data and EPG engine as TV; nothing in `core/` changes.

## Player
- Keep the existing mobile gestures (volume, brightness, seek, double-tap skip for VOD).
- Restyle the overlays with the shared tokens: top bar with channel/title, bottom controls, now/next info for live, a channel list sheet for quick zapping.
- One connection at a time: release the previous stream before starting the next.

## Verification
- Fast scrolling in the channel list and the landscape grid stays smooth.
- Rotation keeps playback and the current channel.
- Screenshots in `docs/design/after/20-*.png`.
- When the last step of this task is done, tell the owner Task `20` is ready to be marked `✅ منجز` in `ROADMAP.md`.
