# AGENTS.md — MonoTV

MonoTV is an IPTV player for Android TV / Fire TV (`tv/`) and phones (`mobile/`), built on the OwnTV engine (`core/`). The plan lives in `ROADMAP.md` and `docs/prompts/`.

**These rules win over any workflow text in `ROADMAP.md` or a prompt file** (for example "one task per session" or "update the badge before finishing").

## How every session works
1. **One small step per session.** The owner names the task and the step (for example "Task 00, step 2"). Do that step only, even if you see other things to fix. Write other problems you notice in your final report instead of fixing them.
2. **Report before change:** before planning any fix or feature, first give a short read-only report of how the current code handles that area: the files, the data flow, where the logic lives, and what else depends on it (DB, search, sync, backups, both TV and mobile). Do not propose a plan in the same step unless the prompt asks for it. Wait for the owner's OK before planning, and again before editing.
3. **Plan first, then wait.** Before editing anything, reply with:
   - the files you will change, add or delete,
   - what changes in each, in one line,
   - anything unclear or risky.
   Then stop and wait for the owner's "OK". Do not edit before that.
4. **Edit only the planned files.** If you find you need another file, stop and ask.
5. **Check only as much as the change needs:**
   - Docs only: no build.
   - Looks only (text, colours, spacing, sizes): one assembleDebug at the end of the task.
   - Logic, focus, navigation: assembleDebug plus the related unit tests, once per finished part, not after every commit.
   - core/, database, sync, player, backup: the full checks of every module that uses the change. Database migrations always need their test.
   - Several small commits in a row: check once after the last one, unless a later commit depends on an uncertain one.
   - Before a merge into main: once, on the last commit, assembleDebug, testDebugUnitTest and lintDebug for the touched modules. Add the release build and release lint when the change touches dependencies, build files, ProGuard/R8, the player or app startup.
   - Never repeat a check that already passed on the same code.
   - If a check fails twice for the same reason, stop and report.
   A prompt may ask for more or less. Then the prompt wins.

   The check commands per module:
   - `core/`: `./gradlew :core:testDebugUnitTest :player-core:testDebugUnitTest :core:verifyI18nLiterals` (inside `core/`)
   - `tv/`: `./gradlew assembleDebug testDebugUnitTest lintDebug` (inside `tv/`; `assembleDebug` already runs its `verifyI18nLiterals`)
   - `mobile/`: `./gradlew assembleDebug testDebugUnitTest lintDebug` (inside `mobile/`; same)
   - A change in `core/` (or `ui-shared/`, once it exists) must pass the checks of `core/` **and** both apps.
6. **Report and stop.** End with: what changed, `git diff --stat`, check results, what the owner should test on the device, and the commit message you suggest. Do not commit, push or tag unless the owner asks.

## Hard rules
- Never change `core/` unless the current prompt has an "Allowed in `core/`" section that covers the change.
- Never rename Kotlin packages (`tv.own.owntv.*`), never change `applicationId`.
- Never upgrade Gradle, AGP, Kotlin, Compose or any library unless the step says so.
- Never reformat, reorder imports or "clean up" code you were not asked to touch. Keep diffs as small as possible.
- Never delete files or features unless the step says so.
- No secrets in the repo: API keys, worker keys, keystore passwords and keystores only go in `local.properties`, `worker/.dev.vars` or environment variables. Worker URLs also stay out of the repo once Task 00 step 2 is done (until then, `core/gradle.properties` still holds one: leave it alone unless you are doing that step).
- Never print, `cat` or echo the contents of `local.properties`, `worker/.dev.vars`, keystores or environment secrets in the chat or in logs.
- All user-visible text goes into string resources and must pass the i18n checks.
- Do not add analytics, crash reporting or ads, and no new network service unless the current prompt asks for it (for example Task 05's IMDb datasets).
- If the prompt, the code and these rules disagree, stop and ask. Do not guess.

## Where things are
- Roadmap and task status: `ROADMAP.md`. Task prompts: `docs/prompts/`. UI rules for Phases 4–6: `docs/ui-refactor-guide.md`.
- Logo and icons: `brand/` (read `brand/README.md`).
- Update a task's status in `ROADMAP.md` only when the owner says the whole task is done.
