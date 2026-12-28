package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The pills of the player's two panels. A remote shortcut opens some of them directly. */
internal enum class PlayerPill { SUBTITLES, AUDIO, STYLE, SYNC, SOURCES, FAVORITE, SPEED, QUALITY, ASPECT, RECORD, SLEEP }

/** One pill of a player panel. OK runs [onClick], or opens [list] right above the pill; the list calls `close` to go back. */
internal class PanelPill(
    val id: PlayerPill,
    val label: String,
    val value: String,
    val icon: OwnTVIcon,
    val iconFilled: Boolean = false,
    val onClick: (() -> Unit)? = null,
    val list: (@Composable (close: () -> Unit) -> Unit)? = null,
)

/** Where a pill stands in the row, in pixels from the row's left edge. */
internal data class PillSpan(val left: Int, val width: Int)

/** The list's left edge: level with the pill's starting side, pushed back inside the row when it would run out of it. */
internal fun pillListLeft(pill: PillSpan, listWidth: Int, rowWidth: Int, rtl: Boolean): Int {
    val left = if (rtl) pill.left + pill.width - listWidth else pill.left
    return left.coerceIn(0, (rowWidth - listWidth).coerceAtLeast(0))
}

/** Asks for the focus until it lands: the row or the list may still be on its way to the screen. */
internal suspend fun FocusRequester.requestWhenReady() {
    repeat(6) {
        withFrameNanos { }
        if (runCatching { requestFocus() }.getOrDefault(false)) return
        delay(30)
    }
}

/**
 * The one small panel of the player: a row of pills at the bottom of the video. The list of the pill that is open
 * stands right above it, one list at a time. Back closes the list and returns to its pill, then closes the panel.
 *
 * [startOpen] is the pill whose list is already open when a remote shortcut asks for it. [aboveList] is drawn over
 * the open list, with that pill's id.
 */
@Composable
internal fun PlayerPillPanel(
    pills: List<PanelPill>,
    onDismiss: () -> Unit,
    startOpen: PlayerPill? = null,
    aboveList: @Composable (openId: PlayerPill?) -> Unit = {},
) {
    var openId by remember { mutableStateOf(startOpen) }
    var focusId by remember { mutableStateOf(startOpen) }
    val requesters = remember { PlayerPill.entries.associateWith { FocusRequester() } }
    val spans = remember { mutableStateMapOf<PlayerPill, PillSpan>() }
    val open = pills.firstOrNull { it.id == openId && it.list != null }
    val close = { openId = null }

    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    OwnTVPopup(onDismissRequest = { if (open != null) close() else onDismiss() }, stageLayout = true, stageScaled = false) {
        BackHandler { if (open != null) close() else onDismiss() }
        LaunchedEffect(open == null) {
            if (open == null) {
                val target = pills.firstOrNull { it.id == focusId } ?: pills.firstOrNull() ?: return@LaunchedEffect
                requesters.getValue(target.id).requestWhenReady()
            }
        }
        Box(Modifier.fillMaxSize().longPressMenuGuard()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = 24.dp, bottom = spacing.tvSafeVertical),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                aboveList(open?.id)
                if (open != null) {
                    // The rest of the height, so the pills never lose theirs to a long list.
                    Box(Modifier.weight(1f, fill = false).fillMaxWidth().aboveThePill(spans[open.id])) {
                        key(open.id) { open.list?.invoke(close) }
                    }
                }
                Row(
                    // The open list stands outside the row, so focus must be able to leave the row for it.
                    modifier = Modifier
                        .zIndex(-1f)
                        .fillMaxWidth()
                        .playerBottomScrim(
                            palette = palette,
                            solidFrom = 0.dp,
                            fade = 100.dp,
                            bleedX = spacing.tvSafeHorizontal,
                            bleedBottom = spacing.tvSafeVertical,
                        )
                        .then(if (open == null) Modifier.trapAllFocusExit() else Modifier)
                        .focusGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    pills.forEach { pill ->
                        key(pill.id) {
                            BottomBarSelectorPill(
                                label = pill.label,
                                value = pill.value,
                                icon = pill.icon,
                                iconFilled = pill.iconFilled,
                                expanded = pill.id == open?.id,
                                onClick = {
                                    focusId = pill.id
                                    if (pill.list != null) openId = pill.id else pill.onClick?.invoke()
                                },
                                modifier = Modifier
                                    .weight(1f, fill = false)
                                    .onPlaced { spans[pill.id] = PillSpan(it.positionInParent().x.toInt(), it.size.width) }
                                    .focusRequester(requesters.getValue(pill.id)),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Modifier.aboveThePill(pill: PillSpan?): Modifier {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return layout { measurable, constraints ->
        val list = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.maxWidth
        layout(width, list.height) {
            list.place(pillListLeft(pill ?: PillSpan(if (rtl) width else 0, 0), list.width, width, rtl), 0)
        }
    }
}
