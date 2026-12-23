# AGENTS.md — MonoTV

MonoTV is an IPTV player for Android TV / Fire TV (`tv/`) and phones (`mobile/`), built on the OwnTV engine (`core/`). Shared UI parts live in `ui-shared/`.

**Start of every session:** read this file and [docs/HANDOFF.md](docs/HANDOFF.md) (where things stand, traps, next work), then run `git status`. The task list is `ROADMAP.md`. These rules win over any workflow text in `ROADMAP.md` or a prompt file.

## Working with Usame (the owner)
- Usame knows web development, not Kotlin. Explain briefly, in Levantine Arabic, with web comparisons. Write code, commits and docs in plain English.
- Reports are short: what changed, check results, problems, decisions needed, and a TV checklist of at most five points.
- If the task, the code and these rules disagree, stop and ask. Do not guess.

## How to work
1. **Do what the task names, nothing else.** Put other problems you see in the report.
2. **Plan of at most 10 lines, then implement.** Do a read-only report first only when the task asks for it.
3. **Ask before anything that cannot be undone:** deleting files or features, dependency changes, anything risky to Usame's data. **Merge, tag or release only when Usame says so.**
4. **One branch and one pull request per task, squash merge.** After a merge, wait for green CI on `main` (`gh run watch --exit-status`, without printing its log). Changes to only `docs/**` or `*.md` run no CI.
5. **Only one agent works in this folder at a time.** Commit before handing over. Never reset, force-push, overwrite or delete work that is not yours; if `git status` shows changes you did not make, stop and ask.
6. **No regressions.** Before changing a shared part, check everything that uses it. A bug fix gets a test that fails without the fix. Review the whole diff once at the end.
7. Read only the files the task needs. Search first; read line ranges of large files. No subagents unless Usame asks.
8. Update a task's status in `ROADMAP.md` only when Usame says the whole task is done.

## Checks
**Gradle:** one task at a time with `--no-parallel`. Send the full output to a log file outside the repo by plain redirect (`> file 2>&1`), never through a pipe or filter, and check Gradle's own exit code. Run `./gradlew --stop` at the end. If `JAVA_HOME` or `ANDROID_HOME` is missing: `eval "$(mise env)"`.

Check only as much as the change needs, and never repeat a check that passed on the same code:
- Docs only: no build.
- Looks only (text, colours, spacing, sizes): one `assembleDebug` at the end.
- Logic, focus, navigation: `assembleDebug` plus the related unit tests, once per finished part.
- `core/`, database, sync, player, backup: the full checks of every module that uses the change. A database migration always needs its test.
- Before a merge, once, on the last commit: `assembleDebug`, `testDebugUnitTest` and `lintDebug` for the touched modules. Add the release build and release lint when dependencies, build files, R8 rules, the player or app startup changed.

| Module | Command, run inside its folder |
| :-- | :-- |
| `core/` | `./gradlew :core:testDebugUnitTest :player-core:testDebugUnitTest :core:verifyI18nLiterals` |
| `ui-shared/` | `./gradlew :ui-shared:testDebugUnitTest :ui-shared:lintDebug` |
| `tv/`, `mobile/` | `./gradlew assembleDebug testDebugUnitTest lintDebug` (`assembleDebug` includes `verifyI18nLiterals`) |

- A change in `core/` or `ui-shared/` must pass that module's checks and both apps'. Build mobile only when `core/`, `ui-shared/` or shared build files change; CI builds it anyway.
- If a Gradle task fails, stop and report before installing or pushing. If a check fails twice for the same reason, stop.
- Only exception: when `verifyI18nLiterals` fails just because of technical literals (never user-visible text) or stale records, fix it with `classify-safe` / `prune-safe`, check the record diff, and mention it.

## The TV
- **Never run `connectedAndroidTest`, never uninstall the app or clear its data.** They wipe Usame's data. A test that needs a device (database migrations): with Usame's OK, install the test APK alone, run it with `adb shell am instrument`, then remove only the test package, never the app.
- No emulator. Never open apps, navigate or take screenshots on the TV.
- When a TV change is finished, install the debug build once, without opening it (push install: `adb install --no-streaming -r`, 3 minute limit). Usame tests by hand.
- One exception: timing runs with `tools/timing/`, only after Usame says the TV is free. Send keys only while MonoTV Debug is in front (check before every step). No screenshots, recordings or text; never a PIN, a locked category, Settings, delete, rename, record or download.

## UI work
- Follow [docs/design/prime-ux-spec.md](docs/design/prime-ux-spec.md) and [docs/ui-refactor-guide.md](docs/ui-refactor-guide.md). If something conflicts, say so before changing it. Borrow patterns from Prime Video and Netflix, never their colours, logos, fonts, icons or wording.
- Dark only. One-colour icons in the app's line weight. No live blur. All sizes are made for 100% zoom. Everything works in Arabic (right to left) and English.
- **Show Usame rendered pictures, in Arabic and English, BEFORE asking for a TV test.** Look at the whole screen, not only the detail you changed.
- All user-visible text goes into string resources, in English and in every language the app is translated into, and passes the i18n checks.

## Product decisions
- **One user, the owner.** No compatibility code for old settings or features, but Usame's data (playlists, favourites, resume positions) must survive.
- **Sources:** Xtream, M3U and Stalker. Jellyfin is removed; its `SourceType` value stays, so an old stored playlist can be read and deleted.
- **TV first:** finish and test a screen on TV, then move it to mobile. Until then mobile only has to build and pass its checks.
- **Shared code:** logic for a new screen is written once in a shared place; only the layout is per app.

## Hard rules
- **Secrets and privacy:** never read or print `local.properties`, keystores, `worker/.dev.vars`, environment secrets, playlist URLs, playlist names or credentials, in chat, logs, commits or docs. For the SDK path use only `grep '^sdk.dir=' local.properties`. This repo is public: commits and docs never describe how a lock could be bypassed, and hold no provider, network address or device detail.
- `core/` is our code. Change it when the task covers it, with a plan and tests, because both apps use it. Never rewrite it from scratch.
- Never change `applicationId`. Never rename Kotlin packages (`tv.own.owntv.*`), except in the planned core move.
- Never upgrade Gradle, AGP, Kotlin, Compose or a library unless the task says so.
- Never reformat, reorder imports or clean up code you were not asked to touch. Keep diffs small.
- New or rewritten files and classes stay under 600 lines, functions under 60. Split a big old file only when a task edits it, and only the part it touches.
- No analytics, crash reporting, ads or new network service unless the task asks for it.
