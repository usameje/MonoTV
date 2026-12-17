package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.delay
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

private const val SLIDE_MS = 8_000L
private const val REST_MS = 300L
private const val MAX_SLIDES = 7

/**
 * The top of a [HeroPage]. In featured mode it shows the [slides] with Play and Details; while a row has
 * focus it is an info panel for the card focus has rested on.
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
    fun Modifier.turnsSlide(toEnd: Boolean) = onPreviewKeyEvent {
        val towards = if (toEnd != rtl) Key.DirectionRight else Key.DirectionLeft
        if (it.key != towards || pages.size < 2) return@onPreviewKeyEvent false
        if (it.type == KeyEventType.KeyDown) {
            index = (slide + if (toEnd) 1 else pages.size - 1) % pages.size
            runCatching { state.play.requestFocus() }
        }
        true
    }
    val spacing = MonoThemeTokens.spacing
    val layout = LocalHeroLayout.current
    Box(modifier) {
        BackdropHero(
            rested ?: pages[slide],
            textBottom = (if (state.browsing) layout.textBottomBrowse else layout.textBottomFeatured).dp,
            rowTop = layout.rowTop.dp,
            titleLines = layout.titleLines,
            descriptionLines = layout.descriptionLines,
            showProgress = state.browsing,
        ) { shown ->
            BrowseFade(
                state,
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = spacing.tvSafeHorizontal, bottom = layout.buttonsBottom.dp),
            ) {
                Row(
                    Modifier
                        // Focus coming from the bar or a row lands on Play, not on the nearer button.
                        .focusProperties { onEnter = { runCatching { state.play.requestFocus() } } }
                        .onFocusChanged { onButtons = it.hasFocus }
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                ) {
                    // A hidden row lies behind the buttons, where a search downwards would not look.
                    val buttonNav = Modifier.focusProperties {
                        up = state.selectedTab
                        if (layout.rowHiddenWhenFeatured) down = state.firstRow
                    }
                    PillButton(
                        playLabel,
                        { onPlay(shown) },
                        buttonNav.focusRequester(state.play).turnsSlide(toEnd = false),
                        primary = true,
                    )
                    PillButton(detailsLabel, { onDetails(shown) }, buttonNav.turnsSlide(toEnd = true))
                }
            }
        }
        if (pages.size > 1) {
            // Level with the middle of the buttons, at the far end.
            val buttonHeight = with(LocalDensity.current) {
                MonoThemeTokens.typography.button.lineHeight.toDp()
            } + spacing.sm * 2
            BrowseFade(
                state,
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = spacing.tvSafeHorizontal, bottom = layout.buttonsBottom.dp),
            ) {
                Box(Modifier.height(buttonHeight), contentAlignment = Alignment.Center) { Dots(pages.size, slide) }
            }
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
