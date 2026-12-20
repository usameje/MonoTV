package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.widthIn
import tv.own.owntv.ui.theme.ownTvTween
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

private const val SLIDE_MS = 8_000L
private const val REST_MS = 300L
private const val MAX_SLIDES = 7
private val HERO_BUTTON_ICON_SIZE = 18.dp
private val HERO_ICON_STROKE = 2.0.dp
private const val HERO_BUTTON_FOCUS_SCALE = 1.06f

/**
 * The top of a [HeroPage]. Idle (the top bar has focus) it is compact: title and metadata, the Play
 * button alone, over the row and its peek. Focused on the hero's buttons it is expanded: the synopsis
 * and two equal-width buttons, Play above Details. While a row has focus it is an info panel for the
 * card focus has rested on.
 *
 * Slides advance every 8 seconds, but not while a button has focus, in browse mode, in the background or
 * with animations off. Pressing past either button moves a slide and leaves focus on Play.
 */
@Composable
fun HeroCarousel(
    slides: List<HeroContent>,
    state: HeroPageState,
    playLabel: String,
    onPlay: (HeroContent) -> Unit,
    detailsLabel: String,
    onDetails: (HeroContent) -> Unit,
    modifier: Modifier = Modifier,
    onSlideChanged: ((Int) -> Unit)? = null,
    /** One trailer key per slide (best first), or null when the slide has none. */
    trailerKeys: List<String?> = emptyList(),
    /** False while playback covers the shell or a full-bleed overlay sits over it. */
    trailerAllowed: Boolean = true,
) {
    val pages = remember(slides) { slides.take(MAX_SLIDES) }
    if (pages.isEmpty()) return
    var index by rememberSaveable { mutableIntStateOf(0) }
    val slide = index.coerceIn(pages.indices)
    LaunchedEffect(slide) { onSlideChanged?.invoke(slide) }
    var onButtons by remember { mutableStateOf(false) }
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val running = pages.size > 1 && !state.browsing && !onButtons && animationsOn &&
        lifecycle.isAtLeast(Lifecycle.State.RESUMED)
    LaunchedEffect(running, slide) {
        if (running) {
            delay(SLIDE_MS)
            index = (slide + 1) % pages.size
        }
    }
    // The card focus has rested on: moving quickly along a row changes nothing.
    var rested by remember { mutableStateOf<HeroContent?>(null) }
    LaunchedEffect(state.card, state.browsing) {
        if (!state.browsing) {
            rested = null
        } else {
            delay(REST_MS)
            rested = state.card
        }
    }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    // The buttons are stacked, so Left and Right from either one turn the slide: towards the
    // carousel's end advances, mirrored in RTL. Focus stays on Play.
    fun Modifier.turnsSlides() = onPreviewKeyEvent {
        if (pages.size < 2 || (it.key != Key.DirectionLeft && it.key != Key.DirectionRight)) {
            return@onPreviewKeyEvent false
        }
        if (it.type == KeyEventType.KeyDown) {
            val towardsNext = if (rtl) Key.DirectionLeft else Key.DirectionRight
            val delta = if (it.key == towardsNext) 1 else -1
            index = (slide + delta + pages.size) % pages.size
            runCatching { state.play.requestFocus() }
        }
        true
    }
    val mode = state.mode
    val layout = LocalHeroLayout.current
    val spacing = MonoThemeTokens.spacing
    // Bumped on Play/Details: the trailer's timer resets even when the action opens nothing.
    var actionStamp by remember { mutableIntStateOf(0) }
    // The trailer is armed only in the expanded state: focused hero, no player, no overlay, and the
    // slide has a key. Every other state leaves the still backdrop.
    val trailerKey = trailerKeys.getOrNull(slide)
    val trailerArmed = mode == HeroMode.Expanded && trailerAllowed &&
        lifecycle.isAtLeast(Lifecycle.State.RESUMED) &&
        !trailerKey.isNullOrBlank()
    BoxWithConstraints(modifier) {
        // Captured before the `trailer`/`footer` lambdas: the constraints scope is not their receiver.
        val pageWidth = maxWidth
        val trailerKeyAt = trailerKey
        val trailerArmedAt = trailerArmed
        val actionStampAt = actionStamp
        BackdropHero(
            rested ?: pages[slide],
            layout = layout,
            mode = mode,
            showProgress = mode == HeroMode.Browse,
            trailer = { onVideoVisible ->
                HeroTrailer(
                    videoKey = trailerKeyAt.orEmpty(),
                    armed = trailerArmedAt,
                    resetToken = actionStampAt,
                    onVideoVisibleChanged = onVideoVisible,
                    modifier = Modifier.width(pageWidth).fillMaxHeight(),
                )
            },
            actions = {
                BrowseFade(state) {
                    ButtonBlock(
                        mode = mode,
                        state = state,
                        spacing = spacing,
                        turnsSlides = Modifier.let {
                            if (pages.size >= 2) {
                                it.onPreviewKeyEvent { e ->
                                    val towardsNext = if (rtl) Key.DirectionLeft else Key.DirectionRight
                                    if (e.type == KeyEventType.KeyDown &&
                                        (e.key == Key.DirectionLeft || e.key == Key.DirectionRight)
                                    ) {
                                        val delta = if (e.key == towardsNext) 1 else -1
                                        index = (slide + delta + pages.size) % pages.size
                                        runCatching { state.play.requestFocus() }
                                        true
                                    } else {
                                        false
                                    }
                                }
                            } else {
                                it
                            }
                        },
                        playLabel = playLabel,
                        detailsLabel = detailsLabel,
                        onPlay = { actionStamp += 1; onPlay(rested ?: pages[slide]) },
                        onDetails = { actionStamp += 1; onDetails(rested ?: pages[slide]) },
                        onButtonsChanged = { onButtons = it },
                    )
                }
            },
        )
        if (pages.size > 1) {
            // Centred on the hero image's lower edge, in states 1 and 2 only.
            BrowseFade(
                state,
                Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = layout.dotsBottom.dp),
            ) {
                Box(Modifier.height(HERO_DOTS_SIZE), contentAlignment = Alignment.Center) { Dots(pages.size, slide) }
            }
        }
    }
}

/**
 * The hero's buttons. Play is always the first child, so its focus identity survives the
 * state 1 to 2 switch; Details slides in below only in state 2. The block stays composed in state 3
 * (faded by the caller) so Up from the first row can still land on Play. Compact: 48dp high, content
 * plus 24dp either side, at least 160dp, and both stacked buttons as wide as the wider one.
 */
@Composable
private fun ButtonBlock(
    mode: HeroMode,
    state: HeroPageState,
    spacing: MonoSpacing,
    turnsSlides: Modifier,
    playLabel: String,
    detailsLabel: String,
    onPlay: () -> Unit,
    onDetails: () -> Unit,
    onButtonsChanged: (Boolean) -> Unit,
) {
    // Focus coming from the bar or a row lands on Play, not on the nearer button.
    val group = Modifier
        .focusProperties { onEnter = { runCatching { state.play.requestFocus() } } }
        .onFocusChanged {
            onButtonsChanged(it.hasFocus)
            state.buttonsFocused = it.hasFocus
        }
        .focusGroup()
    // Down from the hero's buttons goes to the first row (or to Details, when it exists); Up from
    // Play goes to the top bar. Left/Right from either button turn the slide (see the caller).
    val toRow = Modifier.focusProperties { down = state.firstRow }
    val toDetails = Modifier.focusProperties { down = if (mode == HeroMode.Expanded) state.details else state.firstRow }
    val toPlay = Modifier.focusProperties { up = state.play }
    val toBar = Modifier.focusProperties { up = state.selectedTab }
    val fill = Modifier.fillMaxWidth().height(HERO_BUTTON_HEIGHT)
    // One step under the regular button label (13sp instead of 14sp).
    val labelStyle = MonoThemeTokens.typography.meta.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
    Column(
        group.widthIn(min = HERO_BUTTON_MIN_WIDTH).width(IntrinsicSize.Max),
        horizontalAlignment = Alignment.Start,
    ) {
        PillButton(
            playLabel,
            onPlay,
            fill
                .then(toBar)
                .then(toDetails)
                .then(Modifier.focusRequester(state.play))
                .then(turnsSlides),
            primary = true,
            leadingIcon = { HeroPlayOutlineIcon(it) },
            alignStart = true,
            horizontalPadding = HERO_BUTTON_H_PADDING,
            labelStyle = labelStyle,
            focusScale = HERO_BUTTON_FOCUS_SCALE,
        )
        val animate = ownTvTween<Float>(200)
        AnimatedVisibility(
            visible = mode == HeroMode.Expanded,
            enter = fadeIn(animate) + slideInVertically(ownTvTween(200)) { it / 2 } + expandVertically(ownTvTween(200)),
            exit = fadeOut(animate) + slideOutVertically(ownTvTween(200)) { it / 2 } + shrinkVertically(ownTvTween(200)),
        ) {
            Column {
                Spacer(Modifier.height(spacing.heroButtonsGap))
                PillButton(
                    detailsLabel,
                    onDetails,
                    fill
                        .then(Modifier.focusRequester(state.details))
                        .then(toPlay)
                        .then(toRow)
                        .then(turnsSlides),
                    leadingIcon = { HeroInfoOutlineIcon(it) },
                    alignStart = true,
                    horizontalPadding = HERO_BUTTON_H_PADDING,
            labelStyle = labelStyle,
            focusScale = HERO_BUTTON_FOCUS_SCALE,
                    outlined = true,
                )
            }
        }
    }
}

/** Soft-cornered play outline matching the top bar's 2.0dp rounded monochrome icon stroke. */
@Composable
private fun HeroPlayOutlineIcon(color: Color) {
    val triangle = remember {
        Path().apply {
            moveTo(6.6f, 5.9f)
            quadraticTo(6.6f, 3.8f, 8.38f, 4.91f)
            lineTo(18.02f, 10.89f)
            quadraticTo(19.8f, 12.0f, 18.02f, 13.11f)
            lineTo(8.38f, 19.09f)
            quadraticTo(6.6f, 20.2f, 6.6f, 18.1f)
            close()
        }
    }
    Canvas(Modifier.size(HERO_BUTTON_ICON_SIZE)) {
        val unit = size.minDimension / 24f
        scale(unit, unit, pivot = Offset.Zero) {
            drawPath(
                path = triangle,
                color = color,
                style = Stroke(HERO_ICON_STROKE.toPx() / unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

/** Info-circle `(i)` outline matching the top bar's 2.0dp rounded monochrome icon stroke. */
@Composable
private fun HeroInfoOutlineIcon(color: Color) {
    Canvas(Modifier.size(HERO_BUTTON_ICON_SIZE)) {
        val unit = size.minDimension / 24f
        val strokeWidth = HERO_ICON_STROKE.toPx() / unit
        val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(unit, unit, pivot = Offset.Zero) {
            drawCircle(color = color, radius = 9.2f, center = Offset(12f, 12f), style = stroke)
            drawLine(color, Offset(12f, 11.4f), Offset(12f, 16.4f), strokeWidth = strokeWidth, cap = StrokeCap.Round)
            drawLine(color, Offset(12f, 7.6f), Offset(12f, 7.65f), strokeWidth = strokeWidth, cap = StrokeCap.Round)
        }
    }
}

/** Small dots, the current one a short accent pill. Not focusable. */
@Composable
private fun Dots(count: Int, current: Int) {
    val colors = MonoThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        repeat(count) {
            Box(
                Modifier
                    .size(width = if (it == current) 16.dp else 6.dp, height = 6.dp)
                    .background(if (it == current) colors.accent else colors.onSurfaceMuted, MonoThemeTokens.shapes.pill),
            )
        }
    }
}
