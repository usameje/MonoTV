package tv.own.owntv.core.epg

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgNormRow

class EpgFoldingTest {
    @Test
    fun foldedSpellingsGiveOneName() {
        val groups = listOf(
            listOf("أفاتار", "افاتار", "أَفَاتَار", "افـاتار"),
            listOf("المدرسة", "المدرسه"),
            listOf("ISPARTA TV", "Isparta TV", "ısparta tv", "İsparta TV"),
            listOf("Das Erste Köln", "DAS ERSTE KOLN"),
            listOf("Télé Québec", "Tele Quebec"),
        )
        for (g in groups) assertEquals("one name for $g", 1, g.map(EpgMatcher::normalizeForEpg).distinct().size)
    }

    @Test
    fun channelRulesStayTheSame() {
        assertEquals("bbc 1", EpgMatcher.normalizeForEpg("BBC One HD"))
        assertEquals("france 24", EpgMatcher.normalizeForEpg("FR| France 24 FHD"))
        assertEquals(EpgMatcher.normalizeForEpg("قناة ٢"), EpgMatcher.normalizeForEpg("قناه 2"))
    }

    @Test
    fun rebuildWritesOnlyChangedRowsAndStoresTheVersion() = runBlocking {
        val rows = listOf(
            EpgNormRow(1, "a", "Télé Québec", "télé québec", "a"),
            EpgNormRow(2, "b", "BBC One", EpgMatcher.normalizeForEpg("BBC One"), "b"),
            EpgNormRow(3, "c", null, null, "c"),
        )
        val written = ArrayList<Long>()
        var stored = 1
        val rebuilder = EpgNormRebuilder(
            readVersion = { stored }, writeVersion = { stored = it },
            nextBatch = { after, limit -> rows.filter { it.id > after }.take(limit) },
            update = { id, _, _ -> written += id },
            version = 2, batchSize = 2, pauseMs = 0,
        )
        assertEquals(1, rebuilder.run { false })
        assertEquals(listOf(1L), written)
        assertEquals(2, stored)
        assertEquals(0, rebuilder.run { false })
    }

    @Test
    fun pausedRebuildKeepsTheOldVersion() = runBlocking {
        var stored = 1
        val rebuilder = EpgNormRebuilder(
            readVersion = { stored }, writeVersion = { stored = it },
            nextBatch = { _, _ -> emptyList() }, update = { _, _, _ -> },
            version = 2, batchSize = 2, pauseMs = 0,
        )
        assertNull(rebuilder.run { true })
        assertEquals(1, stored)
    }
}
