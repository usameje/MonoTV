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
import tv.own.owntv.features.settings.page.SettingsWho
import tv.own.owntv.features.sports.SportsPlayback
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Settings under the bar, with its PIN: a link into one page asks for it first, and the page itself shows no setting without it. */
@Composable
internal fun SettingsSection(
    state: ShellContentState,
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    onFocusBar: () -> Unit,
    onContentFocused: () -> Unit,
    who: SettingsWho,
    onBack: () -> Unit,
) = with(state) {
    val sports = koinInject<SportsPlayback>()
    val clearLinks = { openEpgAdd = false; openSourceAdd = false }
    SettingsPinGate(
        pinFirst = openEpgAdd || openSourceAdd,
        onDismiss = {
            clearLinks()
            host.restoreFocus = true
            onSelectSection(shellVm.sectionToLeaveLockedSettings())
        },
        lockedModifier = Modifier.padding(top = heroBarHeight(rememberHeroLines()).dp + MonoThemeTokens.spacing.sm),
    ) { gate ->
        SettingsHome(
            uiZoomPercent = uiZoomPercent,
            onSetZoom = onSetZoom,
            links = SettingsLinks(addGuide = openEpgAdd, addPlaylist = openSourceAdd, onTaken = clearLinks),
            who = who,
            gate = gate,
            onFocusBar = onFocusBar,
            onBack = onBack,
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
