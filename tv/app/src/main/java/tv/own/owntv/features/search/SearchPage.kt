package tv.own.owntv.features.search

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.library.ChannelCard
import tv.own.owntv.features.library.FilmCard
import tv.own.owntv.features.library.LibraryRow
import tv.own.owntv.features.library.ShowCard
import tv.own.owntv.features.library.TitleCard

internal const val MIN_QUERY_LENGTH = 2

/** The order of the rows and of their pills. */
internal val KIND_ORDER = listOf(SearchKind.MOVIES, SearchKind.SERIES, SearchKind.LIVE, SearchKind.TV_SHOWS)

/** One card of the page. A channel and its programmes can both be found, so [key] tells them apart. */
internal data class SearchCard(val key: String, val card: TitleCard)

internal fun TitleCard.asResult() = SearchCard(key, this)

/** What was found for [query], which is a little behind the text in the field while someone types. */
@Immutable
internal data class FoundResults(val query: String, val results: SearchResults)

internal enum class SearchStage { START, LOADING, RESULTS, EMPTY }

/** What stands beside the keyboard for the [typed] text: older results stay until the new ones are there. */
internal fun searchStage(typed: String, found: FoundResults?): SearchStage = when {
    typed.trim().length < MIN_QUERY_LENGTH -> SearchStage.START
    found == null -> SearchStage.LOADING
    !found.results.isEmpty -> SearchStage.RESULTS
    found.query != typed.trim() -> SearchStage.LOADING
    else -> SearchStage.EMPTY
}

/** The kinds that have results, each with how many. */
internal fun SearchResults.kindCounts(): List<Pair<SearchKind, Int>> =
    KIND_ORDER.map { it to count(it) }.filter { it.second > 0 }

/** The [chosen] kind while it has results; the page shows every kind otherwise. */
internal fun SearchResults.kindOnShow(chosen: SearchKind?): SearchKind? = chosen?.takeIf { count(it) > 0 }

/** The cards of one [kind]. A channel shows what is [onNow], by channel id. */
internal fun SearchResults.cardsOf(kind: SearchKind, onNow: Map<Long, XtEpgEntry>): List<SearchCard> = when (kind) {
    SearchKind.MOVIES -> movies.map { FilmCard(it).asResult() }
    SearchKind.SERIES -> series.map { ShowCard(it).asResult() }
    SearchKind.LIVE -> channels.map { row ->
        val channel = row.channel
        ChannelCard(channel, onNow[channel.id]?.asProgramme(channel.sourceId, channel.epgChannelId.orEmpty())).asResult()
    }
    SearchKind.TV_SHOWS -> programmes.map {
        SearchCard("programme:${it.programme.id}-${it.channel.id}", ChannelCard(it.channel, it.programme))
    }
}

internal fun TrendingHomeItem.asResult(): SearchCard = when (this) {
    is TrendingHomeItem.Movie -> FilmCard(movie)
    is TrendingHomeItem.Series -> ShowCard(series)
}.asResult()

private fun XtEpgEntry.asProgramme(sourceId: Long, epgChannelId: String) =
    EpgProgrammeEntity(programmeId, sourceId, epgChannelId, startMs, stopMs, title, description)

/** Whether OK on this card plays its channel: always, but for a programme that has not begun by [now]. */
internal fun ChannelCard.isOn(now: Long): Boolean = programme == null || programme.startMs <= now

/** A place focus goes to once the page shows [query] and [kind]: the card [key], or the first one for "". */
internal data class SearchTarget(val query: String, val kind: SearchKind?, val key: String = "")

/** What the page shows now; [rows] is the one row of [kind] when a kind was chosen. */
@Immutable
internal class SearchPage(
    val stage: SearchStage,
    /** The text the results belong to; empty before a search. */
    val query: String,
    val kind: SearchKind? = null,
    val counts: List<Pair<SearchKind, Int>> = emptyList(),
    val rows: List<LibraryRow<SearchCard>> = emptyList(),
    /** The searches made before, on show until something is typed; null until they were read. */
    val recent: List<String>? = emptyList(),
) {
    val hasPills: Boolean get() = counts.isNotEmpty() || !recent.isNullOrEmpty()
}
