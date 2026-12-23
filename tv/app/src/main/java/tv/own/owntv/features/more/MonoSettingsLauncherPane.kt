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
import androidx.compose.foundation.layout.Spacer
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
import tv.own.owntv.features.shell.components.SettingsGroup
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal data class SettingsGroupCard(
    val group: SettingsGroup,
    val icon: OwnTVIcon,
    val nameRes: Int,
    val summaryRes: Int,
)

internal val SettingsGroupCards = listOf(
    SettingsGroupCard(SettingsGroup.QUICK, OwnTVIcon.SPARKLE, R.string.settings_group_quick, R.string.settings_group_summary_quick),
    SettingsGroupCard(SettingsGroup.PROFILE, OwnTVIcon.PERSON, R.string.settings_group_profile, R.string.settings_card_profile),
    SettingsGroupCard(SettingsGroup.SOURCES, OwnTVIcon.LIST, R.string.settings_group_sources, R.string.settings_card_sources),
    SettingsGroupCard(SettingsGroup.APPEARANCE, OwnTVIcon.PALETTE, R.string.settings_group_appearance, R.string.settings_card_appearance),
    SettingsGroupCard(SettingsGroup.LAYOUT, OwnTVIcon.GRID, R.string.settings_group_layout, R.string.settings_card_layout),
    SettingsGroupCard(SettingsGroup.CONTENT, OwnTVIcon.MOVIES, R.string.settings_group_content_metadata, R.string.settings_card_content),
    SettingsGroupCard(SettingsGroup.PLAYER, OwnTVIcon.PLAY_CIRCLE, R.string.settings_vp_cat_player, R.string.settings_card_player),
    SettingsGroupCard(SettingsGroup.PICTURE, OwnTVIcon.EXPAND, R.string.settings_vp_cat_picture, R.string.settings_card_picture),
    SettingsGroupCard(SettingsGroup.SOUND, OwnTVIcon.HEADPHONES, R.string.settings_group_sound_subtitles, R.string.settings_card_sound),
    SettingsGroupCard(SettingsGroup.LIVE, OwnTVIcon.LIVE_TV, R.string.settings_live_tv, R.string.settings_card_live),
    SettingsGroupCard(SettingsGroup.WATCHING, OwnTVIcon.REC, R.string.settings_group_watching_recording, R.string.settings_card_watching),
    SettingsGroupCard(SettingsGroup.APP, OwnTVIcon.INFO, R.string.settings_group_app, R.string.settings_card_app),
)

/** The card last opened, so Back from its group lands on it again rather than on the search field. */
private var lastOpenedCard: Int? = null

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoSettingsLauncherPane(
    entry: FocusRequester,
    groupCounts: Map<SettingsGroup, Int>,
    onOpenGroup: (Int) -> Unit,
    onSearch: () -> Unit,
) {
    val back = lastOpenedCard
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxSize().focusGroup()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
        ) {
            MonoText(stringResource(R.string.common_nav_settings), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            MonoText(stringResource(R.string.more_settings_pin_hint), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MonoSettingsLauncherSearchBar(
            modifier = Modifier
                .padding(start = spacing.sm, end = spacing.sm, top = spacing.md)
                .fillMaxWidth()
                .then(if (back == null) Modifier.focusRequester(entry) else Modifier),
            onClick = { lastOpenedCard = null; onSearch() },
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
                SettingsGroupCards.chunked(3).forEach { row ->
                    Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                        row.forEach { card ->
                            val index = card.group.ordinal
                            val count = groupCounts[card.group] ?: 0
                            MonoSettingsCategoryCard(
                                card = card,
                                count = count,
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 76.dp)
                                    .fillMaxHeight()
                                    .then(if (index == back) Modifier.focusRequester(entry) else Modifier),
                                onClick = { lastOpenedCard = index; onOpenGroup(index) },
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
    card: SettingsGroupCard,
    count: Int,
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
        Row(verticalAlignment = Alignment.CenterVertically) {
            OwnTVIcon(card.icon, if (focused) colors.accent else colors.onSurfaceMuted, Modifier.size(18.dp))
            Spacer(Modifier.weight(1f))
            MonoText(formatSettingsCount(count), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MonoText(stringResource(card.nameRes), style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.xs))
        MonoText(stringResource(card.summaryRes), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
    }
}
