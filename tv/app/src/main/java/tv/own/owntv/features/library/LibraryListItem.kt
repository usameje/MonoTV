package tv.own.owntv.features.library

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What stands at the end of a row: words, with an icon before them or a bar under them. */
internal data class RowStatus(val text: String? = null, val icon: OwnTVIcon? = null, val progress: Float? = null)

private val PICTURE_WIDTH = 92.dp
private val PICTURE_HEIGHT = 52.dp
private val STATUS_WIDTH = 170.dp
private val STATUS_MAX_WIDTH = 340.dp

/** One row of a Library list: its [picture], a title over a line of facts, and its [status]. White with focus. */
@Composable
internal fun LibraryListItem(
    title: String,
    line: String,
    onClick: () -> Unit,
    onHold: () -> Unit,
    modifier: Modifier = Modifier,
    hint: MonoHint? = null,
    status: RowStatus = RowStatus(),
    picture: @Composable BoxScope.() -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .keyHint(hint)
            .fillMaxWidth()
            .clip(shapes.medium)
            .background(if (focused) colors.focusFill else colors.background.copy(alpha = 0f))
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onHold, onClick = onClick)
            .padding(horizontal = spacing.sm, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(PICTURE_WIDTH, PICTURE_HEIGHT).clip(shapes.small).background(colors.surface), Alignment.Center, content = picture)
        Column(Modifier.weight(1f)) {
            MonoText(title, style = type.label, color = if (focused) colors.onFocus else colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (line.isNotEmpty()) {
                MonoText(line.westernDigits(), style = type.meta, color = if (focused) colors.onFocusMuted else colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Status(status, focused)
    }
}

@Composable
private fun RowScope.Status(status: RowStatus, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val color = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    val words = @Composable {
        status.text?.let { MonoText(it.westernDigits(), style = MonoThemeTokens.typography.meta, color = color, maxLines = 2, overflow = TextOverflow.Ellipsis) }
    }
    if (status.progress != null) {
        Column(Modifier.width(STATUS_WIDTH).padding(end = spacing.sm)) {
            words()
            MonoProgressBar(status.progress, Modifier.padding(top = spacing.xs).fillMaxWidth(), onFocusFill = focused)
        }
    } else if (status.text != null || status.icon != null) {
        Row(Modifier.widthIn(max = STATUS_MAX_WIDTH).padding(end = spacing.sm), Arrangement.spacedBy(spacing.sm), Alignment.CenterVertically) {
            status.icon?.let { OwnTVIcon(it, color, Modifier.size(18.dp)) }
            words()
        }
    }
}
