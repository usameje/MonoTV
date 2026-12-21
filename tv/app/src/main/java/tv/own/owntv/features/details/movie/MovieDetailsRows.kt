package tv.own.owntv.features.details.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.details.SimilarMovieItem
import tv.own.owntv.features.vod.mono.heroBadges
import tv.own.owntv.features.vod.mono.monoHeroFacts
import tv.own.owntv.features.vod.mono.monoHeroGenresIndex
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoFocusHeader
import tv.own.owntv.ui.components.mono.focusHeaderHeight
import tv.own.owntv.ui.shared.details.DetailsFacts
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.HERO_LOGO_WIDTH_FRACTION
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.actorInitials
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class MovieRow { RELATED, CAST, TRAILERS }

private val CAST_PHOTO = 96.dp
private val COMPACT_TITLE_SLOT = 56.dp
private const val COMPACT_OVERVIEW_LINES = 2

/**
 * What the collapsed header shows, as the hub's focus header shows it: the page's own title, or the
 * focused related title's, each with its merged facts (genres, runtime, rating, overview, age and badges).
 */
@Composable
internal fun MovieDetailsUi.focusContent(): HeroContent =
    focusContent(title, logoUrl, rating, ratingSource, genres, year, facts)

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
    val facts = remember(this, mode, qualityRank) { relatedFacts(this, mode, qualityRank) }
    val genres = remember(meta?.genresJson, mode) { if (mode.enrich) parseJsonStringList(meta?.genresJson) else emptyList() }
    val logo = MetadataImages.logo(meta?.logoPath).takeIf { mode.enrich }
    return focusContent(displayTitle, logo, rating, ratingSource, genres, year, facts)
}

@Composable
private fun focusContent(
    title: String,
    logo: String?,
    rating: Double?,
    ratingSource: RatingSource,
    genres: List<String>,
    year: String?,
    facts: DetailsFacts,
): HeroContent = HeroContent(
    title = title,
    backdrop = null,
    description = facts.overview,
    rating = rating,
    ratingSource = ratingSource,
    details = monoHeroFacts(genres, facts.runtimeSecs?.let { vodRuntime(it) }, year, stringResource(R.string.details_list_separator)),
    ageRating = facts.ageRating,
    logo = logo,
    // The age rating sits in the facts line; the rest (quality, CAM, HDR, audio, CC) ends it.
    badges = facts.heroBadges(),
    genresIndex = monoHeroGenresIndex(genres),
)

/** A related title's facts, merged the way the page merges its own. */
private fun relatedFacts(item: SimilarMovieItem, mode: MetadataMode, qualityRank: Int): DetailsFacts {
    val movie = item.movie
    val meta = item.meta?.takeIf { mode.enrich }
    return DetailsFactsResolver.resolve(
        DetailsFactsInput(
            rawName = movie.name,
            tmdbWins = mode.tmdbWins,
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

/** The row callbacks. */
internal class MovieRowActions(
    val onOpenRelated: (SimilarMovieItem) -> Unit,
    val onRelatedFocused: (SimilarMovieItem?) -> Unit,
    val onTrailer: () -> Unit,
    val onUpFromFirstRow: () -> Unit,
)

/** Whether the page has any row under the hero (an empty row is never drawn). */
internal fun MovieDetailsUi.hasRows(): Boolean = similar.isNotEmpty() || cast.isNotEmpty() || trailerKey != null

/**
 * The page's rows under the compact header: Related (2:3, no captions), Cast & crew (round photos), and
 * Trailers. "Collection" (Task 25) and "More versions" (24g) take their place here once they have data;
 * until then they are never drawn. Up from the first row goes back to the hero's Play.
 */
@Composable
internal fun MovieDetailsRows(
    ui: MovieDetailsUi,
    info: HeroContent,
    listState: LazyListState,
    focus: MovieDetailsFocus,
    actions: MovieRowActions,
    /** Back from a Related title opened here: the movie id of its card, which takes focus when placed. */
    restoreRelated: Long?,
    onRelatedRestored: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxSize()) {
        CompactHeader(info)
        val rows = buildList {
            if (ui.similar.isNotEmpty()) add(MovieRow.RELATED)
            if (ui.cast.isNotEmpty()) add(MovieRow.CAST)
            if (ui.trailerKey != null) add(MovieRow.TRAILERS)
        }
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = MonoThemeTokens.spacing.xxl),
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) {
            rows.forEachIndexed { index, row ->
                item(key = row, contentType = row) {
                    val first = if (index == 0) Modifier.firstRow(focus.firstRow, actions.onUpFromFirstRow) else Modifier
                    Box(first) { RowContent(row, ui, focus, actions, restoreRelated, onRelatedRestored) }
                }
            }
        }
    }
}

private fun Modifier.firstRow(requester: FocusRequester, onUp: () -> Unit): Modifier = this
    .focusRequester(requester)
    .onPreviewKeyEvent {
        if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) onUp()
        true
    }
    .focusGroup()

@Composable
private fun RowContent(
    row: MovieRow,
    ui: MovieDetailsUi,
    focus: MovieDetailsFocus,
    actions: MovieRowActions,
    restoreRelated: Long?,
    onRelatedRestored: () -> Unit,
) {
    when (row) {
        MovieRow.RELATED -> ContentRow(
            title = stringResource(R.string.details_related),
            items = ui.similar,
            key = { it.movie.id },
            onItemFocused = { key -> actions.onRelatedFocused(ui.similar.firstOrNull { it.movie.id == key }) },
            restoreKey = restoreRelated,
            onRestored = onRelatedRestored,
        ) { item ->
            PosterCard(
                title = item.displayTitle,
                image = item.posterUrl,
                year = item.year,
                rating = item.rating,
                ratingSource = item.ratingSource,
                showCaption = false,
                onClick = { actions.onOpenRelated(item) },
            )
        }
        MovieRow.CAST -> CastRow(ui.cast) { actions.onRelatedFocused(null) }
        MovieRow.TRAILERS -> TrailerRow(ui.title, ui.backdropUrl, focus.rowTrailer, actions.onTrailer) { actions.onRelatedFocused(null) }
    }
}

@Composable
private fun CastRow(cast: List<CastMember>, onFocused: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    ContentRow(
        title = stringResource(R.string.details_cast_crew),
        items = cast,
        key = { it.name },
        onItemFocused = { onFocused() },
    ) { member ->
        val photo = MetadataImages.profile(member.profilePath)
        var failed by remember(photo) { mutableStateOf(false) }
        FocusableCard(
            onClick = {},
            width = CAST_PHOTO,
            artworkHeight = CAST_PHOTO,
            shape = MonoThemeTokens.shapes.circle,
            caption = { focused ->
                Spacer(Modifier.height(spacing.sm))
                MonoText(
                    member.name,
                    style = MonoThemeTokens.typography.cardTitle,
                    color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    textDirection = TextDirection.Content,
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        ) {
            Box(
                Modifier.fillMaxSize().clip(MonoThemeTokens.shapes.circle).background(colors.surfaceVariant),
                contentAlignment = Alignment.Center,
            ) {
                if (photo != null && !failed) {
                    AsyncImage(
                        model = photo, contentDescription = null, contentScale = ContentScale.Crop,
                        onError = { failed = true }, modifier = Modifier.fillMaxSize(),
                    )
                } else {
                    MonoText(actorInitials(member.name), style = MonoThemeTokens.typography.heading, color = colors.onSurfaceMuted, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun TrailerRow(title: String, backdropUrl: String?, requester: FocusRequester, onPlay: () -> Unit, onFocused: () -> Unit) {
    val colors = MonoThemeTokens.colors
    ContentRow(
        title = stringResource(R.string.details_trailers),
        items = listOf(0),
        key = { it },
        onItemFocused = { onFocused() },
    ) {
        var failed by remember(backdropUrl) { mutableStateOf(false) }
        FocusableCard(
            onClick = onPlay,
            width = CardSizes.landscapeWidth,
            artworkHeight = CardSizes.landscapeHeight,
            modifier = Modifier.focusRequester(requester),
        ) { focused ->
            Box(Modifier.fillMaxSize().clip(MonoThemeTokens.shapes.medium).background(colors.surfaceVariant)) {
                if (!backdropUrl.isNullOrBlank() && !failed) {
                    AsyncImage(
                        model = backdropUrl, contentDescription = title, contentScale = ContentScale.Crop,
                        onError = { failed = true }, modifier = Modifier.fillMaxSize(),
                    )
                }
                Box(Modifier.fillMaxSize().background(colors.scrim))
                Box(
                    Modifier.align(Alignment.Center).size(44.dp)
                        .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.circle),
                    contentAlignment = Alignment.Center,
                ) {
                    OwnTVIcon(OwnTVIcon.PLAY, if (focused) colors.onFocus else colors.onBackground, Modifier.size(20.dp), filled = true)
                }
            }
        }
    }
}

/**
 * The collapsed hero: the hub's focus header ([MonoFocusHeader]) for the focused item, a 2-line overview,
 * at a fixed height so the rows under it never move when focus changes cards.
 */
@Composable
private fun CompactHeader(info: HeroContent) {
    val spacing = MonoThemeTokens.spacing
    val height = focusHeaderHeight(COMPACT_TITLE_SLOT, COMPACT_OVERVIEW_LINES)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical, bottom = spacing.lg),
    ) {
        MonoFocusHeader(
            info, COMPACT_TITLE_SLOT, maxWidth * HERO_LOGO_WIDTH_FRACTION, COMPACT_OVERVIEW_LINES,
            Modifier.width(maxWidth * 0.55f).height(height),
        )
    }
}
