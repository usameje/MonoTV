# Task 04b: Low-End Performance Fixes

## Prerequisite
Task `04a` is done and `docs/reports/04a-performance-audit.md` exists. Implement **only** its Top 5 list. If the report is missing, stop.

## Strict rule
Do not remove the visual identity (translucent panels, accent focus states, smooth transitions). Replace expensive implementations with lightweight equivalents that look almost the same.

## Allowed techniques
1. **Isolate focus redraws:** moving focus redraws only the old and new focused items, never parents, sidebars or the whole screen.
2. **GPU-friendly looks:** replace live blur or heavy shadows with translucent fills, a 1dp accent border and cached brushes (`drawWithCache`). Drive focus scale/alpha with `graphicsLayer` (120–160ms, `FastOutSlowIn`); never animate layout size or padding.
3. **Debounce fast scrolling:** backdrop, metadata and preview updates wait 150–250ms while an arrow key is held.
4. **Images:** decode at the exact target size, no crossfade during fast scrolling, cache sizes safe for low-RAM TVs.
5. **R8:** change R8/ProGuard settings **only** if the report proved a concrete problem; otherwise leave them exactly as upstream has them.
6. **Baseline Profiles:** optional. They need a device or emulator to generate; if that is not possible here, skip and note it.

## Verification
- One commit per fix, each with its measured or expected effect in the commit message.
- Release APK builds and runs; no R8-stripped classes at runtime.
- Holding Down/Right on Movies and Live lists on the Fire TV stays smooth.
- When the last step of this task is done, tell the owner Task `04b` is ready to be marked `✅ منجز` in `ROADMAP.md`.
