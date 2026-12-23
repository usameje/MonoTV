package tv.own.owntv.features.live.mono

import java.lang.reflect.Proxy
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveAsks
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.live.LiveRailItem

/** The search of the Live page: which categories it finds, and what it holds for the cards and the player. */
class LiveSearchTest {
    private val scope = CoroutineScope(Dispatchers.Default + Job())

    @After
    fun tearDown() = scope.cancel()

    private fun folder(id: Long, name: String, detail: String? = null, locked: Boolean = false) =
        LiveRailItem(LiveKey.Folder(id), locked = locked, sealed = locked, label = CategoryLabel(name, detail))

    private fun channel(id: Long, name: String, category: Long = 1) =
        ChannelEntity(id = id, sourceId = 1, categoryId = category, remoteId = "r$id", name = name, streamUrl = "")

    /** Channels in memory; the search reads by these three only. */
    private fun dao(channels: List<ChannelEntity>): LiveRowDao {
        fun row(c: ChannelEntity) = LiveRow(c.id, c.sourceId, c.categoryId, c.remoteId, c.name, c.providerName, null)
        return Proxy.newProxyInstance(LiveRowDao::class.java.classLoader, arrayOf(LiveRowDao::class.java)) { _, method, args ->
            when (method.name) {
                "inAll" -> flowOf(channels.filter { (args[2] as String) in it.name.lowercase() }.map(::row))
                "byKey" -> channels.filter { it.remoteId in (args[1] as List<*>) }.map(::row)
                "channels" -> channels.filter { it.id in (args[0] as List<*>) }.reversed()
                else -> error("not read by a search: ${method.name}")
            }
        } as LiveRowDao
    }

    private fun asks(cust: SectionCustomizations = SectionCustomizations(), folders: Map<Long, String> = emptyMap(), profile: Long = 1) =
        LiveAsks(profile, listOf(1), SortMode.PLAYLIST, cust, emptySet(), emptySet(), folders, emptySet())

    private suspend fun LiveSearch.answered(): LiveAnswer = withTimeout(5_000) {
        while (results?.answer == null) delay(5)
        results!!.answer!!
    }

    @Test
    fun `a category is found by its shown name and by its label, in the list's order`() {
        val rail = listOf(
            LiveRailItem(LiveKey.All, title = "Sport"), folder(1, "Sport", "AR"), folder(2, "News", "AR"), folder(3, "World Sport", "DE"),
            LiveRailItem(LiveKey.Custom("a"), label = CategoryLabel("My sport")),
        )
        fun found(query: String) = matchingCategories(rail, query).map { it.key }
        assertEquals(listOf(LiveKey.Folder(1), LiveKey.Folder(3), LiveKey.Custom("a")), found(" SPORT "))
        assertEquals("words of name and label together", listOf(LiveKey.Folder(1)), found("ar sport"))
        assertEquals(listOf(LiveKey.Folder(1), LiveKey.Folder(2)), found("ar"))
        assertEquals("a label is a word of its own, not a piece of one", emptyList<LiveKey>(), found("a news"))
        assertEquals(emptyList<LiveKey>(), found("  "))
    }

    @Test
    fun `a locked category is found, its channels never, also while the PIN has it open`() = runBlocking {
        val cust = SectionCustomizations(lockedCategories = setOf("1:locked"))
        val search = LiveSearch(dao(listOf(channel(1, "North 1"), channel(2, "North 2", category = 2))), scope) { 0 }
        search.start("north")
        val open = folder(2, "North", locked = true).copy(sealed = false)
        val job = scope.launch { search.results!!.follow(flowOf(asks(cust, mapOf(2L to "1:locked"))), flowOf(listOf(open))) }
        val answer = search.answered()
        assertEquals(listOf(open), answer.categories)
        assertEquals(listOf(1L), answer.channels.ids)
        assertTrue("nor by zapping", search.around(2).isEmpty())
        job.cancel()
    }

    @Test
    fun `the player goes through the results in their order, with the user's names`() = runBlocking {
        val cust = SectionCustomizations(itemNames = mapOf("1:r3" to "My North"))
        val search = LiveSearch(dao(listOf(channel(1, "North 1"), channel(2, "North 2"), channel(3, "Else"))), scope) { 0 }
        assertTrue("nothing searched yet", search.around(1).isEmpty())
        search.start("north")
        val job = scope.launch { search.results!!.follow(flowOf(asks(cust)), flowOf(emptyList())) }
        search.answered()
        assertEquals(listOf("My North", "North 1", "North 2"), search.around(1).map { it.name })
        search.end()
        assertTrue(search.around(1).isEmpty())
        assertEquals("", search.query)
        job.cancel()
    }

    @Test
    fun `a category locked in the meantime takes the old results away`() = runBlocking {
        val search = LiveSearch(dao(listOf(channel(1, "North 1"))), scope) { 0 }
        search.start("north")
        val rail = listOf(folder(1, "One"), folder(2, "Two", locked = true))
        val job = scope.launch { search.results!!.follow(flowOf(asks()), flowOf(rail)) }
        search.answered()
        val before = search.results
        search.check(rail)
        assertSame("nothing new", before, search.results)
        search.check(listOf(folder(1, "One", locked = true), folder(2, "Two", locked = true)))
        assertNotSame(before, search.results)
        assertNull("read again before anything shows", search.results!!.answer)
        assertEquals("north", search.query)
        job.cancel()
    }

    @Test
    fun `results wait for the profile`() = runBlocking {
        val search = LiveSearch(dao(listOf(channel(1, "North 1"))), scope) { 0 }
        search.start("north")
        val asks = MutableStateFlow(asks(profile = -1))
        val job = scope.launch { search.results!!.follow(asks, flowOf(emptyList())) }
        delay(100)
        assertNull(search.results!!.answer)
        asks.value = asks()
        assertEquals(listOf(1L), search.answered().channels.ids)
        assertFalse(search.results!!.outdated(emptyList()))
        job.cancel()
    }

    @Test
    fun `without a category there is no chip to go to`() {
        val chips = LiveChipFocus(scope)
        assertFalse(chips.enter())
        assertFalse(chips.enterAbove(column = 1, columns = 4))
        assertFalse(chips.step(towardsEnd = true))
        chips.count = 1
        assertFalse("before the first", chips.step(towardsEnd = false))
        assertFalse("after the last", chips.step(towardsEnd = true))
    }
}
