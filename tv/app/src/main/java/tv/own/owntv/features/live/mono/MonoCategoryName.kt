package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.shared.components.LocalOnFocusFill
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.epg.isolated
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control

/** Country and tags always fit; only a playlist's very long name can reach this, and the name keeps room beside it. */
private val BadgeMaxWidth = 112.dp

/**
 * A category's name in one line with its label badge right after it. Both begin at the start side of the
 * interface, whatever language the name is in. Where room is short the name is cut, not the badge.
 * [onFocusFill]: the row is focused, so the badge lies on the light fill.
 */
@Composable
internal fun MonoCategoryName(
    label: CategoryLabel,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    onFocusFill: Boolean = false,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MonoText(
            text = label.name.westernDigits(),
            // On the badge's centre line, not on the higher one of running text.
            style = style.control(),
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f, fill = false),
        )
        label.detail?.let { MonoLabelBadge(it, onFocusFill = onFocusFill) }
    }
}

/** The badge beside a category's or a channel's name, with what the provider wrote in front of it: "FR", "VIP". */
@Composable
internal fun MonoLabelBadge(label: String, modifier: Modifier = Modifier, compact: Boolean = false, onFocusFill: Boolean = LocalOnFocusFill.current) =
    MonoTechBadge(label, modifier.widthIn(max = BadgeMaxWidth), onFocusFill = onFocusFill, compact = compact)

/** What a list entry is called: a category's label, or the name of a built-in list. */
@Composable
internal fun monoCategoryLabel(item: LiveRailItem): CategoryLabel = item.label ?: CategoryLabel(item.displayLabel())

/** [label] as one text, for a sentence that names a category: its two parts kept apart whatever direction they are written in. */
internal fun monoCategoryText(label: CategoryLabel): String =
    listOfNotNull(label.name, label.detail).joinToString(" ") { isolated(it.westernDigits()) }
