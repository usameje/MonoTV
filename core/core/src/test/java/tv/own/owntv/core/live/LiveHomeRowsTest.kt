package tv.own.owntv.core.live

import androidx.paging.PagingSource
import androidx.paging.PagingState
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CustomMember
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.dao.LogoName
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/** The rows of the Live page's Home, over lists held in memory. */
class LiveHomeRowsTest {
    private val news = LiveKey.Folder(1)
    private val sport = LiveKey.Folder(2)
    private val mine = LiveKey.Custom("custom:a")
    private val built = listOf(LiveKey.Favorites, LiveKey.History)

    private fun channel(id: Long, category: Long? = 1, name: String = "Channel $id") =
        ChannelEntity(id = id, sourceId = 1, categoryId = category, remoteId = "r$id", name = name, streamUrl = "")

    private fun row(id: Long, category: Long? = 1) = LiveRow(id, 1, category, "r$id", "Channel $id", null)

    private fun asks(
        cust: SectionCustomizations = SectionCustomizations(), hidden: Set<Long> = emptySet(), headings: Set<Long> = emptySet(),
        folders: Map<Long, String> = emptyMap(),
    ) = LiveAsks(1, listOf(1), SortMode.PLAYLIST, cust, hidden, headings, folders, emptySet())

    /** The lists as the paged queries give them, and how much of each was read. */
    private class Lists(val byKey: Map<LiveKey, List<ChannelEntity>>, val watched: List<LiveRow> = emptyList(), val members: List<CustomMember> = emptyList()) {
        // The rows are read by several threads at once.
        val read = ConcurrentHashMap<LiveKey, Int>()
        val sources = CopyOnWriteArrayList<Pair<LiveKey, Source>>()

        inner class Source(private val key: LiveKey) : PagingSource<Int, ChannelEntity>() {
            override fun getRefreshKey(state: PagingState<Int, ChannelEntity>): Int? = null
            override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ChannelEntity> {
                val all = byKey[key].orEmpty()
                val from = params.key ?: 0
                val to = (from + params.loadSize).coerceAtMost(all.size)
                read.merge(key, to - from, Int::plus)
                return LoadResult.Page(all.subList(from, to), null, to.takeIf { it < all.size })
            }
        }

        fun open(ask: LiveListAsk) = Source(ask.key).also { sources += ask.key to it }

        val dao = object : LiveRowDao {
            private val none: Flow<List<LiveRow>> = emptyFlow()
            override fun providerNames(): Flow<List<String>> = emptyFlow()
            override suspend fun namesOfSharedLogos(many: Int) = emptyList<LogoName>()
            override fun watchedSince(profileId: Long, sourceIds: List<Long>, since: Long) = flowOf(watched)
            override fun watchedInCustom(profileId: Long, since: Long) = flowOf(members)
            override fun inFolder(categoryId: Long, key: String, alpha: Boolean) = none
            override fun inFolderManual(categoryId: Long, profileId: Long, contextKey: String, alpha: Boolean) = none
            override fun inAll(sourceIds: List<Long>, catchupOnly: Boolean, key: String, alpha: Boolean) = none
            override fun inFavorites(profileId: Long, contextKey: String, sourceIds: List<Long>, key: String) = none
            override fun inHistory(profileId: Long, sourceIds: List<Long>, key: String) = none
            override fun inCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, alpha: Boolean) = none
            override fun foundInCustom(key: String, profileId: Long, contextKey: String, sourceIds: List<Long>) = none
            override suspend fun byKey(sourceId: Long, parts: List<String>): List<LiveRow> = emptyList()
            override suspend fun channels(ids: List<Long>): List<ChannelEntity> = emptyList()
        }
    }

    private fun rows(lists: Lists, there: List<LiveKey>, asks: LiveAsks = asks()) =
        runBlocking { LiveHomeRows(lists.dao, lists::open).of(asks, there, nowMs = 0).first() }

    private fun top(asks: LiveAsks, there: List<LiveKey>, watched: List<LiveRow>, members: List<CustomMember> = emptyList()) =
        LiveHomeRows.mostWatched(asks, there, watched, members)

    @Test
    fun `favourites, recently watched, then categories, each with its first twenty`() {
        val many = List(100) { channel(it + 1L) }
        val lists = Lists(mapOf(LiveKey.Favorites to many.take(3), LiveKey.History to many, news to many), watched = listOf(row(1), row(2)))
        val rows = rows(lists, built + news)
        assertEquals(listOf(LiveKey.Favorites, LiveKey.History, news), rows.map { it.key })
        assertEquals(listOf(3, 20, 20), rows.map { it.channels.size })
        assertEquals(listOf(false, true, true), rows.map { it.more })
        // One more is read than is shown.
        assertEquals(mapOf(LiveKey.Favorites to 3, LiveKey.History to 21, news to 21), lists.read)
    }

    @Test
    fun `a row has more only past its twenty, hidden channels do not count`() {
        fun more(count: Int, cust: SectionCustomizations = SectionCustomizations()) =
            rows(Lists(mapOf(LiveKey.History to List(count) { channel(it + 1L) })), built, asks(cust)).single().let { it.channels.size to it.more }
        assertEquals(19 to false, more(19))
        assertEquals(20 to false, more(20))
        assertEquals(20 to true, more(21))
        val hidden = SectionCustomizations(hiddenItems = (1L..5L).associate { "1:r$it" to "x" })
        assertEquals(20 to false, more(25, hidden))
        assertEquals(20 to true, more(26, hidden))
    }

    @Test
    fun `the first three favourite categories stand before the most watched, none twice, and the page is no longer`() {
        val folders = (1L..8L).map(LiveKey::Folder)
        val watched = (4L..8L).flatMap { listOf(row(it * 10, it), row(it * 10 + 1, it)) }
        val lists = Lists((folders + built).associateWith { listOf(channel(1)) }, watched = watched)
        fun shown(vararg favourites: Long) = runBlocking {
            LiveHomeRows(lists.dao, lists::open).of(asks(), built + folders, nowMs = 0, favourites = favourites.map(LiveKey::Folder)).first()
        }.map { it.key }.filterIsInstance<LiveKey.Folder>().map { it.id }
        assertEquals("their own order, and the fourth waits", listOf(5L, 2L, 1L, 4L), shown(5, 2, 1, 3))
        assertEquals(listOf(6L, 4L, 5L, 7L), shown(6))
        assertEquals(listOf(4L, 5L, 6L, 7L), shown())
    }

    @Test
    fun `an empty row is left out, and a list the user hid`() {
        val lists = Lists(mapOf(LiveKey.History to listOf(channel(1))))
        assertEquals(listOf(LiveKey.History), rows(lists, built).map { it.key })
        assertTrue(rows(lists, listOf(LiveKey.Favorites)).isEmpty())
        assertTrue(rows(lists, emptyList()).isEmpty())
    }

    @Test
    fun `hidden channels, headings and closed categories are left out, and the row is filled past them`() {
        val history = List(30) { channel(it + 1L) } + channel(90, category = 9) + List(10) { channel(it + 101L) }
        val cust = SectionCustomizations(hiddenItems = (1L..20L).associate { "1:r$it" to "x" }, sealedCategoryIds = setOf(9))
        val shown = rows(Lists(mapOf(LiveKey.History to history)), built, asks(cust, headings = setOf(21))).single().channels.map { it.id }
        assertEquals((22L..30L) + (101L..110L), shown)
    }

    @Test
    fun `a channel moved out of its category is not in that row`() {
        val cust = SectionCustomizations(movedFromOrigin = mapOf("1:r1" to "1:news"))
        val lists = Lists(mapOf(news to listOf(channel(1), channel(2), channel(3))), watched = listOf(row(2), row(3)))
        assertEquals(listOf(2L, 3L), rows(lists, listOf(news), asks(cust, folders = mapOf(1L to "1:news"))).single().channels.map { it.id })
    }

    @Test
    fun `a name the user gave stands on the card, and equal names are told apart`() {
        val cust = SectionCustomizations(itemNames = mapOf("1:r1" to "Mine"))
        val lists = Lists(mapOf(LiveKey.Favorites to listOf(channel(1), channel(2, name = "North HD"), channel(3, name = "North FHD"))))
        val row = rows(lists, built, asks(cust)).single()
        assertEquals("Mine", row.channels.first().name)
        assertEquals(setOf(2L, 3L), row.equal.keys)
    }

    @Test
    fun `only categories with two channels watched, the most watched first, then the last one watched`() {
        val watched = listOf(row(1, 1), row(2, 2), row(3, 1), row(4, 2), row(5, 3), row(6, 4), row(7, 4), row(8, 4))
        val there = (1L..4L).map(LiveKey::Folder)
        assertEquals(listOf(LiveKey.Folder(4), LiveKey.Folder(1), LiveKey.Folder(2)), top(asks(), there, watched))
    }

    @Test
    fun `never more than four, and none that is not among the lists`() {
        val watched = (1L..6L).flatMap { listOf(row(it * 10, it), row(it * 10 + 1, it)) }
        assertEquals((2L..5L).map(LiveKey::Folder), top(asks(), (2L..6L).map(LiveKey::Folder), watched))
    }

    @Test
    fun `the user's own category counts what was watched of it, hidden and closed channels do not count`() {
        val members = listOf(CustomMember("custom:a", 1), CustomMember("custom:a", 2))
        assertEquals(listOf(news, mine), top(asks(), listOf(news, sport, mine), listOf(row(1), row(2)), members))
        val hidden = SectionCustomizations(hiddenItems = mapOf("1:r1" to "x"))
        assertTrue(top(asks(hidden), listOf(news, mine), listOf(row(1), row(2)), members).isEmpty())
        val closed = SectionCustomizations(sealedCategoryIds = setOf(1))
        assertTrue(top(asks(closed), listOf(news, mine), listOf(row(1), row(2)), members).isEmpty())
        assertTrue(top(asks(headings = setOf(1)), listOf(news), listOf(row(1), row(2))).isEmpty())
    }

    @Test
    fun `nothing of a locked category shows, also while the PIN has it open`() {
        val cust = SectionCustomizations(lockedCategories = setOf("1:kids", "custom:a"))
        val asks = asks(cust, folders = mapOf(1L to "1:news", 7L to "1:kids")).allClosed()
        val lists = Lists(mapOf(LiveKey.Favorites to listOf(channel(1), channel(2, category = 7)), LiveKey.History to listOf(channel(3, category = 7))))
        val row = rows(lists, built, asks).single()
        assertEquals(LiveKey.Favorites to listOf(1L), row.key to row.channels.map { it.id })
        val members = listOf(CustomMember("custom:a", 1), CustomMember("custom:a", 2))
        assertTrue(top(asks, listOf(LiveKey.Folder(7), mine), listOf(row(1), row(2), row(4, 7), row(5, 7)), members).isEmpty())
    }

    @Test
    fun `a row is read again when its list changes`() = runBlocking {
        val lists = Lists(mapOf(LiveKey.History to listOf(channel(1))))
        var reads = 0
        val home = LiveHomeRows(lists.dao) { ask ->
            reads++
            if (reads == 1) lists.open(ask).also { it.invalidate() } else Lists(mapOf(LiveKey.History to listOf(channel(2)))).open(ask)
        }
        assertEquals(listOf(1L, 2L), withTimeout(10_000) { home.of(asks(), listOf(LiveKey.History), 0).take(2).toList() }.map { it.single().channels.single().id })
    }
}
