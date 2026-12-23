package tv.own.owntv.features.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.isChannelVisible
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.player.resolveDirectTuneCandidate
import tv.own.owntv.core.live.renamed

/** What a channel number typed on the remote stands for. */
internal sealed interface ChannelNumberResult {
    data class Found(val channel: ChannelEntity) : ChannelNumberResult
    data class Ambiguous(val matchCount: Int) : ChannelNumberResult
    data object NotFound : ChannelNumberResult
}

/**
 * Looks a channel number up for [LiveViewModel.tuneByNumber]: first in the playing channel's playlist, then
 * in the other active ones when that one has no visible match. A number several channels share goes to the
 * one in the zap list. Hidden channels and categories are left out.
 */
internal class ChannelNumberLookup(private val channelDao: ChannelDao, private val categoryDao: CategoryDao) {

    suspend fun find(
        number: Int,
        playing: ChannelEntity,
        sourceIds: List<Long>,
        zapIds: Set<Long>,
        cust: SectionCustomizations,
        hiddenCategories: Set<Long>,
        isHeading: (Long) -> Boolean,
    ): ChannelNumberResult = withContext(Dispatchers.IO) {
        val hidden = hiddenCategories.toMutableSet()
        // The playing channel's playlist may have been removed from the active ones since.
        if (playing.sourceId !in sourceIds && cust.hiddenCategories.isNotEmpty()) {
            categoryDao.observe(listOf(playing.sourceId), MediaType.LIVE).first()
                .filter { CustomizeKeys.category(it) in cust.hiddenCategories }
                .forEach { hidden += it.id }
        }
        suspend fun among(ids: List<Long>): ChannelNumberResult? {
            if (ids.isEmpty()) return null
            val candidates = channelDao.findByNumber(ids, number).filter { !isHeading(it.id) && isChannelVisible(it, cust, hidden) }
            if (candidates.isEmpty()) return null
            val id = resolveDirectTuneCandidate(candidates.map { it.id }, zapIds)
                ?: return ChannelNumberResult.Ambiguous(candidates.size)
            val channel = candidates.first { it.id == id }
            return ChannelNumberResult.Found(cust.renamed(channel))
        }
        among(listOf(playing.sourceId)) ?: among(sourceIds.filter { it != playing.sourceId }) ?: ChannelNumberResult.NotFound
    }
}
