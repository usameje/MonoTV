# Task 04a: Low-End Performance Audit (report only, no edits)

## Target
Low-end Fire TV / Android TV hardware (the Xiaomi Fire TV on Fire OS 7: weak GPU, limited RAM, 16.6ms frame budget for 60fps D-pad navigation).

## Rule
**Do not change any code in this task.** Produce a report only.

## Audit
Inspect the codebase and write `docs/reports/04a-performance-audit.md` covering:
1. **Focus & animation cost:** layout passes on focus, full-row or full-screen recompositions, live `blur` / `shadow` / `RenderEffect`, animated elevation.
2. **Lists & grids:** `LazyRow` / `LazyColumn` / grids without stable keys or `contentType`, unstable lambdas or models, heavy item trees.
3. **Images:** decode size vs. display size, bitmap config, memory and disk cache sizes, crossfade during fast scrolling.
4. **Overdraw & backdrops:** full-screen backdrops or gradients that redraw on every D-pad step.
5. **Release build:** current R8 / ProGuard setup (report it; do not change it), Compose compiler stability settings, Baseline Profile support.

## Output format
For each finding: file and line, what happens, estimated cost (high / medium / low), and the proposed fix. End with a **Top 5** list ordered by impact versus effort. Task 04b implements that list.

Prioritise fixes that keep their value after the redesign: image loading and caching, list keys and stable models, database and `core/` work on the main thread, and shared helpers. The navigation dock will be replaced in Phase 4, so do not rank dock-only fixes in the Top 5.

## Verification
- No source files changed (`git diff` touches only the report).
- When the last step of this task is done, tell the owner Task `04a` is ready to be marked `✅ منجز` in `ROADMAP.md`.
