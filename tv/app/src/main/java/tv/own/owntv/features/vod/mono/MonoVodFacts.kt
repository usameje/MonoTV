package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.details.DetailsFacts
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver

/** TMDB lookups the browse screens may run at once. */
private const val FACTS_CONCURRENCY = 2

/**
 * TMDB details the browse screens ask for on demand: a card without a picture, or the title under
 * focus. Each title is asked for once, [FACTS_CONCURRENCY] at a time, never the whole catalogue.
 * Call from the main thread.
 */
internal class MonoVodFacts<T : Any>(
    private val scope: CoroutineScope,
    private val idOf: (T) -> Long,
    /** The title's details from this device only, or null when they would have to be asked for. */
    private val stored: suspend (T) -> MetadataCacheEntity?,
    private val fetch: suspend (T) -> MetadataCacheEntity?,
    private val lookup: FocusedLookup = FocusedLookup(),
    private val onFound: (Long, MetadataCacheEntity) -> Unit,
) {
    private val gate = Semaphore(FACTS_CONCURRENCY)
    /** The focused title never waits behind the cards' posters. */
    private val focusGate = Semaphore(1)
    private val asked = HashSet<Long>()
    /** Titles whose details are complete: nothing more to ask. */
    private val complete = HashSet<Long>()
    private var focusJob: Job? = null
    /** Incremented on [clear] so stale in-flight lookups never write into a new scope. */
    private var generation = 0L
    private val _facts = MutableStateFlow<Map<Long, MetadataCacheEntity>>(emptyMap())
    val facts: StateFlow<Map<Long, MetadataCacheEntity>> = _facts.asStateFlow()
    /** Titles whose first details read finished: found, known missing, or failed. */
    private val _settled = MutableStateFlow<Set<Long>>(emptySet())
    val settled: StateFlow<Set<Long>> = _settled.asStateFlow()

    fun request(item: T) {
        val gen = generation
        if (asked.add(idOf(item))) scope.launch { load(item, gate, gen) }
    }

    /** The focused title: what is stored of it shortly after focus, [request] once focus has rested on it. */
    fun requestFocused(item: T) {
        focusJob?.cancel()
        val gen = generation
        focusJob = scope.launch {
            val id = idOf(item)
            if (id in complete) {
                markSettled(id)
                return@launch
            }
            lookup.beforeStored()
            val row = readStored(item)
            if (gen != generation) return@launch
            if (row != null) {
                keep(id, row)
                if (!MetadataRepository.needsDetailsFetch(row, withTrailers = false)) {
                    complete.add(id)
                    markSettled(id)
                    return@launch
                }
            }
            lookup.beforeNetwork()
            if (gen != generation) return@launch
            asked.add(id)
            // Its own job: moving on must not cancel a lookup that has started.
            if (id !in complete) scope.launch { load(item, focusGate, gen) }
        }
    }

    private suspend fun readStored(item: T): MetadataCacheEntity? = try {
        stored(item)
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null // the later lookup answers
    }

    private suspend fun load(item: T, permits: Semaphore, gen: Long) {
        val id = idOf(item)
        val row = try {
            permits.withPermit { fetch(item) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            if (gen == generation) asked.remove(id) // offline: ask again the next time the title is shown
            null
        }
        if (gen != generation) return
        if (row == null) {
            markSettled(id)
            return
        }
        keep(id, row)
        complete.add(id)
        markSettled(id)
    }

    private fun markSettled(id: Long) {
        _settled.update { it + id }
    }

    private fun keep(id: Long, row: MetadataCacheEntity) {
        if (_facts.value.size > MAX_FACTS) {
            _facts.value = emptyMap()
            asked.clear() // dropped titles must be able to come back
            complete.clear()
            _settled.value = emptySet()
            asked.add(id)
        }
        _facts.update { it + (id to row) }
        onFound(id, row)
    }

    fun clear() {
        generation += 1
        focusJob?.cancel()
        asked.clear()
        complete.clear()
        _facts.value = emptyMap()
        _settled.value = emptySet()
    }

    private companion object {
        const val MAX_FACTS = 400
    }
}

/** A title's facts line, and which of its items is the genres (the one a too-long line shortens; null without any). */
internal data class TitleFacts(val line: List<String>, val genresIndex: Int?)

/**
 * The one order of a title's facts, on every page: year, length (or seasons), what is left of it, genres; only
 * what is known. The age rating is shown apart, after them. The genres are one item, joined by [separator], the
 * app language's list separator (`details_list_separator`: ", ", in Arabic "، "): the line's dot only stands
 * between two different facts.
 */
internal fun titleFacts(
    year: String?,
    length: String?,
    genres: List<String>,
    separator: String,
    timeLeft: String? = null,
): TitleFacts {
    val before = listOfNotNull(year, length, timeLeft).filter { it.isNotBlank() }
    val shown = genres.filter { it.isNotBlank() }.take(2)
    return if (shown.isEmpty()) TitleFacts(before, null)
    else TitleFacts(before + shown.joinToString(separator), before.size)
}

/** A hero's badge line from merged facts: CAM / quality, HDR, audio, CC; the age rating has its own place. */
internal fun DetailsFacts.heroBadges(): List<TechBadge> = if (ageRating != null) badges.drop(1) else badges

/** A catalogue title's hero badges, merged by the one resolver the Details page uses ([DetailsFactsResolver]). */
internal fun monoHeroBadges(
    rawName: String,
    certification: String?,
    qualityRank: Int,
    advertisedCapabilities: String?,
    subtitleLang: String?,
): List<TechBadge> = DetailsFactsResolver.resolve(
    DetailsFactsInput(
        rawName = rawName,
        tmdbWins = false,
        certification = certification,
        qualityRank = qualityRank,
        advertisedCapabilities = advertisedCapabilities,
        subtitleLang = subtitleLang,
    ),
).heroBadges()

/** A card's picture and the one to use if that fails: TMDB's, then the provider's. */
internal fun monoCardImages(provider: String?, tmdb: String?): Pair<String?, String?> {
    val own = provider?.takeIf { it.isNotBlank() }
    val other = tmdb?.takeIf { it.isNotBlank() }
    return if (other != null) other to own else own to null
}

/** What makes two catalogue entries the same title: the TMDB id, else the cleaned name and year. */
internal fun monoTitleKey(tmdbId: Int?, cleanTitle: String, year: Int?, name: String): String =
    tmdbId?.takeIf { it > 0 }?.toString() ?: "${cleanTitle.ifBlank { name }.lowercase()}|$year"

/** The first of each title, in order. */
internal fun <T> List<T>.oncePerTitle(key: (T) -> String): List<T> = distinctBy(key)
