package tv.own.owntv.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.StillBackdropLayers
import tv.own.owntv.ui.components.mono.rememberBackdropTransition
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val NOTHING = HeroContent(title = "", backdrop = null)

/** How much of the page's colour lies over the picture: behind the keyboard and its words, behind the results, and once more behind the tabs. */
internal object SearchVeil {
    const val KEYBOARD = 0.96f
    const val RESULTS = 0.66f
    const val TABS = 0.5f
}

/** The picture of the result in [about] over the whole screen, dimmed: there is text or a key nearly everywhere on it. */
@Composable
internal fun SearchBackdrop(about: State<HeroContent?>, keyboard: Dp) {
    val background = MonoThemeTokens.colors.background
    val transition = rememberBackdropTransition(about.value ?: NOTHING)
    Box(Modifier.fillMaxSize().background(background)) {
        StillBackdropLayers(
            picture = transition.picture,
            incoming = transition.incoming,
            pictureAlpha = { transition.pictureAlpha.value },
            stillAlpha = { 1f },
            background = background,
            onLoaded = { transition.loaded = it },
        )
        Box(Modifier.fillMaxSize().searchVeil(background, keyboard))
    }
}

private fun Modifier.searchVeil(page: Color, keyboard: Dp): Modifier = drawWithCache {
    val rtl = layoutDirection == LayoutDirection.Rtl
    val edge = (keyboard.toPx() / size.width).coerceIn(0f, 0.8f)
    val veil = Brush.horizontalGradient(
        0f to page.copy(alpha = SearchVeil.KEYBOARD),
        edge to page.copy(alpha = SearchVeil.KEYBOARD),
        edge + 0.12f to page.copy(alpha = SearchVeil.RESULTS),
        1f to page.copy(alpha = SearchVeil.RESULTS),
        startX = if (rtl) size.width else 0f,
        endX = if (rtl) 0f else size.width,
    )
    val tabs = Brush.verticalGradient(
        0.14f to page.copy(alpha = SearchVeil.TABS),
        0.24f to page.copy(alpha = 0f),
    )
    onDrawBehind {
        drawRect(veil)
        drawRect(tabs)
    }
}
