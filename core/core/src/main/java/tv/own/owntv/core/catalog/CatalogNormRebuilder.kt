package tv.own.owntv.core.catalog

import kotlinx.coroutines.delay

/** The stored derived fields of one movie or series, with the raw name and year they come from. */
data class NormRow(
    val id: Long,
    val name: String,
    val year: Int?,
    val canonicalTitle: String,
    val titleSignature: String,
    val parsedYear: Int?,
    val providerLanguage: String?,
    val qualityRank: Int,
    val advertisedCapabilities: String?,
    val matchKey: String? = null,
    val audioKind: String? = null,
    val subtitleLang: String? = null,
    val sourceId: Long = 0L,
)

/** New derived fields for one row. */
data class NormUpdate(
    val id: Long,
    val canonicalTitle: String,
    val titleSignature: String,
    val parsedYear: Int?,
    val providerLanguage: String?,
    val qualityRank: Int,
    val advertisedCapabilities: String?,
    val matchKey: String? = null,
    val audioKind: String? = null,
    val subtitleLang: String? = null,
)

enum class NormTable { MOVIES, SERIES }

/** What the rebuild reads and writes. The database implements it; tests use a fake. */
interface NormRebuildStore {
    /** Up to [limit] rows of [table] with `normVersion < version` and `id > afterId`, in id order. */
    suspend fun nextBatch(table: NormTable, afterId: Long, version: Int, limit: Int): List<NormRow>

    /**
     * One transaction: write [changed] (all derived fields, and [version]) and stamp [version] on
     * [unchangedIds] without touching their other columns.
     */
    suspend fun write(table: NormTable, changed: List<NormUpdate>, unchangedIds: List<Long>, version: Int)

    /** True while any movie or series row has `normVersion < version`. */
    suspend fun hasStale(version: Int): Boolean

    /** Streams a playlist's raw VOD/series titles to detect recurring colon prefixes. */
    suspend fun detectColonPrefixes(sourceId: Long): Set<String> = emptySet()

    /** Marks rows of [sourceId] containing `:` as stale (`normVersion = 0`), returning updated row count. */
    suspend fun markColonRowsStale(sourceId: Long): Int = 0
}

sealed interface NormRebuildOutcome {
    /** Every row carries the current version. */
    data class Complete(val rowsChanged: Int, val rowsStamped: Int) : NormRebuildOutcome

    /** Stopped early (a sync started); the next run resumes with whatever is still below the version. */
    data class Paused(val rowsChanged: Int, val rowsStamped: Int) : NormRebuildOutcome
}

/**
 * Brings the derived title fields of rows made under older rules up to [ProviderCatalogMetadataParser.NORM_VERSION].
 *
 * Why it exists: `withProviderCatalogMetadata` runs on every DAO write, so a rule change alone would give
 * rewritten rows the new fields and untouched rows the old ones. This recomputes the untouched rows from
 * their raw `name` and `year`, with no network.
 *
 * - **Resumable by construction.** The work list is "rows below the current version", so a killed process
 *   or a pause continues where it stopped; nothing else is stored.
 * - **Writes only what changed.** A row whose recomputed fields equal the stored ones gets only its
 *   version stamped (no other column, so a re-run finds nothing to do).
 * - **Throttled.** [batchSize] rows, then [pauseMs] of rest, so the database and the CPU stay free for
 *   browsing; [shouldPause] is asked before every batch (a running sync).
 */
class CatalogNormRebuilder(
    private val store: NormRebuildStore,
    private val version: Int = ProviderCatalogMetadataParser.NORM_VERSION,
    private val batchSize: Int = BATCH_SIZE,
    private val pauseMs: Long = PAUSE_MS,
    private val parse: (String, Int?, Set<String>) -> ProviderCatalogMetadata = ProviderCatalogMetadataParser::parse,
    private val prefixStore: ColonPrefixStore? = null,
) {
    suspend fun run(shouldPause: () -> Boolean): NormRebuildOutcome {
        var changed = 0
        var stamped = 0
        val sourcePrefixes = HashMap<Long, Set<String>>()
        for (table in NormTable.entries) {
            var afterId = 0L
            while (true) {
                if (shouldPause()) return NormRebuildOutcome.Paused(changed, stamped)
                val rows = store.nextBatch(table, afterId, version, batchSize)
                if (rows.isEmpty()) break
                val updates = ArrayList<NormUpdate>()
                val unchanged = ArrayList<Long>()
                for (row in rows) {
                    val prefixes = prefixesFor(row.sourceId, sourcePrefixes)
                    val derived = parse(row.name, row.year, prefixes)
                    if (derived.sameAs(row)) unchanged.add(row.id) else updates.add(derived.toUpdate(row.id))
                }
                store.write(table, updates, unchanged, version)
                changed += updates.size
                stamped += unchanged.size
                afterId = rows.last().id
                delay(pauseMs)
            }
        }
        return NormRebuildOutcome.Complete(changed, stamped)
    }

    private suspend fun prefixesFor(sourceId: Long, cache: MutableMap<Long, Set<String>>): Set<String> {
        cache[sourceId]?.let { return it }
        val detected = store.detectColonPrefixes(sourceId)
        prefixStore?.set(sourceId, detected)
        cache[sourceId] = detected
        return detected
    }

    private fun ProviderCatalogMetadata.sameAs(row: NormRow) =
        canonicalTitle == row.canonicalTitle &&
            titleSignature == row.titleSignature &&
            parsedYear == row.parsedYear &&
            language == row.providerLanguage &&
            qualityRank == row.qualityRank &&
            capabilities == row.advertisedCapabilities &&
            matchKey == row.matchKey &&
            audioKind == row.audioKind &&
            subtitleLang == row.subtitleLang

    private fun ProviderCatalogMetadata.toUpdate(id: Long) = NormUpdate(
        id = id,
        canonicalTitle = canonicalTitle,
        titleSignature = titleSignature,
        parsedYear = parsedYear,
        providerLanguage = language,
        qualityRank = qualityRank,
        advertisedCapabilities = capabilities,
        matchKey = matchKey,
        audioKind = audioKind,
        subtitleLang = subtitleLang,
    )

    companion object {
        const val BATCH_SIZE = 500
        /** Every batch invalidates the movie/series lists; a rest this long keeps that to about once a second. */
        const val PAUSE_MS = 1_000L
    }
}
