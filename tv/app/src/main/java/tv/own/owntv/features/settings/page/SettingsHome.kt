package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import kotlinx.coroutines.awaitCancellation
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.sports.FollowedTeam
import tv.own.owntv.features.customize.CategoriesPage
import tv.own.owntv.features.settings.BackupScreen
import tv.own.owntv.features.settings.DnsSettingsScreen
import tv.own.owntv.features.settings.EpgSourcesScreen
import tv.own.owntv.features.settings.ErrorLogScreen
import tv.own.owntv.features.settings.LocalSyncScreen
import tv.own.owntv.features.settings.ManageSourcesScreen
import tv.own.owntv.features.settings.MetadataSettingsScreen
import tv.own.owntv.features.settings.NetworkSettingsScreen
import tv.own.owntv.features.settings.OpenSubtitlesAccountScreen
import tv.own.owntv.features.settings.SubtitleStylePage
import tv.own.owntv.features.settings.WeatherSettingsScreen
import tv.own.owntv.features.settings.lock.SettingsGate
import tv.own.owntv.features.sports.SportsSettingsScreen
import tv.own.owntv.ui.shared.components.LocalSettledPanel

/** What another part of the app asks Settings to open with. */
internal data class SettingsLinks(
    /** The guide's "Add a guide": the guide sources with the form open. */
    val addGuide: Boolean = false,
    /** The start page's "Add a playlist": the playlists with the form open. */
    val addPlaylist: Boolean = false,
    val onTaken: () -> Unit = {},
)

/**
 * Settings: the page with its menu, or the page of one setting. While its [gate] is locked only [lockedCards] and
 * [OPEN_SUBS] are there; the rows, panels, windows and pages behind the PIN are not even made.
 */
@Composable
internal fun SettingsHome(
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    links: SettingsLinks,
    who: SettingsWho,
    gate: SettingsGate,
    onFocusBar: () -> Unit,
    onBack: () -> Unit,
    onOpenSportsTeam: (FollowedTeam) -> Unit,
    onOpenDownloads: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalSettledPanel provides true) {
        SettingsHomeContent(
            uiZoomPercent = uiZoomPercent,
            onSetZoom = onSetZoom,
            links = links,
            who = who,
            gate = gate,
            onFocusBar = onFocusBar,
            onBack = onBack,
            onOpenSportsTeam = onOpenSportsTeam,
            onOpenDownloads = onOpenDownloads,
            onEntryHook = onEntryHook,
            modifier = modifier,
        )
    }
}

@Composable
private fun SettingsHomeContent(
    uiZoomPercent: Int,
    onSetZoom: (Int) -> Unit,
    links: SettingsLinks,
    who: SettingsWho,
    gate: SettingsGate,
    onFocusBar: () -> Unit,
    onBack: () -> Unit,
    onOpenSportsTeam: (FollowedTeam) -> Unit,
    onOpenDownloads: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberSettingsPageState()
    var addGuide by remember { mutableStateOf(false) }
    var addPlaylist by remember { mutableStateOf(false) }
    LaunchedEffect(links.addGuide, links.addPlaylist) {
        if (links.addGuide) { addGuide = !gate.locked; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.GUIDES, "guides") }
        if (links.addPlaylist) { addPlaylist = !gate.locked; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.PLAYLISTS, "playlists") }
        links.onTaken()
    }
    // The page a link asks for comes at once, not after a glimpse of the menu.
    if (links.addGuide || links.addPlaylist) return
    LockedState(state, gate.locked)
    val sub = state.sub?.takeIf { !gate.locked || it in OPEN_SUBS }
    if (gate.locked) {
        if (sub == null) {
            val env = rememberSettingsEnv(state, who, gate, onOpenDownloads)
            SettingsPage(state, { lockedCards(env, it) }, onFocusBar, onBack, modifier, onEntryHook, SettingsPlace.groups, who)
            UpdateSheet(state)
            return
        }
    }
    val services: ServiceCheckViewModel = koinViewModel()
    ServiceCheckRun(services, !gate.locked && (sub == SettingsSub.SERVICES || (sub == null && state.place == SettingsPlace.FIX)))
    if (sub == null) {
        val env = rememberSettingsEnv(state, who, gate, onOpenDownloads)
        SettingsPage(state, { settingsCards(env, it, uiZoomPercent) }, onFocusBar, onBack, modifier, onEntryHook, who = who)
        SettingsSheetHost(env, uiZoomPercent, onSetZoom)
        ProfileSheetsHost(env)
        return
    }
    val places = if (gate.locked) SettingsPlace.groups else SettingsPlace.entries
    val inner = remember(state, places, who, onFocusBar, onEntryHook) { SettingsInner(state, places, who, onFocusBar, onEntryHook) }
    // The menu can leave the page too, so the form a link asked for is forgotten however the page goes.
    DisposableEffect(sub) { onDispose { if (sub == SettingsSub.PLAYLISTS) addPlaylist = false; if (sub == SettingsSub.GUIDES) addGuide = false } }
    CompositionLocalProvider(LocalSettingsInner provides inner) {
        when (sub) {
            SettingsSub.PLAYLISTS -> ManageSourcesScreen(
                onBack = state::close, modifier = modifier, startOnAdd = addPlaylist,
                onAddGuide = { addGuide = true; state.jump(SettingsPlace.PLAYLISTS, SettingsSub.GUIDES, "guides") },
            )
            SettingsSub.GUIDES -> EpgSourcesScreen(onBack = state::close, modifier = modifier, startOnAdd = addGuide)
            SettingsSub.SPORTS -> SportsSettingsScreen(onBack = state::close, onOpenTeam = onOpenSportsTeam, modifier = modifier)
            SettingsSub.CATEGORIES -> CategoriesPage(onFocusBar, state::close, onEntryHook, modifier)
            SettingsSub.SERVICES -> ServiceResultsPage(rememberSettingsEnv(state, who, gate, onOpenDownloads), state::close, modifier)
            else -> SimpleSubPage(sub, state::close, modifier)
        }
    }
}

/** Asks the services while [active], and stops when it becomes false. */
@Composable
internal fun ServiceCheckRun(vm: ServiceCheckViewModel, active: Boolean) {
    LaunchedEffect(active) {
        if (!active) return@LaunchedEffect
        vm.onShown()
        try {
            awaitCancellation()
        } finally {
            vm.onHidden()
        }
    }
}

@Composable
private fun SimpleSubPage(sub: SettingsSub, onBack: () -> Unit, modifier: Modifier) = when (sub) {
    SettingsSub.WEATHER -> WeatherSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.SUBTITLE_STYLE -> SubtitleStylePage(onBack = onBack, modifier = modifier)
    SettingsSub.OPEN_SUBTITLES -> OpenSubtitlesAccountScreen(onBack = onBack, modifier = modifier)
    SettingsSub.PROXY -> NetworkSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.DNS -> DnsSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.TMDB -> MetadataSettingsScreen(onBack = onBack, modifier = modifier)
    SettingsSub.BACKUP -> BackupScreen(onBack = onBack, modifier = modifier)
    SettingsSub.LOCAL_SYNC -> LocalSyncScreen(onBack = onBack, modifier = modifier)
    SettingsSub.ERROR_LOG -> ErrorLogScreen(onBack = onBack, modifier = modifier)
    else -> Unit
}

/** Locked, nothing of what was open behind the PIN stays open; unlocked, the focus goes to the first row that came. */
@Composable
private fun LockedState(state: SettingsPageState, locked: Boolean) {
    var before by remember { mutableStateOf(locked) }
    LaunchedEffect(locked) {
        if (locked) {
            val sub = state.sub
            if (state.sheet != null || (sub != null && sub !in OPEN_SUBS)) state.close()
            if (state.place == SettingsPlace.SEARCH) state.show(SettingsPlace.PROFILE)
        } else if (before && state.sub == null) {
            state.closeInto(state.place)
        }
        before = locked
    }
}
