package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.ToastMessage
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.StageColors

internal const val MONO_TOAST_TAG = "monoToast"
private val SLIDE = 12.dp
private val MAX_WIDTH = 480.dp
private val ICON_SIZE = 24.dp
private val ARROW_SIZE = 16.dp
private val ARROW_LINE = 2.dp

/** Messages are one or two lines; a failure the player explains in full may take more, and is never cut. */
private const val MAX_LINES = 12

/** Stands in for the tab bar's height until the bar was drawn once (a start in the player, the profile gate). */
private val TAB_BAR_HEIGHT = 40.dp

/** The app's one toast, for the top of the app: keeps its time and draws it over the page. */
@Composable
fun MonoToastHost(state: InAppToastState) {
    LaunchedEffect(state) { state.run() }
    MonoToastLayer(state, popup = null)
}

/**
 * Draws the app's toast when [popup] is the topmost window (null: the page). At the top corner of the end
 * side, under the tab bar and under whatever else stands there (`keepsToastBelow`). It fades and slides
 * (`graphicsLayer` only) and never takes focus.
 */
@Composable
internal fun MonoToastLayer(state: InAppToastState, popup: Any?) {
    val message = state.shown ?: return
    if (!state.drawsIn(popup)) return
    val spacing = MonoThemeTokens.spacing
    val density = LocalDensity.current
    val top = with(density) {
        val bar = state.tabBarHeightPx.toFloat().takeIf { it > 0f } ?: TAB_BAR_HEIGHT.toPx()
        maxOf(spacing.tvSafeVertical.toPx() + bar, state.lowestEdge()) + spacing.sm.toPx()
    }
    // What stands above it can come and go while it shows (the player's controls): it glides, never jumps.
    val y by animateFloatAsState(top)
    val slidePx = with(density) { SLIDE.toPx() }
    Box(Modifier.fillMaxSize().padding(end = spacing.tvSafeHorizontal), contentAlignment = Alignment.TopEnd) {
        ToastCard(
            message,
            Modifier.graphicsLayer {
                alpha = state.progress.value
                translationY = y - (1f - state.progress.value) * slidePx
            }.testTag(MONO_TOAST_TAG),
        )
    }
}

@Composable
private fun ToastCard(message: ToastMessage, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.medium
    val (icon, tint) = when (message.kind) {
        ToastKind.INFO -> OwnTVIcon.INFO to colors.onBackground
        ToastKind.ERROR -> OwnTVIcon.WARNING to colors.error
        ToastKind.SUCCESS -> OwnTVIcon.CHECK to StageColors.Ink
    }
    Row(
        modifier = modifier.widthIn(max = MAX_WIDTH)
            // Solid: it stands over buttons and text, which must not show through its own.
            .background(colors.surface, shape)
            .border(Dp.Hairline, colors.popupBorder, shape)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        // Beside the first line, however many follow.
        val firstLine = with(LocalDensity.current) { textStyle().lineHeight.toDp() }
        OwnTVIcon(icon, tint, Modifier.size(ICON_SIZE))
        Column(Modifier.padding(top = ((ICON_SIZE - firstLine) / 2).coerceAtLeast(0.dp)), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
            MonoText(
                text = message.text,
                style = textStyle(),
                color = colors.onBackground,
                maxLines = MAX_LINES,
                overflow = TextOverflow.Ellipsis,
            )
            if (message.details.isNotEmpty()) {
                SmallLine(message.details) { MonoText(text = "·", style = smallStyle(), color = colors.onSurfaceMuted) }
            }
            if (message.path.isNotEmpty()) SmallLine(message.path) { PathArrow() }
        }
    }
}

/** The menus' text size in a light weight: a message is read in passing. */
@Composable
private fun textStyle() = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.Normal)

/** The path and the details under the message: smaller than it in every language. */
@Composable
private fun smallStyle() = MonoThemeTokens.typography.meta.copy(fontSize = 12.sp, lineHeight = 18.sp)

/** [parts] with a [mark] between them. A new line starts with its mark, and no part is broken. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmallLine(parts: List<String>, mark: @Composable () -> Unit) {
    val gap = MonoThemeTokens.spacing.xs
    FlowRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
        parts.forEachIndexed { i, part ->
            Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
                if (i > 0) mark()
                // The no-break space in "8.1 ألف" is measured narrower than it is drawn, and would break the line.
                MonoText(text = part.replace('\u00A0', ' '), style = smallStyle(), color = MonoThemeTokens.colors.onSurfaceMuted)
            }
        }
    }
}

/** "Settings › Content › Customize": points the way the page is read. */
@Composable
private fun PathArrow() {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    OwnTVIcon(
        OwnTVIcon.CHEVRON, MonoThemeTokens.colors.onBackground,
        Modifier.size(ARROW_SIZE).graphicsLayer { rotationZ = if (rtl) 180f else 0f },
        strokeWidth = ARROW_LINE,
    )
}
