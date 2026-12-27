package tv.own.owntv.features.details.movie

import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.SimilarMovieItem
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.details.DetailsFacts
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.features.details.shared.DetailsRow
import tv.own.owntv.features.details.shared.DetailsRelatedCard
import tv.own.owntv.features.details.shared.DetailsRelatedRow
import tv.own.owntv.features.details.shared.DetailsRowsLayer
import tv.own.owntv.features.details.shared.DetailsCompactHeader
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.details.shared.DetailsCastRow
import tv.own.owntv.features.details.shared.DetailsTrailersRow
import tv.own.owntv.features.details.shared.detailsFirstRow
import tv.own.owntv.features.details.shared.detailsFocusContent

/** The page's own title in the compact header, as the hub's focus header shows a title. */
@Composable
internal fun MovieDetailsUi.focusContent(): HeroContent =
    detailsFocusContent(title, logoUrl, rating, ratingSource, genres, year, facts.runtimeSecs?.let { vodRuntime(it) }, facts)

/** A focused related title's own backdrop, TMDB's first as on every page; null when it has none. */
internal fun SimilarMovieItem.backdropUrl(mode: MetadataMode, fresh: MetadataCacheEntity?): String? =
    MetadataImages.backdrop((fresh ?: meta)?.backdropPath?.takeIf { mode.enrich }, size = "w1280")
        ?: movie.backdropUrl?.takeIf { it.isNotBlank() }

/** A focused related title's header; [fresh] is its row as the hub's loader completed it, when newer. */
@Composable
internal fun SimilarMovieItem.focusContent(mode: MetadataMode, fresh: MetadataCacheEntity?): HeroContent {
    val item = remember(this, fresh) { copy(meta = tv.own.owntv.core.home.mono.newerMetadataRow(meta, fresh)) }
    return item.focusContentOf(mode)
}

@Composable
private fun SimilarMovieItem.focusContentOf(mode: MetadataMode): HeroContent {
    val qualityRank = tv.own.owntv.features.vod.mono.rememberMovieQualityRank(movie)
    val language = currentMetadataLanguage()
    val facts = remember(this, mode, language, qualityRank) { relatedFacts(this, mode, language, qualityRank) }
    val genres = remember(meta?.genresJson, mode) { if (mode.enrich) parseJsonStringList(meta?.genresJson) else emptyList() }
    val logo = MetadataImages.logo(meta?.logoPath).takeIf { mode.enrich }
    return detailsFocusContent(displayTitle, logo, rating, ratingSource, genres, year, facts.runtimeSecs?.let { vodRuntime(it) }, facts)
}

/** A related title's facts, merged the way the page merges its own. */
private fun relatedFacts(item: SimilarMovieItem, mode: MetadataMode, language: String, qualityRank: Int): DetailsFacts {
    val movie = item.movie
    val meta = item.meta?.takeIf { mode.enrich }
    return DetailsFactsResolver.resolve(
        DetailsFactsInput(
            rawName = movie.name,
            tmdbWins = mode.tmdbWins,
            language = language,
            providerPlot = movie.plot,
            tmdbPlot = meta?.overview,
            providerRuntimeSecs = movie.durationSecs,
            tmdbRuntimeMin = meta?.runtimeMin,
            certification = meta?.certification,
            qualityRank = qualityRank,
            advertisedCapabilities = movie.advertisedCapabilities,
            subtitleLang = movie.subtitleLang,
        ),
    )
}

private fun SimilarMovieItem.card() =
    DetailsRelatedCard(movie.id, displayTitle, posterUrl, year, rating, ratingSource, needsFacts = meta?.posterPath == null)

/** The row callbacks. */
internal class MovieRowActions(
    val onOpenRelated: (SimilarMovieItem) -> Unit,
    /** A Related title's id, or null on any other row. */
    val onRelatedFocused: (SimilarMovieItem?) -> Unit,
    /** A Related card on screen whose TMDB facts are not on this device yet. */
    val onRelatedNeedsFacts: (SimilarMovieItem) -> Unit,
    val onTrailer: () -> Unit,
    val onUpFromFirstRow: () -> Unit,
)

/** The page's rows, top to bottom (an empty row is never drawn). */
internal fun MovieDetailsUi.rows(): List<DetailsRow> = buildList {
    if (similar.isNotEmpty()) add(DetailsRow.RELATED)
    if (cast.isNotEmpty()) add(DetailsRow.CAST)
    if (trailerKey != null) add(DetailsRow.TRAILERS)
}

/** The page's rows under the compact header: Related, Cast & crew and Trailers. */
@Composable
internal fun MovieDetailsRows(
    ui: MovieDetailsUi,
    info: HeroContent,
    page: DetailsPageState,
    actions: MovieRowActions,
    modifier: Modifier = Modifier,
) {
    val related = remember(ui.similar) {
        ui.similar.map { it.card() }
    }
    fun item(id: Long) = ui.similar.firstOrNull { it.movie.id == id }
    val rows = ui.rows()
    DetailsRowsLayer(page.rows, rows, modifier, header = { DetailsCompactHeader(info) }) { row ->
        Box(if (row == rows.first()) Modifier.detailsFirstRow(page.focus.firstRow, actions.onUpFromFirstRow) else Modifier) {
            when (row) {
                DetailsRow.RELATED -> DetailsRelatedRow(
                    related,
                    onFocused = { actions.onRelatedFocused(item(it)) },
                    onOpen = { id -> item(id)?.let(actions.onOpenRelated) },
                    restoreId = page.pendingRelated,
                    onRestored = { page.pendingRelated = null },
                    onNeedsFacts = { id -> item(id)?.let(actions.onRelatedNeedsFacts) },
                )
                DetailsRow.CAST -> DetailsCastRow(ui.cast) { actions.onRelatedFocused(null) }
                DetailsRow.TRAILERS ->
                    DetailsTrailersRow(ui.title, ui.backdropUrl, page.focus.rowTrailer, actions.onTrailer) { actions.onRelatedFocused(null) }
                DetailsRow.EPISODES -> Unit
            }
        }
    }
}
