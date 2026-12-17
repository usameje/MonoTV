package tv.own.owntv.core.catalog

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CatalogNormRebuilderTest {

    /** Rows in memory; `write` records what the rebuild asked to change. */
    private class FakeStore(rows: Map<NormTable, List<Pair<NormRow, Int>>>) : NormRebuildStore {
        val rows = rows.mapValues { it.value.toMutableList() }.toMutableMap()
        val updatedIds = mutableListOf<Long>()
        val stampedIds = mutableListOf<Long>()
        val batchSizes = mutableListOf<Int>()
        var onWrite: () -> Unit = {}

        override suspend fun nextBatch(table: NormTable, afterId: Long, version: Int, limit: Int): List<NormRow> =
            rows.getValue(table).filter { it.first.id > afterId && it.second < version }.take(limit).map { it.first }

        override suspend fun write(table: NormTable, changed: List<NormUpdate>, unchangedIds: List<Long>, version: Int) {
            batchSizes += changed.size + unchangedIds.size
            val list = rows.getValue(table)
            changed.forEach { u ->
                val i = list.indexOfFirst { it.first.id == u.id }
                list[i] = list[i].first.copy(
                    canonicalTitle = u.canonicalTitle, titleSignature = u.titleSignature, parsedYear = u.parsedYear,
                    providerLanguage = u.providerLanguage, qualityRank = u.qualityRank,
                    advertisedCapabilities = u.advertisedCapabilities,
                    matchKey = u.matchKey, audioKind = u.audioKind, subtitleLang = u.subtitleLang,
                ) to version
                updatedIds += u.id
            }
            unchangedIds.forEach { id ->
                val i = list.indexOfFirst { it.first.id == id }
                list[i] = list[i].first to version
                stampedIds += id
            }
            onWrite()
        }

        override suspend fun hasStale(version: Int) = rows.values.any { l -> l.any { it.second < version } }
    }

    private fun stored(id: Long, name: String, fresh: Boolean): NormRow {
        val p = ProviderCatalogMetadataParser.parse(name, null)
        return if (fresh) {
            NormRow(id, name, null, p.canonicalTitle, p.titleSignature, p.parsedYear, p.language, p.qualityRank, p.capabilities, p.matchKey, p.audioKind, p.subtitleLang)
        } else {
            NormRow(id, name, null, "", "", null, null, 0, null)
        }
    }

    private fun store(movies: Int, series: Int = 0, staleEvery: Int = 1): FakeStore {
        fun row(id: Long, prefix: String) = stored(id, "$prefix $id (2020) [HD]", fresh = id % staleEvery != 0L) to 0
        return FakeStore(
            mapOf(
                NormTable.MOVIES to (1..movies).map { row(it.toLong(), "Movie") },
                NormTable.SERIES to (1..series).map { row(it.toLong(), "Show") },
            ),
        )
    }

    @Test
    fun rowsAreStampedInBatches_andEveryTableIsVisited() = runTest {
        val store = store(movies = 1_200, series = 30)
        val outcome = CatalogNormRebuilder(store, version = 1, batchSize = 500, pauseMs = 0).run { false }
        assertTrue(outcome is NormRebuildOutcome.Complete)
        assertEquals(listOf(500, 500, 200, 30), store.batchSizes)
        assertFalse(store.hasStale(1))
    }

    @Test
    fun onlyRowsWhoseFieldsDiffer_areWritten_theRestOnlyGetTheVersion() = runTest {
        // Every third row holds fields from "before" (empty); the others already equal what the rules give.
        val store = store(movies = 30, staleEvery = 3)
        val outcome = CatalogNormRebuilder(store, version = 1, batchSize = 500, pauseMs = 0).run { false }
        assertEquals(NormRebuildOutcome.Complete(rowsChanged = 10, rowsStamped = 20), outcome)
        assertEquals((3L..30L step 3).toList(), store.updatedIds)
        assertEquals(20, store.stampedIds.size)
        // A second pass finds nothing below the version, so it writes nothing.
        store.batchSizes.clear()
        assertEquals(NormRebuildOutcome.Complete(0, 0), CatalogNormRebuilder(store, version = 1, pauseMs = 0).run { false })
        assertTrue(store.batchSizes.isEmpty())
    }

    @Test
    fun rawNameAndYearAreInputOnly_theRulesAreTheParsersOwn() = runTest {
        val store = FakeStore(mapOf(NormTable.MOVIES to listOf(stored(1, "AR| الجوكر (2019)", fresh = false) to 0), NormTable.SERIES to emptyList()))
        CatalogNormRebuilder(store, version = 1, pauseMs = 0).run { false }
        val expected = ProviderCatalogMetadataParser.parse("AR| الجوكر (2019)", null)
        val row = store.rows.getValue(NormTable.MOVIES).single().first
        assertEquals(expected.canonicalTitle, row.canonicalTitle)
        assertEquals(expected.titleSignature, row.titleSignature)
        assertEquals(expected.parsedYear, row.parsedYear)
        assertEquals(expected.language, row.providerLanguage)
        assertEquals("AR| الجوكر (2019)", row.name)
    }

    @Test
    fun aPause_stopsBetweenBatches_andTheNextRunResumesWhereItStopped() = runTest {
        val store = store(movies = 1_200)
        var syncRunning = false
        store.onWrite = { syncRunning = true } // a sync starts right after the first batch is written
        val first = CatalogNormRebuilder(store, version = 1, batchSize = 500, pauseMs = 0).run { syncRunning }
        assertEquals(NormRebuildOutcome.Paused(rowsChanged = 500, rowsStamped = 0), first)
        assertTrue(store.hasStale(1))

        syncRunning = false
        store.onWrite = {}
        val second = CatalogNormRebuilder(store, version = 1, batchSize = 500, pauseMs = 0).run { syncRunning }
        assertEquals(NormRebuildOutcome.Complete(rowsChanged = 700, rowsStamped = 0), second)
        assertEquals(1_200, store.updatedIds.toSet().size)
        assertFalse(store.hasStale(1))
    }

    @Test
    fun aVersionBump_makesEveryStampedRowStaleAgain() = runTest {
        val store = store(movies = 10)
        CatalogNormRebuilder(store, version = 1, pauseMs = 0).run { false }
        assertFalse(store.hasStale(1))
        assertTrue(store.hasStale(2))
        val outcome = CatalogNormRebuilder(store, version = 2, pauseMs = 0).run { false }
        // Same rules, so the fields are identical and only the version moves.
        assertEquals(NormRebuildOutcome.Complete(rowsChanged = 0, rowsStamped = 10), outcome)
    }
}
