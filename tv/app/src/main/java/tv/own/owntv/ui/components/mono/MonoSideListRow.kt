package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.features.live.mono.MonoCategoryName
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.LocalOnFocusFill
import tv.own.owntv.ui.shared.components.MonoCountBadge
import tv.own.owntv.ui.shared.components.MonoLabelledName
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A row of [MonoSideList]: a logo and a name on the video, or, with the focus, a white card that also says what is on.
 * [low]: the row of a category list on a page, which keeps its height with the focus, so that the rows stay on the
 * lines of what is beside them. [twoLines] gives a long name a second line.
 */
@Composable
internal fun MonoSideListRow(row: SideListRow, focused: Boolean, modifier: Modifier = Modifier, low: Boolean = false, twoLines: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val ink = if (focused) colors.onFocus else colors.onBackground
    val shape = MonoThemeTokens.shapes.large
    val grown = focused && !low
    val card = when {
        grown -> Modifier.padding(vertical = 6.dp).background(colors.focusFill, shape)
        focused -> Modifier.background(colors.focusFill, shape)
        row.chosen -> Modifier.background(colors.buttonFill, shape)
        else -> Modifier
    }
    Row(
        modifier
            .fillMaxWidth()
            .then(card)
            .heightIn(min = if (grown) 64.dp else 44.dp)
            .padding(horizontal = if (low) 10.dp else ROW_INSET, vertical = if (grown) 10.dp else 4.dp),
        horizontalArrangement = Arrangement.spacedBy(if (low) 8.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (row.channel) {
            ChannelLogoTile(
                logoUrl = row.logoUrl,
                modifier = if (focused) Modifier.size(68.dp, 48.dp) else Modifier.size(40.dp, 28.dp),
                fill = Color.Transparent,
                surface = if (focused) colors.focusFill else colors.background,
            ) {
                OwnTVIcon(OwnTVIcon.LIVE_TV, tint = ink, modifier = Modifier.size(if (focused) 28.dp else 18.dp))
            }
        } else if (row.icon != null) {
            OwnTVIcon(row.icon, tint = ink, modifier = Modifier.size(if (grown) 22.dp else if (low) 18.dp else 16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            val style = MonoThemeTokens.typography.cardTitle.copy(
                fontSize = if (grown) 18.sp else 15.sp,
                lineHeight = if (grown) 23.sp else 20.sp,
                fontWeight = if (focused) FontWeight.Bold else if (row.chosen) FontWeight.SemiBold else FontWeight.Medium,
            )
            if (twoLines) {
                CompositionLocalProvider(LocalOnFocusFill provides focused) {
                    MonoLabelledName(row.name.name.westernDigits(), row.name.detail, style.control(), ink)
                }
            } else {
                MonoCategoryName(label = row.name, style = style, color = ink, onFocusFill = focused)
            }
            if (focused) SideListCardFacts(row, ink)
        }
        if (row.favourite) MonoFavouriteMark(onFocusFill = focused)
        if (row.locked) OwnTVIcon(OwnTVIcon.LOCK, tint = ink, modifier = Modifier.size(14.dp))
        if (row.playing) PlayingMark(ink)
        if (row.checked) OwnTVIcon(OwnTVIcon.CHECK, tint = ink, modifier = Modifier.size(18.dp))
        row.count?.takeIf { it > 0 }?.let { MonoCountBadge(it, focused, lit = row.chosen) }
    }
}

/** Which row of a list on a page has the focus, by its key; null while the focus is elsewhere. */
@Stable
internal class SideListFocus {
    var key by mutableStateOf<Any?>(null)
        private set

    fun changed(row: Any, focused: Boolean) {
        if (focused) key = row else if (key == row) key = null
    }
}

/** How strongly a row of a list on a page shows. Without the focus in the list ([distance] null) all of it is read. */
internal fun pageListAlpha(distance: Int?, chosen: Boolean): Float =
    if (distance == null || chosen) 1f else sideListAlpha(distance).coerceAtLeast(PAGE_LIST_LEAST)

private const val PAGE_LIST_LEAST = 0.5f

/** A low [MonoSideListRow] that takes the focus and answers OK, a held OK and the Menu key. */
@Composable
internal fun MonoSideListItem(
    row: SideListRow,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    twoLines: Boolean,
    alpha: () -> Float,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    MonoSideListRow(
        row = row,
        focused = focused,
        modifier = modifier
            .then(if (row.chosen) Modifier.semantics { selected = true } else Modifier)
            .graphicsLayer { this.alpha = alpha() }
            .onPreviewKeyEvent { e ->
                (e.type == KeyEventType.KeyDown && e.key == Key.Menu).also { if (it) onLongClick() }
            }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick),
        low = true,
        twoLines = twoLines,
    )
}

/** What the focused card adds under the name: the programme, how far it is, and what is left of it. */
@Composable
private fun SideListCardFacts(row: SideListRow, ink: Color) {
    val small = MonoThemeTokens.typography.meta.copy(fontSize = 13.sp, lineHeight = 17.sp)
    row.line?.takeIf { it.isNotBlank() }?.let {
        MonoText(text = it, style = small, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    row.progress?.let {
        MonoProgressBar(it, Modifier.fillMaxWidth().padding(vertical = 2.dp), height = 3.dp, onFocusFill = true)
    }
    row.timeLeft?.let { MonoText(text = it, style = small, color = ink, maxLines = 1) }
}

/** Three small bars like a sound level: this is the channel you hear. */
@Composable
private fun PlayingMark(color: Color) {
    val description = stringResource(R.string.shell_now_playing)
    Canvas(Modifier.size(14.dp, 12.dp).semantics { contentDescription = description }) {
        val bar = size.width / 5f
        PLAYING_BARS.forEachIndexed { i, part ->
            val height = size.height * part
            drawRoundRect(color, Offset(i * bar * 2f, size.height - height), Size(bar, height), CornerRadius(bar / 2f))
        }
    }
}

private val PLAYING_BARS = listOf(0.55f, 1f, 0.75f)
