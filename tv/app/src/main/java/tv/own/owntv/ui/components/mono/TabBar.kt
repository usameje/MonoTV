package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.brand.MonoLogo
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val LOGO_WIDTH = 112.dp
private val ICON_SIZE = 24.dp

/**
 * The top bar: the logo, the [tabs], then search and profile at the far end.
 *
 * The chosen tab is accent text with a line under it; the focused item is a filled pill with the focus
 * ring. Focus coming into the bar from the page always lands on the chosen tab.
 */
@Composable
fun TabBar(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    searchLabel: String,
    onSearch: () -> Unit,
    profileLabel: String,
    onProfile: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val selectedTab = remember { FocusRequester() }
    Row(
        modifier
            .fillMaxWidth()
            .focusProperties { onEnter = { runCatching { selectedTab.requestFocus() } } }
            .focusGroup()
            .padding(horizontal = spacing.tvSafeHorizontal),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoLogo(width = LOGO_WIDTH)
        Spacer(Modifier.width(spacing.lg))
        tabs.forEachIndexed { index, label ->
            val chosen = index == selected
            BarItem(
                onClick = { onSelect(index) },
                modifier = (if (chosen) Modifier.focusRequester(selectedTab) else Modifier)
                    .semantics { this.selected = chosen },
                underline = if (chosen) colors.accent else null,
            ) { focused ->
                MonoText(
                    label,
                    style = MonoThemeTokens.typography.label,
                    color = when {
                        chosen -> colors.accent
                        focused -> colors.onBackground
                        else -> colors.onSurfaceMuted
                    },
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.weight(1f))
        IconItem(OwnTVIcon.SEARCH, searchLabel, onSearch)
        IconItem(OwnTVIcon.PERSON, profileLabel, onProfile)
    }
}

@Composable
private fun IconItem(icon: OwnTVIcon, label: String, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    BarItem(onClick, Modifier.semantics { contentDescription = label }) { focused ->
        OwnTVIcon(icon, if (focused) colors.onBackground else colors.onSurfaceMuted, Modifier.size(ICON_SIZE))
    }
}

@Composable
private fun BarItem(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    underline: Color? = null,
    content: @Composable (focused: Boolean) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.pill
    Box(
        modifier
            .monoFocusScale(focused)
            .monoFocusBorder(focused, shape, colors.accent)
            .background(if (focused) colors.surfaceVariant else Color.Transparent, shape)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .drawBehind {
                if (underline == null) return@drawBehind
                val inset = spacing.lg.toPx()
                val thickness = 3.dp.toPx()
                drawRoundRect(
                    underline,
                    Offset(inset, size.height - thickness * 2),
                    Size(size.width - inset * 2, thickness),
                    CornerRadius(thickness / 2),
                )
            }
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        contentAlignment = Alignment.Center,
    ) { content(focused) }
}
