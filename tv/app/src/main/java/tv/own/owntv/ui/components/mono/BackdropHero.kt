package tv.own.owntv.ui.components.mono

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.graphics.drawscope.scale
import kotlinx.coroutines.launch
import kotlinx.coroutines.coroutineScope
import androidx.compose.ui.unit.min
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.request.crossfade
import coil3.request.transformations
import coil3.size.Precision
import kotlinx.coroutines.flow.first
import tv.own.owntv.ui.shared.components.AgeRatingBox
import tv.own.owntv.ui.shared.components.ageTierOf
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn
import tv.own.owntv.ui.theme.ownTvTween
import tv.own.owntv.ui.shared.components.MonoProgressBar

private const val IMAGE_FADE_MS = 250

/** Half of a text change: out, then in. */
private const val TEXT_FADE_MS = 125
private val TEXT_MAX_WIDTH = 440.dp
private const val TEXT_SCREEN_FRACTION = 0.45f
private val DARK_CINEMATIC_SCRIM = Color(0xFF06070A)
private val HERO_PROGRESS_WIDTH = 200.dp
private const val STATE_MS = 200

/**
 * How much of the page colour lies over the picture where text sits on it. `HeroScrimContrastTest` holds
 * these to a contrast of 4.5 against the worst picture a theme can meet.
 */
internal object HeroScrim {
    /** Behind the top bar. */
    const val TOP = 0.88f

    /** Behind the title and the lines under it. */
    const val SIDE = 0.90f

    /** Behind the row's title and the card titles. */
    const val BOTTOM = 0.88f
}

/** The text column: at most 45% of the screen's width. */
internal fun heroTextWidth(screen: Dp): Dp = min(TEXT_MAX_WIDTH, screen * TEXT_SCREEN_FRACTION)

/** What the hero shows: one title's, or one channel's, artwork and facts. */
@Immutable
data class HeroContent(
    val title: String,
    /** A wide picture. Never a portrait poster: without one the page colour shows. */
    val backdrop: Any?,
    val description: String? = null,
    val year: String? = null,
    val rating: Double? = null,
    val ratingSource: RatingSource = RatingSource.PROVIDER,
    /** What follows the rating: duration, genre, times, time left. Only what is known. */
    val details: List<String> = emptyList(),
    /** The age rating code as stored; shown as an age ("+12") in a small box at the end of the facts line. */
    val ageRating: String? = null,
    /** 0 to 1, for what is partly watched or on air. */
    val progress: Float? = null,
    /** Optional title logo art (shown in place of the text title when loaded). */
    val logo: Any? = null,
    /** Portrait poster fallback when [backdrop] is unavailable (drawn TopCenter under the scrim). */
    val posterFallback: Any? = null,
    /**
     * Quality, HDR, audio and subtitle badges (`MonoTechBadge`): at the end of the facts line in card focus,
     * on their own line under the facts in a hero with buttons.
     */
    val badges: List<TechBadge> = emptyList(),
    /** Which of [details] is the genres, the one shortened when the facts line is too long. */
    val genresIndex: Int? = null,
    /** Whose this is: a change with the same id is news about the same title, and only fills in. Null: unknown. */
    val id: Any? = null,
    /** Over a focused card, keep the room of a rating and an overview that are not there (yet), so that nothing moves when they come. */
    val holdRoom: Boolean = false,
)

/** A backdrop (or poster fallback), or the lack of one. */
internal data class Picture(
    val image: Any?,
    val fallback: Any? = null,
    val topCrop: Boolean = false,
)

private fun HeroContent.toPicture(): Picture {
    val wide = backdrop?.takeUnless { (it as? String)?.isBlank() == true }
    val poster = posterFallback?.takeUnless { (it as? String)?.isBlank() == true }
    return if (wide != null) {
        Picture(image = wide, fallback = poster, topCrop = false)
    } else {
        Picture(image = poster, fallback = null, topCrop = poster != null)
    }
}

/**
 * The full screen behind a home page: a title's backdrop with, over it, the title's name, facts and
 * description, ending [textBottom] above the lower edge.
 *
 * A new [content] shows once its picture has loaded. The pictures crossfade; the words fade out before
 * the new ones fade in, so the two are never on screen together. No more than two pictures are held,
 * each decoded at screen size. [rowTop] is where the row under the text begins, for the bottom gradient.
 * [footer] is given what is on screen at that moment.
 */
internal class BackdropTransitionState(
    initial: HeroContent,
) {
    var picture by mutableStateOf(initial.toPicture())
    var incoming by mutableStateOf<Picture?>(null)
    var loaded by mutableStateOf<Picture?>(null)
    var words by mutableStateOf(initial)
    val pictureAlpha = Animatable(0f)
    val wordsAlpha = Animatable(1f)
}

@Composable
internal fun rememberBackdropTransition(content: HeroContent): BackdropTransitionState {
    val state = remember { BackdropTransitionState(content) }
    val animate = animationsOn
    val gate = LocalFirstScreenGate.current
    val pictureFade = ownTvTween<Float>(IMAGE_FADE_MS)
    val wordsFade = ownTvTween<Float>(TEXT_FADE_MS)
    LaunchedEffect(content) {
        val covered = gate?.isCovered == true
        val doAnimate = animate && !covered
        val next = content.toPicture()
        // More about the title already described: its words fill in where they are, waiting for no picture.
        if (covered || (content.id != null && content.id == state.words.id)) {
            state.words = content
            state.wordsAlpha.snapTo(1f)
        }
        if (next == state.picture) {
            state.incoming = null
        } else {
            // A picture on its way already loads only once: it is waited for, not started again.
            if (next != state.incoming) {
                state.pictureAlpha.snapTo(0f)
                state.loaded = null
                state.incoming = next
            }
            if (next.image != null) snapshotFlow { state.loaded }.first { it == next }
        }
        coroutineScope {
            if (state.incoming != null) {
                launch {
                    if (doAnimate) state.pictureAlpha.animateTo(1f, pictureFade)
                    state.picture = next
                    state.incoming = null
                }
            }
            if (state.words != content) {
                if (doAnimate) state.wordsAlpha.animateTo(0f, wordsFade)
                state.words = content
            }
            if (doAnimate) state.wordsAlpha.animateTo(1f, wordsFade) else state.wordsAlpha.snapTo(1f)
        }
    }
    return state
}

@Composable
internal fun BackdropHero(
    content: HeroContent,
    layout: HeroLayout,
    mode: HeroMode,
    modifier: Modifier = Modifier,
    showProgress: Boolean = false,
    /** The buttons, under the text and 20dp from it. They keep their place (and focus) in every state. */
    actions: @Composable ColumnScope.() -> Unit = {},
    /** The focused hero's trailer, behind the still backdrop until its first frame renders. */
    trailer: @Composable BoxScope.(onVideoVisible: (Boolean) -> Unit) -> Unit = {},
    footer: @Composable BoxScope.(shown: HeroContent) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val transition = rememberBackdropTransition(content)
    var trailerVisible by remember { mutableStateOf(false) }
    val stillAlpha by animateFloatAsState(
        targetValue = if (trailerVisible) 0f else 1f,
        animationSpec = ownTvTween(IMAGE_FADE_MS),
    )
    val fading = Modifier.graphicsLayer {
        alpha = transition.wordsAlpha.value
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val textWidth = heroTextWidth(maxWidth)
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        val rowTop = layout.rowTop(mode).dp
        trailer { trailerVisible = it }
        StillBackdropLayers(
            picture = transition.picture,
            incoming = transition.incoming,
            pictureAlpha = { transition.pictureAlpha.value },
            stillAlpha = { stillAlpha },
            background = colors.background,
            onLoaded = { transition.loaded = it },
        )
        Box(Modifier.fillMaxSize().heroBackdropScrim(colors.background, textWidth, rowTop))
        val browsing = mode == HeroMode.Browse
        // One block anchored to the hero image's lower edge: growing it (the overview, the second button)
        // pushes everything above it up and leaves what is below where it is. State 3 hugs the lifted row.
        val bottom by animateDpAsState(layout.contentBottom(mode).dp, ownTvTween(STATE_MS))
        val collapse by animateFloatAsState(if (browsing) 1f else 0f, ownTvTween(STATE_MS))
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = bottom)
                .width(textWidth),
            horizontalAlignment = Alignment.Start,
        ) {
            HeroText(
                content = transition.words,
                mode = mode,
                overviewLines = layout.overviewLines(mode),
                titleSlot = layout.titleSlot.dp,
                logoMaxWidth = pageWidth * HERO_LOGO_WIDTH_FRACTION,
                ageRatingInFacts = browsing,
                progress = transition.words.progress.takeIf { showProgress },
                modifier = Modifier.fillMaxWidth().then(fading),
            )
            // Takes no room in state 3 but stays composed, so Up from the first row still lands on Play.
            Column(
                Modifier.layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, (placeable.height * (1f - collapse)).roundToInt()) { placeable.place(0, 0) }
                },
            ) {
                Spacer(Modifier.height(spacing.heroOverviewToButtons))
                actions()
            }
        }
        // Prime style: in states 1 and 2 the age rating sits at the hero's lower end corner, on the dots' centre line.
        val ageAlpha by animateFloatAsState(if (browsing) 0f else 1f, ownTvTween(STATE_MS))
        val age = ageTierOf(transition.words.ageRating)
        if (age != null) {
            val boxHeight = ratingLineHeight()
            AgeRatingBox(
                age,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = spacing.tvSafeHorizontal, bottom = layout.dotsBottom.dp + HERO_DOTS_SIZE / 2 - boxHeight / 2)
                    .graphicsLayer { alpha = ageAlpha * transition.wordsAlpha.value },
            )
        }
        footer(transition.words)
    }
}

@Composable
internal fun StillBackdropLayers(
    picture: Picture,
    incoming: Picture?,
    pictureAlpha: () -> Float,
    stillAlpha: () -> Float,
    background: Color,
    onLoaded: (Picture) -> Unit,
) {
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = stillAlpha() }) {
        listOfNotNull(picture, incoming).distinct().forEach { layer ->
            key(layer) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = if (layer == picture) 1f else pictureAlpha() }
                        .background(background),
                ) {
                    if (layer.image != null) {
                        BackdropImage(
                            image = layer.image,
                            topCrop = layer.topCrop,
                            fallback = layer.fallback,
                            onLoaded = { onLoaded(layer) },
                        )
                    }
                }
            }
        }
    }
}

/** Subtle feathered GPU radial glow behind TMDB PNG title logos so dark-ink marks stay legible. */
fun Modifier.monoLogoContrastHalo(glowColor: Color): Modifier = drawBehind {
    val center = Offset(size.width / 2f, size.height / 2f)
    val radius = maxOf(size.width, size.height) * 0.58f
    if (radius > 0f) {
        scale(scaleX = 1.45f, scaleY = 1.7f, pivot = center) {
            drawCircle(
                brush = Brush.radialGradient(
                    0.0f to glowColor.copy(alpha = 0.26f),
                    0.42f to glowColor.copy(alpha = 0.14f),
                    0.74f to glowColor.copy(alpha = 0.04f),
                    1.0f to Color.Transparent,
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )
        }
    }
}

@Composable
private fun HeroText(
    content: HeroContent,
    mode: HeroMode,
    overviewLines: Int,
    titleSlot: Dp,
    logoMaxWidth: Dp,
    ageRatingInFacts: Boolean,
    progress: Float?,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    // Collapse whitespace/newlines so MonoText's FSI/PDI isolate covers the whole synopsis.
    val synopsis = remember(content.description) { collapseWhitespace(content.description) }
    val holdOverview = content.holdRoom && mode == HeroMode.Browse
    val showOverview = mode != HeroMode.Compact && overviewLines > 0 && (synopsis.isNotBlank() || holdOverview)
    // The text of the last state with an overview stays while the overview slides out.
    var lastLines by remember { mutableIntStateOf(overviewLines.coerceAtLeast(1)) }
    if (overviewLines > 0) lastLines = overviewLines
    Column(modifier, horizontalAlignment = Alignment.Start) {
        HeroTitleAndFacts(content, titleSlot, logoMaxWidth, cardFocus = ageRatingInFacts)
        AnimatedVisibility(
            visible = showOverview,
            enter = fadeIn(ownTvTween(STATE_MS)) + slideInVertically(ownTvTween(STATE_MS)) { it / 3 } +
                expandVertically(ownTvTween(STATE_MS), expandFrom = Alignment.Bottom),
            exit = fadeOut(ownTvTween(STATE_MS)) + slideOutVertically(ownTvTween(STATE_MS)) { it / 3 } +
                shrinkVertically(ownTvTween(STATE_MS), shrinkTowards = Alignment.Bottom),
        ) {
            Column {
                Spacer(Modifier.height(spacing.heroFactsToOverview))
                HeroBodyText(synopsis, maxLines = lastLines, minLines = if (holdOverview) lastLines else 1)
            }
        }
        if (mode == HeroMode.Browse) {
            Spacer(Modifier.height(HERO_PROGRESS_TOP_GAP))
            Box(Modifier.height(HERO_PROGRESS_HEIGHT)) { if (progress != null) MonoProgressBar(progress, Modifier.width(HERO_PROGRESS_WIDTH), HERO_PROGRESS_HEIGHT) }
        }
    }
}

@Composable
internal fun HeroHeading(
    title: String,
    logo: Any?,
    titleLines: Int,
    slot: Dp,
    logoMaxWidth: Dp,
    onLogoError: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val hasLogo = logo != null && (logo as? String)?.isBlank() != true
    val picture = rememberFirstScreenPicture(if (hasLogo) logo else null)
    // A fixed slot, so the 40dp under the tab bar never shrinks: logos and titles sit at its bottom start.
    Box(Modifier.fillMaxWidth().height(slot), contentAlignment = Alignment.BottomStart) {
    if (hasLogo) {
        val context = LocalContext.current
        val logoRequest = remember(context, logo) { heroLogoRequest(context, logo) }
        Box(
            modifier = Modifier.monoLogoContrastHalo(colors.onBackground),
            contentAlignment = Alignment.BottomStart,
        ) {
            AsyncImage(
                model = logoRequest,
                contentDescription = title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.BottomStart,
                onSuccess = { picture?.done() },
                onError = {
                    picture?.done()
                    onLogoError()
                },
                modifier = Modifier
                    .widthIn(max = logoMaxWidth)
                    .heightIn(max = slot),
            )
        }
    } else {
        // One line high in every state: a longer title shrinks (down to 0.75x) before it is cut off.
        var shrink by remember(title) { mutableFloatStateOf(1f) }
        MonoText(
            title,
            modifier = Modifier.fillMaxWidth(),
            style = typography.title.copy(
                fontSize = typography.title.fontSize * HERO_TITLE_SCALE * shrink,
                lineHeight = typography.title.lineHeight * HERO_TITLE_SCALE,
            ),
            onTextLayout = {
                if (it.didOverflowWidth && shrink > HERO_TITLE_MIN_SHRINK) {
                    shrink = (shrink - 0.05f).coerceAtLeast(HERO_TITLE_MIN_SHRINK)
                }
            },
            maxLines = titleLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
    }
}

private fun heroLogoRequest(context: Context, logo: Any?): ImageRequest {
    if (logo is ImageRequest) {
        val existing = logo.transformations
        val updated = if (DarkLogoTransformation in existing) existing else existing + DarkLogoTransformation
        return logo.newBuilder(context)
            .allowHardware(false)
            .transformations(updated)
            .build()
    }
    return ImageRequest.Builder(context)
        .data(logo)
        .allowHardware(false)
        .transformations(DarkLogoTransformation)
        .build()
}

internal fun collapseWhitespace(raw: String?): String {
    if (raw.isNullOrBlank()) return String()
    val out = StringBuilder(raw.length)
    var inSpace = true
    for (ch in raw) {
        if (ch.isWhitespace()) {
            if (!inSpace) {
                out.append(' ')
                inSpace = true
            }
        } else {
            out.append(ch)
            inSpace = false
        }
    }
    return out.toString().trimEnd()
}

/**
 * A portrait poster filling the screen's width would be blown up to 1920 x 2880 while decoding, for about a
 * second. It keeps its own size instead and the GPU stretches it when drawing: the same picture.
 */
internal fun backdropPrecision(portrait: Boolean): Precision = if (portrait) Precision.INEXACT else Precision.EXACT

/** The static backdrop image (or TopCenter-cropped poster fallback), decoded at screen size. */
@Composable
private fun BackdropImage(
    image: Any,
    topCrop: Boolean,
    fallback: Any?,
    onLoaded: () -> Unit,
) {
    val context = LocalContext.current
    var useFallback by remember(image, fallback) { mutableStateOf(false) }
    val hasFallback = fallback != null && fallback != image
    val activeImage = if (useFallback && hasFallback) fallback else image
    val activeTopCrop = topCrop || (useFallback && hasFallback)
    val picture = rememberFirstScreenPicture(activeImage)
    val request = remember(activeImage, activeTopCrop, context) {
        ImageRequest.Builder(context)
            .data(activeImage)
            .crossfade(false)
            .precision(backdropPrecision(activeTopCrop))
            // Screen-sized pictures: only the ones on screen are kept.
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = if (activeTopCrop) Alignment.TopCenter else Alignment.Center,
        onSuccess = {
            picture?.done()
            onLoaded()
        },
        onError = {
            if (!useFallback && hasFallback) {
                useFallback = true
            } else {
                picture?.done()
                onLoaded()
            }
        },
        modifier = Modifier.fillMaxSize(),
    )
}

/**
 * Crisp directional scrim drawn above both the static backdrop and the inline trailer. Keeps the
 * open artwork side vibrant (0% wash) while holding >= 4.5:1 contrast behind text and rows.
 */
@Composable
internal fun Modifier.heroBackdropScrim(page: Color, textWidth: Dp, rowTop: Dp): Modifier {
    val safe = MonoThemeTokens.spacing.tvSafeHorizontal
    val scrimEdge = DARK_CINEMATIC_SCRIM
    return drawWithCache {
        val rtl = layoutDirection == LayoutDirection.Rtl
        val textMid = ((safe + textWidth * 0.45f).toPx() / size.width).coerceIn(0.18f, 0.55f)
        val textEnd = ((safe + textWidth).toPx() / size.width).coerceIn(textMid + 0.08f, 0.85f)
        val fadeEnd = (textEnd + ((1f - textEnd) * 0.40f).coerceAtMost(0.16f)).coerceAtMost(1f)
        val top = Brush.verticalGradient(
            0f to scrimEdge.copy(alpha = 0.55f),
            0.18f to scrimEdge.copy(alpha = 0f),
        )
        val side = Brush.horizontalGradient(
            0f to page.copy(alpha = 0.94f),
            textMid to scrimEdge.copy(alpha = HeroScrim.SIDE),
            textEnd to scrimEdge.copy(alpha = 0.46f),
            fadeEnd to scrimEdge.copy(alpha = 0f),
            startX = if (rtl) size.width else 0f,
            endX = if (rtl) 0f else size.width,
        )
        val row = (rowTop.toPx() / size.height).coerceIn(0.25f, 0.9f)
        val bottom = Brush.verticalGradient(
            (row - 0.14f).coerceAtLeast(0f) to scrimEdge.copy(alpha = 0f),
            (row - 0.06f).coerceAtLeast(0f) to scrimEdge.copy(alpha = 0.48f),
            row to page.copy(alpha = HeroScrim.BOTTOM),
            (row + 0.12f).coerceAtMost(1f) to page.copy(alpha = 0.96f),
            1f to page.copy(alpha = 0.98f),
        )
        onDrawBehind {
            drawRect(top)
            drawRect(side)
            drawRect(bottom)
        }
    }
}
