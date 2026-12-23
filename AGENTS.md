# AGENTS.md — MonoTV

MonoTV is an IPTV player for Android TV / Fire TV (`tv/`) and phones (`mobile/`), built on the OwnTV engine (`core/`). The plan lives in `ROADMAP.md` and `docs/prompts/`.

**These rules win over any workflow text in `ROADMAP.md` or a prompt file** (for example "one task per session" or "update the badge before finishing").

## How every session works
1. **Do what the prompt names, nothing else.** Note other problems you see in the final report instead of fixing them.
2. **Read-only reports:** do one, and wait for the owner's OK, only when the prompt asks for it.
3. **Plan, then implement.** For a clear task, give a plan of at most 10 lines and implement without waiting.
4. **Wait for the owner's OK** before deletions, dependency changes, and anything risky to the owner's data.
5. **Check only as much as the change needs:**
   - Docs only: no build.
   - Looks only (text, colours, spacing, sizes): one assembleDebug at the end of the task.
   - Logic, focus, navigation: assembleDebug plus the related unit tests, once per finished part, not after every commit.
   - core/, database, sync, player, backup: the full checks of every module that uses the change. Database migrations always need their test.
   - Several small commits in a row: check once after the last one, unless a later commit depends on an uncertain one.
   - Before a merge into main: once, on the last commit, assembleDebug, testDebugUnitTest and lintDebug for the touched modules. Add the release build and release lint when the change touches dependencies, build files, ProGuard/R8, the player or app startup.
   - Never repeat a check that already passed on the same code.
   - If a check fails twice for the same reason, stop and report.
   - Never pipe or filter Gradle output (no tail, grep, sed, -q), not even to drop UP-TO-DATE lines.
   - If `verifyI18nLiterals` fails ONLY because of technical literals (symbols, SQL, keys, never user-visible text) or stale records, fix it with `classify-safe` / `prune-safe`, check the record diff, continue, and mention it in the report. Any other failure: stop and report.
   A prompt may ask for more or less. Then the prompt wins.

   The check commands per module:
   - `core/`: `./gradlew :core:testDebugUnitTest :player-core:testDebugUnitTest :core:verifyI18nLiterals` (inside `core/`)
   - `ui-shared/`: `./gradlew :ui-shared:testDebugUnitTest :ui-shared:lintDebug` (inside `ui-shared/`)
   - `tv/`: `./gradlew assembleDebug testDebugUnitTest lintDebug` (inside `tv/`; `assembleDebug` already runs its `verifyI18nLiterals`)
   - `mobile/`: `./gradlew assembleDebug testDebugUnitTest lintDebug` (inside `mobile/`; same)
   - A change in `core/` or `ui-shared/` must pass that module's checks **and** both apps'.
   - Mobile checks: run `mobile assembleDebug` only when the change touches core/ or ui-shared/ (or Gradle/build files shared by both apps). Changes only under tv/ skip mobile checks. CI still builds mobile, so it catches anything missed.
6. **Commit on the local branch as you go.** Push and merge only when the owner asks.
7. **Report and stop.** End with: what changed, `git diff --stat`, check results, what the owner should test on the TV, and the commits.

## Devices and machine
- No emulator. Never navigate, open apps or take screenshots on the owner's TV.
- One exception, for timing runs with `tools/timing/` only: after the owner says the TV is free, key events may be sent while MonoTV Debug is in front (checked before every step; stop at once if it is not). No screenshots, recordings, UI dumps or text; never a PIN, a locked category, Settings, delete, rename, record or download.
- At the end of a task that changes the TV app, install MonoTV Debug on the TV once, without opening it (push install, 3 minute limit). The owner tests.
- Laptop memory: one Gradle build at a time, `./gradlew --stop` at the end.

## Product decisions
- **One user, the owner.** No compatibility code for old settings or features, but the owner's data (playlists, favourites, resume positions) must survive.
- **Subscriptions:** Xtream, M3U and Stalker. Jellyfin is removed; its `SourceType` value stays, retired, so an old stored playlist can be read and deleted.
- **TV first:** finish and test every screen on TV, then move it to mobile with the same design. Until then mobile only has to build and pass its checks, with no new design or features of its own.
- **Shared code:** logic for a new screen is written once in a shared place from the start; only the layout (remote or touch) is per app.

## Hard rules
- `core/` is our code. Change it when the prompt covers it, always with a plan and tests, because both apps use it. Never rewrite it from scratch.
- Never rename Kotlin packages (`tv.own.owntv.*`), never change `applicationId`.
- Never upgrade Gradle, AGP, Kotlin, Compose or any library unless the step says so.
- Never reformat, reorder imports or "clean up" code you were not asked to touch. Keep diffs as small as possible.
- Never delete files or features unless the step says so.
- **Size limits** (detekt's defaults; don't add detekt): new or rewritten files and classes stay under 600 lines, functions under 60 (Compose screens may split into smaller composables). Split an existing big file only when a task edits it, and only the part it touches.
- No secrets in the repo: API keys, worker keys, keystore passwords and keystores only go in `local.properties`, `worker/.dev.vars` or environment variables. Worker URLs also stay out of the repo.
- Never print, `cat` or echo the contents of `local.properties`, `worker/.dev.vars`, keystores or environment secrets in the chat or in logs.
- Never read or print local.properties again. To find the SDK path use only: grep '^sdk.dir=' local.properties.
- All user-visible text goes into string resources and must pass the i18n checks.
- Do not add analytics, crash reporting or ads, and no new network service unless the current prompt asks for it (for example Task 05's IMDb datasets).
- If the prompt, the code and these rules disagree, stop and ask. Do not guess.

## Where things are
- Roadmap and task status: `ROADMAP.md`. Task prompts: `docs/prompts/`. UI rules for Phases 4–6: `docs/ui-refactor-guide.md`.
- Logo and icons: `brand/` (read `brand/README.md`).
- Update a task's status in `ROADMAP.md` only when the owner says the whole task is done.
