package tv.own.owntv.features.customize

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.library.LibraryRow
import tv.own.owntv.features.settings.page.SettingsRow
import tv.own.owntv.features.settings.page.SettingsRowItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoFavouriteMark
import tv.own.owntv.ui.shared.theme.MonoRadii
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** One line of the page. There can be hundreds, so its texts are read only where it is drawn. */
internal sealed interface CategoriesLine {
    val key: String

    /** What can be done with the section as a whole. */
    enum class Tool : CategoriesLine { NEW, ORDER, FROM_PROVIDER, MORE; override val key get() = name }
    data class Category(val row: CustomizeCatRow) : CategoriesLine { override val key get() = categoryLine(row.key) }
    data class Hidden(val row: HiddenRow) : CategoriesLine { override val key get() = row.line }
}

/** The line of the category [key]. */
internal fun categoryLine(key: String): String = "category:$key"

internal typealias CategoriesCard = LibraryRow<CategoriesLine>

/** A section's lines: its tools, then its categories. */
internal fun sectionCards(categories: List<CustomizeCatRow>, heading: String): List<CategoriesCard> = listOfNotNull(
    CategoriesCard("tools", "", CategoriesLine.Tool.entries),
    CategoriesCard("categories", heading, categories.map(CategoriesLine::Category)).takeIf { categories.isNotEmpty() },
)

/** Everything hidden: the categories of all sections, then the channels, films and series. */
internal fun hiddenCards(hidden: List<HiddenRow>, categories: String, items: Map<MediaType, String>): List<CategoriesCard> {
    val (groups, single) = hidden.partition { it.category }
    return (listOf(CategoriesCard("categories", categories, groups.map(CategoriesLine::Hidden))) +
        HIDDEN_SECTIONS.map { type -> CategoriesCard(type.name, items.getValue(type), single.filter { it.type == type }.map(CategoriesLine::Hidden)) })
        .filter { it.items.isNotEmpty() }
}

/** The values the tools show, and what a press does. */
internal class CategoriesActions(
    val sort: SortMode,
    val hideNew: Boolean,
    val onTool: (CategoriesLine.Tool) -> Unit,
    val onCategory: (CustomizeCatRow) -> Unit,
    val onShowAgain: (HiddenRow) -> Unit,
)

@Composable
internal fun CategoriesLine.settingsRow(actions: CategoriesActions): SettingsRow = when (this) {
    is CategoriesLine.Tool -> toolRow(this, actions)
    is CategoriesLine.Category -> SettingsRow(
        key = key,
        icon = OwnTVIcon.FOLDER,
        title = row.displayName,
        help = stringResource(R.string.settings_page_category_help),
        value = row.line(),
        onClick = { actions.onCategory(row) },
    )
    is CategoriesLine.Hidden -> SettingsRow(
        key = key,
        icon = OwnTVIcon.EYE_OFF,
        title = row.name,
        help = stringResource(R.string.settings_page_hidden_help),
        value = stringResource(row.type.sectionTitle).takeIf { row.category },
        okHint = R.string.settings_customize_show,
        onClick = { actions.onShowAgain(row) },
    )
}

@Composable
private fun toolRow(tool: CategoriesLine.Tool, actions: CategoriesActions): SettingsRow {
    val click = { actions.onTool(tool) }
    return when (tool) {
        CategoriesLine.Tool.NEW -> SettingsRow(
            tool.key, OwnTVIcon.ADD, stringResource(R.string.settings_customize_new_category_title),
            stringResource(R.string.settings_page_category_new_help), okHint = R.string.common_create, onClick = click,
        )
        CategoriesLine.Tool.ORDER -> SettingsRow(
            tool.key, OwnTVIcon.SORT, stringResource(R.string.settings_page_category_order),
            stringResource(R.string.settings_page_category_order_help), value = stringResource(actions.sort.label), onClick = click,
        )
        CategoriesLine.Tool.FROM_PROVIDER -> SettingsRow(
            tool.key, OwnTVIcon.PLAYLIST, stringResource(R.string.settings_page_category_from_provider),
            stringResource(R.string.settings_page_category_from_provider_help),
            value = stringResource(if (actions.hideNew) R.string.settings_customize_behavior_hide else R.string.settings_customize_behavior_show),
            onClick = click,
        )
        CategoriesLine.Tool.MORE -> SettingsRow(
            tool.key, OwnTVIcon.MORE, stringResource(R.string.settings_page_category_more),
            stringResource(R.string.settings_page_category_more_help), okHint = R.string.settings_key_open, onClick = click,
        )
    }
}

internal val SortMode.label: Int
    get() = if (this == SortMode.ALPHA) R.string.settings_sort_alpha else R.string.content_provider

internal val MediaType.sectionTitle: Int
    get() = when (this) {
        MediaType.LIVE -> R.string.settings_live_tv
        MediaType.MOVIE -> R.string.settings_movies
        else -> R.string.settings_series
    }

/** What is special about a category, and whose it is. */
@Composable
private fun CustomizeCatRow.line(): String? = listOfNotNull(
    if (hidden) stringResource(R.string.settings_customize_hidden) else null,
    if (renamed) stringResource(R.string.settings_customize_was, originalName) else null,
    if (categoryId == null) stringResource(R.string.settings_customize_custom_category) else providerName,
).joinToString(stringResource(R.string.settings_customize_metadata_separator)).ifEmpty { null }

/** A line of a card that is drawn line by line: [first] and [last] round its corners. */
@Composable
internal fun CategoriesLineItem(line: CategoriesLine, first: Boolean, last: Boolean, chosen: Boolean, actions: CategoriesActions, modifier: Modifier) {
    val top = if (first) MonoRadii.large else 0.dp
    val bottom = if (last) MonoRadii.large else 0.dp
    val shape = RoundedCornerShape(topStart = top, topEnd = top, bottomStart = bottom, bottomEnd = bottom)
    val favourite = line is CategoriesLine.Category && line.row.favourite
    SettingsRowItem(
        line.settingsRow(actions),
        Modifier.clip(shape).background(MonoThemeTokens.colors.surface).then(modifier),
        end = if (!chosen && !favourite) null else { focused ->
            val colors = MonoThemeTokens.colors
            if (favourite) MonoFavouriteMark(onFocusFill = focused)
            if (chosen) OwnTVIcon(OwnTVIcon.CHECK_BARE, if (focused) colors.onFocus else colors.onBackground, Modifier.size(20.dp))
        },
    )
}
