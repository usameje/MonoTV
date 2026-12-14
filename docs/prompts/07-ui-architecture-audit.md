# Task 07: UI Architecture Audit (report only, no edits)

## Why
Phase 4 restyles the existing screens in place and adds a new Google TV–style navigation shell, on top of the same engine, for both MonoTV (`tv/`) and MonoTV Mobile (`mobile/`). Before that starts we need to know how cleanly the current screens are separated from the logic, and how much the two apps already share.

## Rule
**Do not change any code in this task.** Produce a report only.

## Audit
Write `docs/reports/07-ui-architecture-audit.md` covering:
1. **Module map:** what lives in `core/`, `tv/` and `mobile/`; which `core/` APIs each app calls (repositories, players, EPG, metadata, profiles, settings).
2. **Screens inventory:** every screen in `tv/` and in `mobile/` with its ViewModel, the data it reads and the actions it triggers, side by side, so matching screens are easy to see.
3. **Coupling:** places where business logic sits inside composables or Activities (network calls, database queries, playback control, parsing) instead of a ViewModel, use case or repository. For each: file, line, and how to extract it.
4. **Navigation:** how navigation and the side dock are built, how Back is handled, and where a `useNewUi` switch could plug in at the top level.
5. **Theming:** how themes, colours, fonts and the dynamic icon aliases are defined, and whether screens use hard-coded colours.
6. **Focus handling:** shared focus helpers or modifiers that the new TV UI could reuse.
7. **Duplication between apps:** ViewModels, models, formatters, theme code and components that exist in both `tv/` and `mobile/` (copied or nearly identical). These are candidates for the new `ui-shared/` module.

## Output
End with:
- A short verdict: **refactor on top** (recommended path) or **rewrite `tv/` only**, with the reason. `core/` is never rewritten.
- A list of small preparatory extractions (each one commit) to do at the start of Task 08.
- A proposed contents list for `ui-shared/`: what moves there, from which app, in what order.

## Verification
- No source files changed.
- When the last step of this task is done, tell the owner Task `07` is ready to be marked `✅ منجز` in `ROADMAP.md`.
