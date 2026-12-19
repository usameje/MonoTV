package tv.own.owntv.core.metadata

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.catalog.ColonPrefixStore
import tv.own.owntv.core.catalog.NormRebuildStore
import tv.own.owntv.core.catalog.NormRow
import tv.own.owntv.core.catalog.NormTable
import tv.own.owntv.core.catalog.NormUpdate
import tv.own.owntv.core.catalog.ProviderCatalogMetadataParser
import tv.own.owntv.core.database.entity.MediaImdbRatingProjection

class MetadataRepositoryQueryTest {

    @Test
    fun localImdbRatingsResolveMetadataLocalKeysToTheSameStreamForCardAndBatchConsumers() {
        val ratings = mapLocalImdbRatingRows(
            listOf(
                MediaImdbRatingProjection("movie:1:remote-9", 46),
                MediaImdbRatingProjection("remote-10", 72),
            ),
            mapOf("movie:1:remote-9" to "remote-9"),
        )

        assertEquals(mapOf("remote-9" to 4.6, "remote-10" to 7.2), ratings)
    }

    private class FakePrefixStore(initial: Map<Long, Set<String>> = emptyMap()) : ColonPrefixStore {
        val data = initial.toMutableMap()
        override suspend fun getOrNull(sourceId: Long): Set<String>? = data[sourceId]
        override suspend fun set(sourceId: Long, prefixes: Set<String>) { data[sourceId] = prefixes }
        override suspend fun clear(sourceId: Long) { data.remove(sourceId) }
    }

    private class FakeNormStore(private val detectedBySource: Map<Long, Set<String>>) : NormRebuildStore {
        val scannedSourceIds = mutableListOf<Long>()
        override suspend fun nextBatch(table: NormTable, afterId: Long, version: Int, limit: Int): List<NormRow> = emptyList()
        override suspend fun write(table: NormTable, changed: List<NormUpdate>, unchangedIds: List<Long>, version: Int) = Unit
        override suspend fun hasStale(version: Int): Boolean = false
        override suspend fun detectColonPrefixes(sourceId: Long): Set<String> {
            scannedSourceIds += sourceId
            return detectedBySource[sourceId].orEmpty()
        }
    }

    @Test
    fun userOverrideWinsOverCanonicalTitleAndDetectedPrefixes() = runTest {
        val prefixStore = FakePrefixStore(mapOf(1L to setOf("NF")))
        val normStore = FakeNormStore(emptyMap())

        val q = MetadataRepository.resolveQuery(
            localKey = "movie:1:abc",
            sourceId = 1L,
            rawName = "NF: Wrong Name (2020)",
            providerYear = 2020,
            canonicalTitle = "Wrong Name",
            parsedYear = 2020,
            normVersion = ProviderCatalogMetadataParser.NORM_VERSION,
            lookupOverride = { TmdbOverride("Inception", 2010) },
            colonPrefixStore = prefixStore,
            normStore = normStore,
        )

        assertEquals(MetadataRepository.ResolvedQuery("Inception", 2010, isOverride = true), q)
        assertTrue(normStore.scannedSourceIds.isEmpty())
    }

    @Test
    fun currentVersionCanonicalTitleIsReusedWithoutScanning() = runTest {
        val prefixStore = FakePrefixStore()
        val normStore = FakeNormStore(mapOf(7L to setOf("NF")))

        val q = MetadataRepository.resolveQuery(
            localKey = "movie:7:1",
            sourceId = 7L,
            rawName = "NF: Inception (2010)",
            providerYear = null,
            canonicalTitle = "Inception",
            parsedYear = 2010,
            normVersion = ProviderCatalogMetadataParser.NORM_VERSION,
            lookupOverride = { null },
            colonPrefixStore = prefixStore,
            normStore = normStore,
        )

        assertEquals(MetadataRepository.ResolvedQuery("Inception", 2010, isOverride = false), q)
        assertTrue(normStore.scannedSourceIds.isEmpty())
    }

    @Test
    fun staleRow_whenSourceNotScannedYet_lazilyScansAndStripsPrefixBeforeTmdbSearch() = runTest {
        val prefixStore = FakePrefixStore()
        val normStore = FakeNormStore(mapOf(4L to setOf("NF")))

        val q = MetadataRepository.resolveQuery(
            localKey = "movie:4:9",
            sourceId = 4L,
            rawName = "NF: Inception (2010)",
            providerYear = null,
            canonicalTitle = "NF: Inception",
            parsedYear = 2010,
            normVersion = ProviderCatalogMetadataParser.NORM_VERSION - 1,
            lookupOverride = { null },
            colonPrefixStore = prefixStore,
            normStore = normStore,
        )

        assertEquals(MetadataRepository.ResolvedQuery("Inception", 2010, isOverride = false), q)
        assertEquals(listOf(4L), normStore.scannedSourceIds)
        assertEquals(setOf("NF"), prefixStore.getOrNull(4L))
    }

    @Test
    fun staleRow_whenSourceScannedEmpty_skipsRescanAndPreservesRealColonTitle() = runTest {
        val prefixStore = FakePrefixStore(mapOf(5L to emptySet()))
        val normStore = FakeNormStore(mapOf(5L to setOf("IT")))

        val q = MetadataRepository.resolveQuery(
            localKey = "movie:5:2",
            sourceId = 5L,
            rawName = "IT: Chapter Two (2019)",
            providerYear = null,
            canonicalTitle = "IT: Chapter Two",
            parsedYear = 2019,
            normVersion = ProviderCatalogMetadataParser.NORM_VERSION - 1,
            lookupOverride = { null },
            colonPrefixStore = prefixStore,
            normStore = normStore,
        )

        assertEquals(MetadataRepository.ResolvedQuery("IT: Chapter Two", 2019, isOverride = false), q)
        assertTrue(normStore.scannedSourceIds.isEmpty())
    }

    @Test
    fun staleRow_whenSourceAlreadyScannedWithPrefixes_usesCachedPrefixesWithoutRescan() = runTest {
        val prefixStore = FakePrefixStore(mapOf(6L to setOf("AMZ")))
        val normStore = FakeNormStore(mapOf(6L to setOf("AMZ")))

        val q = MetadataRepository.resolveQuery(
            localKey = "tv:6:12",
            sourceId = 6L,
            rawName = "AMZ: Fallout (2024)",
            providerYear = 2024,
            canonicalTitle = "AMZ: Fallout",
            parsedYear = 2024,
            normVersion = ProviderCatalogMetadataParser.NORM_VERSION - 1,
            lookupOverride = { null },
            colonPrefixStore = prefixStore,
            normStore = normStore,
        )

        assertFalse(q.isOverride)
        assertEquals("Fallout", q.query)
        assertEquals(2024, q.year)
        assertTrue(normStore.scannedSourceIds.isEmpty())
    }
}
