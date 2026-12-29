package tv.own.owntv.features.more

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import tv.own.owntv.R
import tv.own.owntv.ui.components.edgeScrollSpec
import tv.own.owntv.features.settings.page.SettingsPlace
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The card last opened, so Back from its group lands on it again rather than on the search field. */
private var lastOpened: SettingsPlace? = null

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoSettingsLauncherPane(
    entry: FocusRequester,
    /** A group, or the search. */
    onOpen: (SettingsPlace) -> Unit,
) {
    val back = lastOpened
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxSize().focusGroup()) {
        MonoText(
            stringResource(R.string.common_nav_settings),
            style = MonoThemeTokens.typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = spacing.sm),
        )
        MonoSettingsLauncherSearchBar(
            modifier = Modifier
                .padding(start = spacing.sm, end = spacing.sm, top = spacing.md)
                .fillMaxWidth()
                .then(if (back == null) Modifier.focusRequester(entry) else Modifier),
            onClick = { lastOpened = null; onOpen(SettingsPlace.SEARCH) },
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            Column(
                Modifier
                    .padding(top = spacing.md)
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(start = spacing.sm, top = spacing.sm, end = spacing.sm, bottom = spacing.xxl),
                verticalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                SettingsPlace.groups.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                        row.forEach { place ->
                            MonoSettingsCategoryCard(
                                place = place,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 76.dp)
                                    .fillMaxHeight()
                                    .then(if (place == back) Modifier.focusRequester(entry) else Modifier),
                                onClick = { lastOpened = place; onOpen(place) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MonoSettingsLauncherSearchBar(
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surface
    val fg = if (focused) colors.onFocus else colors.onSurfaceMuted
    Row(
        modifier
            .height(42.dp)
            .background(bg, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, fg, Modifier.size(16.dp))
        MonoText(stringResource(R.string.more_settings_search), style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MonoSettingsCategoryCard(
    place: SettingsPlace,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .monoFocusScale(focused)
            .monoFocusBorder(focused, shapes.medium, colors.accent)
            .background(if (focused) colors.surfaceVariant else colors.surface, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = 10.dp),
    ) {
        OwnTVIcon(place.icon, if (focused) colors.accent else colors.onSurfaceMuted, Modifier.size(18.dp))
        MonoText(stringResource(place.title), style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.xs))
        MonoText(stringResource(place.line), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}
