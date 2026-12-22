# Task 16: TV Cutover — New Shell Only, Old Dock Removed

> **Brought forward.** The audit (Step 1) is done: work from [`docs/old-ui-removal.md`](../old-ui-removal.md), which holds the report, the owner's decisions and the commit plan. Where it differs from this file, it wins.

## Prerequisites
Tasks `10`–`15` done, and the owner has used the new shell daily for at least a week without blockers.

## Step 1: Audit
List everything that only the old dock shell uses: `OwnTVShell` parts, dock components, rail counts, resources and strings. Report it before deleting anything.

## Step 2: Cutover
1. Make `MonoShell` the only shell in `tv/`: remove the `useNewUi` setting and switch. Do not touch `mobile/` (Task 22 does that).
2. Delete the old dock shell and anything only it used, with its strings in all locales. Keep everything the screens, `ui-shared/` or `core/` still use.
3. Migrate saved settings that only the old shell used (dock order, dock visibility, …), or drop them safely.

## Verification
- Clean build, i18n checks pass, no unused resources left from the old shell.
- Fresh install and upgrade from the previous release both open in the new shell with settings and profiles intact; every feature is still reachable.
- When the last step of this task is done, tell the owner Task `16` is ready to be marked `✅ منجز` in `ROADMAP.md`.
