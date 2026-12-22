package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.model.MediaType

/** The badge: the channel's own tag, else its provider category's. All names are invented. */
class ChannelQualityTest {
    private fun category(id: Long, name: String) = CategoryEntity(id = id, sourceId = 1, mediaType = MediaType.LIVE, name = name, remoteId = "c$id")
    private fun channel(name: String, categoryId: Long?) = ChannelEntity(id = 1, sourceId = 1, name = name, streamUrl = "x", categoryId = categoryId)

    private val ranks = ChannelQuality.ofCategories(
        listOf(
            category(1, "North Sports HD"), category(2, "North Sports 3840P"), category(3, "North 8K"), category(4, "North RAW"),
            category(5, "North SD"), category(6, "North ᶠᴴᴰ HEVC"), category(7, "8K UHD"), category(8, "North HEVC"), category(9, "North 720P"),
        ),
    )
    private val names = ChannelNames(categoryRanks = ranks)
    private fun badge(name: String, categoryId: Long?) = names.of(channel(name, categoryId)).quality

    @Test
    fun `a channel without a tag takes its category's`() {
        assertEquals("HD", badge("North 1", 1))
        assertEquals("4K", badge("North 1", 2))
        assertEquals("FHD", badge("North 1", 6))
        assertEquals("4K", badge("8K: North 1", 7))
        assertEquals("HD", badge("North 1", 9))
    }

    @Test
    fun `its own tag wins, also when it says SD`() {
        assertEquals("FHD", badge("North 1 1080P", 2))
        assertEquals("4K", badge("North 1 UHD", 1))
        assertNull(badge("North 1 SD", 1))
    }

    @Test
    fun `8K, RAW, HEVC and SD give no badge`() {
        listOf(3L, 4L, 5L, 8L, null, 99L).forEach { assertNull("$it", badge("North 1", it)) }
        assertNull(badge("8K: North 1 HEVC", 3))
    }

    @Test
    fun `the Sources list is ordered by the same value`() {
        fun version(id: Long, name: String, categoryId: Long) = channel(name, categoryId).copy(id = id)
            .let { ChannelVersion(it, name, emptyList(), ChannelQuality.rank(it, ranks), null, null) }
        val ordered = ChannelVersionRules.ordered(listOf(version(1, "North 1", 3), version(2, "North 1", 1), version(3, "North 1 FHD", 1), version(4, "North 1", 2)), listOf(1L))
        assertEquals(listOf(4L, 3L, 2L, 1L), ordered.map { it.channel.id })
    }

    @Test
    fun `a full cache drops no name still in use`() {
        val kept = LiveNames.read("North kept HD")
        repeat(20_000) { LiveNames.read("North filler $it"); if (it % 1_000 == 0) assertSame(kept, LiveNames.read("North kept HD")) }
    }
}
