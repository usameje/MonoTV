package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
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
import tv.own.owntv.ui.shared.components.monoPanelTitle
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
    /** A joined row: OK opens these in the same place, and [onClick] is not used. */
    val parts: List<PanelAction> = emptyList(),
    val onClick: () -> Unit,
)

/**
 * Every hold-OK panel: a short first page (at most [PANEL_PAGE_ROWS] rows) and, behind "More options",
 * the rest in the same panel at the same place. A joined row ([PanelAction.parts]) opens its own rows there too.
 * Back returns to the row that opened what is on show, on the first page it closes ([onDismiss]). [startKey] is the
 * row focus starts on, for a panel that comes back from one of its own.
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
    // The rows of the second page, or the parts of a joined row, can go while they are open.
    val onMore = place.onMore && pages.hasMore
    val page = if (onMore) pages.more else listOf(pages.first)
    val joined = page.flatten().firstOrNull { it.key == place.joined && it.parts.isNotEmpty() }
    val shown = place.copy(onMore = onMore, joined = joined?.key)
    MonoSidePanelHost(
        title = title,
        onBack = { PanelSteps.back(shown)?.let { place = it } ?: onDismiss() },
        initialFocus = focus,
        focusKey = shown.onMore to shown.joined,
        header = when {
            joined != null -> ({ PanelHeading(title, joined.label) })
            onMore -> ({ PanelHeading(title, stringResource(R.string.browse_more_options)) })
            header != null -> header
            else -> ({ PanelHeading(title, subtitle) })
        },
    ) {
        PanelRows(
            groups = if (joined != null) listOf(joined.parts) else page,
            focusOn = place.focus,
            focus = focus,
            onJoined = { row -> place = PanelSteps.join(shown, row.key, row.parts.map { it.key }) },
            onMore = if (joined == null && !onMore && pages.hasMore) ({ place = PanelSteps.more(pages, { it.key }) { it.enabled } }) else null,
        )
    }
}

/** The rows on show, groups with a rule between them, and under them "More options" when [onMore] is there. */
@Composable
private fun PanelRows(
    groups: List<List<PanelAction>>,
    focusOn: String?,
    focus: FocusRequester,
    onJoined: (PanelAction) -> Unit,
    onMore: (() -> Unit)?,
) {
    val target = PanelSteps.focusOf(focusOn, groups.flatten().map { it.key }, hasMoreRow = onMore != null)
    groups.forEachIndexed { at, group ->
        if (at > 0) MonoSidePanelDivider()
        group.forEach { action ->
            // By its key: a row that comes or goes above does not carry the focus to its neighbour.
            key(action.key) { ActionRow(action, onJoined, if (action.key == target) Modifier.focusRequester(focus) else Modifier) }
        }
    }
    if (onMore != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.browse_more_options),
            icon = OwnTVIcon.LIST,
            opens = true,
            onClick = onMore,
            modifier = if (target == null) Modifier.focusRequester(focus) else Modifier,
        )
    }
}

@Composable
private fun ActionRow(action: PanelAction, onJoined: (PanelAction) -> Unit, modifier: Modifier) {
    MonoSidePanelItem(
        text = action.label,
        icon = action.icon,
        iconFilled = action.iconFilled,
        value = action.value,
        checked = action.checked,
        enabled = action.enabled,
        danger = action.danger,
        opens = action.parts.isNotEmpty(),
        onClick = if (action.parts.isEmpty()) action.onClick else ({ onJoined(action) }),
        modifier = modifier,
    )
}

/** The panel's title with one muted line under it. */
@Composable
private fun PanelHeading(title: String, subtitle: String?) {
    val colors = MonoThemeTokens.colors
    Column(Modifier.monoPanelTitle()) {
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
