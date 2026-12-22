# Task 22: Mobile Cutover — New Shell Only, Old Navigation Removed

## Prerequisites
Tasks `18`–`21` done, and the owner has used the new mobile shell daily for at least a week without blockers.

## Step 1: Audit
List everything that only the old mobile navigation uses (old nav host, bars, More layout pieces, resources, strings). Report it before deleting anything.

## Step 2: Cutover
1. `MonoShell` is already the only shell in `mobile/` (Task 18 adds no `useNewUi` setting or switch): check that nothing still opens the old one.
2. Delete the old navigation and anything only it used, with its strings in all locales. Keep everything the screens, `ui-shared/` or `core/` still use.
3. Migrate saved settings that only the old navigation used, or drop them safely.
4. Remove from `ui-shared/` anything no app uses any more.

## Verification
- Clean build of both apps; i18n checks pass.
- Fresh install and upgrade from the previous mobile release both open in the new shell with settings and profiles intact; every feature is still reachable.
- When the last step of this task is done, tell the owner Task `22` is ready to be marked `✅ منجز` in `ROADMAP.md`.
