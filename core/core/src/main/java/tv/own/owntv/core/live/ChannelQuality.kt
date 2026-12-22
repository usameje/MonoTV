package tv.own.owntv.core.live

import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/**
 * A channel's picture quality: what its own name says, else what its provider category's name says ("Sports
 * HD"), wherever the channel is listed. One rank for the badge and for the order of the Sources list.
 */
object ChannelQuality {
    /** 0 unknown, 1 SD, 2 HD, 3 FHD, 4 4K. "SD" is an answer, so the category is not asked. */
    fun rank(ownRank: Int, categoryRank: Int?): Int = if (ownRank > 0) ownRank else categoryRank ?: 0

    fun rank(channel: ChannelEntity, categoryRanks: Map<Long, Int>): Int =
        rank(LiveNames.read(channel.matchName).qualityRank, channel.categoryId?.let(categoryRanks::get))

    /** The badge; null for SD and unknown. */
    fun badge(rank: Int): String? = when (rank) {
        4 -> "4K"
        3 -> "FHD"
        2 -> "HD"
        else -> null
    }

    /** The rank of each of [categories] whose provider name promises one, by id. */
    fun ofCategories(categories: List<CategoryEntity>): Map<Long, Int> =
        categories.associate { it.id to LiveNames.read(it.name).qualityRank }.filterValues { it > 0 }
}
