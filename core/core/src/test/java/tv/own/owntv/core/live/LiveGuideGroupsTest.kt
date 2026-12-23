package tv.own.owntv.core.live

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CustomMember
import tv.own.owntv.core.database.dao.GuideTitle
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository.SortMode

private const val HOUR = 3_600_000L

class LiveGuideGroupsTest {
    private class Programme(val key: String, val start: Long, val stop: Long, val title: String)

    /** The queries over [guide], and what was asked. */
    private class FakeDao(val guide: List<Programme> = emptyList()) : LiveRowDao {
        val asked = ArrayList<String>()
        var guideReads = 0
        private val byKey = guide.groupBy { it.key }

        private fun list(name: String): Flow<List<LiveRow>> { asked += name; return flowOf(emptyList()) }
        override fun inFolder(categoryId: Long, key: String, alpha: Boolean) = list("folder key=$key alpha=$alpha")
        override fun inFolderManual(categoryId: Long, profileId: Long, contextKey: String, alpha: Boolean) = list("manual $contextKey alpha=$alpha")
        override fun inAll(sourceIds: List<Long>, catchupOnly: Boolean, key: String, alpha: Boolean) = list("all catchup=$catchupOnly key=$key alpha=$alpha")
        override fun inFavorites(profileId: Long, contextKey: String, sourceIds: List<Long>, key: String) = list("favorites key=$key")
        override fun inHistory(profileId: Long, sourceIds: List<Long>, key: String) = list("history key=$key")
        override fun inCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, alpha: Boolean) = list("custom alpha=$alpha")
        override fun foundInCustom(key: String, profileId: Long, contextKey: String, sourceIds: List<Long>) = list("custom key=$key")
        override fun watchedSince(profileId: Long, sourceIds: List<Long>, since: Long) = list("watched")
        override fun watchedInCustom(profileId: Long, since: Long) = flowOf(emptyList<CustomMember>())
        override suspend fun byKey(sourceId: Long, parts: List<String>): List<LiveRow> = emptyList()
        override suspend fun channels(ids: List<Long>): List<ChannelEntity> = emptyList()
        override suspend fun anyGuide(hidden: Collection<Long>) = guide.isNotEmpty()

        override suspend fun oneTitleEach(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle> {
            guideReads++
            assertTrue(keys.size <= 400)
            return keys.mapNotNull { key -> inWindow(key, from, to, shortest, longest).firstOrNull()?.let { GuideTitle(key, it.title) } }
        }

        override suspend fun allTitles(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle> {
            guideReads++
            return keys.flatMap { key -> inWindow(key, from, to, shortest, longest).map { GuideTitle(key, it.title) } }.distinct()
        }

        private fun inWindow(key: String, from: Long, to: Long, shortest: Long, longest: Long) =
            byKey[key].orEmpty().filter { it.stop > from && it.start < to && it.stop - it.start in shortest..longest }
    }

    private fun row(id: Long, guide: String? = "g$id", category: Long? = 1, name: String = "Channel $id") =
        LiveRow(id, sourceId = 1, categoryId = category, remoteId = "r$id", name = name, providerName = null, epgChannelId = guide)

    private fun ask(
        key: LiveKey = LiveKey.All, cust: SectionCustomizations = SectionCustomizations(), query: String = "", sort: SortMode = SortMode.PLAYLIST,
        hidden: Set<Long> = emptySet(), headings: Set<Long> = emptySet(), context: String? = null, manual: Boolean = false,
        headingsShown: Boolean = true,
    ) = LiveListAsk(key, 1, listOf(1), query, sort, cust, hidden, headings, headingsShown, context, manual)

    private fun split(dao: FakeDao, rows: List<LiveRow>, ask: LiveListAsk = ask(), shift: Int = 0, mayFill: (LiveRow) -> Boolean = { false }) =
        runBlocking { LiveGuideGrouping(dao).split(ask, rows, shift, from = 10 * HOUR, to = 20 * HOUR, hidden = emptySet(), mayFill) }

    private fun assertGroups(groups: LiveGuideGroups, with: List<Long>, without: List<Long>) {
        assertArrayEquals(with.toLongArray(), groups.withGuide)
        assertArrayEquals(without.toLongArray(), groups.withoutGuide)
    }

    @Test
    fun `both groups keep the order of the list`() {
        val dao = FakeDao(listOf(Programme("g4", 11 * HOUR, 12 * HOUR, "Film"), Programme("g1", 11 * HOUR, 12 * HOUR, "News")))
        assertGroups(split(dao, listOf(row(4), row(3), row(1), row(2), row(5, guide = null))), with = listOf(4, 1), without = listOf(3, 2, 5))
    }

    @Test
    fun `only a believable programme inside the window counts`() {
        val dao = FakeDao(
            listOf(
                Programme("g1", 1 * HOUR, 2 * HOUR, "Over"), Programme("g2", 9 * HOUR, 30 * HOUR, "All day"),
                Programme("g3", 11 * HOUR, 12 * HOUR, "No information"),
                Programme("g4", 11 * HOUR, 12 * HOUR, "No EPG"), Programme("g4", 12 * HOUR, 13 * HOUR, "Film"),
                Programme("g5", 9 * HOUR, 11 * HOUR, "Runs into it"),
            ),
        )
        assertGroups(split(dao, (1L..5L).map(::row)), with = listOf(4, 5), without = listOf(1, 2, 3))
    }

    @Test
    fun `a channel whose provider can be asked stands with the guides, also when the stored one has ended or has no key`() {
        val dao = FakeDao(listOf(Programme("g1", 11 * HOUR, 12 * HOUR, "News"), Programme("g2", 1 * HOUR, 2 * HOUR, "Over"), Programme("g4", 1 * HOUR, 2 * HOUR, "Over")))
        val rows = listOf(row(1), row(2), row(3, guide = null), row(4), row(5, guide = null))
        assertGroups(split(dao, rows), with = listOf(1), without = listOf(2, 3, 4, 5))
        assertGroups(split(dao, rows, mayFill = { it.id in 1L..3L }), with = listOf(1, 2, 3), without = listOf(4, 5))
        assertEquals("the stored guide is read once all the same", 2, dao.guideReads)
    }

    @Test
    fun `a provider that said nothing moves its channel only when the list is opened again`() {
        val rows = listOf(row(1), row(2))
        val shown = split(FakeDao(), rows, mayFill = { true })
        val after = split(FakeDao(), rows, mayFill = { it.id == 1L })
        assertGroups(after.keeping(shown), with = listOf(1, 2), without = emptyList())
        assertGroups(after, with = listOf(1), without = listOf(2))
    }

    @Test
    fun `a guide matched by hand and a shift count, and keys are written in any case`() {
        val dao = FakeDao(listOf(Programme("news", 11 * HOUR, 12 * HOUR, "News"), Programme("early", 8 * HOUR, 9 * HOUR, "Film")))
        val cust = SectionCustomizations(epgMatches = mapOf("1:r1" to "NEWS "), epgShifts = mapOf("1:r2" to "180"))
        assertGroups(split(dao, listOf(row(1), row(2, "Early"), row(3, "early")), ask(cust = cust)), with = listOf(1, 2), without = listOf(3))
    }

    @Test
    fun `hidden and moved channels and headings are in neither group`() {
        val cust = SectionCustomizations(hiddenItems = mapOf("1:r1" to "x"), movedFromOrigin = mapOf("1:r2" to "1:sport"))
        val rows = listOf(row(1), row(2), row(3), row(4, category = 9), row(5))
        val folder = ask(LiveKey.Folder(1), cust, hidden = setOf(9), headings = setOf(3), context = "1:sport")
        assertGroups(split(FakeDao(), rows, folder), with = emptyList(), without = listOf(5))
        assertGroups(split(FakeDao(), rows, ask(LiveKey.All, cust, headings = setOf(3))), with = emptyList(), without = listOf(2, 4, 5))
    }

    @Test
    fun `a channel's place counts the headings among the cards`() {
        val groups = split(FakeDao(), listOf(row(9), row(1), row(8), row(2), row(3)), ask(headings = setOf(9, 8)))
        assertEquals(listOf(1, 3, 4), listOf(1L, 2L, 3L).map(groups::placeOf))
        assertEquals(null, groups.placeOf(9))
        assertEquals("a list without its headings", 0, split(FakeDao(), listOf(row(9), row(1)), ask(headings = setOf(9), headingsShown = false)).placeOf(1))
        assertEquals("a heading leads to the channel under it", 2L, groups.nearest(2))
        assertEquals("past the end, the last", 3L, groups.nearest(99))
        assertEquals(null, split(FakeDao(), emptyList()).nearest(0))
        assertEquals(listOf(1L, 2L), groups.around(1, reach = 1))
        assertEquals(emptyList<Long>(), groups.around(9, reach = 1))
    }

    @Test
    fun `a known channel stays on its side while the user walks, a new one goes to its own`() {
        fun guide(vararg ids: Long) = FakeDao(ids.map { Programme("g$it", 11 * HOUR, 12 * HOUR, "Show") })
        val shown = split(guide(1, 2), listOf(row(1), row(2), row(3)))
        val fresh = split(guide(2, 3, 4), listOf(row(4), row(3), row(2), row(1), row(5)))
        assertGroups(fresh, with = listOf(4, 3, 2), without = listOf(1, 5))
        assertGroups(fresh.keeping(shown), with = listOf(4, 2, 1), without = listOf(3, 5))
    }

    @Test
    fun `twenty thousand channels take one read for every four hundred keys`() {
        val dao = FakeDao((1..20_000 step 2).map { Programme("g$it", 11 * HOUR, 12 * HOUR, "Show") })
        val groups = split(dao, (1L..20_000L).map(::row))
        assertEquals(10_000, groups.withGuide.size)
        assertEquals(10_000, groups.withoutGuide.size)
        assertEquals(50, dao.guideReads)
        assertEquals(19_999L, groups.withGuide.last())
    }

    @Test
    fun `channels sharing a guide ask for it once`() {
        val dao = FakeDao(listOf(Programme("one", 11 * HOUR, 12 * HOUR, "Show")))
        assertEquals(1_000, split(dao, (1L..1_000L).map { row(it, "one") }).withGuide.size)
        assertEquals(1, dao.guideReads)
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
