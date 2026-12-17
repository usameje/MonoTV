# Provider data normalization — report and plan

Status: **plan only, nothing implemented, nothing run.** No Gradle, no device. Every "current result" below is traced by reading the code, not by running it; task 24b turns the table into real tests. Paths are under `core/core/src/main/java/tv/own/owntv/core/` unless they start with `tv/` or `mobile/`. Written against `main` (= `origin/main`, DB version 58) and `origin/feature/tmdb-builtin-key` (Task 23; it does not touch the database folder or the schemas, so the first migration here is 58 → 59).

---

## Part 1 — Report

### 1. Path of the data today

| Type | Source → entity | Where |
| :-- | :-- | :-- |
| Categories | Xtream `get_*_categories` read into a string map (only `category_id`, `category_name`; booleans tolerated) → `CategoryEntity(sourceId, mediaType, name, remoteId)` | `parser/XtreamClient.kt:128-132`, `database/entity/ContentEntities.kt:29` |
| Live channels | Xtream `get_live_streams`: `stream_id, name, stream_icon, epg_channel_id, category_id, num, tv_archive, tv_archive_duration, direct_source` → `ChannelEntity` | `XtreamClient.kt:1052`, `sync/XtreamSyncer.kt:68` |
| Movies | Xtream `get_vod_streams`: `stream_id, name, stream_icon, rating, plot/description, category_id, container_extension, added` → `MovieEntity` | `XtreamClient.kt:1106`, `XtreamSyncer.kt:114` |
| Series | Xtream `get_series`: `series_id, name, cover, plot, rating, category_id, year, added, last_modified` → `SeriesEntity` | `XtreamClient.kt:1153`, `XtreamSyncer.kt:157` |
| Episodes | Xtream `get_series_info`, fetched on demand per show (`episodesSyncedAt`): season, episode, title, `container_extension`, release date, `added`, image → `EpisodeEntity` | `XtreamClient.kt:262-445` |
| M3U | `#EXTINF` attributes `tvg-id, tvg-logo, group-title, tvg-chno, type, tvg-type, catchup*, timeshift`; name = text after the comma, else `tvg-name`. VOD vs live decided by `type`/`tvg-type`/extension. Series episodes are grouped into shows by name and `SxxEyy` / `Season n Episode n` / `NxN` regexes | `parser/M3uParser.kt:104-127,291`, `sync/M3uSyncer.kt:571-578` |
| Stalker | `name` (else `o_name`), `year`, poster/cover, `rating_imdb`, `added`, `cmd`. No TMDB or Kinopoisk id read | `stalker/StalkerClient.kt:667-674` |

All three end in the same entities (`ContentEntities.kt`). `SyncSupport.upsertStable` (`sync/SyncSupport.kt:109`) diffs by `contentHash` and keeps local ids stable, so favourites, history and resume (keyed by `itemId`, `database/entity/UserDataEntities.kt:17-71`) survive a sync. Every write path goes through `MovieDao`/`SeriesDao`, which call `withProviderCatalogMetadata()` (`database/dao/MovieDao.kt:25-37`, `catalog/ProviderCatalogMetadata.kt:134`).

Reading the data for the UI: browse = DAO queries per category/source with `nameKey` and rating/added indexes; search = FTS4 on the raw `name` only (`content/SearchReader.kt:293`, `database/entity/FtsEntities.kt:21-27`). The UI shows `HeadlineTitle.of(name)` (`metadata/HeadlineTitle.kt`) and `ProviderTags.parse` for channel/category names.

### 2. Every place that cleans, parses or matches names today

There are **eight** separate rule sets and no shared model.

| # | Where | What it does | Differs from the others |
| :-- | :-- | :-- | :-- |
| 1 | `metadata/TitleNormalizer.kt` | Strips pipe/colon tags, dash prefixes, brackets, quality words, **every** year-like number, trailing language tags, season tails | The only one that extracts a year. Case-sensitive tags. Used at sync (via 2), at TMDB time, in the TV and mobile view-models (`tv/.../MovieViewModel.kt:621`, `SeriesViewModel.kt:765`, `mobile/.../LibraryViewModel.kt:922`, `SeriesPage.kt:216`) and in `core/player-core/.../SubtitleController.kt:153,227,402` |
| 2 | `catalog/ProviderCatalogMetadata.kt` | Language (`LANGUAGE_CODES`, :115), quality rank, HDR/audio capabilities, then calls 1 and builds `titleSignature` (letters and digits only, lowercase) | Cleans the title **before** 1, but TMDB lookup does not use its output |
| 3 | `metadata/MetadataRepository.kt:639` `resolveQuery` | Calls 1 again on the raw name for the TMDB search; a user override wins | Second cleaning pipeline for the same title. Stored `canonicalTitle` is ignored |
| 4 | `metadata/TitleMatchScorer.kt` | Exact = 1.0, **substring either way = 0.75**, else token overlap on whitespace; year ±0.15 / −0.35. Accept ≥ 0.6 (`MetadataRepository.kt` `ACCEPT_THRESHOLD`) | Lowercase only: no diacritic, no Arabic, no punctuation folding. Substring is by characters, not words |
| 5 | `trending/TrendingMatcher.kt` | Matches TMDB trending to the catalogue with `titleSignature` + the scorer | Reuses 2 and 4 |
| 6 | `epg/EpgMatcher.kt:93-122` | NFKC, brackets, separators, noise words, country words at the ends, number words; Jaro-Winkler + token Dice, thresholds 0.92 / 0.74 | The only one that does NFKC. Stored as `epg_channels.normName` (v41), so a rule change needs a re-normalise |
| 7 | `live/ProviderTags.kt`, `customize/ChannelNameCleanup.kt`, `customize/RenameRules.kt` | Country prefix `DE|`, `UK:` (only real country codes), superscript quality marks, user's own strip words | Two-letter country list from `Locale.getISOCountries()`; the movie rules use an "any uppercase word" pattern instead |
| 8 | `sports/TeamNames.kt`, `sports/WatchMatcher.kt` (`ChannelFacets`), `live/ChannelVersions.kt:49` | Team tokens with accent folding and exonyms; channel facets reuse 2 + 7 + 6; channel "versions" (same channel, other quality) compare `portableKey` | `ChannelVersions` already is a version/grouping layer, for live channels only |

Where they disagree (examples, traced):
- Country/language codes: set 2 has no `IT` (`catalog/ProviderCatalogMetadata.kt:115`); set 6 has `it`; set 7 uses ISO codes; `TRAILING_LANG_TAG` in 1 has a third list.
- Quality words: 1 knows `hd, fhd, 4k, remux, web-dl…`; 2 knows `8K…SD` plus HDR/audio; 6 has a different noise list; 7 a fourth (`QUALITY_TOKENS`, `customize/ChannelNameCleanup.kt`).
- Case: 1 and 2 are case-sensitive for tags, 6 lowercases first, 4 lowercases.
- Arabic letters: **not folded anywhere** (أ/إ/آ → ا, ة → ه, ى → ي, tatweel, tashkeel). Arabic words for dubbed/subtitled (مترجم, مدبلج, عربي) are not recognised anywhere. Turkish dotless/dotted I is not handled (`nameKeyOf` uses `lowercase(Locale.ROOT)`, `ContentEntities.kt` `nameKeyOf`).
- Duplicates: movies and series are **not** grouped anywhere. The only grouping is Trending by TMDB id (`home/HomeFeed.kt:393`) and live channels (`ChannelVersions`). Search lists every copy.

Suspected bugs, traced from the code (expected vs current):

| Raw | Should be | Current (traced) | Why |
| :-- | :-- | :-- | :-- |
| `1917` | title `1917`, year unknown | title **empty**, signature `__unmatchable_…`, parsedYear 1917; TMDB lookup returns null because the query is blank | `YEAR` replaces every year token (`TitleNormalizer.kt:81`); the blank fallback (:91) is taken after the year is gone |
| `2012 (2009)` | `2012`, 2009 | title empty | same |
| `Blade Runner 2049` | `Blade Runner 2049`, year unknown | `Blade Runner`, parsedYear **2049** | `YEAR` accepts 1900–2099 (:58,:70) and strips it |
| `Blade Runner 2049 (2017)` | `Blade Runner 2049`, 2017 | `Blade Runner`, 2017 | same |
| `NCIS: Origins` | `NCIS: Origins` | `Origins` | `PIPE_TAG` (:17) strips any ≤ 8 capitals before `:` |
| `CSI: Miami`, `FBI: Most Wanted` | unchanged | `Miami`, `Most Wanted` | same |
| `IT| Dune` (Italian tag) | language IT | language null, `IT|` stripped only by the title rule | `LANGUAGE_CODES` has no `IT` (`ProviderCatalogMetadata.kt:115`) |
| any Arabic title with `أ`, `ة`, `ى` | match with the letter variants | no match across variants | no folding anywhere |
| TMDB: query `it` vs result `Titanic` | no match | score 0.75 ≥ 0.6, accepted when either side has no year (with both years: +0.15 or −0.35) | substring test by characters (`TitleMatchScorer.kt:34`) |

Real titles that must survive: `1917`, `2012`, `300`, `Se7en`, `Ocean's 8`, `Area 51`, `10 Cloverfield Lane`, `IT`, `US`, `FROM`, `Blade Runner 2049`, `Dr. No`, `NCIS: Origins`.

### 3. Provider fields we ignore or read unsafely

"May send" = commonly seen in Xtream panels; **not verified against the owner's provider** (see the export in Part 2, section 7).

| Field | Xtream may send | Today |
| :-- | :-- | :-- |
| TMDB id | `tmdb` / `tmdb_id` in vod and series lists, in `get_vod_info.info`, `get_series_info.info`, episode `info` | **Never read** for Xtream or M3U (only Jellyfin, `jellyfin/JellyfinClient.kt:675`, which is being removed). TMDB is always found by name search (`MetadataRepository.kt:73-125`) |
| Year, movies | `year` in some panels, else `releasedate` in `get_vod_info` | `readVodAs` ignores it (`XtreamClient.kt:1106-1150`); `syncMovies` never sets `MovieEntity.year`; only the title's year is used (`parsedYear`). `get_vod_info` is never called |
| Year, series | `year` or `releaseDate`/`release_date` | `year` read with `nextIntOrNull` (:1190): a string like `"2019-05-01"` or `"2019/2020"` silently becomes null; `releaseDate` ignored |
| Release date | `releasedate`/`releaseDate` | Only for episodes (`XtreamClient.kt:398,424`) |
| Backdrop | `backdrop_path` (array or string) | Ignored (`MovieEntity.backdropUrl` exists but is never filled by Xtream) |
| Original name | `o_name` in `get_vod_info` | Ignored (Stalker reads `o_name` only as a fallback for `name`) |
| Container | `container_extension` | Read as string. Empty string is kept as `""`, not null (`nextScalarStringOrNull`, :1232), so the stream URL can end in a bare `.` — check in 24c |
| Language | `language`/`lang` on some panels; M3U `tvg-language`, `tvg-country` | Ignored; language is guessed from the title (`ProviderCatalogMetadata.kt:59-62`) |
| Added date | `added` (unix seconds, string or number) | Read leniently (:1144), seconds vs ms guessed at `< 10_000_000_000` (`XtreamSyncer.kt:141`); series use `last_modified ?: added` (:182) |
| Rating | `rating` string/number/empty; `rating_5based` | `nextDoubleOrNull` tolerates string/empty/null (:493). Provider ratings are often fake (known issue in `ROADMAP.md`); `rating_5based` ignored |
| Adult flag | `is_adult` in categories | Tolerated (boolean) but not used |

Arrives as: string vs number is handled by the `nextScalar…` helpers; **arrays** (`backdrop_path`, `category_ids`) hit `skipValue` and become null, which is safe. M3U attributes are always strings; `tvg-year`-style attributes are not standard and are not read.

### 4. Table sizes and sync cost

Not measured: no device access and no Gradle in this task. The only numbers in the repo are code comments, so treat them as estimates: one catalogue comment says **170,000 movies** (`database/entity/MetadataEntities.kt:56`) and another says a large playlist holds **230,000 titles** in total (`catalog/ProviderCatalogMetadata.kt:18`; the two are not consistent with each other, so neither is a measurement); one sync once produced "1,397 real changes → 255,775 full-row rewrites" before the move-only path was added (`sync/SyncSupport.kt:506`). Episodes are fetched per show on demand, so their table is small until browsed.

What a full sync costs today (from the code): download + parse streamed, rows written in chunks (`BulkInsertHelper.CHUNK`) on a separate coroutine, ~one regex-heavy parse per title (`ProviderCatalogMetadataParser`, already gated to avoid ICU calls), 7+ indexes per row on movies/series, FTS trigger per write. Unchanged rows are skipped by hash, so a normal re-sync is cheap and a **first** sync is the expensive one. The title parse only reruns when a row changes — so a new rule version does **not** reach existing rows through a sync (the hash ignores the derived columns). Existing rebuild mechanisms: the `titleSignature = ''` backfill queries (`MovieDao.kt:229`, `SeriesDao.kt:239`) and `MATCH_HEURISTICS_VERSION` + `healNegativeMatchesOnce` (`MetadataRepository.kt:719,496`).

Measuring your own: `SyncManager` already logs `sync end sourceId=… totalElapsedMs=…` and per-phase lines (`sync/SyncManager.kt:105-188`); a debug-build log capture after one sync gives the real time. Row counts come from Task 24a's debug export (below), not from the TV.

---

## Part 2 — Plan

### Principles
- **One layer, one model.** `ProviderCatalogMetadataParser` and `TitleNormalizer` are extended, not replaced. Everything else (TMDB, search, EPG, Sports, Trending, subtitles, the two apps' view-models) calls the same result instead of cleaning names again.
- **Raw stays raw.** `name`, `year`, the stream URL and every provider field stay as received. Derived data lives in extra columns and in new tables.
- **A wrong rule must be fixable without a download.** Derived columns carry `normVersion`; a background backfill rebuilds rows below the current version.
- **No guessing.** Below the confidence limit there is no match and no grouping.

### 1. Stored fields (next to the raw ones)

One additive migration (58 → 59; Room `ALTER TABLE … ADD COLUMN` is cheap even on 170k rows) on `movies` and `series`:

| Column | Meaning |
| :-- | :-- |
| `canonicalTitle`, `titleSignature`, `parsedYear`, `providerLanguage`, `qualityRank` | already exist, now produced by the fixed rules |
| `normVersion` | the rule version that produced the row's derived fields |
| `matchKey` | title folded for matching only (Arabic letter variants, Turkish I, diacritics, case, punctuation); never shown |
| `audioKind` | `ORIGINAL`, `DUBBED`, `SUBTITLED` or null (unknown) |
| `subtitleLang` | language of the subtitles when `SUBTITLED` and known |
| `providerTmdbId` | the provider's TMDB id as received, positive integer or null |
| `providerOriginalTitle` | `o_name` when the provider sends it |
| `releaseDate` | provider release date as text `yyyy-MM-dd` when sent (year comes from it when `year` is missing) |
| `groupId` | filled by Task 24f, null until then |

Season/episode for M3U episodes already live in `episodes` (`seasonNumber`, `episodeNumber`). Titles of series keep the show name only; "S05" tails never reach `canonicalTitle`.

`contentHash` stays unchanged for rows without the new provider fields and adds them only when non-null (the same pattern as `computeContentHash` for v43/v49), so the first sync after 24c rewrites only rows that really gained data.

**Rebuild.** `NORM_VERSION` constant in the parser (shipped in 24a with the rules unchanged; every rule change in 24b and later bumps it together with `MATCH_HEURISTICS_VERSION`). A throttled background job (batches of ~500 rows, off the main thread, resumable, pauses during a sync) selects `normVersion < NORM_VERSION` per source, recomputes derived fields from the raw `name`/`year` and writes only changed rows, with the FTS content trigger accounted for. It generalises the existing `titleSignature = ''` backfill. No network. While rows of mixed versions exist, `TrendingMatcher` is paused: it compares stored `titleSignature` with signatures it parses fresh from TMDB titles (`trending/TrendingMatcher.kt:112,211-216`), so old and new rows would disagree. Why the order matters: `withProviderCatalogMetadata` runs on every DAO write, so changing the rules *before* the rebuild exists would give rewritten rows new signatures and untouched rows old ones.

### 2. Generic rules (no provider names in code)

- **Tags:** a leading pipe tag (`XX|`, `|XX|`) is a tag when `XX` is a known language, country or quality code or ≤ 4 characters of provider-style capitals followed by a pipe. A **colon** tag is accepted only for known language/country codes, so `NCIS:`, `CSI:`, `FBI:` stay. `IT:` is ambiguous (Italian tag vs the film "IT: Chapter Two"): decision A below.
- **Dash prefixes, brackets, separators, quality, HDR/audio, release-group words:** keep today's rules, move them to one list shared with `EpgMatcher` noise and `ChannelNameCleanup.QUALITY_TOKENS`.
- **Years:** extract a year only from `(YYYY)` / `[YYYY]` / `.YYYY.` at the **end** (or the last parenthesised/dotted group), and never remove a number that is the whole remaining title or a leading number followed by a word. A bare trailing number is a year only if the title keeps at least one other word **and** the provider gave no year or the same year (so `Blade Runner 2049` keeps 2049 and has no year; `Blade Runner 2049 (2017)` has year 2017). `1917`, `2012`, `300` always survive.
- **Language/subtitle tags:** codes (add `IT` and the rest of ISO-639-1 the parser lacks, only at the ends or in brackets, never as a bare trailing real word — so `Stephen King's IT` and `US` stay titles), words (`GERMAN`, `MULTI`, `TRUEFRENCH`), Arabic (`مترجم` subtitled, `مدبلج` dubbed, `عربي`, `اجنبي`), Turkish (`Altyazılı` subtitled, `Türkçe Dublaj` dubbed), German (`Deutsch`, `Synchronisiert`, `OmU`), English (`Dubbed`, `Subbed`, `MULTI-SUB`).
- **Scripts:** keep Arabic and Latin text as written for display. For `matchKey` only: NFKC, remove tashkeel and tatweel, أ إ آ ٱ → ا, ة → ه, ى → ي, ؤ/ئ unchanged, Arabic-Indic digits → ASCII; Turkish `ı İ I` → `i`; diacritics stripped; punctuation to single spaces. Done once, in one `NameKey` object that `TitleMatchScorer`, `TrendingMatcher`, search and `EpgMatcher` call.
- **Scorer fix:** substring counts only on whole-word boundaries (`TitleMatchScorer.kt:34`), and `1917`-style titles compare as numbers-as-words.

### 3. Identity (what a title *is*)

Order, per title, off the main thread and only for what is shown or about to be shown (never in bulk during sync):
1. **Manual** correction (existing `MetadataOverrideStore` and `clearMovie`/`clearSeries`, `MetadataRepository.kt:544-640`): wins, never overwritten by a sync or by the next rules.
2. **Provider TMDB id**, accepted if it is a positive integer **and** TMDB's details for it agree with the title (this uses the details call that resolving makes anyway and saves the search call): similarity ≥ 0.5 against title or original title, and the year within ±1 when both exist. Otherwise it is kept as a hint, ignored, and logged once.
3. **Title + year + type** search with `TitleMatchScorer` (fixed). Accept ≥ 0.6 as today, but with a missing year on either side the cap is 0.8 so a short title (`IT`, `US`) needs an exact title. Below the limit: **no match**, cached as negative for 7 days as today.
4. A match carries `confidence` and `source` (`override`, `provider-id`, `search`, `unknown`). The existing `metadata_match` table already has `confidence`; the `source` column rides in the 24a migration.
5. **Existing matches.** Old positive rows were created by the buggy rules and are cached 180 days (`healNegativeMatchesOnce` only drops negatives). `resolveKnownMovie/Series` are called only from the Home trending detail path (`tv/.../HomeViewModel.kt:388`, `mobile/.../HomeViewModel.kt:328`), not from a user pick, and write confidence 1.0, the same value an exact search hit gets. The user's own correction is `MetadataOverrideStore` (`metadata/MetadataOverrideStore.kt`), which stores a typed name and year, not an id. So all existing rows become `source = unknown`, and 24d re-validates them **lazily, on focus**, against the details call that resolving makes anyway (title and year agree: keep; clearly not: drop and search again). A title with an override is never touched. No bulk re-check.

TMDB traffic (against `feature/tmdb-builtin-key`): `MetadataBudget` goes away, `TmdbBackoff` pauses a key after 401/403/429 and callers see `null` as "offline". So: a paused key must **never** write a negative match (today's rule at `MetadataRepository.kt:107`); requests only on focus after the 700 ms debounce (`FOCUS_DEBOUNCE_MS`), for the visible card and the next screenful; results cached 180 days positive, 7 days negative; the built-in key is shared by all users, so no bulk or background matching, ever.

### 4. Versions (one card per movie)

**Grouping key** (computed, never stored as truth). Grouping runs in the background and cannot call TMDB, so "valid" here means **syntactically valid**: a positive integer the provider sent, or an id already resolved and cached. Ids are never validated by network for grouping (only for TMDB metadata, section 3). `tmdb:<id>` when two or more rows have the same such id; otherwise `sig:<matchKey>:<year>` when both have a year. Missing year on either side → no group. Two rows with **different TMDB ids are never grouped**, even with equal title and year. Groups never cross media type.

**Storage:** `title_group(id, mediaType, groupKey, headMovieId, versionCount)` and `movies.groupId`. Built incrementally after a sync only for rows that changed (batches, background), and rebuilt entirely from raw rows if the rules change. Deleting the group tables loses nothing.

**User-owned tables** (new, keyed by the stable identity `sourceId:remoteId` — as `movieLocalKey` does — **not** by row id, so they survive a delete/re-insert):
- `version_choice(profileId, groupKey, chosenKey)`: the version last chosen for that title.
- `group_override(identity, action)`: `SEPARATE` ("Separate this version"). Manual TMDB matches reuse the existing override store.
They are added to `backup/UserDataResolver.kt` / `UserDataWriter.kt` / `BackupManager.kt`, use `user_data_tombstones` for deletions, and ride the TV↔mobile local sync (`sync/local/*`). Without that a restore or a sync would lose the choices.

**My favourites, history, resume — how they survive (nothing is rewritten):**
- `favorites`, `watch_history`, `playback_progress` stay exactly as they are, keyed by `(profileId, mediaType, itemId)` of a **version row**.
- Title-level reads query across the group: "is favourite" = any member favourited; "resume position" = the newest `updatedAt` among members' progress; "history" = one entry per group (latest member).
- Writing: favouriting a title **adds** a favourite row for the version in use and deletes nothing. Only an explicit un-favourite of the title removes the rows of all its members (tombstoned like today). So after a wrong group and "Separate", the separated version keeps its own favourite. Progress is written on the version being played and read across members, so a different version continues at the same time position.
- If a group dissolves (rules change, "Separate", or a version disappears), every old row still points at a real item, so nothing is orphaned. Task 24f ships with a test that builds a DB with favourites/history/progress on three versions, groups, separates and re-syncs, and asserts all three tables are byte-identical.
- Position is time-based; versions with different cuts can be off by seconds. Accepted, listed in the risks.

**Behaviour (as you specified):** one version → Play starts it. Several versions and none chosen → Play opens the list. Afterwards Play uses the version last chosen for that title; a **Versions** button next to Play changes it. No automatic choice by language or quality, no setting. Each row shows language, dubbed/subtitled, quality when known, else the provider's original name. If the chosen version disappears after a sync, the list opens again. Favourite is per title; resume position is shared.

**Order:** movies (24f, 24g), then series (24h: versions can have different episodes, the choice applies to the whole show, the episode list is the chosen version's, with a hint when another version has more), then channels (24i).

### 5. Channels

`ChannelVersions` already groups live channels by `portableKey` + country. 24i makes that and EPG matching and Sports use one `ChannelKey` (country, language, quality, name key, EPG id), built from the same `NameKey`/tag lists as movies. Raw `name`/`providerName` stay; `epg_channels.normName` is re-normalised by version. Sports keeps `TeamNames` (it must keep "Germany") but uses `NameKey` for accent folding.

### 6. Performance on Fire TV with 100,000+ items

- Sync path: parse stays one pass per row; the only new per-row work is `matchKey` and the two provider fields, inside the existing gated parser.
- Backfill: 500-row batches, `Dispatchers.Default`, yields between batches, stops when a sync starts, resumes by `normVersion`, one source at a time (laptop and TV memory rules in `AGENTS.md`).
- Grouping: incremental per changed row; browse reads use an index on `(categoryId, groupId, …)`. The query that shows one card per group per category is the biggest risk (see risks); 24f starts with a measured spike on a synthetic 200k catalogue before building on it.
- FTS: the current FTS indexes raw `name`. Indexing `matchKey` needs an FTS rebuild (heavy once); it is its own step (24e) with a progress state and is skipped if the measured cost is too high.
- TMDB: on demand only (section 3).

### 7. Tests

Table-driven in `core/core/src/test/.../metadata/`. Expected results; "Current" only where traced. Each row also covers the sample exported from your playlist (below).

| Raw name | Title | Year | Language | Audio | Quality | Current |
| :-- | :-- | :-- | :-- | :-- | :-- | :-- |
| `1917` | `1917` | — | — | — | 0 | title empty |
| `1917 (2019)` | `1917` | 2019 | — | — | 0 | title empty |
| `2012 (2009)` | `2012` | 2009 | — | — | 0 | title empty |
| `300 (2006)` | `300` | 2006 | — | — | 0 | |
| `Blade Runner 2049` | `Blade Runner 2049` | — | — | — | 0 | `Blade Runner`, 2049 |
| `Blade Runner 2049 (2017) [4K]` | `Blade Runner 2049` | 2017 | — | — | 4 | `Blade Runner` |
| `Se7en (1995)` | `Se7en` | 1995 | — | — | 0 | |
| `Ocean's 8 (2018)` | `Ocean's 8` | 2018 | — | — | 0 | |
| `Area 51 (2015) 5.1` | `Area 51` | 2015 | — | — | 0 | |
| `IT (2017)` | `IT` | 2017 | — | — | 0 | |
| `US (2019)` | `US` | 2019 | — | — | 0 | |
| `FROM (2022)` (series) | `FROM` | 2022 | — | — | 0 | |
| `Stephen King's IT` | `Stephen King's IT` | — | — | — | 0 | |
| `IT| Il Padrino (1972)` | `Il Padrino` | 1972 | IT | — | 0 | language null |
| `NCIS: Origins` (series) | `NCIS: Origins` | — | — | — | 0 | `Origins` |
| `CSI: Miami` | `CSI: Miami` | — | — | — | 0 | `Miami` |
| `EN| Dune: Part Two (2024) [4K]` | `Dune: Part Two` | 2024 | EN | — | 4 | |
| `Dune.Part.Two.2024.1080p.WEB-DL.x265` | `Dune Part Two` | 2024 | — | — | 3 | |
| `4K-NF - Gangs of London (2020)` | `Gangs of London` | 2020 | — | — | 4 | |
| `MAD MAX - Fury Road (2015)` | `MAD MAX - Fury Road` | 2015 | — | — | 0 | |
| `The Movie Name (2021) [HD] (MULTI-SUB)` | `The Movie Name` | 2021 | — | SUBTITLED | 2 | |
| `Breaking Bad S05` (series) | `Breaking Bad` | — | — | — | 0 | |
| `Dark Staffel 1` (series) | `Dark` | — | — | — | 0 | |
| `AR| الجوكر (2019) مترجم` | `الجوكر` | 2019 | AR | SUBTITLED | 0 | no Arabic tag handled |
| `AR| الجوكر مدبلج` | `الجوكر` | — | AR | DUBBED | 0 | |
| `أفاتار` vs `افاتار` (matching) | same `matchKey` | | | | | different |
| `المدرسة` vs `المدرسه` | same `matchKey` | | | | | different |
| `الـــجوكر` (tatweel), `الجُوكر` (tashkeel) | same `matchKey` as `الجوكر` | | | | | different |
| `DE| Der Pate (1972) [FHD]` | `Der Pate` | 1972 | DE | — | 3 | |
| `Fack ju Göthe 3 (2017) GERMAN` | `Fack ju Göthe 3` | 2017 | DE | — | 0 | |
| `DE| Matrix (1999) OmU` | `Matrix` | 1999 | DE | SUBTITLED | 0 | |
| `TR| Kış Uykusu (2014) Altyazılı` | `Kış Uykusu` | 2014 | TR | SUBTITLED | 0 | |
| `TR| Esaretin Bedeli (1994) Türkçe Dublaj` | `Esaretin Bedeli` | 1994 | TR | DUBBED | 0 | |
| `ISPARTA` vs `Isparta` vs `ısparta` (matching) | same `matchKey` | | | | | |
| `Dr. No (1962)` | `Dr. No` | 1962 | — | — | 0 | |

Non-rule tests: grouping (same TMDB id → group; same title, no year → no group; different valid ids same title and year → separate), "Separate" surviving a re-sync, the favourites/history/progress survival test, backfill resumability, migration 58 → 59 (`schemas/59.json` plus a migration test on a populated DB), `TitleMatchScorer` whole-word fix, `TmdbBackoff`-paused lookup writes no negative match.

**Exporting sample names from your playlist (no login, no server address, no stream URLs):**
- **M3U file:** `grep '^#EXTINF' playlist.m3u | sed -E 's/[A-Za-z0-9_-]+="[^"]*"//g; s/^#EXTINF[^,]*,//' | shuf -n 400 > names.txt`. The `sed` first removes every `key="value"` attribute (so a comma inside `tvg-name="Movie, The"` or a logo URL can no longer leak), then takes the text after the comma. For group names: `grep -o 'group-title="[^"]*"' playlist.m3u | sort -u > groups.txt`. **Check before sharing:** `grep -Eci 'https?://' names.txt groups.txt` must print 0 for both files; if not, do not share them.
- **Xtream, field survey with values removed:** put the full request URL in a shell variable (`read -r U` then paste it; it stays out of history and files), then `curl -s "$U" | jq -r '.[] | to_entries[] | "\(.key) \(.value|type)"' | sort | uniq -c | sort -rn > fields.txt`. That shows which fields exist (tmdb? year? o_name?) and their types, with no value, URL or credential in the output.
- **Xtream, names:** `curl -s "$U" | jq -r '.[].name' | shuf -n 400 > names.txt` (the URL is the same variable; never paste it), then the same `grep -Eci 'https?://' names.txt` check.
- Task 24a also adds a **debug-only** "export sample" that writes 400 random raw names, their category names and counts of rows with year / TMDB id / empty year, from the app's own database, with no source URL, credentials or stream URLs. You run it; I do not touch the TV.

### 8. Tasks

Each is useful alone and safe to release. Numbers 24a–24i do not collide with Task 23 (TMDB built-in key). Prompt files `docs/prompts/24*.md` are written after you approve this plan. Rules from `AGENTS.md` apply to every task: plan then implement, tests, small commits, files over 600 lines are split only where the task edits them (`MetadataRepository.kt` 813, `OwnTVDatabase.kt` 1706, `XtreamClient.kt` 1267, `SyncSupport.kt` 825).

| Task | What | `core/` files it touches | Depends |
| :-- | :-- | :-- | :-- |
| **24a** | Stored fields, rule version and background rebuild, **rules unchanged**: migration 58 → 59 (+ `schemas/59.json`, migration test) adds the columns of section 1 and `metadata_match.source`; `NORM_VERSION`; throttled backfill; Trending paused while versions are mixed; debug-only sample export. Nothing visible changes, so it is safe alone | `database/entity/ContentEntities.kt`, `database/entity/MetadataEntities.kt`, `database/OwnTVDatabase.kt` (migration in a new `database/Migration58To59.kt`), `database/DatabaseUpgrade.kt`, `database/dao/MovieDao.kt`, `database/dao/SeriesDao.kt`, `database/dao/MetadataDao.kt`, `database/dao/CatalogBackfillDao.kt`, `database/entity/CatalogBackfillEntities.kt`, `catalog/ProviderCatalogMetadata.kt`, `trending/TrendingMatcher.kt`, `di/DatabaseModule.kt`, new `catalog/CatalogSampleExport.kt`; debug-only entry in `tv/` and `mobile/` | — |
| **24b** | Fix the title rules: years (`1917`, `Blade Runner 2049`), colon tags (`NCIS:`), `IT`, Arabic/Turkish/German tags, one shared tag/quality list, `NameKey`, scorer whole-word fix. Bumps `NORM_VERSION` (the rebuild from 24a repairs stored rows) and `MATCH_HEURISTICS_VERSION` (stale negatives such as "Origins" are healed). The table above becomes real tests | `metadata/TitleNormalizer.kt`, `catalog/ProviderCatalogMetadata.kt`, `metadata/TitleMatchScorer.kt`, `metadata/MetadataRepository.kt` (the version constant only), new `metadata/NameKey.kt`; tests `TitleNormalizerTest`, `ProviderCatalogMetadataParserTest`, new `TitleMatchScorerTest` | 24a |
| **24c** | Read provider fields safely: Xtream vod/series year, release date, TMDB id, backdrop, original name (lenient types, bad values → null), empty container; hash changes only for rows that gained data. `get_vod_info` stays unused | `parser/XtreamClient.kt` (new `parser/XtreamCatalogReader.kt`, the part this edits), `sync/XtreamSyncer.kt`, `sync/SyncSupport.kt` (adapters), `database/entity/ContentEntities.kt` (`computeContentHash`), `parser/M3uParser.kt` and `sync/M3uSyncer.kt` only for `tvg-language`/`tvg-country` | 24a |
| **24d** | Identity: provider TMDB id validated against TMDB details, fixed scoring with the 0.8 cap, `source` on matches, lazy re-validation of old matches, overrides win; TMDB only on focus, no negative cache while paused | `metadata/MetadataRepository.kt` (new `metadata/MetadataMatcher.kt`, the part this edits), `metadata/TmdbProvider.kt`, `metadata/MetadataProvider.kt`, `metadata/MetadataOverrideStore.kt` (read only), `database/dao/MetadataDao.kt`, `database/entity/MetadataEntities.kt` | 24b, 24c, **Task 23 merged** |
| **24e** | One matcher for the rest: Trending, search and EPG use `NameKey`; search matches the folded title (FTS rebuild only if the measured cost is acceptable, otherwise a `matchKey` fallback) | `trending/TrendingMatcher.kt`, `content/SearchReader.kt`, `database/entity/FtsEntities.kt`, `database/dao/MovieDao.kt`, `database/dao/SeriesDao.kt`, `epg/EpgMatcher.kt`, `database/entity/EpgEntities.kt` (`normName` rebuilt by version), `core/player-core/.../subtitles/SubtitleController.kt`; the two apps' view-models switch from `TitleNormalizer` to the stored `canonicalTitle` | 24b |
| **24f** | Movie grouping layer and user-owned tables (`version_choice`, `group_override`), title-level favourites/history/resume reads, backup and local-sync support; starts with a performance spike. Migration 59 → 60 (+ test) | new `catalog/TitleGrouping.kt`, `database/entity/TitleGroupEntities.kt`, `database/dao/TitleGroupDao.kt`, `database/Migration59To60.kt`, `database/OwnTVDatabase.kt`, `database/dao/MovieDao.kt`, `database/dao/FavoriteDao.kt`, `database/dao/HistoryDao.kt`, `database/dao/ProgressDao.kt`, `database/dao/TombstoneDao.kt`, `backup/UserDataResolver.kt`, `backup/UserDataWriter.kt`, `backup/BackupManager.kt`, `sync/local/LocalSyncManager.kt`, `sync/local/LocalSyncClient.kt`, `sync/local/LocalAutoSyncServer.kt`, `sync/local/LocalAutoSyncClient.kt`, `sync/local/AutoSyncTransfer.kt` | 24b, 24d |
| **24g** | Versions on the movie page (TV first): list, Play rules, **Versions** button, "Separate this version"; shared picker logic in `ui-shared/`, layout per app. Task 11 later restyles the page and reuses it | `core/` only for a small `catalog/VersionChoice.kt`; the rest is `tv/`, `ui-shared/`, `mobile/` (build only) | 24f |
| **24h** | Series: grouping by show, whole-show version choice, episodes of the chosen version, favourites/history by show | `catalog/TitleGrouping.kt`, `database/dao/SeriesDao.kt`, `database/dao/TitleGroupDao.kt`, `content/EpisodeOrder.kt`, `sync/M3uSyncer.kt` only if the episode regexes need the new rules, backup and local-sync files as in 24f | 24g |
| **24i** | Channels: one `ChannelKey` for names, quality variants and EPG ids; `ChannelVersions`, EPG auto-match and Sports `ChannelFacets` use it; `epg_channels.normName` rebuilt by version | `live/ChannelVersions.kt`, `live/ProviderTags.kt`, `sports/WatchMatcher.kt`, `sports/TeamNames.kt`, `epg/EpgMatcher.kt`, `epg/EpgAutoMatcher.kt`, `epg/GuideCandidates.kt`, `customize/ChannelNameCleanup.kt`, `database/dao/EpgDao.kt` | 24h |

Checks follow `AGENTS.md`: every task touches `core/`, so the core checks plus both apps' `assembleDebug testDebugUnitTest lintDebug` before merge; 24a and 24f also need their migration test; 24d and 24e add the release build if they touch app startup or dependencies (they should not).

### 9. Risks

1. **Browse performance of "one card per title" over 170k rows with category, sort and filters.** A group spans categories (an English copy and an Arabic copy are rarely in one category). Showing one card per group inside a category needs either a materialised head per (category, group) or a `GROUP BY` that may be slow on a Fire TV. 24f begins with a measurement and stops if the result is bad.
2. **A wrong group hides a movie.** Mitigation: strict rules (valid id, or same clean title **and** year), raw rows untouched, "Separate this version", group tables are disposable.
3. **A provider's TMDB id is often wrong.** For metadata it is validated against TMDB's details, which resolving fetches anyway (it replaces the search call), on focus only, and nothing happens while the key is paused. For grouping it cannot be validated in the background, so a wrong id can group wrong rows; "Separate this version" is the remedy.
4. **Migrations on a 170k-row database** (twice: 59 and 60) and a full FTS rebuild if 24e goes that way. All additive; each has a test; the rebuild runs in the background with progress. The first launch after 24b/24f on a big playlist will do extra work.
5. **ROADMAP merge conflict.** `docs/epg-logo-investigation` already edits `ROADMAP.md` (two unmerged rows in the same area). Whichever branch merges second needs a small manual merge.
6. **Resume position across versions** is time-based; different cuts can be off by seconds.
7. **Stalker/Jellyfin removal is not done.** 24c touches `SyncSupport.kt` adapters that `StalkerSyncer.kt` also uses; doing the removal first avoids editing code that is about to be deleted.
8. **Files over 600 lines** (`MetadataRepository.kt`, `OwnTVDatabase.kt`, `XtreamClient.kt`, `SyncSupport.kt`): each task that edits one must split the part it touches, which makes diffs bigger.
9. **Mixed rule versions during the rebuild.** Between a rule change and the end of the backfill, stored rows have different versions; Trending is paused and grouping is not rebuilt until the backfill is done.
10. **Some provider-style tags are ambiguous** (`IT:`, a trailing `HI`, `NO`, `UK` as Ukrainian vs United Kingdom). The rules choose "not a tag" when unsure, so a few titles keep a stray tag instead of losing a word.

### 10. Decisions needed from you

A. **Stalker.** The prompt says Xtream, M3U or Stalker; `AGENTS.md` and the roadmap say Stalker and Jellyfin are being removed (not done yet). I planned a source-agnostic model with **no Stalker-specific tasks**. Confirm, or tell me to add a Stalker reader. Also: do the removal task before 24c?
B. **`IT:` and other ambiguous colon tags:** treat as titles (my default) or as Italian?
C. **Provider TMDB id:** for metadata, accept only if TMDB's title agrees (my default), or trust any positive id? For grouping, ids cannot be validated without network, so groups use syntactically valid ids (my default), or group by title and year only and ignore provider ids?
D. **Where the version choice lives:** per profile (my default, like history) or global?
E. **Categories:** show one card per title in each category that holds any version, with the list showing all versions even from other categories (my default), or only versions from the same category?
F. **Versions UI timing:** build it on today's movie page now (24g, my default) or wait and build it inside Task 11?
G. **Search FTS rebuild** (24e): allow a one-time background rebuild, or keep FTS on raw names and add a fallback?
H. **Debug export** in 24a: OK to add a debug-only sample export to both apps?
I. **Merge order:** Task 23 (TMDB key) must merge before 24d. OK to treat 24a–24c as independent of it?
