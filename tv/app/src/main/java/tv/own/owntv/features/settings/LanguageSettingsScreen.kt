package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.ui.components.OwnTVIcon
import androidx.compose.ui.res.pluralStringResource
import tv.own.owntv.features.settings.page.SettingsChoice
import tv.own.owntv.features.settings.page.SettingsLongList

/**
 * Setup's Language row: the current language with ▾, OK opens the same list as in Settings.
 */
@Composable
fun FirstRunLanguageSelector(modifier: Modifier = Modifier) {
    val viewModel: LanguageSettingsViewModel = koinViewModel()
    val currentTag by viewModel.currentTag.collectAsStateWithLifecycle()
    val selectedLocale = remember(currentTag, viewModel.pickerRows) {
        viewModel.pickerRows.firstOrNull { it.languageTag == currentTag }
    }
    var showPicker by remember { mutableStateOf(false) }
    var wasOpen by remember { mutableStateOf(false) }
    val rowFocus = remember { FocusRequester() }
    // Back on the row when the list closes, not wherever the window's focus search lands.
    LaunchedEffect(showPicker) {
        if (showPicker) wasOpen = true
        else if (wasOpen) { wasOpen = false; kotlinx.coroutines.delay(80); runCatching { rowFocus.requestFocus() } }
    }
    val rows = viewModel.pickerRows.size
    StageSettingRow(
        icon = OwnTVIcon.LANGUAGE,
        title = stringResource(R.string.settings_language),
        desc = pluralStringResource(R.plurals.more_about_languages, rows, rows),
        value = SettingValue.Choice(selectedLocale?.endonym ?: stringResource(R.string.settings_language_system_default)),
        onClick = { showPicker = true },
        modifier = modifier.focusRequester(rowFocus),
    )
    if (showPicker) {
        FirstRunLanguagePopup(
            viewModel = viewModel,
            currentTag = currentTag,
            onDismiss = { showPicker = false },
        )
    }
}

@Composable
private fun FirstRunLanguagePopup(
    viewModel: LanguageSettingsViewModel,
    currentTag: String,
    onDismiss: () -> Unit,
) {
    val system = SettingsChoice(
        SupportedLocales.SYSTEM_DEFAULT_TAG,
        stringResource(R.string.settings_language_system_default),
        stringResource(R.string.settings_language_system_default_description),
    )
    SettingsLongList(
        icon = OwnTVIcon.LANGUAGE,
        title = stringResource(R.string.settings_language),
        help = stringResource(R.string.settings_page_app_language_help),
        choices = listOf(system) + viewModel.pickerRows.map { SettingsChoice(it.languageTag, it.endonym, it.englishName) },
        chosen = currentTag,
        onChoose = viewModel::setLocale,
        onClose = onDismiss,
    )
}
