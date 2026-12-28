package tv.own.owntv.core.live

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CustomMember
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.dao.LogoName
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository.SortMode

class LiveListAskTest {
    /** What was asked. */
    private class FakeDao : LiveRowDao {
        val asked = ArrayList<String>()

        private fun list(name: String): Flow<List<LiveRow>> { asked += name; return flowOf(emptyList()) }
        override fun inFolder(categoryId: Long, key: String, alpha: Boolean) = list("folder key=$key alpha=$alpha")
        override fun inFolderManual(categoryId: Long, profileId: Long, contextKey: String, alpha: Boolean) = list("manual $contextKey alpha=$alpha")
        override fun inAll(sourceIds: List<Long>, catchupOnly: Boolean, key: String, alpha: Boolean) = list("all catchup=$catchupOnly key=$key alpha=$alpha")
        override fun inFavorites(profileId: Long, contextKey: String, sourceIds: List<Long>, key: String) = list("favorites key=$key")
        override fun inHistory(profileId: Long, sourceIds: List<Long>, key: String) = list("history key=$key")
        override fun inCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, alpha: Boolean) = list("custom alpha=$alpha")
        override fun foundInCustom(key: String, profileId: Long, contextKey: String, sourceIds: List<Long>) = list("custom key=$key")
        override fun providerNames() = flowOf(emptyList<String>())
        override suspend fun namesOfSharedLogos(many: Int) = emptyList<LogoName>()
        override fun watchedSince(profileId: Long, sourceIds: List<Long>, since: Long) = list("watched")
        override fun watchedInCustom(profileId: Long, since: Long) = flowOf(emptyList<CustomMember>())
        override suspend fun byKey(sourceId: Long, parts: List<String>): List<LiveRow> = emptyList()
        override suspend fun channels(ids: List<Long>): List<ChannelEntity> = emptyList()
    }

    private fun row(id: Long, category: Long? = 1, name: String = "Channel $id") =
        LiveRow(id, sourceId = 1, categoryId = category, remoteId = "r$id", name = name, providerName = null)

    private fun ask(
        key: LiveKey = LiveKey.All, cust: SectionCustomizations = SectionCustomizations(), query: String = "", sort: SortMode = SortMode.PLAYLIST,
        hidden: Set<Long> = emptySet(), headings: Set<Long> = emptySet(), context: String? = null, manual: Boolean = false,
        headingsShown: Boolean = true,
    ) = LiveListAsk(key, 1, listOf(1), query, sort, cust, hidden, headings, headingsShown, context, manual)

    private fun channels(rows: List<LiveRow>, ask: LiveListAsk = ask()) = runBlocking { ask.channelsOf(rows) }

    private fun assertShows(vararg ids: Long, channels: LiveListChannels) = assertArrayEquals(ids, channels.ids)

    @Test
    fun `every channel keeps its place in the list`() {
        assertShows(4, 3, 1, 2, 5, channels = channels(listOf(row(4), row(3), row(1), row(2), row(5))))
    }

    @Test
    fun `hidden and moved channels and headings have no row`() {
        val cust = SectionCustomizations(hiddenItems = mapOf("1:r1" to "x"), movedFromOrigin = mapOf("1:r2" to "1:sport"))
        val rows = listOf(row(1), row(2), row(3), row(4, category = 9), row(5))
        val folder = ask(LiveKey.Folder(1), cust, hidden = setOf(9), headings = setOf(3), context = "1:sport")
        assertShows(5, channels = channels(rows, folder))
        assertShows(2, 4, 5, channels = channels(rows, ask(LiveKey.All, cust, headings = setOf(3))))
    }

    @Test
    fun `a channel's place counts the headings among the cards`() {
        val shown = channels(listOf(row(9), row(1), row(8), row(2), row(3)), ask(headings = setOf(9, 8)))
        assertEquals(listOf(1, 3, 4), listOf(1L, 2L, 3L).map(shown::placeOf))
        assertEquals(null, shown.placeOf(9))
        assertEquals("a list without its headings", 0, channels(listOf(row(9), row(1)), ask(headings = setOf(9), headingsShown = false)).placeOf(1))
        assertEquals("a heading leads to the channel under it", 2L, shown.nearest(2))
        assertEquals("past the end, the last", 3L, shown.nearest(99))
        assertEquals(null, channels(emptyList()).nearest(0))
        assertEquals(listOf(1L, 2L), shown.around(1, reach = 1))
        assertEquals(emptyList<Long>(), shown.around(9, reach = 1))
    }

    @Test
    fun `each list reads the query its cards are read with`() = runBlocking {
        val dao = FakeDao()
        listOf(
            ask(LiveKey.All), ask(LiveKey.All, sort = SortMode.ALPHA), ask(LiveKey.Catchup, query = "News"), ask(LiveKey.Favorites),
            ask(LiveKey.History), ask(LiveKey.Custom("c")), ask(LiveKey.Custom("c"), query = "News"),
            ask(LiveKey.Folder(1), context = "f"), ask(LiveKey.Folder(1), context = "f", manual = true),
            ask(LiveKey.Folder(1), context = "f", manual = true, query = "News", sort = SortMode.ALPHA),
        ).forEach { dao.rows(it).first() }
        assertEquals(
            listOf(
                "all catchup=false key= alpha=false", "all catchup=false key= alpha=true", "all catchup=true key=news alpha=true", "favorites key=",
                "history key=", "custom alpha=false", "custom key=news", "folder key= alpha=false", "manual f alpha=false", "folder key=news alpha=false",
            ),
            dao.asked,
        )
    }
}
