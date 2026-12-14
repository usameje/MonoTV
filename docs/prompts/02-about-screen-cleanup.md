# Task 02: About Screen Copy & Credits Cleanup

## Tasks
1. Locate all About screen strings in `strings.xml` and localized resource folders.
2. Replace the inherited OwnTV tagline (`"Your own IPTV player for Android TV..."`) with concise, original MonoTV copy.
3. Audit whether `LRCLIB`, `MusicBrainz`, and `Cover Art Archive` are actively used anywhere in the MonoTV codebase (the code has calls to all three in the Files/music features, so expect them to stay):
   - If unused, remove that credits line from the About UI and string resources.
   - If partially used, retain only the services that are actually integrated.
4. Keep the GPLv3 attribution (`Based on OwnTV (GPL-3.0) by ahXN00`) intact and clearly visible.
5. Add the required third-party notices to About (TV and mobile):
   - TMDB: the TMDB logo (official file from TMDB's logo page, smaller than the MonoTV logo) with the notice "This product uses the TMDB API but is not endorsed or certified by TMDB."
   - IMDb (after Task 05): "IMDb ratings from IMDb's non-commercial datasets."
   - Nunito and Readex Pro: SIL Open Font License 1.1.
6. Add a short **Privacy** page reachable from About: what is stored only on the device (sources, credentials, history, settings), which services the app may contact and when (the user's IPTV provider; TMDB and OpenSubtitles only with the user's own keys; IMDb datasets; GitHub for updates; weather and sports services only if enabled), and that MonoTV has no analytics, ads or tracking.
7. MonoTV is used by people with different sources and languages: keep all new text in string resources so it can be translated.

## Verification
- Confirm no broken string references across all locales and clean compilation.
- When the last step of this task is done, tell the owner Task `02` is ready to be marked `✅ منجز` in `ROADMAP.md`.
