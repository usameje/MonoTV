package tv.own.owntv.features.details.movie

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.HERO_LOGO_WIDTH_FRACTION
import tv.own.owntv.ui.components.mono.HERO_TITLE_SLOT
import tv.own.owntv.ui.components.mono.HeroHeading
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The focus targets of the movie page, so Back, overlays and rows can hand focus back to the right one. */
@Stable
internal class MovieDetailsFocus {
    val play = FocusRequester()
    val trailer = FocusRequester()
    val options = FocusRequester()
    val more = FocusRequester()
    val firstRow = FocusRequester()
    val rowTrailer = FocusRequester()
}

/** The hero's callbacks, in one place so the layout functions stay short. */
internal class MovieHeroActions(
    val onPlay: () -> Unit,
    val onToggleFavorite: () -> Unit,
    val onTrailer: () -> Unit,
    val onDownload: () -> Unit,
    val onOptions: () -> Unit,
    val onMore: () -> Unit,
)

/**
 * The full hero, over the page's backdrop: the logo or title at the top start; at the bottom three
 * columns on the scrim's dark band, all top-aligned: the icon actions above one wide Play / Resume, the
 * overview with "More" and the facts line, then the cast line and the tech badges.
 */
@Composable
internal fun MovieDetailsHero(
    ui: MovieDetailsUi,
    focus: MovieDetailsFocus,
    actions: MovieHeroActions,
    /** Down from Play or More: the page collapses the hero and moves focus to the first row. Null: no rows. */
    onDownToRows: (() -> Unit)?,
    /** The columns' top edge in root pixels, for the scrim band under them. */
    onBandTop: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    BoxWithConstraints(modifier.fillMaxSize().padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical)) {
        DetailsTitleSlot(ui.title, ui.logoUrl, maxWidth * HERO_LOGO_WIDTH_FRACTION, Modifier.width(maxWidth * 0.5f))
        val toRows = if (onDownToRows == null) Modifier else Modifier.onPreviewKeyEvent {
            if (it.key != Key.DirectionDown) return@onPreviewKeyEvent false
            if (it.type == KeyEventType.KeyDown) onDownToRows()
            true
        }
        Row(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().onPlaced { onBandTop(it.positionInRoot().y) },
            horizontalArrangement = Arrangement.spacedBy(spacing.xl),
            verticalAlignment = Alignment.Top,
        ) {
            HeroStartColumn(ui, focus, actions, toRows, Modifier.weight(0.30f))
            HeroMiddleColumn(ui, focus, actions.onMore, toRows, Modifier.weight(0.40f))
            DetailsCastAndBadges(ui.facts.castLine, ui.facts.badges, Modifier.weight(0.30f))
        }
    }
}

/** The logo (or the text title when there is none or it fails) in the hub's title slot. */
@Composable
internal fun DetailsTitleSlot(title: String, logoUrl: String?, logoMaxWidth: Dp, modifier: Modifier = Modifier, slot: Dp = HERO_TITLE_SLOT) {
    var logoFailed by remember(logoUrl) { mutableStateOf(false) }
    Box(modifier) {
        HeroHeading(
            title = title,
            logo = logoUrl?.takeUnless { logoFailed },
            titleLines = 1,
            slot = slot,
            logoMaxWidth = logoMaxWidth,
            onLogoError = { logoFailed = true },
        )
    }
}

@Composable
private fun HeroStartColumn(
    ui: MovieDetailsUi,
    focus: MovieDetailsFocus,
    actions: MovieHeroActions,
    toRows: Modifier,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val myList = stringResource(if (ui.isFavorite) R.string.details_my_list_remove else R.string.details_my_list_add)
    Column(modifier) {
        Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            DetailsIconButton(OwnTVIcon.FAVORITE, myList, actions.onToggleFavorite, filled = ui.isFavorite)
            if (ui.trailerKey != null) {
                DetailsIconButton(
                    OwnTVIcon.PLAY_CIRCLE, stringResource(R.string.content_play_trailer), actions.onTrailer,
                    Modifier.focusRequester(focus.trailer),
                )
            }
            DetailsIconButton(OwnTVIcon.DOWNLOADS, stringResource(R.string.content_download), actions.onDownload)
            DetailsIconButton(
                OwnTVIcon.MORE, stringResource(R.string.browse_more_options), actions.onOptions,
                Modifier.focusRequester(focus.options),
            )
        }
        Spacer(Modifier.height(spacing.md))
        PillButton(
            text = playLabel(ui),
            onClick = actions.onPlay,
            modifier = Modifier.fillMaxWidth().focusRequester(focus.play).then(toRows),
            primary = true,
            translucent = true,
            alignStart = true,
            leadingIcon = { OwnTVIcon(OwnTVIcon.PLAY, it, Modifier.size(18.dp), filled = true) },
        )
        ui.progress?.let {
            Spacer(Modifier.height(spacing.sm))
            DetailsProgress(it, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun playLabel(ui: MovieDetailsUi): String {
    if (!ui.resumable) return stringResource(R.string.content_play)
    val resume = stringResource(R.string.common_resume)
    val left = ui.remainingSecs?.let { stringResource(R.string.home_time_left, vodRuntime(it)) } ?: return resume
    return resume + stringResource(R.string.content_epg_bits_separator) + left
}

@Composable
private fun HeroMiddleColumn(
    ui: MovieDetailsUi,
    focus: MovieDetailsFocus,
    onMore: () -> Unit,
    toRows: Modifier,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var overflow by remember(ui.facts.overview) { mutableStateOf(false) }
    val showMore = overflow || ui.facts.sections.isNotEmpty() || ui.genres.size > 2
    // The hub's facts block brings its own gap above the rating, so it sits outside the spaced column.
    Column(modifier) {
        Column(verticalArrangement = Arrangement.spacedBy(spacing.md)) {
            ui.facts.overview?.let { plot ->
                MonoText(
                    plot,
                    style = MonoThemeTokens.typography.body,
                    color = colors.onSurfaceMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    onTextLayout = { overflow = it.hasVisualOverflow },
                )
            }
            if (showMore) {
                PillButton(
                    text = stringResource(R.string.details_read_more),
                    onClick = onMore,
                    modifier = Modifier.focusRequester(focus.more).then(toRows),
                    translucent = true,
                )
            }
        }
        DetailsHeroFacts(
            genres = ui.genres,
            rating = ui.rating,
            ratingSource = ui.ratingSource,
            runtime = ui.facts.runtimeSecs?.let { vodRuntime(it) },
            year = ui.year,
            ratingFirst = true,
        )
    }
}

/** A thin progress track under Play; fills from the start edge in both directions. */
@Composable
internal fun DetailsProgress(progress: Float, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier.height(4.dp).drawBehind {
            val radius = CornerRadius(size.height / 2f)
            drawRoundRect(colors.surfaceVariant, cornerRadius = radius)
            val done = size.width * progress.coerceIn(0f, 1f)
            drawRoundRect(colors.accent, Offset(if (rtl) size.width - done else 0f, 0f), Size(done, size.height), radius)
        },
    )
}

/** Puts [onFocused] on a layer's focus changes: true when focus enters it. */
internal fun Modifier.onLayerFocus(onFocused: () -> Unit): Modifier = onFocusChanged { if (it.hasFocus) onFocused() }
