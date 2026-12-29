package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.features.settings.page.SettingsChoice
import tv.own.owntv.features.settings.page.SettingsChoices
import tv.own.owntv.features.settings.page.SettingsListSearch
import tv.own.owntv.features.settings.page.SettingsLongList
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * A single-select list (value → label): a few choices in the side panel, many in the player's channel list. The one
 * in use has the check and the focus. OK picks; Back closes. [searchable] adds a search over the labels.
 */
@Composable
internal fun PickerDialog(
    title: String,
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit,
    searchable: Boolean = false,
    subtitle: String? = null,
    descriptions: Map<String, String> = emptyMap(),
) {
    // On a page that has a panel of its own the choices open there.
    val picker = PanelPicker(options, selected, onSelect, descriptions, searchable)
    if (panelEditor(onDismiss) { help -> PanelChoices(picker, help, onDismiss) }) return
    val choices = options.map { (value, label) -> SettingsChoice(value, label.westernDigits(), descriptions[value]) }
    if (!searchable && choices.size <= MANY_CHOICES) {
        SettingsChoices(OwnTVIcon.SETTINGS, title, subtitle, choices, selected, onSelect, onDismiss, closes = false)
        return
    }
    var query by remember { mutableStateOf("") }
    val shown = if (query.isBlank()) choices else choices.filter { it.label.contains(query.trim(), ignoreCase = true) }
    SettingsLongList(
        OwnTVIcon.SETTINGS, title, subtitle.orEmpty(), shown, selected, onSelect, onDismiss,
        closes = false,
        search = if (searchable) SettingsListSearch(query, stringResource(R.string.search_nothing_found, query)) { query = it } else null,
    )
}

/** More than this and the choices take the screen, as the languages do. */
private const val MANY_CHOICES = 12
