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
import androidx.compose.animation.core.Animatable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.HERO_FOCUS_REST_MS
import tv.own.owntv.ui.components.mono.HeroBodyText
import tv.own.owntv.ui.components.mono.Picture
import tv.own.owntv.ui.components.mono.StillBackdropLayers
import tv.own.owntv.ui.theme.ownTvTween
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.HeroRatingPlacement
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.features.vod.mono.monoHeroFacts
import tv.own.owntv.features.vod.mono.monoHeroGenresIndex
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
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
 * The page's backdrop under the Details scrims: a full-width dark band under the hero's three columns, so no
 * text ever sits on bright art, and a start side fade behind the logo. A new [backdropUrl] (a focused Related
 * title's) crossfades over the old one once it is loaded, so at most two screen-sized pictures are decoded
 * ([rememberBackdropFade]). [dim] (0..1) lays the page colour over everything for the collapsed hero and the
 * "More" overlay, which draw on this same picture. [fallbackUrl] shows when [backdropUrl] does not load.
 */
@Composable
internal fun DetailsBackdropLayer(
    backdropUrl: String?,
    dim: () -> Float,
    bandTopInRoot: () -> Float,
    modifier: Modifier = Modifier,
    fallbackUrl: String? = null,
) {
    val colors = MonoThemeTokens.colors
    var topInRoot by remember { mutableFloatStateOf(0f) }
    val fade = rememberBackdropFade(Picture(image = backdropUrl, fallback = fallbackUrl.takeUnless { it == backdropUrl }))
    Box(modifier.fillMaxSize().background(colors.background).onPlaced { topInRoot = it.positionInRoot().y }) {
        StillBackdropLayers(
            picture = fade.picture,
            incoming = fade.incoming,
            pictureAlpha = { fade.alpha.value },
            stillAlpha = { 1f },
            background = colors.background,
            onLoaded = { fade.loaded = it },
        )
        Box(Modifier.fillMaxSize().detailsScrim(colors.background, dim) { bandTopInRoot() - topInRoot })
    }
}

/** The picture on screen and the one fading in over it; never a third. */
@Stable
private class BackdropFade(initial: Picture) {
    var picture by mutableStateOf(initial)
    var incoming by mutableStateOf<Picture?>(null)
    var loaded by mutableStateOf<Picture?>(null)
    val alpha = Animatable(0f)
}

/**
 * Follows [target] one picture at a time: the next one loads over the current one and fades in. A target that
 * changes while its picture loads is let go; one that changes during a fade waits for the fade to end.
 */
@Composable
private fun rememberBackdropFade(target: Picture): BackdropFade {
    val state = remember { BackdropFade(target) }
    val latest by rememberUpdatedState(target)
    val spec = rememberUpdatedState(ownTvTween<Float>(DETAILS_FADE_MS))
    LaunchedEffect(state) {
        while (true) {
            val next = snapshotFlow { latest }.first { it != state.picture }
            state.alpha.snapTo(0f)
            state.loaded = null
            state.incoming = next
            if (next.image != null) snapshotFlow { state.loaded == next || latest != next }.first { it }
            if (latest == next) {
                state.alpha.animateTo(1f, spec.value)
                state.picture = next
            }
            state.incoming = null
        }
    }
    return state
}

/**
 * The backdrop a rows page shows: the focused title's ([focusedKey], [focusedUrl]) once focus has rested on it
 * for the hub's [HERO_FOCUS_REST_MS], else the page's own [ownUrl] (at once when no title has focus).
 */
@Composable
internal fun rememberRestedBackdrop(ownUrl: String?, focusedKey: Any?, focusedUrl: String?): String? {
    var rested by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(focusedKey, focusedUrl) {
        if (focusedKey != null) delay(HERO_FOCUS_REST_MS)
        rested = focusedUrl.takeIf { focusedKey != null }
    }
    return rested ?: ownUrl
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

/**
 * The facts under the hero's text, from the hub hero's parts: [HeroFacts] fed by [monoHeroFacts]. In the
 * Details hero ([ratingFirst]) the rating badge leads the one facts line, `rating · genres · runtime · year`,
 * and only the genres are shortened when the line is too long; elsewhere (the "More" overlay) the rating
 * keeps its own line, as on the hub. The age box and the other badges stay in the tech badge group.
 */
@Composable
internal fun DetailsHeroFacts(
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    runtime: String?,
    year: String?,
    modifier: Modifier = Modifier,
    ratingFirst: Boolean = false,
) {
    HeroFacts(
        rating = positiveRatingOrNull(rating),
        ratingSource = ratingSource,
        facts = monoHeroFacts(genres, runtime, year, stringResource(R.string.details_list_separator)),
        modifier = modifier,
        ratingPlacement = if (ratingFirst) HeroRatingPlacement.FirstInFacts else HeroRatingPlacement.OwnLine,
        shrinkIndex = monoHeroGenresIndex(genres),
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
        badges.forEach { MonoTechBadge(it) }
    }
}

/**
 * The hero's end column: "Cast:" and up to two lines of names, then the tech badges. Top-aligned. The badge
 * line is always one badge tall, even empty: a quality badge that arrives later (a measured or panel size)
 * fills it without growing the bottom-anchored hero row.
 */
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
                HeroBodyText(
                    castLine.joinToString(stringResource(R.string.details_list_separator)),
                    maxLines = 2,
                    style = typography.meta,
                )
            }
        }
        Box(Modifier.heightIn(min = tv.own.owntv.ui.shared.components.ratingLineHeight())) { DetailsTechBadges(badges) }
    }
}

/** Fades a layer by [alpha] with a transform only (no layout change), per the 60fps budget. */
internal fun Modifier.fadeLayer(alpha: () -> Float): Modifier = graphicsLayer { this.alpha = alpha() }
