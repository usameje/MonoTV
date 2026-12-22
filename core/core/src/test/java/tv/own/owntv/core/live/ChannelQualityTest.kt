package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin
import tv.own.owntv.core.model.MediaType

/** The badge: only a measured size. The Sources order: that size, else the channel's own tag, else its category's. All names are invented. */
class ChannelQualityTest {
    private fun category(id: Long, name: String) = CategoryEntity(id = id, sourceId = 1, mediaType = MediaType.LIVE, name = name, remoteId = "c$id")
    private fun channel(name: String, categoryId: Long?) = ChannelEntity(id = 1, sourceId = 1, name = name, streamUrl = "x", categoryId = categoryId, remoteId = "a")
    private fun size(w: Int, h: Int) = VideoResolutionEntity(1, "LIVE", "a", w, h, VideoResolutionOrigin.PLAYBACK, 1)

    private val ranks = ChannelQuality.ofCategories(
        listOf(
            category(1, "North Sports HD"), category(2, "North Sports 3840P"), category(3, "North 8K"), category(4, "North RAW"),
            category(5, "North SD"), category(6, "North ᶠᴴᴰ HEVC"), category(7, "8K UHD"), category(8, "North HEVC"), category(9, "North 720P"),
        ),
    )
    private fun rank(name: String, categoryId: Long?, stored: VideoResolutionEntity? = null) = ChannelQuality.rank(channel(name, categoryId), stored, ranks)

    @Test
    fun `without a measurement no name gives a badge`() {
        assertNull(ChannelQuality.badge(null))
        assertEquals(ChannelDisplayName("North 1", "1:LIVE:a"), ChannelNames().of(channel("8K: North 1 4K", 2)))
        assertNull("no provider id, never measured", ChannelNames().of(channel("North 1 HD", 1).copy(remoteId = null)).qualityKey)
    }

    @Test
    fun `the badge is the measured size`() {
        assertEquals("HD", ChannelQuality.badge(size(1280, 720)))
        assertEquals("FHD", ChannelQuality.badge(size(1920, 800)))
        assertEquals("4K", ChannelQuality.badge(size(3840, 2160)))
        assertEquals("8K", ChannelQuality.badge(size(7680, 4320)))
        assertNull("SD has none", ChannelQuality.badge(size(720, 576)))
        assertNull(ChannelQuality.badge(size(0, 0)))
    }

    @Test
    fun `not measured, Sources goes by the own tag, then by the category's`() {
        assertEquals(2, rank("North 1", 1))
        assertEquals(4, rank("North 1", 2))
        assertEquals(3, rank("North 1", 6))
        assertEquals(3, rank("North 1 1080P", 2))
        assertEquals("SD is an answer", 1, rank("North 1 SD", 1))
        listOf(3L, 4L, 8L, null, 99L).forEach { assertEquals("$it", 0, rank("North 1", it)) }
        assertEquals("a name never gives 8K", 0, rank("8K: North 1 HEVC", 3))
    }

    @Test
    fun `measured, Sources goes by the size, also below the name's promise`() {
        assertEquals(1, rank("North 1 HD", 2, size(720, 576)))
        assertEquals(5, rank("North 1", 1, size(7680, 4320)))
    }

    @Test
    fun `order and badge come from one value`() {
        fun version(id: Long, name: String, stored: VideoResolutionEntity?) = channel(name, 1).copy(id = id)
            .let { ChannelVersion(it, name, emptyList(), ChannelQuality.rank(it, stored, ranks), null, null, ChannelQuality.badge(stored)) }
        val versions = listOf(
            version(1, "North 1 4K", size(720, 576)), version(2, "North 1", size(1920, 1080)),
            version(3, "North 1 4K", null), version(4, "North 1", size(7680, 4320)),
        )
        val ordered = ChannelVersionRules.ordered(versions, listOf(1L))
        assertEquals(listOf(4L, 3L, 2L, 1L), ordered.map { it.channel.id })
        assertEquals(listOf("8K", null, "FHD", null), ordered.map { it.measured })
    }

    @Test
    fun `a new measurement makes a kept Sources list old`() {
        val kept = listOf(ChannelVersion(channel("North 1 HD", 1), "North 1", emptyList(), 2, null, null))
        assertTrue(kept.measuredAs { null })
        assertFalse("measured now, and the same as the name said", kept.measuredAs { size(1280, 720) })
        assertFalse("SD changes the order without a badge", kept.measuredAs { size(720, 576) })
        assertTrue(listOf(kept[0].copy(qualityRank = 3, measured = "FHD")).measuredAs { size(1920, 1080) })
    }

    @Test
    fun `quality words leave a channel's tags, the others stay`() {
        assertEquals(listOf("RAW", "HEVC", "VIP"), ChannelQuality.withoutQuality(listOf("HD", "RAW", "8K", "FHD", "HEVC", "4K", "VIP", "SD")))
    }

    @Test
    fun `a full cache drops no name still in use`() {
        val kept = LiveNames.read("North kept HD")
        repeat(20_000) { LiveNames.read("North filler $it"); if (it % 1_000 == 0) assertSame(kept, LiveNames.read("North kept HD")) }
    }
}
