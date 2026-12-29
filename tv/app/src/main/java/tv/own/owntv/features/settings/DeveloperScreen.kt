package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Maintainer-only tools. Reached only when BuildConfig.DEV_TOOLS is set or in a debug build, so R8 removes this
 * screen from every published APK.
 */
@Composable
fun DeveloperScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: HomeSettingsViewModel = koinViewModel()
    val devRebuild by vm.devRebuild.collectAsStateWithLifecycle()
    val rows = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { rows.requestFocus() } }
    val title = stringResource(R.string.settings_dev_trending)
    val help = stringResource(R.string.settings_dev_trending_help)
    StageFullPage(parents = emptyList(), title = stringResource(R.string.settings_dev_title), count = "", onBack = onBack, modifier = modifier, rowsFocus = rows) {
        StageSettingRow(
            icon = OwnTVIcon.TREND,
            title = title,
            desc = help,
            value = if (devRebuild == HomeSettingsViewModel.DevRebuildState.STARTED) SettingValue.Action(stringResource(R.string.settings_rebuilding)) else null,
            onClick = { vm.rebuildTrendingNow() },
            help = SettingHelp(title, help, okHint = R.string.player_subtitles_refresh),
        )
    }
}
