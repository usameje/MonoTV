# Task 10 🎨: Home — "For you"

## Prerequisites
Tasks `09b`, `23` and `24a`–`24e` done. Read `docs/ui-refactor-guide.md` ("TV home page", "Cards and rows", "Focus & navigation", "Performance budget").
No mockup file: the 08c components (`HeroPage`, `HeroCarousel`, `HeroLayout`, `ContentRow`, `PosterCard`, `LandscapeCard`, `ChannelCard`, `Skeletons`, `StateMessage`) plus the guide's "TV home page" section — with Amazon Prime Video as the visual/UX reference — are the approved design (owner decision 2026-12-17, same as 09a's `TabBar`).
Task 10 comes before `24d` and `24f`–`24i` (owner decision 2026-12-17). Part `10a` builds the page in debug builds behind the new navigation; part `10b` adds the release switch and the release checks.

## Where it lives
Only the top-tab shell (`MonoShell`) gets the new page: `MainSection.HOME` shows a new `ForYouScreen` there, and the old `HomeScreen` stays unchanged for the dock shell until Task 16 deletes both (a deliberate exception to rule 2 of the UI guide). New code goes in new files. Reuse `HomeViewModel` (trending, Continue, favourite channels) and the existing play/details routes; the new rows live in a separate small class. Mobile: no UI change.

## Layout (one row per screen, featured mode and browse mode)
1. **Hero (`HeroPage` + `HeroCarousel`):** the existing "Now trending" data (5–7 slides), Play and Details. Play resumes at the saved position. If trending is empty: the newest movies that have a wide picture.
2. **Rows, in this order, each hidden when empty, each its own flow:**
   - Continue watching (`LandscapeCard` for movies and episodes with saved progress, progress bar, title below, OK resumes)
   - New movies (`PosterCard`, 2:3 portrait, no text label below)
   - New series (`PosterCard`, 2:3 portrait, no text label below)
   - New Arabic (`PosterCard`, 2:3 portrait, no text label below; movies and series together)
   - Favourite channels (`ChannelCard` with the current programme, OK plays)
   The per-profile Home row settings keep working for Continue (movies / series) and favourite channels; the new rows have no setting yet. No "Top rated" row and no genre rows yet (they need Task 06 and a genre cache).
3. "New" = a new release: release year = `year`, else the year of `releaseDate`, else `parsedYear`; this year and last year; newest release year first, then newest `addedAt`; max 20 cards, then "See all" (sized to match its row: 2:3 portrait for New rows, channel size for Favourite channels). Candidates come through the `addedAt` index (the latest rows of each active source), with the same hidden-category, adult and kids rules as Home. "Arabic" = `providerLanguage` `AR` or a title written mainly in Arabic letters.
4. "See all" opens the Movies or Series tab (Task 12 does not exist yet); for channels, the Live tab.
5. Cards:
   - `New movies`, `New series`, `New Arabic`: `PosterCard` (2:3, no text below), picture = cached TMDB poster, else provider poster, else title fallback inside the card on `surfaceVariant`.
   - `Continue watching`: `LandscapeCard` (16:9, progress bar + title below), picture = TMDB backdrop from the cache, else the provider backdrop, else the portrait poster with the title beside it, else the title on `surfaceVariant`.
   - `Favourite channels`: `ChannelCard`.
6. Info panel: title (or the cached TMDB logo), year · rating · duration · genre, 2 lines of description; Continue also shows time left; channels show name, programme, times, progress.

Known, accepted gap: a title with several versions shows several cards until `24f`/`24g`.

## Network
Nothing while scrolling. The focused card's metadata resolves after focus rests ~300 ms through the existing metadata path (TMDB backoff respected). After the rows load, the first 8 cards of each New row resolve in the background, one at a time, only when TMDB is on.

## States
Skeleton hero and rows while loading; an empty library shows a message and a "Go to Live TV" button.

## Verification
- Holding Right in any row and Down through all rows stays smooth on the Fire TV.
- Resume from Continue watching starts at the saved position.
- Up from the first row goes to Play, Back from a row goes to the selected tab, focus comes back to the same row and card after details or the player.
- When the last part of this task is done, tell the owner Task `10` is ready to be marked `✅ منجز` in `ROADMAP.md`.
