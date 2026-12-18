package tv.own.owntv.features.more

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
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
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private data class SettingsGroupCard(
    val icon: OwnTVIcon,
    val nameRes: Int,
    val summaryRes: Int,
    val count: Int?,
)

private val SettingsCards = listOf(
    SettingsGroupCard(OwnTVIcon.SPARKLE, R.string.settings_group_quick, R.string.settings_group_summary_quick, null),
    SettingsGroupCard(OwnTVIcon.PERSON, R.string.settings_group_profile, R.string.settings_card_profile, 3),
    SettingsGroupCard(OwnTVIcon.LIST, R.string.settings_group_sources, R.string.settings_card_sources, 8),
    SettingsGroupCard(OwnTVIcon.PALETTE, R.string.settings_group_appearance, R.string.settings_card_appearance, 10),
    SettingsGroupCard(OwnTVIcon.GRID, R.string.settings_group_layout, R.string.settings_card_layout, 10),
    SettingsGroupCard(OwnTVIcon.MOVIES, R.string.settings_group_content_metadata, R.string.settings_card_content, 4),
    SettingsGroupCard(OwnTVIcon.PLAY_CIRCLE, R.string.settings_vp_cat_player, R.string.settings_card_player, 10),
    SettingsGroupCard(OwnTVIcon.EXPAND, R.string.settings_vp_cat_picture, R.string.settings_card_picture, 9),
    SettingsGroupCard(OwnTVIcon.HEADPHONES, R.string.settings_group_sound_subtitles, R.string.settings_card_sound, 12),
    SettingsGroupCard(OwnTVIcon.LIVE_TV, R.string.settings_live_tv, R.string.settings_card_live, 12),
    SettingsGroupCard(OwnTVIcon.REC, R.string.settings_group_watching_recording, R.string.settings_card_watching, 13),
    SettingsGroupCard(OwnTVIcon.INFO, R.string.settings_group_app, R.string.settings_card_app, 10),
)

/** The card last opened, so Back from its group lands on it again rather than on the search field. */
private var lastOpenedCard: Int? = null

@Composable
internal fun MonoSettingsLauncherPane(
    entry: FocusRequester,
    pinned: Int,
    onOpenGroup: (Int) -> Unit,
    onSearch: () -> Unit,
) {
    val back = lastOpenedCard
    val profiles = tv.own.owntv.features.settings.profileCount()
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.fillMaxSize().focusGroup()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            MonoText(stringResource(R.string.common_nav_settings), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.weight(1f))
            MonoText(stringResource(R.string.more_settings_pin_hint), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        MonoSettingsLauncherSearchBar(
            modifier = Modifier.padding(top = spacing.md).fillMaxWidth().then(if (back == null) Modifier.focusRequester(entry) else Modifier),
            onClick = { lastOpenedCard = null; onSearch() },
        )
        Column(
            Modifier.padding(top = spacing.md).weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            SettingsCards.chunked(3).forEachIndexed { rowIdx, row ->
                Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                    row.forEachIndexed { colIdx, card ->
                        val index = rowIdx * 3 + colIdx
                        val count = if (index == 1) profiles else card.count ?: pinned
                        MonoSettingsCategoryCard(
                            card = card,
                            count = count,
                            modifier = Modifier.weight(1f).heightIn(min = 76.dp).fillMaxHeight().then(if (index == back) Modifier.focusRequester(entry) else Modifier),
                            onClick = { lastOpenedCard = index; onOpenGroup(index) },
                        )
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
    val bg = if (focused) colors.onBackground else colors.surface
    val fg = if (focused) colors.background else colors.onSurfaceMuted
    Row(
        modifier
            .height(42.dp)
            .background(bg, shapes.pill)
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
            .monoFocusBorder(focused, shapes.card, colors.accent)
            .background(if (focused) colors.surfaceVariant else colors.surface, shapes.card)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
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
