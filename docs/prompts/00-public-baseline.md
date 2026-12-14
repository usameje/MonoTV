# Task 00: Public-Ready Baseline (first push, `v0.1.0`)

## Context
MonoTV will be used by other people with their own IPTV sources. It must cost the owner nothing to run, create no support duty, and depend on no service that belongs to someone else. This task prepares the code for the first push and the first release, `v0.1.0`.

## Allowed in `core/`
This task may change `core/` only for the items below.

## Tasks
1. **Version defaults:** in `tv/app/build.gradle.kts` and `mobile/app/build.gradle.kts`, change the local fallbacks to `versionCode = 100` and `versionName = "0.1.0"` (CI still sets them from the tag).
2. **No shared TMDB Worker in public builds:**
   - Remove `monotv.tmdbWorkerUrl` from `core/gradle.properties` (the committed URL exposes the owner's Cloudflare account). The URL and `MONOTV_WORKER_KEY` may still come from `local.properties` or environment variables, for the owner's own builds only.
   - Remove `MONOTV_WORKER_KEY` (and any worker URL) from `.github/workflows/release.yml`, so release APKs carry no worker.
   - In `MetadataConfig` / `TmdbProvider`: when no worker URL is built in and the user has neither a TMDB key nor a self-host URL, TMDB lookups are **off** (no network calls). The app keeps using the provider's own posters, plots and ratings.
   - In Settings → TMDB (TV and mobile), show a short hint: "Add your free TMDB API key to get posters, backdrops, cast and ratings", with the existing key field.
3. **No services that belong to upstream:**
   - OpenSubtitles: stop using `my-owntv-opensub.xiannero.workers.dev` (upstream's worker and quota). `OpenSubtitlesClient` already has a direct mode with the user's own `Api-Key`; make that the only mode. Without a key, subtitle search explains in one line that a free OpenSubtitles API key is needed and where to enter it.
   - `SupportedLocales.LANGUAGE_REQUEST_URL` and `CONTRIBUTION_PROJECT_URL` point at OwnTV's GitHub issues and Weblate: remove those entry points from the UI.
   - MusicBrainz / Cover Art Archive user agent: change `OwnTV/<version> (https://owntv.me/)` to `MonoTV/<version> (https://github.com/usameje/MonoTV)`.
   - Search the whole repo for other `owntv.me`, `ahXN00`, `xiannero` or OwnTV-hosted endpoints used at runtime and report them; keep only build-time attributions and licence credits.
4. **libmpv dependency:** `tv.own.owntv:libmpv` is downloaded from OwnTV's GitHub Pages Maven repo. Mirror the exact version in use (with its licence files) into this repo's own GitHub Packages or a `libs/maven` folder, and point `tv/`, `mobile/` and `core/` settings at the mirror, so builds keep working if upstream removes it.
5. **Location lookup:** `WeatherRepository` calls `ipapi.co` with the user's IP. Make it opt-in (off by default) with a manual city field as the default way to set the weather location.
6. **README (root):** add at the top, in plain words:
   - "Personal project, provided as is. No support, no feature requests."
   - "MonoTV is a player only. It contains no channels, playlists or IPTV sources. Use it only with content you are allowed to watch."
   - Attribution to OwnTV (GPL-3.0), TMDB ("This product uses the TMDB API but is not endorsed or certified by TMDB") and, once Task 05 is done, IMDb.
   - Remove the "personal TMDB Cloudflare Worker" wording; describe the worker folder as optional, for people who host their own.
7. **Leftovers:** delete `tv/.github`, `mobile/.github` and `core/.github` (GitHub only reads the root one; their issue templates point at upstream).

## Owner's manual steps (list them in your report, do not attempt them)
- Uninstall any test build with version `1.0.0` from the Fire TV and phone before installing `0.1.0` (Android refuses downgrades).
- After creating the GitHub repo: Settings → Features → untick **Issues** (and leave Discussions off).
- Push, then tag `v0.1.0` and publish it as a normal release (not a pre-release).

## Verification
- Both apps build; `grep -r "xiannero\|owntv.me" --include=*.kt` finds no runtime use.
- A fresh install with no TMDB key makes no requests to TMDB or any worker; adding a key turns metadata on.
- When the last step of this task is done, tell the owner Task `00` is ready to be marked `✅ منجز` in `ROADMAP.md`.
