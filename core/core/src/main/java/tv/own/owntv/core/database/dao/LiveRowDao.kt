package tv.own.owntv.core.database.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.core.database.entity.ChannelEntity

/** A channel as the timetable sorts it: its ids and names, without its addresses and settings. */
data class LiveRow(
    val id: Long,
    val sourceId: Long,
    val categoryId: Long?,
    val remoteId: String?,
    val name: String,
    val providerName: String?,
    val epgChannelId: String?,
) {
    /** The same key as [tv.own.owntv.core.customize.CustomizeKeys.channel]. */
    val key: String get() = "$sourceId:${remoteId ?: name}"

    /** The name guide matching reads: the provider's own. */
    val matchName: String get() = providerName ?: name
}

/** The channel [itemId] is in the user's own category [contextKey]. */
data class CustomMember(val contextKey: String, val itemId: Long)

/** A guide key and the title of a programme stored under it. */
data class GuideTitle(val epgChannelId: String, val title: String)

private const val ROW = "c.id AS id, c.sourceId AS sourceId, c.categoryId AS categoryId, c.remoteId AS remoteId, " +
    "c.name AS name, c.providerName AS providerName, c.epgChannelId AS epgChannelId"

/** `:key` is the searched text, or blank for the whole list. */
private const val FOUND = "(:key = '' OR c.nameKey LIKE '%' || :key || '%')"

/** Moved rows keep their saved place, the others follow around them, as in [ChannelDao.pagingByCategoryManual]. */
private const val SLOTS =
    "slots AS (SELECT id, pos - (ROW_NUMBER() OVER (ORDER BY pos, id) - 1) AS slot, 0 AS grp, pos AS tie FROM base WHERE pos IS NOT NULL " +
        "UNION ALL SELECT id, ROW_NUMBER() OVER (ORDER BY CASE WHEN :alpha THEN nk END, mp, so, nm) - 1 AS slot, 1 AS grp, 0 AS tie FROM base WHERE pos IS NULL) " +
        "SELECT $ROW FROM channels c INNER JOIN slots sl ON sl.id = c.id ORDER BY sl.slot, sl.grp, sl.tie"

/** Programmes in the window with a length [tv.own.owntv.core.live.GuidePlausibility] accepts. */
private const val IN_WINDOW =
    "p.startMs > :from - 86400000 AND p.startMs < :to AND p.stopMs > :from AND p.stopMs - p.startMs BETWEEN :shortest AND :longest"

/**
 * The lists of the Live page as light rows, all at once and in the order of the paged ones in [ChannelDao] and
 * [CustomCategoryDao], and which of their guide keys have programmes. The timetable sorts a list into channels with
 * and without a guide from these, and reads whole channels only for the rows on screen.
 */
@Dao
interface LiveRowDao {
    @Query(
        "SELECT $ROW FROM channels c WHERE c.categoryId = :categoryId AND $FOUND " +
            "ORDER BY CASE WHEN :alpha THEN c.nameKey END, CASE WHEN :alpha THEN 0 ELSE c.sortOrder END, c.name",
    )
    fun inFolder(categoryId: Long, key: String, alpha: Boolean): Flow<List<LiveRow>>

    @Query(
        "WITH base AS (SELECT c.id AS id, c.sortOrder AS so, c.name AS nm, c.nameKey AS nk, 0 AS mp, o.position AS pos FROM channels c " +
            "LEFT JOIN content_order o ON o.itemId = c.id AND o.profileId = :profileId AND o.mediaType = 'LIVE' AND o.contextKey = :contextKey " +
            "WHERE c.categoryId = :categoryId), " + SLOTS,
    )
    fun inFolderManual(categoryId: Long, profileId: Long, contextKey: String, alpha: Boolean): Flow<List<LiveRow>>

    @Query(
        "SELECT $ROW FROM channels c WHERE c.sourceId IN (:sourceIds) AND (NOT :catchupOnly OR c.catchup = 1) AND $FOUND " +
            "ORDER BY CASE WHEN :alpha THEN c.nameKey END, CASE WHEN :alpha THEN 0 ELSE c.sourceId END, " +
            "CASE WHEN :alpha THEN 0 ELSE c.sortOrder END, c.name",
    )
    fun inAll(sourceIds: List<Long>, catchupOnly: Boolean, key: String, alpha: Boolean): Flow<List<LiveRow>>

    /** A search lists the newest first and leaves the user's own order aside. */
    @Query(
        "SELECT $ROW FROM channels c INNER JOIN favorites f ON f.itemId = c.id AND f.mediaType = 'LIVE' " +
            "LEFT JOIN content_order o ON o.itemId = c.id AND o.profileId = :profileId AND o.mediaType = 'LIVE' AND o.contextKey = :contextKey " +
            "WHERE f.profileId = :profileId AND c.sourceId IN (:sourceIds) AND $FOUND " +
            "ORDER BY CASE WHEN :key != '' OR o.position IS NULL THEN 1 ELSE 0 END, CASE WHEN :key != '' THEN 0 ELSE o.position END, f.addedAt DESC",
    )
    fun inFavorites(profileId: Long, contextKey: String, sourceIds: List<Long>, key: String): Flow<List<LiveRow>>

    @Query(
        "SELECT $ROW FROM channels c INNER JOIN watch_history h ON h.itemId = c.id AND h.mediaType = 'LIVE' " +
            "WHERE h.profileId = :profileId AND c.sourceId IN (:sourceIds) AND $FOUND ORDER BY h.watchedAt DESC",
    )
    fun inHistory(profileId: Long, sourceIds: List<Long>, key: String): Flow<List<LiveRow>>

    @Query(
        "WITH base AS (SELECT c.id AS id, c.sortOrder AS so, c.name AS nm, c.nameKey AS nk, m.position AS mp, o.position AS pos FROM channels c " +
            "INNER JOIN custom_category_members m ON m.itemId = c.id AND m.profileId = :profileId AND m.mediaType = 'LIVE' AND m.contextKey = :contextKey " +
            "LEFT JOIN content_order o ON o.itemId = c.id AND o.profileId = :profileId AND o.mediaType = 'LIVE' AND o.contextKey = :contextKey " +
            "WHERE c.sourceId IN (:sourceIds)), " + SLOTS,
    )
    fun inCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, alpha: Boolean): Flow<List<LiveRow>>

    @Query(
        "SELECT $ROW FROM channels c " +
            "INNER JOIN custom_category_members m ON m.itemId = c.id AND m.profileId = :profileId AND m.mediaType = 'LIVE' AND m.contextKey = :contextKey " +
            "WHERE c.sourceId IN (:sourceIds) AND $FOUND ORDER BY m.position, c.sortOrder, c.name",
    )
    fun foundInCustom(key: String, profileId: Long, contextKey: String, sourceIds: List<Long>): Flow<List<LiveRow>>

    /** The channels watched after [since], the last one first. */
    @Query(
        "SELECT $ROW FROM channels c INNER JOIN watch_history h ON h.itemId = c.id AND h.mediaType = 'LIVE' " +
            "WHERE h.profileId = :profileId AND h.watchedAt > :since AND c.sourceId IN (:sourceIds) ORDER BY h.watchedAt DESC",
    )
    fun watchedSince(profileId: Long, sourceIds: List<Long>, since: Long): Flow<List<LiveRow>>

    /** Which of the user's own categories the channels watched after [since] are in. */
    @Query(
        "SELECT m.contextKey AS contextKey, m.itemId AS itemId FROM custom_category_members m " +
            "INNER JOIN watch_history h ON h.itemId = m.itemId AND h.mediaType = 'LIVE' AND h.profileId = m.profileId " +
            "WHERE m.profileId = :profileId AND m.mediaType = 'LIVE' AND h.watchedAt > :since",
    )
    fun watchedInCustom(profileId: Long, since: Long): Flow<List<CustomMember>>

    /** The channels of a playlist by the second part of [LiveRow.key], in no order: for the few the user gave a name. */
    @Query("SELECT $ROW FROM channels c WHERE c.sourceId = :sourceId AND (c.remoteId IN (:parts) OR (c.remoteId IS NULL AND c.name IN (:parts)))")
    suspend fun byKey(sourceId: Long, parts: List<String>): List<LiveRow>

    /** The whole channels of [ids], in no order. Ask for a screenful, not for a list. */
    @Query("SELECT * FROM channels WHERE id IN (:ids)")
    suspend fun channels(ids: List<Long>): List<ChannelEntity>

    /**
     * One title for each of [keys] that has a programme in the window, whichever is found first. The keys are found in
     * the index alone, and one row is read for each, so its cost follows the channels and not their programmes.
     */
    @Query(
        "SELECT epgChannelId, title FROM (SELECT k.epgChannelId AS epgChannelId, " +
            "(SELECT p.title FROM epg_programmes p WHERE p.epgChannelId = k.epgChannelId AND $IN_WINDOW AND p.sourceId NOT IN (:hidden) LIMIT 1) AS title " +
            "FROM (SELECT DISTINCT p.epgChannelId FROM epg_programmes p WHERE p.epgChannelId IN (:keys) " +
            "AND p.startMs > :from - 86400000 AND p.startMs < :to) k) WHERE title IS NOT NULL",
    )
    suspend fun oneTitleEach(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle>

    /** Every title of [keys] in the window once: for the few whose first title says nothing. */
    @Query("SELECT DISTINCT p.epgChannelId AS epgChannelId, p.title AS title FROM epg_programmes p WHERE p.epgChannelId IN (:keys) AND $IN_WINDOW AND p.sourceId NOT IN (:hidden)")
    suspend fun allTitles(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle>

    /** Whether any guide is stored that may be shown. */
    @Query("SELECT EXISTS(SELECT 1 FROM epg_programmes WHERE sourceId NOT IN (:hidden))")
    suspend fun anyGuide(hidden: Collection<Long>): Boolean
}
