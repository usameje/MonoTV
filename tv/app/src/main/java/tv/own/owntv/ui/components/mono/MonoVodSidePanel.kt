package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val SLIDE_MS = 220
private val PRIMARY_KEYS = listOf("tmdb_details", "favourite", "hide", "delete_subtitles")

/**
 * The panel's two pages: the few actions on the first, in their fixed order, and everything else
 * behind "More options". A disabled primary action is left out altogether.
 */
internal fun splitPanelActions(actions: List<MenuAction>, disabled: Set<String>): Pair<List<MenuAction>, List<MenuAction>> {
    val primary = PRIMARY_KEYS.mapNotNull { key -> actions.firstOrNull { it.key == key && key !in disabled } }
    return primary to actions.filterNot { it.key in PRIMARY_KEYS }
}

/** Hold-OK options of a movie or series: a panel sliding in from the end edge over a dimmed page. */
@Composable
fun MonoVodSidePanel(
    title: String,
    menu: ContentMenu,
    actions: List<MenuAction>,
    disabled: Set<String>,
    onDismiss: () -> Unit,
) {
    val (primary, rest) = splitPanelActions(actions, disabled)
    val more = arranged(menu, rest).actions
    var showMore by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val slide = remember { Animatable(1f) }
    val spec = ownTvTween<Float>(SLIDE_MS)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    LaunchedEffect(Unit) { slide.animateTo(0f, spec) }
    LaunchedEffect(showMore) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    val back = { if (showMore) showMore = false else onDismiss() }
    BackHandler { back() }
    OwnTVPopup(onDismissRequest = back, stageLayout = true, stageScaled = false) {
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        Box(
            Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            Column(
                Modifier
                    .width(320.dp)
                    .fillMaxHeight()
                    .graphicsLayer { translationX = size.width * slide.value * if (rtl) -1f else 1f }
                    .background(colors.popupSurface)
                    .padding(horizontal = spacing.lg, vertical = spacing.tvSafeVertical)
                    .verticalScroll(rememberScrollState())
                    .trapAllFocusExit()
                    .focusGroup(),
            ) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.heading,
                    color = colors.onBackground,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = spacing.md, end = spacing.md, bottom = spacing.lg),
                )
                PanelPage(if (showMore) more else primary, disabled, focus)
                if (!showMore && more.isNotEmpty()) {
                    MonoMenuItem(
                        text = stringResource(R.string.browse_more_options),
                        icon = OwnTVIcon.LIST,
                        onClick = { showMore = true },
                    )
                }
            }
        }
    }
}

/** One page of actions; the first one that works takes the focus. */
@Composable
private fun PanelPage(actions: List<MenuAction>, disabled: Set<String>, focus: FocusRequester) {
    val first = actions.firstOrNull { it.key !in disabled }?.key
    actions.forEach { action ->
        MonoMenuItem(
            text = action.label,
            icon = action.icon,
            enabled = action.key !in disabled,
            onClick = action.onClick,
            modifier = if (action.key == first) Modifier.focusRequester(focus) else Modifier,
        )
    }
}
