package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import tv.own.owntv.R
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * How many seasons the playlist really has of each show, for every header, from the stored episodes (Specials
 * not counted): the number the series page shows. A screen asks for all its shows at once ([request]); shows
 * asked for while a query runs share the next one, so there is never one query per card. When the episodes
 * table changes (a show was opened for the first time, a sync) the known shows are counted again.
 *
 * A show whose episodes are not stored yet has no count, and its header shows none: TMDB's `number_of_seasons`
 * counts announced seasons too, and the cache does not say which of them have aired.
 */
@OptIn(FlowPreview::class)
internal class StoredSeasonCounts(
    private val scope: CoroutineScope,
    /** Seasons above 0 by series id; a show without stored episodes is left out. */
    private val read: suspend (List<Long>) -> Map<Long, Int>,
    episodesChanged: Flow<Unit>,
) {
    private val wanted = MutableStateFlow<Set<Long>>(emptySet())
    private val _counts = MutableStateFlow<Map<Long, Int>>(emptyMap())
    private val reading = Mutex()

    /** Seasons by series id; 0 while a show has no stored episodes. */
    val counts: StateFlow<Map<Long, Int>> = _counts.asStateFlow()

    init {
        scope.launch { wanted.collect { ids -> load(ids - _counts.value.keys) } }
        scope.launch { episodesChanged.debounce(CHANGES_SETTLE_MS).collect { load(wanted.value) } }
    }

    fun request(seriesIds: Collection<Long>) {
        if (seriesIds.isEmpty()) return
        // Past the limit only the shows on screen stay known.
        wanted.update { known -> if (known.size > MAX_KNOWN) seriesIds.toSet() else known + seriesIds }
    }

    private suspend fun load(ids: Set<Long>) = reading.withLock {
        if (ids.isEmpty()) return@withLock
        try {
            val found = HashMap<Long, Int>()
            ids.chunked(QUERY_IDS).forEach { found += read(it) }
            _counts.update { known -> known.filterKeys { it in wanted.value } + ids.associateWith { found[it] ?: 0 } }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The headers go without a count; the next request or change reads again.
        }
    }

    private companion object {
        /** SQLite takes at most 999 values in one query. */
        const val QUERY_IDS = 900
        const val MAX_KNOWN = 5_000
        const val CHANGES_SETTLE_MS = 300L
    }
}

/** "2 seasons" for a show with stored episodes, null (nothing shown) for any other. */
@Composable
internal fun seasonCountLabel(stored: Int?): String? =
    stored?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.home_trending_seasons, it, it).westernDigits() }
