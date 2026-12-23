package tv.own.owntv.core.live

import androidx.paging.PagingSource
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CustomMember
import tv.own.owntv.core.database.dao.GuideTitle
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/** The search of the Live page, over channels held in memory. */
class LiveSearchRowsTest {
    private fun channel(id: Long, name: String, category: Long = 1, remoteId: String? = "r$id", source: Long = 1) =
        ChannelEntity(id = id, sourceId = source, categoryId = category, remoteId = remoteId, name = name, streamUrl = "")

    private class Dao(val all: List<ChannelEntity>) : LiveRowDao {
        private val none: Flow<List<LiveRow>> = emptyFlow()
        private fun row(c: ChannelEntity) = LiveRow(c.id, c.sourceId, c.categoryId, c.remoteId, c.name, c.providerName, null)
        override fun inAll(sourceIds: List<Long>, catchupOnly: Boolean, key: String, alpha: Boolean) =
            flowOf(all.filter { it.sourceId in sourceIds && key in it.name.lowercase() }.sortedBy { it.name }.map(::row))
        override suspend fun byKey(sourceId: Long, parts: List<String>) = all.filter { it.sourceId == sourceId && (it.remoteId ?: it.name) in parts }.map(::row)
        override suspend fun channels(ids: List<Long>) = all.filter { it.id in ids }
        override fun watchedSince(profileId: Long, sourceIds: List<Long>, since: Long) = none
        override fun watchedInCustom(profileId: Long, since: Long): Flow<List<CustomMember>> = emptyFlow()
        override fun inFolder(categoryId: Long, key: String, alpha: Boolean) = none
        override fun inFolderManual(categoryId: Long, profileId: Long, contextKey: String, alpha: Boolean) = none
        override fun inFavorites(profileId: Long, contextKey: String, sourceIds: List<Long>, key: String) = none
        override fun inHistory(profileId: Long, sourceIds: List<Long>, key: String) = none
        override fun inCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, alpha: Boolean) = none
        override fun foundInCustom(key: String, profileId: Long, contextKey: String, sourceIds: List<Long>) = none
        override suspend fun anyGuide(hidden: Collection<Long>) = false
        override suspend fun oneTitleEach(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle> = emptyList()
        override suspend fun allTitles(keys: List<String>, from: Long, to: Long, shortest: Long, longest: Long, hidden: Collection<Long>): List<GuideTitle> = emptyList()
    }

    private fun asks(
        cust: SectionCustomizations = SectionCustomizations(), hidden: Set<Long> = emptySet(), headings: Set<Long> = emptySet(),
        folders: Map<Long, String> = emptyMap(), sources: List<Long> = listOf(1),
    ) = LiveAsks(1, sources, SortMode.PLAYLIST, cust, hidden, headings, folders, emptySet())

    private fun find(query: String, asks: LiveAsks, vararg channels: ChannelEntity) =
        runBlocking { LiveSearchRows(Dao(channels.toList())).of(asks, query).first() }

    @Test
    fun `all channels are searched, whatever category they are in`() {
        val found = find(" North ", asks(), channel(1, "North 2", category = 1), channel(2, "South"), channel(3, "North 1", category = 2))
        assertEquals(listOf(3L, 1L), found.ids)
    }

    @Test
    fun `a channel is found by the name the user gave it, first and only once`() {
        val cust = SectionCustomizations(itemNames = mapOf("1:r2" to "My North", "1:Plain" to "North of me", "1:r4" to "Else", "2:r1" to "North"))
        val found = find(
            "north", asks(cust),
            channel(1, "North 1"), channel(2, "North 2"), channel(3, "Plain", remoteId = null), channel(4, "South"), channel(5, "Other", source = 2, remoteId = "r1"),
        )
        // By the user's names, then the provider's; not from a playlist the profile does not have.
        assertEquals(listOf(2L, 3L, 1L), found.ids)
    }

    @Test
    fun `hidden and closed channels are never found, not even by the user's own name`() {
        val cust = SectionCustomizations(
            hiddenItems = mapOf("1:r1" to "x"), itemNames = mapOf("1:r1" to "North a", "1:r2" to "North b", "1:r3" to "North c"), lockedCategories = setOf("1:locked"),
        )
        val asks = asks(cust, hidden = setOf(3), headings = setOf(5), folders = mapOf(2L to "1:locked"))
        val all = arrayOf(channel(1, "North 1"), channel(2, "North 2", 2), channel(3, "North 3", 3), channel(4, "North 4"), channel(5, "North --"))
        assertEquals("also while the PIN has it open", listOf(4L), find("north", asks.allClosed(), *all).ids)
    }

    @Test
    fun `equal names among the results are told apart`() {
        assertEquals(setOf(1L, 2L), find("north", asks(), channel(1, "North HD"), channel(2, "North FHD"), channel(3, "North 2 HD")).equal.keys)
    }

    @Test
    fun `the pages keep the order and know what is around them`() = runBlocking {
        val ids = listOf(5L, 3L, 1L, 4L, 2L)
        val pages = LiveFoundPages(Dao(ids.sorted().map { channel(it, "C$it") }), ids, SectionCustomizations(itemNames = mapOf("1:r3" to "Mine")))
        suspend fun load(params: PagingSource.LoadParams<Int>) = pages.load(params) as PagingSource.LoadResult.Page
        val first = load(PagingSource.LoadParams.Refresh(null, 2, true))
        assertEquals(listOf("C5", "Mine"), first.data.map { it.name })
        assertEquals(listOf(null, 2, 0, 3), listOf(first.prevKey, first.nextKey, first.itemsBefore, first.itemsAfter))
        val last = load(PagingSource.LoadParams.Append(4, 2, true))
        assertEquals(listOf(2L), last.data.map { it.id })
        assertNull(last.nextKey)
        val before = load(PagingSource.LoadParams.Prepend(3, 2, true))
        assertEquals(listOf(3L, 1L), before.data.map { it.id })
        assertEquals(listOf(1, 3), listOf(before.prevKey, before.nextKey))
    }
}
