package tv.own.owntv.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.core.database.entity.EpgHashProjection
import tv.own.owntv.core.database.entity.EpgChannelEntity
import tv.own.owntv.core.database.entity.EpgChannelIcon
import tv.own.owntv.core.database.entity.EpgChannelName
import tv.own.owntv.core.database.entity.EpgNormRow
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.EpgProgrammeLite
import tv.own.owntv.core.database.entity.EpgProgrammeText
import tv.own.owntv.core.database.entity.EpgProgrammeTitle
import tv.own.owntv.core.metadata.NameKey

/** EPG storage + now/next lookups. Programmes are kept to a rolling window and pruned. */
@Dao
interface EpgDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChannels(channels: List<EpgChannelEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProgrammes(programmes: List<EpgProgrammeEntity>)

    @Query("DELETE FROM epg_programmes WHERE sourceId = :sourceId")
    suspend fun clearSource(sourceId: Long)

    /** Hash snapshot for one channel — an indexed prefix query on the natural key, loaded lazily per channel. */
    @Query("SELECT id, epgChannelId, startMs, contentHash FROM epg_programmes WHERE sourceId = :sourceId AND epgChannelId = :epgChannelId")
    suspend fun epgHashesForChannel(sourceId: Long, epgChannelId: String): List<EpgHashProjection>

    @Query("DELETE FROM epg_programmes WHERE id IN (:ids)")
    suspend fun deleteProgrammesByIds(ids: List<Long>)

    @Query("DELETE FROM epg_programmes WHERE sourceId = :sourceId AND epgChannelId IN (:epgChannelIds)")
    suspend fun deleteProgrammesForChannels(sourceId: Long, epgChannelIds: List<String>)

    /** Drop programmes that have already finished, to bound storage. */
    @Query("DELETE FROM epg_programmes WHERE stopMs < :before")
    suspend fun prune(before: Long)

    /** Drop programmes beyond the stored horizon — what lowering "Guide days to keep" frees. */
    @Query("DELETE FROM epg_programmes WHERE startMs > :after")
    suspend fun pruneFuture(after: Long)

    /** Rows of one store outside the window a full re-crawl just served — i.e. ones it did not replace.
     *  Used by the Stalker portal guide, where the portal's answer is the whole truth for that store. */
    @Query("DELETE FROM epg_programmes WHERE sourceId = :sourceId AND (stopMs <= :from OR startMs >= :to)")
    suspend fun pruneOutsideWindow(sourceId: Long, from: Long, to: Long)

    /**
     * Drop programmes for one EPG channel id only within the given sources. Used by the cache re-fill so
     * we delete only what we're about to repopulate — a source whose cache isn't fresh keeps its data
     * instead of being wiped and left empty (which would drop the channel out of the guide).
     */
    @Query("DELETE FROM epg_programmes WHERE epgChannelId = :epgChannelId AND sourceId IN (:sourceIds)")
    suspend fun clearChannelForSources(epgChannelId: String, sourceIds: List<Long>)

    /** The most recently FINISHED programme on a channel (the "Before" slot in the player overlay). */
    @Query("SELECT * FROM epg_programmes WHERE epgChannelId = :epgChannelId AND stopMs <= :now AND sourceId NOT IN (:hidden) ORDER BY stopMs DESC LIMIT 1")
    suspend fun previousProgramme(epgChannelId: String, now: Long, hidden: Collection<Long>): EpgProgrammeEntity?

    /** Now + upcoming programmes for a channel (now/next and a short guide); Now is read from these too. */
    @Query("SELECT * FROM epg_programmes WHERE epgChannelId = :epgChannelId AND stopMs > :now AND sourceId NOT IN (:hidden) ORDER BY startMs ASC LIMIT :limit")
    fun upcoming(epgChannelId: String, now: Long, limit: Int, hidden: Collection<Long>): Flow<List<EpgProgrammeEntity>>

    /** Total guide coverage for a channel, in whole days (latest stop − earliest start). Null when there
     *  is no stored guide for the channel. Used for the "EPG · Nd" hint in the Live preview metadata. */
    @Query("SELECT (MAX(stopMs) - MIN(startMs)) / 86400000 FROM epg_programmes WHERE epgChannelId = :epgChannelId AND sourceId NOT IN (:hidden)")
    suspend fun coverageDays(epgChannelId: String, hidden: Collection<Long>): Int?

    /** Whether any programme of [epgChannelId] (normalized) is on between [from] and [to]. */
    @Query("SELECT EXISTS(SELECT 1 FROM epg_programmes WHERE epgChannelId = :epgChannelId AND stopMs > :from AND startMs < :to AND sourceId NOT IN (:hidden))")
    suspend fun hasProgrammesBetween(epgChannelId: String, from: Long, to: Long, hidden: Collection<Long>): Boolean

    // Every read that shows a guide takes `hidden`, the stores [tv.own.owntv.core.epg.GuideSourceFilter] leaves
    // out. It has no default, so a new caller has to say which. While every playlist uses its guide the set is
    // empty, and SQLite drops `NOT IN ()` before it plans the query: the indexes serve as if it were not there.

    // --- Guide reads: keyed by epgChannelId ALONE ------------------------------------------------
    //
    // None of the four queries below filters by sourceId, and that is the fix for a bug that outlived
    // two attempts at it. A channel's guide is identified by its `epgChannelId`; which playlist or EPG
    // feed happened to deliver a row is not part of that identity. Filtering on it meant that a row
    // whose source had since been deleted, or re-added and given a new id, became invisible — while
    // `upcoming` above, which never filtered, still found it. So the preview pane showed a
    // full guide and the grid and the channel row beside it stayed blank, permanently, for every
    // affected channel.
    //
    // The list had already been widened once (playlists PLUS EPG feeds) after the same class of report.
    // Widening it a third time would only move the boundary; removing it is what makes all three reads
    // answer identically. Two feeds carrying one channel now both come back, which is what
    // [tv.own.owntv.core.epg.GuidePriority] settles: the feed higher in the EPG Sources list wins, and
    // [tv.own.owntv.core.epg.EpgDedupe] collapses what is left.

    // `programmesInWindowPage` used to live here — the keyset-paged read behind GuideReader.window().
    // Both are gone. It could never use an index: keysetting on `id` walks the table in rowid order,
    // so drawing eight rows examined every programme in the database. See the note in GuideReader.

    // Every windowed read below carries `startMs > :from - 86400000` as well as the obvious
    // `stopMs > :from`. Without it there is no lower bound on startMs, so SQLite cannot seek into the
    // (epgChannelId, startMs) index — it walks every row the channel has ever had and tests each one.
    // With it the read becomes a range seek over exactly the span asked for.
    //
    // 86400000 is twenty-four hours, and it is an assumption, stated here so it can be found: a
    // programme that started MORE than a day before the window and is still running would be missed.
    // Nothing in a television schedule runs that long; a feed that claims otherwise is malformed.

    /** One programme's synopsis, loaded on demand for the detail dialog (the grid load drops it). */
    @Query("SELECT description FROM epg_programmes WHERE id = :programmeId LIMIT 1")
    suspend fun programmeDescription(programmeId: Long): String?

    /** One whole programme — synopsis and XMLTV details — for the TV Guide's programme block. */
    @Query("SELECT * FROM epg_programmes WHERE id = :programmeId LIMIT 1")
    suspend fun programmeById(programmeId: Long): EpgProgrammeEntity?

    /**
     * One guide row's programmes, loaded lazily when the row scrolls into view. [epgKey] must be the
     * normalized (trim+lowercase) id — programmes are stored normalized, so this hits the
     * (epgChannelId, startMs) index and stays instant even with 100k+ stored programmes.
     */
    @Query("SELECT * FROM epg_programmes WHERE epgChannelId = :epgKey " +
            "AND startMs > :from - 86400000 AND stopMs > :from AND startMs < :to AND sourceId NOT IN (:hidden) ORDER BY startMs ASC")
    suspend fun programmesForChannel(epgKey: String, from: Long, to: Long, hidden: Collection<Long>): List<EpgProgrammeEntity>

    /** Lightweight version for Guide row rendering; avoids CursorWindow pressure from descriptions. */
    @Query(
        "SELECT id, sourceId, epgChannelId, startMs, stopMs, title, NULL AS description, 0 AS contentHash, " +
            "NULL AS categories, NULL AS year, NULL AS rating, NULL AS lengthMin, NULL AS episode " +
            "FROM epg_programmes WHERE epgChannelId = :epgKey " +
            "AND startMs > :from - 86400000 AND stopMs > :from AND startMs < :to AND sourceId NOT IN (:hidden) ORDER BY startMs ASC",
    )
    suspend fun programmeSummariesForChannel(epgKey: String, from: Long, to: Long, hidden: Collection<Long>): List<EpgProgrammeEntity>

    /** Lightweight rows for several Home On Now channels at once. */
    @Query(
        "SELECT id, sourceId, epgChannelId, startMs, stopMs, title, NULL AS description, 0 AS contentHash, " +
            "NULL AS categories, NULL AS year, NULL AS rating, NULL AS lengthMin, NULL AS episode " +
            "FROM epg_programmes WHERE epgChannelId IN (:epgKeys) " +
            "AND startMs > :from - 86400000 AND stopMs > :from AND startMs < :to AND sourceId NOT IN (:hidden) ORDER BY epgChannelId ASC, startMs ASC",
    )
    suspend fun programmeSummariesForChannels(epgKeys: List<String>, from: Long, to: Long, hidden: Collection<Long>): List<EpgProgrammeEntity>

    /**
     * Programmes whose title contains [query], in any letter case, and that are on between [from] and
     * [to] — what Search's "On TV" group is drawn from. Bounded by start time, so it reads through the
     * `(startMs, stopMs)` index rather than the whole guide.
     *
     * SQLite's `LIKE` folds ASCII letters only, so a query with any other letter ("один" for "Один")
     * is matched here instead: the window's titles are read without their rows and compared in their
     * Unicode lowercase form. The guide keeps no lowercased copy of every title — that would be one
     * more column written for each of its rows on every guide sync.
     */
    suspend fun searchTitles(query: String, from: Long, to: Long, limit: Int, hidden: Collection<Long>): List<EpgProgrammeEntity> {
        if (query.all { it.code < 128 }) return searchTitlesAscii(query, from, to, limit, hidden)
        val key = NameKey.of(query)
        if (key.isEmpty()) return emptyList()
        val ids = titlesInWindow(from, to, hidden).asSequence()
            .filter { matchesFoldedEpgTitle(it.title, key) }
            .map { it.id }
            .take(limit)
            .toList()
        return if (ids.isEmpty()) emptyList() else programmeSummariesByIds(ids)
    }

    @Query(
        "SELECT id, sourceId, epgChannelId, startMs, stopMs, title, NULL AS description, 0 AS contentHash, " +
            "NULL AS categories, NULL AS year, NULL AS rating, NULL AS lengthMin, NULL AS episode " +
            "FROM epg_programmes WHERE startMs > :from - 86400000 AND startMs < :to AND stopMs > :from " +
            "AND title LIKE '%' || :query || '%' AND sourceId NOT IN (:hidden) ORDER BY startMs ASC LIMIT :limit",
    )
    suspend fun searchTitlesAscii(query: String, from: Long, to: Long, limit: Int, hidden: Collection<Long>): List<EpgProgrammeEntity>

    /** Every title on between [from] and [to], in start order — [searchTitles]' case-folded pass. */
    @Query(
        "SELECT id, title FROM epg_programmes WHERE startMs > :from - 86400000 AND startMs < :to " +
            "AND stopMs > :from AND sourceId NOT IN (:hidden) ORDER BY startMs ASC",
    )
    suspend fun titlesInWindow(from: Long, to: Long, hidden: Collection<Long>): List<EpgProgrammeTitle>

    @Query(
        "SELECT id, sourceId, epgChannelId, startMs, stopMs, title, NULL AS description, 0 AS contentHash, " +
            "NULL AS categories, NULL AS year, NULL AS rating, NULL AS lengthMin, NULL AS episode " +
            "FROM epg_programmes WHERE id IN (:ids) ORDER BY startMs ASC",
    )
    suspend fun programmeSummariesByIds(ids: List<Long>): List<EpgProgrammeEntity>

    /**
     * Every programme *starting* in `[from, to)` and still running after [minStop] — the Sports hub's
     * one read per kick-off slot, and its "on now" read with `minStop = now`.
     *
     * A range seek on the `(startMs, stopMs)` index. The stop condition is written `+stopMs` on
     * purpose: the unary plus stops SQLite from choosing the single-column `stopMs` index instead,
     * which for "still running after kick-off" would walk every future programme in the guide.
     * No synopsis — [programmeDescriptions] reads those only for the rows the title did not match.
     */
    @Query(
        "SELECT id, epgChannelId, startMs, stopMs, title, categories FROM epg_programmes " +
            "WHERE startMs >= :from AND startMs < :to AND +stopMs > :minStop AND sourceId NOT IN (:hidden) LIMIT :limit",
    )
    suspend fun sportsProgrammes(from: Long, to: Long, minStop: Long, limit: Int, hidden: Collection<Long>): List<EpgProgrammeLite>

    /**
     * The newest programme row id — one primary-key lookup. Every guide write (an EPG sync, a re-fill
     * after a smart match) inserts rows with new ids, so the Sports hub knows its cached channel
     * matches are stale when this moves, without a sync event of its own.
     */
    @Query("SELECT MAX(id) FROM epg_programmes")
    suspend fun newestProgrammeId(): Long?

    /** The synopses of [ids] (by primary key) — at most a few hundred, chunked by the caller. */
    @Query("SELECT id, description FROM epg_programmes WHERE id IN (:ids) AND description IS NOT NULL")
    suspend fun programmeDescriptions(ids: List<Long>): List<EpgProgrammeText>

    /** Whether this source's stored guide says anything after [now]; false when it has ended or was never loaded. */
    @Query("SELECT EXISTS(SELECT 1 FROM epg_programmes WHERE stopMs > :now AND sourceId = :sourceId)")
    suspend fun hasGuideAfter(sourceId: Long, now: Long): Boolean

    /** How many programmes are stored for these sources (to tell "no guide yet" from "empty window"). */
    @Query("SELECT COUNT(*) FROM epg_programmes WHERE sourceId IN (:sourceIds)")
    suspend fun countForSources(sourceIds: List<Long>): Int

    /** Current/upcoming programmes for one (normalized) EPG channel id — 0 means the feed has nothing
     *  scheduled from now on, so a freshly-matched channel would show an empty guide row. */
    @Query("SELECT COUNT(*) FROM epg_programmes WHERE epgChannelId = :epgChannelId AND stopMs > :now AND sourceId NOT IN (:hidden)")
    suspend fun countUpcomingForChannel(epgChannelId: String, now: Long, hidden: Collection<Long>): Int

    /** Which of these (normalized) guide ids have any programme stored. */
    @Query("SELECT DISTINCT epgChannelId FROM epg_programmes WHERE epgChannelId IN (:epgChannelIds) AND sourceId NOT IN (:hidden)")
    suspend fun epgIdsWithProgrammes(epgChannelIds: List<String>, hidden: Collection<Long>): List<String>

    /** The guide feeds whose channel list names any of these (normalized) guide ids. */
    @Query("SELECT DISTINCT sourceId FROM epg_channels WHERE epgChannelId IN (:epgChannelIds)")
    suspend fun feedsCarrying(epgChannelIds: List<String>): List<Long>


    /** Live programme count for one source — drives the EPG status shown on the source row. */
    @Query("SELECT COUNT(*) FROM epg_programmes WHERE sourceId = :sourceId")
    fun countForSource(sourceId: Long): Flow<Int>

    /** How many distinct channels actually have guide data (for the Guide's status line). */
    @Query("SELECT COUNT(DISTINCT epgChannelId) FROM epg_programmes WHERE sourceId IN (:sourceIds)")
    suspend fun countGuideChannels(sourceIds: List<Long>): Int

    // --- Guide candidates: also keyed by epgChannelId alone -------------------------------------
    //
    // The two queries below are the picker's and auto-match's half of the same decision the block
    // above records, and they are read together by [tv.own.owntv.core.epg.GuideCandidates].
    //
    // Neither filters by sourceId. The guide reads stopped doing so; these did not, which left the
    // grid drawing programmes for channels the picker would not list — reported, correctly, as "EPG
    // matching stopped working". Neither is enough on its own either: `epg_channels` is empty for a
    // feed that carries `<programme>` without `<channel>`, and `epg_programmes` has no display name,
    // so a candidate list needs both.
    //
    // No ORDER BY. The caller ranks by name similarity, which is the order that matters, and an
    // `ORDER BY displayName` here would make [limit] truncate the end of the alphabet — silently
    // losing every candidate from some letter onwards.

    /** Every named guide channel across every feed. Duplicates are expected: two feeds, one channel. */
    @Query("SELECT epgChannelId, displayName, normName, normId FROM epg_channels WHERE sourceId NOT IN (:hidden) LIMIT :limit")
    suspend fun guideChannelNames(limit: Int, hidden: Collection<Long>): List<EpgChannelName>

    /** Next [limit] guide channels after [afterId], for the background rebuild of the stored normalized names. */
    @Query("SELECT id, epgChannelId, displayName, normName, normId FROM epg_channels WHERE id > :afterId ORDER BY id LIMIT :limit")
    suspend fun normBatch(afterId: Long, limit: Int): List<EpgNormRow>

    @Query("UPDATE epg_channels SET normName = :normName, normId = :normId WHERE id = :id")
    suspend fun updateNorm(id: Long, normName: String?, normId: String?)

    /** Every guide id that actually has programmes stored — including ids no `<channel>` entry names. */
    @Query("SELECT DISTINCT epgChannelId FROM epg_programmes WHERE sourceId NOT IN (:hidden) LIMIT :limit")
    suspend fun guideProgrammeChannelIds(limit: Int, hidden: Collection<Long>): List<String>

    /**
     * Channel `<icon src>` logos from the EPG sources the user enabled "Use this guide's logos" on.
     * Only rows with an icon are returned, so a feed without icons costs nothing. Ids are already
     * stored normalized (trim+lowercase), which is the key the override map is looked up by.
     */
    @Query("SELECT epgChannelId, iconUrl FROM epg_channels WHERE sourceId IN (:sourceIds) AND iconUrl IS NOT NULL AND iconUrl != ''")
    fun observeChannelIcons(sourceIds: List<Long>): Flow<List<EpgChannelIcon>>

    /** The EPG sources that carry an icon for any of [epgChannelIds] (normalized ids). */
    @Query("SELECT DISTINCT sourceId FROM epg_channels WHERE epgChannelId IN (:epgChannelIds) AND iconUrl IS NOT NULL AND iconUrl != ''")
    suspend fun sourcesWithIconsFor(epgChannelIds: List<String>): List<Long>

    @Query("SELECT epgChannelId FROM epg_channels WHERE sourceId = :sourceId")
    suspend fun epgChannelIdsForSource(sourceId: Long): List<String>

    @Query("DELETE FROM epg_channels WHERE sourceId = :sourceId AND epgChannelId IN (:epgChannelIds)")
    suspend fun deleteChannelsByEpgIds(sourceId: Long, epgChannelIds: List<String>)

    @Query("DELETE FROM epg_channels WHERE sourceId = :sourceId")
    suspend fun clearChannelsForSource(sourceId: Long)
}

/** Matches a guide programme [title] against a non-ASCII [query] using [NameKey] folding (Arabic diacritics, alef/ta-marbuta/yaa, accents, case). */
internal fun matchesEpgProgrammeTitle(title: String, query: String): Boolean {
    val foldedQuery = NameKey.of(query)
    return foldedQuery.isNotEmpty() && matchesFoldedEpgTitle(title, foldedQuery)
}

private fun matchesFoldedEpgTitle(title: String, foldedQuery: String): Boolean =
    NameKey.of(title).contains(foldedQuery)
