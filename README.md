# MonoTV

Personal project, provided as is. No support, no feature requests.

MonoTV is a player only. It contains no channels, playlists or IPTV sources. Use it only with content you are allowed to watch.

Independent nested monorepo for **MonoTV** (`dev.usameje.monotv` for Android TV / Fire TV) and **MonoTV Mobile** (`dev.usameje.monotv.mobile` for phones and tablets), with unified GitHub Actions CI/CD and an optional self-hosted TMDB worker.

## Metadata & Subtitles

- **TMDB metadata:** Posters, backdrops, cast and ratings from TMDB need your own free TMDB API key (**Settings → TMDB**).
- **Subtitles:** Subtitle search needs your own OpenSubtitles API key.
- **Without keys:** The app makes no TMDB or OpenSubtitles requests and uses the provider's own data.

## Upstream Attribution & License (GPL-3.0)

**MonoTV** and **MonoTV Mobile** are custom forks based on **OwnTV** and **OwnTV Mobile** by `ahXN00`, licensed under the **GNU General Public License v3.0 (GPL-3.0)**. See [LICENSE](LICENSE).

**TMDB:** This product uses the TMDB API but is not endorsed or certified by TMDB.

### Upstream Base Commits
This repository was initialized cleanly from the following synchronized upstream `main` commits:
- **`core/`** (`ahXN00/OwnTV_Core`): `df2883bb7905a2fb5e3cba38e0a9abe9b9eead5c`
  - Plus local patches from PR #107 (`a766073f`: hyphenated colon/pipe prefix stripping in `TitleNormalizer`) and PR #108 (`2fb81d12`: English overview fallback via TMDB `translations`).
  - Includes a small `libmpv:2026.12.0` ABI compatibility bridge in `:player-core` (`MpvCore.kt` & `OwnTVPlayer.kt`) because upstream `df2883bb` referenced unpublished `OwnTV_libmpv` JNI methods while the published Maven artifact is `2026.12.0`.
- **`tv/`** (`ahXN00/OwnTV`): `950d2837946dd4d5313a53d4364a8221006d653f`
- **`mobile/`** (`ahXN00/OwnTV_Mobile`): `508bb0ed0699ef883bdc75c0d953162bd9b30385`

---

## Repository Structure

```text
MonoTV/
├── core/                      # Shared engine, database, sync, metadata, and player-core (composite build)
├── tv/                        # MonoTV (Android TV / Fire TV app)
├── mobile/                    # MonoTV Mobile (Android phone / tablet app)
├── worker/                    # Optional self-hosted TMDB worker (worker.js + wrangler.toml)
├── .github/workflows/
│   ├── ci.yml                 # Push/PR unit tests & lint across core/, tv/, and mobile/
│   └── release.yml            # Unified tag release workflow (vMAJOR.MINOR.PATCH)
├── LICENSE                    # GPL-3.0
└── README.md
```

Both `tv/` and `mobile/` stay independent Gradle projects and permanently wire `../core` via `includeBuild("../core")` in their `settings.gradle.kts`, avoiding upstream Maven dependency on `core` / `player-core`.

---

## Key Customizations

- **Typography:** Bundled **Readex Pro** (`ReadexPro[HEXP,wght].ttf`, SIL OFL 1.1) and set it as the default UI and subtitle font across `core/`, `tv/`, and `mobile/`.
- **Metadata & Search:**
  - Optional self-hosted TMDB worker support (`monotv.tmdbWorkerUrl` + `X-MonoTV-Key` header via `MONOTV_WORKER_KEY`) for users who choose to host their own proxy; public release builds include no built-in worker.
  - Third-language fallback search: if a non-English TMDB search fails `TitleMatchScorer`, a single fallback search runs with `language=en-US` and full details are fetched in the user's preferred language.
  - `MATCH_HEURISTICS_VERSION` bumped to `3`.
- **Branding & Launcher:**
  - Full-bleed dark Adaptive Icons (`mipmap-anydpi-v26/ic_launcher*.xml`) and 16:9 `tv_banner.png` (`1280x720`) explicitly bound on `<application>` and `MainActivity`.
- **Updater (`usameje/MonoTV`):**
  - Queries `/repos/usameje/MonoTV/releases` (skipping drafts/prereleases), matches `MonoTV-tv-*.apk` / `MonoTV-mobile-*.apk`, and enforces ABI compatibility against `Build.SUPPORTED_ABIS`.
- **ARM-Only Release APKs:**
  - Drops `x86` and `x86_64` to produce single combined ARM (`armeabi-v7a` + `arm64-v8a`) APKs (`MonoTV-tv-arm-<version>.apk` and `MonoTV-mobile-arm-<version>.apk`).

---

## Optional Self-Hosted TMDB Worker (`worker/`)

The `worker/` folder is optional and intended only for people who want to self-host their own TMDB proxy on Cloudflare Workers instead of entering a TMDB API key directly in the app.

1. Authenticate with Cloudflare Wrangler, set your two encrypted secrets (never put secrets in `wrangler.toml`), and deploy:
   ```bash
   cd worker
   wrangler secret put TMDB_API_KEY
   wrangler secret put MONOTV_WORKER_KEY
   wrangler deploy
   ```
   For local worker testing, create a git-ignored `worker/.dev.vars` file with `TMDB_API_KEY=...` and `MONOTV_WORKER_KEY=...`.
2. For your own local builds, set `monotv.tmdbWorkerUrl` (your deployed worker URL) and `MONOTV_WORKER_KEY` in your git-ignored root `local.properties` or via environment variables (`MONOTV_TMDB_WORKER_URL`, `MONOTV_WORKER_KEY`). Do not commit a worker URL or key to the repository.

---

## Local Build & Signing

Create a git-ignored `local.properties` at the repository root:

```properties
sdk.dir=/path/to/Android/Sdk
KEYSTORE_FILE=/path/to/monotv-release.jks
KEYSTORE_PASSWORD=...
KEY_ALIAS=monotv
KEY_PASSWORD=...
# Optional (only if building with your own self-hosted TMDB worker):
# monotv.tmdbWorkerUrl=https://your-worker-url
# MONOTV_WORKER_KEY=...
```

Run checks and release builds:

```bash
# Core unit tests & i18n check
cd core && ./gradlew :core:testDebugUnitTest :core:verifyI18nLiterals :player-core:testDebugUnitTest

# MonoTV (Android TV / Fire TV)
cd tv && ./gradlew testDebugUnitTest assembleRelease

# MonoTV Mobile
cd mobile && ./gradlew testDebugUnitTest assembleRelease
```

---

## Releases & Versioning

Tagging `vMAJOR.MINOR.PATCH` triggers `.github/workflows/release.yml`:
- `versionName = "MAJOR.MINOR.PATCH"`
- `versionCode = MAJOR * 10000 + MINOR * 100 + PATCH`
- Fails fast if `MINOR >= 100` or `PATCH >= 100`.
- Requires GitHub Secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`.
