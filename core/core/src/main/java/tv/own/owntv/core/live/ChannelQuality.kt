package tv.own.owntv.core.live

import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.home.mono.VideoContentKey
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionRules
import tv.own.owntv.core.home.mono.VideoResolutionStore
import tv.own.owntv.core.player.enginePinKey

/**
 * A channel's picture quality. The badge shows only what was really measured ([VideoResolutionStore]); a name
 * often promises more than is sent. The Sources list needs an order also before that, so there the channel's own
 * name counts next, then its provider category's ("Sports HD").
 */
object ChannelQuality {
    /**
     * For the order of the Sources list: 0 unknown, 1 SD, 2 HD, 3 FHD, 4 4K, 5 8K (measured only). "SD" is an
     * answer, so what comes after it is not asked.
     */
    fun rank(storedRank: Int?, ownRank: Int, categoryRank: Int?): Int = storedRank ?: if (ownRank > 0) ownRank else categoryRank ?: 0

    fun rank(channel: ChannelEntity, stored: VideoResolutionEntity?, categoryRanks: Map<Long, Int>): Int =
        rank(VideoResolutionRules.storedRank(stored), LiveNames.read(channel.matchName).qualityRank, channel.categoryId?.let(categoryRanks::get))

    /** The badge of a measured size; null for SD and while nothing was measured. */
    fun badge(stored: VideoResolutionEntity?): String? = when (VideoResolutionRules.storedRank(stored)) {
        VideoResolutionRules.RANK_8K -> "8K"
        VideoResolutionRules.RANK_4K -> "4K"
        VideoResolutionRules.RANK_FHD -> "FHD"
        VideoResolutionRules.RANK_HD -> "HD"
        else -> null
    }

    /** Where [channel]'s measured size is stored; null for a row without the provider's id. */
    fun keyOf(channel: ChannelEntity): String? = keyOf(channel.sourceId, channel.remoteId)

    fun keyOf(sourceId: Long, remoteId: String?): String? = enginePinKey(sourceId, VideoContentKey.LIVE, remoteId)

    /** A name's [tags] without those that promise a picture quality ("HD", "4K", "1080P"); "RAW" and the like stay. */
    fun withoutQuality(tags: List<String>): List<String> = tags.filter { it != "8K" && LiveNames.read(it).qualityRank == 0 }

    /** The rank of each of [categories] whose provider name promises one, by id. */
    fun ofCategories(categories: List<CategoryEntity>): Map<Long, Int> =
        categories.associate { it.id to LiveNames.read(it.name).qualityRank }.filterValues { it > 0 }
}
