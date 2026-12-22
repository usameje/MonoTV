package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** One row of a hold-OK panel. */
internal data class PanelAction(
    val key: String,
    val label: String,
    val icon: OwnTVIcon?,
    val iconFilled: Boolean = false,
    val value: String? = null,
    val checked: Boolean = false,
    val enabled: Boolean = true,
    val danger: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Every hold-OK panel: a short first page (at most [PANEL_FIRST_PAGE_ROWS] rows) and, behind "More options",
 * the rest in the same panel at the same place. Back on the second page returns to "More options", Back again
 * closes ([onDismiss]). [startKey] is the row focus starts on, for a panel that comes back from one of its own.
 */
@Composable
internal fun MonoOptionsPanel(
    title: String,
    pages: PanelPages<PanelAction>,
    onDismiss: () -> Unit,
    /** One muted line under the title of the first page. */
    subtitle: String? = null,
    startKey: String? = null,
    /** Replaces the first page's title. */
    header: (@Composable () -> Unit)? = null,
) {
    var place by remember { mutableStateOf(PanelSteps.open(pages, startKey) { it.key }) }
    val focus = remember { FocusRequester() }
    // The rows of the second page can go while it is open (the last one done).
    val onMore = place.onMore && pages.hasMore
    MonoSidePanelHost(
        title = title,
        onBack = { PanelSteps.back(place.copy(onMore = onMore))?.let { place = it } ?: onDismiss() },
        scrollable = !onMore,
        initialFocus = focus,
        focusKey = onMore,
        header = when {
            onMore -> ({ PanelHeading(title, stringResource(R.string.browse_more_options)) })
            header != null -> header
            else -> ({ PanelHeading(title, subtitle) })
        },
    ) {
        val focused = Modifier.focusRequester(focus)
        if (onMore) {
            MorePage(pages.more, place.focus, focused)
        } else {
            pages.first.forEach { action -> ActionRow(action, if (action.key == place.focus) focused else Modifier) }
            if (pages.hasMore) {
                MonoSidePanelItem(
                    text = stringResource(R.string.browse_more_options),
                    icon = OwnTVIcon.LIST,
                    opens = true,
                    onClick = { place = PanelSteps.more(pages, { it.key }) { it.enabled } },
                    modifier = if (place.focus == null || pages.first.none { it.key == place.focus }) focused else Modifier,
                )
            }
        }
    }
}

/** The second page: its groups with a rule between them, scrolling between the two arrows when it is long. */
@Composable
private fun ColumnScope.MorePage(groups: List<List<PanelAction>>, focusOn: String?, focused: Modifier) {
    val list = rememberLazyListState()
    MonoPanelList(list, Modifier.fillMaxWidth().weight(1f, fill = false)) {
        groups.forEachIndexed { at, group ->
            if (at > 0) item(key = "rule_$at", contentType = "rule") { MonoSidePanelDivider() }
            group.forEach { action ->
                item(key = action.key, contentType = "action") { ActionRow(action, if (action.key == focusOn) focused else Modifier) }
            }
        }
    }
}

@Composable
private fun ActionRow(action: PanelAction, modifier: Modifier) {
    MonoSidePanelItem(
        text = action.label,
        icon = action.icon,
        iconFilled = action.iconFilled,
        value = action.value,
        checked = action.checked,
        enabled = action.enabled,
        danger = action.danger,
        onClick = action.onClick,
        modifier = modifier,
    )
}

/** The panel's title with one muted line under it. */
@Composable
private fun PanelHeading(title: String, subtitle: String?) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxWidth().padding(start = spacing.sm, end = spacing.sm, top = spacing.xs, bottom = spacing.md)) {
        MonoText(
            title, style = MonoThemeTokens.typography.heading, color = colors.onBackground,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth(),
        )
        if (!subtitle.isNullOrBlank()) {
            MonoText(
                subtitle, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
