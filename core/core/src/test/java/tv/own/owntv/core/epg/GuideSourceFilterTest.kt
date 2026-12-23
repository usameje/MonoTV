package tv.own.owntv.core.epg

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType

/** Which guides "Use the provider's guide" leaves out: only a playlist's own, and a shared one only when both are off. */
class GuideSourceFilterTest {
    private fun playlist(id: Long, guides: String?, on: Boolean) =
        SourceEntity(id = id, name = "P$id", type = SourceType.M3U, url = "http://p$id.test", epgUrl = guides, useProviderGuide = on)

    private val feeds = listOf(EpgSource(-1, "One", "http://g.test/one"), EpgSource(-2, "Two", " http://g.test/two "), EpgSource(-3, "Mine", "http://mine.test/g"))
    private val urls: (SourceEntity) -> List<String> = { it.epgUrl?.split(',').orEmpty() }

    private fun hidden(vararg playlists: SourceEntity) = GuideSourceFilter.hiddenStores(playlists.toList(), feeds, urls)

    @Test
    fun `nothing is left out while every playlist uses its guide`() =
        assertEquals(emptySet<Long>(), hidden(playlist(1, "http://g.test/one", true), playlist(2, null, true)))

    @Test
    fun `off leaves out the playlist's own stores and feeds, and nothing else`() = assertEquals(
        setOf(1L, ArchiveGuidePlan.storeId(1), -1L, -2L),
        hidden(playlist(1, "http://g.test/one, http://g.test/two", false), playlist(2, null, true)),
    )

    @Test
    fun `a shared feed goes only when both are off`() {
        val one = playlist(1, "http://g.test/one", false)
        assertEquals(setOf(1L, ArchiveGuidePlan.storeId(1)), hidden(one, playlist(2, "http://g.test/one", true)))
        assertEquals(
            setOf(1L, ArchiveGuidePlan.storeId(1), 2L, ArchiveGuidePlan.storeId(2), -1L),
            hidden(one, playlist(2, "http://g.test/one", false)),
        )
    }

    @Test
    fun `a playlist without a guide of its own leaves the user's guide alone`() =
        assertEquals(setOf(1L, ArchiveGuidePlan.storeId(1)), hidden(playlist(1, null, false)))

    @Test
    fun `switching is heard at once, and back on hides nothing`() = runBlocking {
        val scope = CoroutineScope(Dispatchers.Default)
        try {
            val playlists = MutableStateFlow(listOf(playlist(1, "http://g.test/one", true)))
            val filter = GuideSourceFilter(playlists, MutableStateFlow(feeds), urls, scope)
            assertEquals(emptySet<Long>(), filter.hidden())
            playlists.value = listOf(playlist(1, "http://g.test/one", false))
            assertEquals(setOf(1L, ArchiveGuidePlan.storeId(1), -1L), withTimeout(5_000) { filter.hidden.first { it.isNotEmpty() } })
            playlists.value = listOf(playlist(1, "http://g.test/one", true))
            withTimeout(5_000) { filter.hidden.first { it.isEmpty() } }
            Unit
        } finally {
            scope.cancel()
        }
    }
}
