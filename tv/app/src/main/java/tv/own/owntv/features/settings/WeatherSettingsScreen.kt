package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TextInputDialog

/**
 * Settings › Appearance › Weather: the top bar's weather (show, location, °C/°F).
 */
@Composable
fun WeatherSettingsScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: SettingsViewModel = koinViewModel()
    val enabled by vm.weatherEnabled.collectAsStateWithLifecycle()
    val location by vm.weatherLocation.collectAsStateWithLifecycle()
    val autoLocation by vm.weatherAutoLocation.collectAsStateWithLifecycle()
    val fahrenheit by vm.weatherFahrenheit.collectAsStateWithLifecycle()

    var showLocation by remember { mutableStateOf(false) }
    val rowsFocus = remember { FocusRequester() }
    val locationFocus = remember { FocusRequester() }
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(Unit) { runCatching { rowsFocus.requestFocus() } }
    // A closed dialog hands focus back to the row that opened it.
    LaunchedEffect(showLocation) {
        if (!showLocation) {
            returnTo?.let { kotlinx.coroutines.delay(80); runCatching { it.requestFocus() } }
            returnTo = null
        }
    }

    StageFullPage(
        parents = listOf(stringResource(R.string.settings_group_appearance)),
        title = stringResource(R.string.settings_weather),
        count = pluralStringResource(R.plurals.settings_setting_count, 4, 4),
        onBack = onBack,
        modifier = modifier,
        rowsFocus = rowsFocus,
    ) {
        val showTitle = stringResource(R.string.settings_show_weather)
        val showValue = SettingValue.Switch(enabled)
        StageSettingRow(
            icon = OwnTVIcon.SUN,
            title = showTitle,
            desc = stringResource(R.string.settings_line_show_weather),
            value = showValue,
            onClick = { vm.setWeatherEnabled(!enabled) },
            help = settingHelp(null, showTitle, stringResource(R.string.settings_show_weather_description), showValue, pinnable = false),
        )
        val locationTitle = stringResource(R.string.settings_weather_location)
        val locationValue = SettingValue.Opens(
            location.ifBlank {
                stringResource(if (autoLocation) R.string.settings_auto else R.string.settings_weather_location_not_set)
            },
        )
        StageSettingRow(
            icon = OwnTVIcon.LANGUAGE,
            title = locationTitle,
            desc = stringResource(R.string.settings_line_weather_location),
            value = locationValue,
            onClick = { returnTo = locationFocus; showLocation = true },
            modifier = Modifier.focusRequester(locationFocus),
            help = settingHelp(null, locationTitle, stringResource(R.string.settings_weather_location_description), locationValue, pinnable = false),
        )
        val autoTitle = stringResource(R.string.settings_weather_auto_location)
        val autoValue = SettingValue.Switch(autoLocation)
        StageSettingRow(
            icon = OwnTVIcon.LANGUAGE,
            title = autoTitle,
            desc = stringResource(R.string.settings_line_weather_auto_location),
            value = autoValue,
            onClick = { vm.setWeatherAutoLocation(!autoLocation) },
            help = settingHelp(null, autoTitle, stringResource(R.string.settings_weather_auto_location_description), autoValue, pinnable = false),
        )
        val unitTitle = stringResource(R.string.settings_temperature_unit)
        val unitValue = SettingValue.Segmented(
            listOf(stringResource(R.string.settings_degree_celsius), stringResource(R.string.settings_degree_fahrenheit)),
            if (fahrenheit) 1 else 0,
        )
        StageSettingRow(
            icon = OwnTVIcon.SUN,
            title = unitTitle,
            desc = stringResource(R.string.settings_line_temperature_unit),
            value = unitValue,
            onClick = { vm.setWeatherFahrenheit(!fahrenheit) },
            onStep = { step -> vm.setWeatherFahrenheit(step > 0) },
            help = settingHelp(null, unitTitle, stringResource(R.string.settings_temperature_description), unitValue, choices = unitValue.options, pinnable = false),
        )
    }

    if (showLocation) {
        TextInputDialog(
            title = stringResource(R.string.settings_weather_location),
            initial = location,
            label = stringResource(R.string.settings_city_latlon),
            icon = OwnTVIcon.WEATHER,
            hint = stringResource(R.string.settings_weather_location_hint),
            onConfirm = { vm.setWeatherLocation(it); showLocation = false },
            onDismiss = { showLocation = false },
        )
    }
}
