# Task 23: Built-in TMDB key (no setup for users)

Public builds call TMDB directly with a key injected at build time. The Cloudflare Worker route for TMDB is removed.

## Rules
1. Key order: the user's own key, then the built-in key, then provider data only.
2. Build injection: `TMDB_API_KEY` from the environment (GitHub secret in `release.yml`), else `tmdb.apiKey` in `local.properties`, else empty. Never in git, logs, CI output or release notes. A build without the key still works (provider only).
3. Remove the Worker route for TMDB (code, build properties, settings, strings, `worker/`, `tv/extras/worker/tmdb/`) and the dead `TMDB_EDGE_KEY`. No migration. Keep `tv/extras/worker/opensub/`.
4. The key field is an optional advanced setting. Onboarding never asks for it.
5. Built-in key rejected (401/403) or rate limited (429): back off, keep the cache and provider images, no popups, no retry loop. A rejected own key shows "key rejected" in Settings and falls back to the built-in key; it is re-checked only when edited or once per app start.
6. About (TV and mobile): TMDB credit with the required text and logo, plus one privacy line. The rest of About stays for Task 02.
7. README: metadata works without setup, an own key is optional, no Worker section.

## Verification
core tests and `verifyI18nLiterals`; TV and mobile `assembleDebug testDebugUnitTest lintDebug`; TV and mobile release builds.
