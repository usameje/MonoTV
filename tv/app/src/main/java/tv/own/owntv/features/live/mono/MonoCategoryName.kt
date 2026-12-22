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
import androidx.compose.ui.unit.sp
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.shared.epg.isolated
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Country and tags always fit; only a playlist's very long name can reach this, and the name keeps room beside it. */
private val DetailMaxWidth = 112.dp

/**
 * A category's name with what tells it apart from another of the same name right after it, small and muted.
 * Both begin at the start side of the interface, whatever language the name is in. Where room is short the
 * name is cut, not the detail.
 */
@Composable
internal fun MonoCategoryName(
    label: CategoryLabel,
    style: TextStyle,
    color: Color,
    detailColor: Color,
    modifier: Modifier = Modifier,
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        MonoText(
            text = label.name.westernDigits(),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f, fill = false),
        )
        label.detail?.let { detail ->
            MonoText(
                text = detail.westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontSize = 13.sp, lineHeight = 18.sp),
                color = detailColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                modifier = Modifier.widthIn(max = DetailMaxWidth),
            )
        }
    }
}

/** What a list entry is called: a category's label, or the name of a built-in list. */
@Composable
internal fun monoCategoryLabel(item: LiveRailItem): CategoryLabel = item.label ?: CategoryLabel(item.displayLabel())

/** Name and detail in one line, where a popup takes its title as a text. */
@Composable
internal fun monoCategoryTitle(item: LiveRailItem): String = monoCategoryText(monoCategoryLabel(item))

/** [label] as one text, its two parts kept apart whatever direction they are written in. */
internal fun monoCategoryText(label: CategoryLabel): String =
    listOfNotNull(label.name, label.detail).joinToString(" ") { isolated(it.westernDigits()) }
