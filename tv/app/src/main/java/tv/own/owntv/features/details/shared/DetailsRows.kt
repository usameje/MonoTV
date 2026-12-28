package tv.own.owntv.features.details.shared

import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.ExperimentalFoundationApi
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
import tv.own.owntv.R
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.vod.mono.CardFactsRequest
import tv.own.owntv.features.vod.mono.heroBadges
import tv.own.owntv.features.vod.mono.titleFacts
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoFocusHeader
import tv.own.owntv.ui.components.mono.focusHeaderHeight
import tv.own.owntv.ui.shared.details.DetailsFacts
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
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp

/** The rows under the collapsed hero, top to bottom; a page draws the ones it has. */
internal enum class DetailsRow { EPISODES, RELATED, CAST, TRAILERS }

private val CAST_PHOTO = 96.dp
internal val COMPACT_TITLE_SLOT = 56.dp
internal const val COMPACT_OVERVIEW_LINES = 2

/** What a compact header shows: a title's merged facts, as the hub's focus header shows them. */
@Composable
internal fun detailsFocusContent(
    title: String,
    logo: String?,
    rating: Double?,
    ratingSource: RatingSource,
    genres: List<String>,
    year: String?,
    /** The runtime, or the number of seasons. */
    length: String?,
    facts: DetailsFacts,
): HeroContent {
    val line = titleFacts(year, length, genres, stringResource(R.string.details_list_separator))
    return HeroContent(
        title = title,
        backdrop = null,
        description = facts.overview,
        rating = rating,
        ratingSource = ratingSource,
        details = line.line,
        ageRating = facts.ageRating,
        logo = logo,
        // The age rating sits in the facts line; the rest (quality, CAM, HDR, audio, CC) ends it.
        badges = facts.heroBadges(),
        genresIndex = line.genresIndex,
        holdRoom = true,
    )
}

/**
 * The rows layer: the compact [header], fixed at the top, and the page's [rows] under it, which scroll.
 * The row that takes focus moves right below the header, with the row above it fully gone, on the way down
 * and back up; the list never scrolls by itself, so a row is never left half under the header.
 * "Collection" (Task 25) and "More versions" (24g) take their place here once they have data; until then
 * they are never drawn.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun DetailsRowsLayer(
    listState: LazyListState,
    rows: List<DetailsRow>,
    modifier: Modifier = Modifier,
    header: @Composable () -> Unit,
    content: @Composable (DetailsRow) -> Unit,
) {
    var focused by remember { mutableStateOf<DetailsRow?>(null) }
    LaunchedEffect(focused, rows) {
        val at = rows.indexOf(focused)
        if (at >= 0) listState.animateScrollToItem(at)
    }
    Column(modifier.fillMaxSize()) {
        header()
        BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            CompositionLocalProvider(LocalBringIntoViewSpec provides RowsScrollThemselves) {
                LazyColumn(
                    state = listState,
                    // Room for the last row to reach the header too.
                    contentPadding = PaddingValues(bottom = maxHeight),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    items(rows, key = { it }, contentType = { it }) { row ->
                        Box(Modifier.onFocusChanged { if (it.hasFocus) focused = row }) { content(row) }
                    }
                }
            }
        }
    }
}

/** No scroll of the list when a card in it takes focus: [DetailsRowsLayer] places the whole row instead. */
@OptIn(ExperimentalFoundationApi::class)
private object RowsScrollThemselves : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = 0f
}

/** The first row under the hero: takes focus from it, and Up goes back to it. */
internal fun Modifier.detailsFirstRow(requester: FocusRequester, onUp: () -> Unit): Modifier = this
    .focusRequester(requester)
    .onPreviewKeyEvent {
        if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) onUp()
        true
    }
    .focusGroup()

/** One card of the "Related" row. */
@Immutable
internal data class DetailsRelatedCard(
    val id: Long,
    val title: String,
    val posterUrl: String?,
    val year: String?,
    val rating: Double?,
    val ratingSource: RatingSource,
    /** TMDB's picture is not on this device yet: worth asking for while the card is on screen. */
    val needsFacts: Boolean = false,
)

/** "Related": 2:3 posters without captions. [restoreId]: back from a title opened here, its card takes focus. */
@Composable
internal fun DetailsRelatedRow(
    cards: List<DetailsRelatedCard>,
    onFocused: (Long) -> Unit,
    onOpen: (Long) -> Unit,
    restoreId: Long?,
    onRestored: () -> Unit,
    onNeedsFacts: (Long) -> Unit,
) {
    ContentRow(
        title = stringResource(R.string.details_related),
        items = cards,
        key = { it.id },
        onItemFocused = { key -> (key as? Long)?.let(onFocused) },
        restoreKey = restoreId,
        onRestored = onRestored,
        cardGap = CardSizes.homePosterGap,
    ) { card ->
        CardFactsRequest(card.id, card.needsFacts) { onNeedsFacts(card.id) }
        PosterCard(
            title = card.title,
            image = card.posterUrl,
            year = card.year,
            rating = card.rating,
            ratingSource = card.ratingSource,
            showCaption = false,
            onClick = { onOpen(card.id) },
        )
    }
}

/** "Cast & crew": round photos, or initials. */
@Composable
internal fun DetailsCastRow(cast: List<CastMember>, onFocused: () -> Unit) {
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

/** "Trailers": one card on the page's own backdrop. */
@Composable
internal fun DetailsTrailersRow(title: String, backdropUrl: String?, requester: FocusRequester, onPlay: () -> Unit, onFocused: () -> Unit) {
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

/** The collapsed hero for a title: the hub's focus header ([MonoFocusHeader]) at the fixed [DetailsCompactHeader] height. */
@Composable
internal fun DetailsCompactHeader(info: HeroContent) = DetailsCompactHeader { logoMaxWidth, modifier ->
    MonoFocusHeader(info, COMPACT_TITLE_SLOT, logoMaxWidth, COMPACT_OVERVIEW_LINES, modifier)
}

/**
 * The collapsed hero's place: a text column at a fixed height (the tallest [MonoFocusHeader]), so the rows
 * under it never move when focus changes cards, whatever [text] draws.
 */
@Composable
internal fun DetailsCompactHeader(text: @Composable (logoMaxWidth: Dp, modifier: Modifier) -> Unit) {
    val spacing = MonoThemeTokens.spacing
    val height = focusHeaderHeight(COMPACT_TITLE_SLOT, COMPACT_OVERVIEW_LINES)
    BoxWithConstraints(
        Modifier.fillMaxWidth()
            .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical, bottom = spacing.lg),
    ) {
        text(maxWidth * HERO_LOGO_WIDTH_FRACTION, Modifier.width(maxWidth * 0.55f).height(height))
    }
}
