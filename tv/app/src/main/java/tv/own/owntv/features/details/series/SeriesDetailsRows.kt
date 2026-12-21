package tv.own.owntv.features.details.series

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.features.details.SimilarSeriesItem
import tv.own.owntv.features.details.cleanEpisodeTitle
import tv.own.owntv.features.details.rememberEpisodeAirDate
import tv.own.owntv.features.details.shared.COMPACT_OVERVIEW_LINES
import tv.own.owntv.features.details.shared.COMPACT_TITLE_SLOT
import tv.own.owntv.features.details.shared.DetailsCastRow
import tv.own.owntv.features.details.shared.DetailsCompactHeader
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.details.shared.DetailsRelatedCard
import tv.own.owntv.features.details.shared.DetailsRelatedRow
import tv.own.owntv.features.details.shared.DetailsRow
import tv.own.owntv.features.details.shared.DetailsRowsLayer
import tv.own.owntv.features.details.shared.DetailsTitleSlot
import tv.own.owntv.features.details.shared.DetailsTrailersRow
import tv.own.owntv.features.details.shared.detailsFocusContent
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.HeroBodyText
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The row callbacks beyond the strip's own. */
internal class SeriesRowActions(
    val strip: SeriesStripActions,
    val onSeasons: () -> Unit,
    val onSort: () -> Unit,
    val onOpenRelated: (SimilarSeriesItem) -> Unit,
    val onRelatedFocused: (SimilarSeriesItem) -> Unit,
    val onTrailer: () -> Unit,
)

/** The rows the page has, top to bottom; the episodes always, any other only when it is not empty. */
internal fun SeriesDetailsUi.rows(): List<DetailsRow> = buildList {
    add(DetailsRow.EPISODES)
    if (similar.isNotEmpty()) add(DetailsRow.RELATED)
    if (cast.isNotEmpty()) add(DetailsRow.CAST)
    if (trailerKey != null) add(DetailsRow.TRAILERS)
}

/** The page's rows under the compact header: the season row with the strip, then Related, Cast & crew and Trailers. */
@Composable
internal fun SeriesDetailsRows(
    series: SeriesEntity,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    actions: SeriesRowActions,
    related: HeroContent?,
    modifier: Modifier = Modifier,
) {
    // Which part of the page the header speaks for: the episodes, or (cast, trailers) the show itself.
    var onEpisodes by remember(page) { mutableStateOf(true) }
    val cards = remember(ui.similar) {
        ui.similar.map { DetailsRelatedCard(it.series.id, it.displayTitle, it.posterUrl, it.year, it.rating, it.ratingSource) }
    }
    val leaveEpisodes = { onEpisodes = false; strip.focused = null }
    val rows = ui.rows()
    // Back from a Related title opened here: its row may be under the fold, so it is scrolled in first.
    LaunchedEffect(page.pendingRelated, cards) {
        if (page.pendingRelated != null && cards.isNotEmpty()) page.rows.scrollToItem(rows.indexOf(DetailsRow.RELATED))
    }
    DetailsRowsLayer(
        page.rows,
        modifier,
        header = {
            val episode = episodes.strip.firstOrNull { it.id == strip.focused } ?: episodes.seasonNext
            when {
                related != null -> DetailsCompactHeader(related)
                onEpisodes && episode != null -> EpisodeHeader(series, ui, episodes, episode)
                else -> DetailsCompactHeader(ui.focusContent())
            }
        },
    ) {
        rows.forEach { row ->
            item(key = row, contentType = row) {
                when (row) {
                    DetailsRow.EPISODES -> EpisodesRow(episodes, page, strip, actions, ui.backdropUrl) {
                        onEpisodes = true
                        page.focusedRelated = null
                    }
                    DetailsRow.RELATED -> DetailsRelatedRow(
                        cards,
                        onFocused = { id -> leaveEpisodes(); ui.similar.firstOrNull { it.series.id == id }?.let(actions.onRelatedFocused) },
                        onOpen = { id -> ui.similar.firstOrNull { it.series.id == id }?.let(actions.onOpenRelated) },
                        restoreId = page.pendingRelated,
                        onRestored = { page.pendingRelated = null },
                    )
                    DetailsRow.CAST -> DetailsCastRow(ui.cast) { leaveEpisodes(); page.focusedRelated = null }
                    DetailsRow.TRAILERS -> DetailsTrailersRow(ui.title, ui.backdropUrl, page.focus.rowTrailer, actions.onTrailer) {
                        leaveEpisodes(); page.focusedRelated = null
                    }
                }
            }
        }
    }
}

/** The season row and the strip, one item of the list, so they are always on screen together. */
@Composable
private fun EpisodesRow(
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    actions: SeriesRowActions,
    fallbackStill: String?,
    onFocused: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    Column(
        Modifier.onFocusChanged {
            if (!it.hasFocus) return@onFocusChanged
            onFocused()
            // Back up from the rows below: the season row and the whole strip show again.
            if (page.rows.firstVisibleItemIndex > 0 || page.rows.firstVisibleItemScrollOffset > 0) {
                scope.launch { withFrameNanos { }; page.rows.animateScrollToItem(0) }
            }
        },
    ) {
        SeasonRow(episodes, page, strip, actions)
        SeriesEpisodeStrip(episodes, strip, actions.strip, fallbackStill)
    }
}

/**
 * `[Season 2 ⌄] [Sort: Oldest first]` at the start edge, the page's only season picker; a single season has
 * no picker. Down leads to the season's next-up episode, Up to the hero.
 */
@Composable
private fun SeasonRow(episodes: SeriesEpisodesUi, page: DetailsPageState, strip: SeriesStripState, actions: SeriesRowActions) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier
            .padding(horizontal = spacing.tvSafeHorizontal)
            .onFocusChanged { if (it.hasFocus) strip.focused = null }
            .onPreviewKeyEvent {
                if (it.key != Key.DirectionUp && it.key != Key.DirectionDown) return@onPreviewKeyEvent false
                if (it.type == KeyEventType.KeyDown) {
                    when {
                        it.key == Key.DirectionUp -> page.toHero()
                        episodes.strip.isNotEmpty() -> strip.toNextUp(episodes)
                        // An error offers Retry there; an empty season has nothing, so the row below takes it.
                        episodes.failure != null -> runCatching { strip.retry.requestFocus() }
                        else -> return@onPreviewKeyEvent false
                    }
                }
                true
            }
            // Where Down from the hero lands: the season picker, or Sort when there is only one season.
            .focusRequester(page.focus.firstRow)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (episodes.manySeasons) {
            MonoVodToolbarPill(
                label = seasonLabel(episodes.season),
                icon = null,
                onClick = actions.onSeasons,
                modifier = Modifier.focusRequester(strip.season),
                trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            )
        }
        val order = stringResource(if (episodes.order.episodesDescending) R.string.content_newest_first else R.string.content_oldest_first)
        MonoVodToolbarPill(
            label = stringResource(R.string.browse_sort_label, order),
            icon = OwnTVIcon.SORT,
            onClick = actions.onSort,
            modifier = Modifier.focusRequester(strip.sort),
        )
    }
}

/**
 * The compact header for an episode: the show's logo or title, `S2 E4 · title`, runtime · air date and two
 * lines of the overview, each line's room kept when it is unknown, in the same fixed height as any title's.
 */
@Composable
private fun EpisodeHeader(series: SeriesEntity, ui: SeriesDetailsUi, episodes: SeriesEpisodesUi, episode: EpisodeEntity) {
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val colors = MonoThemeTokens.colors
    val meta = episodes.metaOf(episode)
    val tmdbWins = ui.metadataMode.tmdbWins
    val dot = stringResource(R.string.content_epg_bits_separator)
    val title = cleanEpisodeTitle(episode, series, meta, tmdbWins, stringResource(R.string.player_episode_number, episode.episodeNumber))
    val plot = episode.plot?.takeIf { it.isNotBlank() }
    val overview = if (tmdbWins) meta?.overview ?: plot else plot ?: meta?.overview
    val facts = listOfNotNull(episodes.lengthSecs(episode)?.let { vodRuntime(it) }, rememberEpisodeAirDate(episode, meta))
    DetailsCompactHeader { logoMaxWidth: Dp, modifier: Modifier ->
        Column(modifier) {
            DetailsTitleSlot(ui.title, ui.logoUrl, logoMaxWidth, Modifier.fillMaxWidth(), COMPACT_TITLE_SLOT)
            Spacer(Modifier.height(spacing.heroTitleToRating))
            Row(verticalAlignment = Alignment.CenterVertically) {
                MonoText(
                    formatSeasonEpisodeBadge(episode.seasonNumber, episode.episodeNumber) + dot,
                    style = type.heading, color = colors.onBackground, maxLines = 1,
                )
                HeroBodyText(title, Modifier.weight(1f), maxLines = 1, style = type.heading, color = colors.onBackground)
            }
            Spacer(Modifier.height(spacing.heroRatingToFacts))
            Box(Modifier.heightIn(min = ratingLineHeight())) {
                MonoText(facts.joinToString(dot).westernDigits(), style = type.meta, color = colors.onSurfaceMuted, maxLines = 1)
            }
            if (!overview.isNullOrBlank()) {
                Spacer(Modifier.height(spacing.heroFactsToOverview))
                HeroBodyText(overview, maxLines = COMPACT_OVERVIEW_LINES)
            }
        }
    }
}

/** The show itself in the compact header, over the cast and trailers. */
@Composable
private fun SeriesDetailsUi.focusContent(): HeroContent =
    detailsFocusContent(title, logoUrl, rating, ratingSource, genres, year, seasonsLabel, facts)

/** A focused related show's own backdrop, TMDB's first; null when it has none. */
internal fun SimilarSeriesItem.backdropUrl(mode: MetadataMode, fresh: MetadataCacheEntity?): String? =
    MetadataImages.backdrop((fresh ?: meta)?.backdropPath?.takeIf { mode.enrich }, size = "w1280")
        ?: series.backdropUrl?.takeIf { it.isNotBlank() }

/** A focused related show's header; [fresh] is its row as the hub's loader completed it, when newer. */
@Composable
internal fun SimilarSeriesItem.focusContent(mode: MetadataMode, fresh: MetadataCacheEntity?): HeroContent {
    val row = remember(meta, fresh, mode) { tv.own.owntv.core.home.mono.newerMetadataRow(meta, fresh)?.takeIf { mode.enrich } }
    val facts = remember(series, row, mode) {
        DetailsFactsResolver.resolve(
            DetailsFactsInput(
                rawName = series.name, tmdbWins = mode.tmdbWins, providerPlot = series.plot, tmdbPlot = row?.overview,
                certification = row?.certification, qualityRank = series.qualityRank,
                advertisedCapabilities = series.advertisedCapabilities, subtitleLang = series.subtitleLang,
            ),
        )
    }
    val genres = remember(row?.genresJson) { parseJsonStringList(row?.genresJson) }
    val seasons = row?.seasonCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.home_trending_seasons, it, it).westernDigits() }
    return detailsFocusContent(displayTitle, MetadataImages.logo(row?.logoPath), rating, ratingSource, genres, year, seasons, facts)
}
