package tv.own.owntv.features.shell

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import org.koin.compose.koinInject
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.settings.lock.SettingsPinGate
import tv.own.owntv.features.settings.page.SettingsHome
import tv.own.owntv.features.settings.page.SettingsLinks
import tv.own.owntv.features.sports.SportsPlayback
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Settings under the bar. Its PIN comes before all of it: the menu, the search and every link into a page of it. */
@Composable
internal fun SettingsSection(
    state: ShellContentState,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    onFocusBar: () -> Unit,
    onContentFocused: () -> Unit,
) = with(state) {
    val sports = koinInject<SportsPlayback>()
    val clearLinks = { settingsStart = null; openEpgAdd = false; openSourceAdd = false }
    SettingsPinGate(
        onDismiss = {
            clearLinks()
            host.restoreFocus = true
            onSelectSection(shellVm.sectionToLeaveLockedSettings())
        },
        lockedModifier = Modifier.padding(top = heroBarHeight(rememberHeroLines()).dp + MonoThemeTokens.spacing.sm),
    ) {
        SettingsHome(
            uiZoomPercent = uiZoomPercent,
            onSetZoom = onSetZoom,
            links = SettingsLinks(settingsStart, addGuide = openEpgAdd, addPlaylist = openSourceAdd, onTaken = clearLinks),
            onFocusBar = onFocusBar,
            // Settings is reached through More, so Back goes there and not to the bar: one level out, not two.
            onBack = { host.restoreFocus = true; onSelectSection(MainSection.MORE) },
            onOpenSportsTeam = { team ->
                sports.pendingTeam.value = team
                onSelectSection(MainSection.SPORTS)
            },
            onOpenDownloads = { onSelectSection(MainSection.DOWNLOADS) },
            onEntryHook = { settingsEntry = it },
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { if (it.hasFocus) onContentFocused() }
                .focusGroup(),
        )
    }
}
