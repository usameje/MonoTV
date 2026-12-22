package tv.own.owntv.core.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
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
        return combine(
            channelDao.observeHeadingRows(sourceIds, ChannelHeadings.SYMBOLS).throttleLatest(),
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
