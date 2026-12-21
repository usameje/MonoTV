package tv.own.owntv.features.details.movie

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoRatingBadge
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.components.centeredInLine
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.components.validRatingOrNull
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The scrims' strength where text sits on the picture. `DetailsHeroScrimTest` holds them to 4.5:1. */
internal object DetailsHeroScrim {
    /**
     * Where the bottom band starts before the hero's columns are measured. Then it starts at their top
     * (a little above it), wherever large fonts push them: the whole width under them is dark.
     */
    const val BAND_TOP = 0.50f

    /** How far above the columns' top the band reaches its full strength, as a fraction of the height. */
    const val BAND_LEAD = 0.03f
    const val BAND = 0.90f
    const val BAND_DEEP = 0.97f

    /** Behind the logo / title at the top start. */
    const val TITLE_SIDE = 0.86f

    /** Over the whole picture while the rows have focus or the "More" overlay is open. */
    const val COLLAPSED = 0.62f
    const val OVERLAY = 0.80f
}

private val DARK_EDGE = Color(0xFF06070A)

/**
 * The page's one backdrop (decoded at screen size, kept for the page's life) under the Details scrims: a
 * full-width dark band under the hero's three columns, so no text ever sits on bright art, and a start
 * side fade behind the logo. [dim] (0..1) lays the page colour over everything for the collapsed hero and
 * the "More" overlay, which draw on this same picture instead of loading a second one.
 */
@Composable
internal fun DetailsBackdropLayer(
    backdropUrl: String?,
    dim: () -> Float,
    bandTopInRoot: () -> Float,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val context = LocalContext.current
    var failed by remember(backdropUrl) { mutableStateOf(false) }
    var topInRoot by remember { mutableFloatStateOf(0f) }
    Box(modifier.fillMaxSize().background(colors.background).onPlaced { topInRoot = it.positionInRoot().y }) {
        if (backdropUrl != null && !failed) {
            val request = remember(backdropUrl, context) {
                ImageRequest.Builder(context).data(backdropUrl).crossfade(false).precision(Precision.EXACT)
                    // Screen-sized pictures: only the one on screen is kept (spec §2, <= 2 decoded backdrops).
                    .memoryCachePolicy(CachePolicy.DISABLED)
                    .build()
            }
            AsyncImage(
                model = request,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
        Box(Modifier.fillMaxSize().detailsScrim(colors.background, dim) { bandTopInRoot() - topInRoot })
    }
}

private fun Modifier.detailsScrim(page: Color, dim: () -> Float, bandTopPx: () -> Float): Modifier = drawWithCache {
    // Read here, so the cache is rebuilt (a redraw, no relayout) when the columns move.
    val measured = bandTopPx()
    val t = (if (measured.isNaN()) DetailsHeroScrim.BAND_TOP else measured / size.height - DetailsHeroScrim.BAND_LEAD)
        .coerceIn(0.25f, 0.85f)
    val edge = if (page.luminance() < 0.2f) DARK_EDGE else page
    val rtl = layoutDirection == LayoutDirection.Rtl
    val top = Brush.verticalGradient(0f to edge.copy(alpha = 0.55f), 0.22f to edge.copy(alpha = 0f))
    val side = Brush.horizontalGradient(
        0f to edge.copy(alpha = DetailsHeroScrim.TITLE_SIDE),
        0.30f to edge.copy(alpha = 0.55f),
        0.55f to edge.copy(alpha = 0f),
        startX = if (rtl) size.width else 0f,
        endX = if (rtl) 0f else size.width,
    )
    val band = Brush.verticalGradient(
        (t - 0.20f) to edge.copy(alpha = 0f),
        (t - 0.08f) to edge.copy(alpha = 0.60f),
        t to page.copy(alpha = DetailsHeroScrim.BAND),
        (t + (1f - t) / 2f) to page.copy(alpha = 0.95f),
        1f to page.copy(alpha = DetailsHeroScrim.BAND_DEEP),
    )
    onDrawBehind {
        drawRect(top)
        drawRect(side)
        drawRect(band)
        val d = dim()
        if (d > 0f) drawRect(page.copy(alpha = d.coerceIn(0f, 1f)))
    }
}

/** An icon-only hero action: a round translucent button, solid `focusFill` with `onFocus` ink in focus. */
@Composable
internal fun DetailsIconButton(
    icon: OwnTVIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    Box(
        modifier
            .size(DETAILS_ICON_BUTTON)
            .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.circle)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, if (focused) colors.onFocus else colors.onBackground, Modifier.size(20.dp), filled = filled)
    }
}

internal val DETAILS_ICON_BUTTON = 44.dp

/** One facts line: `genres · rating badge · runtime · year`, only what is known. */
@Composable
internal fun DetailsFactsLine(
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    runtime: String?,
    year: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val style = MonoThemeTokens.typography.meta.centeredInLine()
    val listSep = stringResource(R.string.details_list_separator)
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    val parts = buildList<@Composable () -> Unit> {
        genres.take(2).joinToString(listSep).takeIf { it.isNotBlank() }?.let { g -> add { Fact(g, style, colors.onSurfaceMuted) } }
        validRatingOrNull(rating)?.let { add { MonoRatingBadge(it, ratingSource) } }
        runtime?.let { r -> add { Fact(r, style, colors.onSurfaceMuted) } }
        year?.let { y -> add { Fact(y, style, colors.onSurfaceMuted) } }
    }
    Row(
        modifier.heightIn(min = ratingLineHeight()),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        parts.forEachIndexed { i, part ->
            if (i > 0) MonoText(dot, style = style, color = colors.onSurfaceMuted, maxLines = 1)
            part()
        }
    }
}

@Composable
private fun Fact(text: String, style: androidx.compose.ui.text.TextStyle, color: Color) {
    MonoText(
        text.westernDigits(), style = style, color = color, maxLines = 1,
        overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content,
    )
}

/** The tech badges in one wrapping group, all the same [MonoTechBadge]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsTechBadges(badges: List<TechBadge>, modifier: Modifier = Modifier) {
    if (badges.isEmpty()) return
    val spacing = MonoThemeTokens.spacing
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        badges.forEach { MonoTechBadge(it.text, tone = it.tone) }
    }
}

/** The hero's end column: "Cast:" and up to two lines of names, then the tech badges. Top-aligned. */
@Composable
internal fun DetailsCastAndBadges(castLine: List<String>, badges: List<TechBadge>, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        if (castLine.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MonoText(
                    stringResource(R.string.details_cast_prefix),
                    style = typography.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onBackground,
                    maxLines = 1,
                )
                MonoText(
                    castLine.joinToString(stringResource(R.string.details_list_separator)),
                    style = typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
        DetailsTechBadges(badges)
    }
}

/** Fades a layer by [alpha] with a transform only (no layout change), per the 60fps budget. */
internal fun Modifier.fadeLayer(alpha: () -> Float): Modifier = graphicsLayer { this.alpha = alpha() }
