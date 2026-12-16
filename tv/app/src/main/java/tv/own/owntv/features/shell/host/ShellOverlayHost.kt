package tv.own.owntv.features.shell.host

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.metadata.MetadataBudget
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.core.weather.WeatherInfo
import tv.own.owntv.features.downloads.DownloadDestinationDialogs
import tv.own.owntv.features.downloads.DownloadWatchPrompt
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.profiles.ProfilePictureChooser
import tv.own.owntv.features.settings.TheIntroDbCheckHost
import tv.own.owntv.features.settings.lock.MenuChangeGateHost
import tv.own.owntv.features.shell.LocalShowChannelNumbers
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.shell.components.AvatarPickerDialog
import tv.own.owntv.features.shell.components.ExitDialog
import tv.own.owntv.features.shell.components.IncompleteRestoreDialog
import tv.own.owntv.features.shell.components.LocalClockWeather
import tv.own.owntv.features.shell.components.StagePlaylistMenu
import tv.own.owntv.features.update.UpdateDialog
import tv.own.owntv.features.update.UpdateStatusToast
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.player.OwnTVPlayer
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

/**
 * Holds what sits over any shell, so a second shell can run under the same overlays. [content] is the
 * shell; it registers its [ShellNavigationHooks] on the [ShellHostScope] it is given.
 *
 * Everything passed in is owned by the caller; the host keeps no copy.
 * [selectedSection], [onSelectSection]: owned by the caller (its ShellViewModel); the host changes it for
 * start-up actions, deep links and remote shortcuts.
 * [activeProfileId], [pendingDeepLink], [onDeepLinkConsumed], [onStartupSettled]: start-up and launcher
 * links. [onSwitchProfile]: the remote's profile shortcut.
 * [onExitApp]: what confirming the exit dialog does.
 * [avatarId], [avatarPath], [onSetAvatar], [onSetCustomAvatar], [onClearCustomAvatar]: the active
 * profile's picture, for the avatar dialogs; a blank path means no picture of its own.
 * [playlists], [activePlaylistId] (0 or less = all), [sourceSummary] (the label with one playlist),
 * [onSelectPlaylist]: the playlist menu.
 * [weatherInfo], [weatherFahrenheit]: the weather shown by the shell's clock cluster and by Settings.
 */
@Composable
internal fun ShellOverlayHost(
    selectedSection: MainSection,
    onSelectSection: (MainSection) -> Unit,
    activeProfileId: Long?,
    pendingDeepLink: LauncherDeepLink?,
    onDeepLinkConsumed: () -> Unit,
    onStartupSettled: () -> Unit,
    onSwitchProfile: () -> Unit,
    weatherInfo: WeatherInfo?,
    weatherFahrenheit: Boolean,
    onExitApp: () -> Unit,
    avatarId: Int,
    avatarPath: String,
    onSetAvatar: (Int) -> Unit,
    onSetCustomAvatar: (java.io.File) -> Unit,
    onClearCustomAvatar: () -> Unit,
    playlists: List<SourceEntity>,
    activePlaylistId: Long,
    sourceSummary: String?,
    onSelectPlaylist: (Long) -> Unit,
    content: @Composable ShellHostScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shellVm = koinViewModel<ShellViewModel>()
    // The playlist chip reflects the active filter: "All playlists" when none is chosen (id <= 0), the
    // chosen playlist's name otherwise. With a single playlist there's nothing to switch, so just its name.
    val noSourceLabel = stringResource(R.string.shell_no_source)
    val playlistLabel = when {
        playlists.size <= 1 -> sourceSummary ?: noSourceLabel
        activePlaylistId <= 0L -> stringResource(R.string.content_all_playlists)
        else -> playlists.firstOrNull { it.id == activePlaylistId }?.name ?: (sourceSummary ?: noSourceLabel)
    }
    val latestPlaylistLabel = rememberUpdatedState(playlistLabel)
    val player = koinInject<OwnTVPlayer>()
    val mpvEngine = remember(player) { MpvPlaybackEngine(player) }
    val settingsRepo = koinInject<SettingsRepository>()
    val audioBackKeepsPlaying = settingsRepo.audioBackKeepsPlaying.collectAsStateWithLifecycle(initialValue = true)
    val state = remember { ShellOverlayState(shellVm.playerMode, latestPlaylistLabel, audioBackKeepsPlaying, mpvEngine) }
    // Registered before [content], so every handler the shell and its screens add wins over it.
    BackHandler(enabled = state.isHostOverlayActive) {
        when (state.backAction) {
            BackAction.MINIMIZE_AUDIO -> state.playback.toAudioMode()
            BackAction.EXIT_PLAYER -> state.playback.exitPlayer()
            BackAction.CLOSE_AVATAR_PICKER -> state.showAvatarPicker = false
            BackAction.CLOSE_PLAYLIST_PICKER -> state.showPlaylistPicker = false
            BackAction.CLOSE_EXIT_DIALOG -> state.showExit = false
            else -> Unit
        }
    }
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutsEnabled by settingsRepo.chNavEnabled.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutBindings by settingsRepo.remoteShortcutBindings.collectAsStateWithLifecycle(
        initialValue = RemoteShortcutBindings.defaults,
    )
    val remoteShortcutEnvironment = remember(remoteShortcutsEnabled, remoteShortcutBindings) {
        RemoteShortcutEnvironment(
            enabled = remoteShortcutsEnabled,
            bindings = remoteShortcutBindings,
            dispatch = { action -> state.keys.onRemoteShortcut(action) },
        )
    }

    // Outside the locals below, as before they moved here.
    DownloadDestinationDialogs()
    // A one-stream playlist that a download was using: core paused the download; this asks what next.
    DownloadWatchPrompt(onClosePlayer = { if (shellVm.playerMode.value != PlayerMode.NONE) state.playback.exitPlayer() })

    // Metadata allowance: tell the user ONCE per app start that their daily share of the shared
    // metadata service is gone, rather than letting posters and plots quietly stop appearing. Lives in
    // the host because it can happen on any screen, and this is the one toast that is always
    // composed. `remember` (not rememberSaveable) is the once-per-launch scope we want.
    val metadataBudget = koinInject<MetadataBudget>()
    val budgetRefusedAt by metadataBudget.refusedAt.collectAsStateWithLifecycle()
    var budgetNoticeShown by remember { mutableStateOf(false) }
    val budgetNotice = stringResource(R.string.settings_metadata_limit_reached)
    LaunchedEffect(budgetRefusedAt) {
        if (budgetRefusedAt > 0L && !budgetNoticeShown) {
            budgetNoticeShown = true
            state.showToast(budgetNotice)
        }
    }

    CompositionLocalProvider(
        LocalRemoteShortcuts provides remoteShortcutEnvironment,
        LocalShowChannelNumbers provides directTuneEnabled,
        LocalClockWeather provides (weatherInfo to weatherFahrenheit),
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
                .onPreviewKeyEvent { e -> state.keys.onPreviewKey(e) }
                .onKeyEvent { e -> state.keys.onKey(e) },
        ) {
            // Before the shell, which calls into it from its first composition.
            ShellPlaybackEffects(state, selectedSection)
            ShellRemoteKeys(
                state, selectedSection, onSelectSection, playlists, onSwitchProfile,
                remoteShortcutsEnabled, remoteShortcutBindings,
            )
            state.content()
            ShellStartupEffects(state, activeProfileId, pendingDeepLink, onDeepLinkConsumed, onSelectSection, onStartupSettled)

            // Over the shell, in this order: what follows later draws on top.
            ShellSyncPill(state)
            ShellMultiview(state, directTuneEnabled)
            ShellAudioHud(state)
            // The player surface and its overlays. No video surface in Audio Mode, and none while
            // Multiview is up: the player's stream was stopped when the grid opened.
            ShellPlayerOverlay(state, activeProfileId, onSelectSection)

            // The Settings PIN before a long-press change, when the Settings lock asks for it.
            MenuChangeGateHost()
            // "Check TheIntroDB" from any film, series or episode long-press menu.
            TheIntroDbCheckHost()
            if (state.showExit) {
                ExitDialog(onConfirm = onExitApp, onDismiss = { state.showExit = false })
            }
            if (state.showAvatarPicker) {
                AvatarPickerDialog(
                    selectedId = avatarId,
                    onSelect = onSetAvatar,
                    customPath = avatarPath,
                    onPickCustom = { state.showAvatarPicker = false; state.showAvatarChooser = true },
                    onClearCustom = { onClearCustomAvatar(); state.showAvatarPicker = false },
                    onDismiss = { state.showAvatarPicker = false },
                )
            }
            if (state.showAvatarChooser) {
                ProfilePictureChooser(
                    hasImage = avatarPath.isNotBlank(),
                    onPicked = { file -> onSetCustomAvatar(file); state.showAvatarChooser = false },
                    onClear = { onClearCustomAvatar(); state.showAvatarChooser = false },
                    onDismiss = { state.showAvatarChooser = false },
                )
            }
            if (state.showPlaylistPicker) {
                OwnTVPopup(onDismissRequest = { state.showPlaylistPicker = false }, stageLayout = true) {
                    StagePlaylistMenu(
                        playlists = playlists,
                        activeId = activePlaylistId,
                        pillLabel = playlistLabel,
                        pillBounds = state.playlistPillBounds,
                        onSelect = onSelectPlaylist,
                        onResync = { shellVm.resync(playlists.filter { it.id == activePlaylistId }.ifEmpty { playlists }) },
                        onDismiss = { state.showPlaylistPicker = false },
                    )
                }
            }

            ShellGuideMatchToast(state, selectedSection)
            InAppToast(state.guideMatchToast)

            // The shell's own notices — subtitle loads, a refused recording, the remote's Favorite and Record
            // keys, a film or catch-up that could not be opened — on this layer, which is on screen everywhere,
            // the player included. Drawn inside the full-screen player, they were lost on every other screen.
            // A catch-up pick that could not be resolved. Raised from Live TV wherever an archive URL comes
            // back null — "Watch from start", "Go back to…" and the external hand-off.
            val liveVm = koinViewModel<LiveViewModel>()
            val catchupUnavailable = stringResource(R.string.content_epg_catchup_unavailable)
            LaunchedEffect(liveVm) {
                liveVm.catchupUnavailable.collect { state.showToast(catchupUnavailable) }
            }
            InAppToast(state.toast)

            // Interrupted restore: the marker outlives the process, so if it's still set at launch
            // the last restore didn't complete. Acknowledging clears it.
            // The marker as this launch found it, not live: every local auto-sync import sets and clears it too.
            val incompleteRestore by produceState<String?>(null) { value = settingsRepo.restoreMarkerAtLaunch() }
            var restoreNoticeDismissed by remember { mutableStateOf(false) }
            incompleteRestore?.takeIf { !restoreNoticeDismissed }?.let { description ->
                val dismissRestoreNotice: () -> Unit = {
                    restoreNoticeDismissed = true
                    scope.launch { settingsRepo.dismissLaunchRestoreMarker() }
                }
                IncompleteRestoreDialog(
                    description = description,
                    onDismiss = dismissRestoreNotice,
                )
            }

            // Automatic update check (GitHub Releases) shortly after launch, once per session: a small
            // top-right status card shows "Checking… / up to date" (auto-hides) or stays with
            // Update now / Later when a release is newer. Hidden while in Settings (its manual
            // "Check for updates" dialog drives the same state machine) and during playback.
            val updateManager = koinInject<UpdateManager>()
            var showStartupToast by remember { mutableStateOf(false) }
            var showChangelog by remember { mutableStateOf(false) }
            val updateCheckOnStart by settingsRepo.updateCheckOnStart.collectAsStateWithLifecycle(initialValue = false)
            LaunchedEffect(updateCheckOnStart) {
                // Once per launch: a rebuilt shell must not bring the "latest version" card back.
                if (updateCheckOnStart && !showStartupToast && !shellVm.startupUpdateCheckDone) {
                    delay(5_000)
                    shellVm.startupUpdateCheckDone = true
                    showStartupToast = true
                    updateManager.check()
                }
            }
            if (showChangelog) {
                // Full "What's New" changelog (same dialog the manual Settings check uses), shown when
                // the startup card's "What's New" is pressed. No re-check — the release is already loaded.
                val dismissChangelog: () -> Unit = {
                    showChangelog = false
                    showStartupToast = false
                    updateManager.reset()
                }
                UpdateDialog(onDismiss = dismissChangelog, checkOnOpen = false)
            } else if (showStartupToast && selectedSection != MainSection.SETTINGS && shellVm.playerMode.value == PlayerMode.NONE) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopEnd) {
                    UpdateStatusToast(
                        onDone = { showStartupToast = false; updateManager.reset() },
                        onViewChangelog = { showChangelog = true },
                    )
                }
            }
        }
    }
}
