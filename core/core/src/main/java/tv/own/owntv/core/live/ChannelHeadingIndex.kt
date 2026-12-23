package tv.own.owntv.core.live

import android.os.SystemClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.withIndex
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.CustomCategoryDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.HeadingRow
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.util.throttleLatest

/**
 * The [ChannelHeadings] of a profile's playlists, read again whenever something they depend on changes: a
 * sync, a rename, a guide match, a favourite, a custom category. Only names starting with a divider symbol
 * leave the database.
 */
class ChannelHeadingIndex(
    private val channelDao: ChannelDao,
    private val favoriteDao: FavoriteDao,
    private val customCategoryDao: CustomCategoryDao,
    private val customize: CustomizationStore,
) {
    fun observe(profileId: Long, sourceIds: List<Long>): Flow<Map<Long, ChannelHeading>> {
        if (profileId < 0 || sourceIds.isEmpty()) return flowOf(emptyMap())
        val asked = SystemClock.elapsedRealtime()
        // Most rows of the wide query are channels: they are sorted out once per read, not on each favourite.
        val shaped = channelDao.observeHeadingRows(sourceIds, ChannelHeadings.SYMBOLS)
            .withIndex()
            .onEach { (nth, rows) -> CorePerf.log { "heading_query read=$nth rows=${rows.size}" + if (nth == 0) " ms=${SystemClock.elapsedRealtime() - asked}" else "" } }
            .map { (_, rows) -> rows.filter { ChannelHeadings.titleOf(it.providerName ?: it.name) != null } }
            .throttleLatest()
        return combine(
            shaped,
            channelDao.observeCountsByCategory(sourceIds).throttleLatest(),
            customize.observe(profileId, MediaType.LIVE).map { it.itemNames.keys + it.epgMatches.keys }.distinctUntilChanged(),
            favoriteDao.observeFavoriteIds(profileId, MediaType.LIVE),
            customCategoryDao.observeItemIds(profileId, MediaType.LIVE),
        ) { rows, sizes, touchedKeys, favorites, members ->
            val touched = favorites.toHashSet() + members
            ChannelHeadings.select(
                rows.map { it.candidate(touchedByUser = it.id in touched || it.key in touchedKeys) },
                sizes.associate { it.categoryId to it.itemCount },
            )
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    private fun HeadingRow.candidate(touchedByUser: Boolean) =
        HeadingCandidate(id, categoryId, providerName ?: name, isChannel = catchup || !epgChannelId.isNullOrBlank() || touchedByUser)
}
