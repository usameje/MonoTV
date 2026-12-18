package tv.own.owntv.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.debug.gallery.DebugGalleryRow
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Maintainer-only tools, opened from More › Developer (as on the phone). Reached only when
 * BuildConfig.DEV_TOOLS is set or in a debug build, so R8 removes this screen from every published
 * APK; English by the same rule.
 */
@Composable
fun DeveloperScreen(onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: HomeSettingsViewModel = koinViewModel()
    val devRebuild by vm.devRebuild.collectAsStateWithLifecycle()

    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { firstFocus.requestFocus() } }
    BackHandler { onBack() }
    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        Column(
            modifier.fillMaxSize().focusGroup(),
            verticalArrangement = Arrangement.spacedBy(spacing.xs),
        ) {
            MonoText(
                "Developer",
                style = MonoThemeTokens.typography.title,
                color = MonoThemeTokens.colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = spacing.md),
            )
            StageSettingRow(
                icon = OwnTVIcon.SHARE,
                title = "Rebuild Now Trending",
                desc = "Forces a fresh TMDB trending download for every playlist, ignoring the multi-day fetch timer.",
                value = if (devRebuild == HomeSettingsViewModel.DevRebuildState.STARTED) SettingValue.Action(stringResource(R.string.settings_rebuilding)) else null,
                onClick = { vm.rebuildTrendingNow() },
                modifier = Modifier.focusRequester(firstFocus),
            )
            DebugGalleryRow()
        }
    }
}
