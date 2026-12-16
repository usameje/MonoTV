package tv.own.owntv.features.shell.host

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.settings.RemoteShortcutBindings
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.weather.WeatherInfo
import tv.own.owntv.features.downloads.DownloadDestinationDialogs
import tv.own.owntv.features.downloads.DownloadWatchPrompt
import tv.own.owntv.features.profiles.ProfilePictureChooser
import tv.own.owntv.features.settings.TheIntroDbCheckHost
import tv.own.owntv.features.settings.lock.MenuChangeGateHost
import tv.own.owntv.features.shell.LocalShowChannelNumbers
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.shell.components.AvatarPickerDialog
import tv.own.owntv.features.shell.components.ExitDialog
import tv.own.owntv.features.shell.components.IncompleteRestoreDialog
import tv.own.owntv.features.shell.components.LocalClockWeather
import tv.own.owntv.features.shell.components.StagePlaylistMenu
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

/**
 * Holds what sits over any shell, so a second shell can run under the same overlays. [content] is the
 * shell; it registers its [ShellNavigationHooks] on the [ShellHostScope] it is given.
 *
 * Everything passed in is owned by the caller; the host keeps no copy.
 * [onExitApp]: what confirming the exit dialog does.
 * [avatarId], [avatarPath], [onSetAvatar], [onSetCustomAvatar], [onClearCustomAvatar]: the active
 * profile's picture, for the avatar dialogs; a blank path means no picture of its own.
 * [playlists], [activePlaylistId] (0 or less = all), [sourceSummary] (the label with one playlist),
 * [onSelectPlaylist]: the playlist menu.
 * [weatherInfo], [weatherFahrenheit]: the weather shown by the shell's clock cluster and by Settings.
 */
@Composable
internal fun ShellOverlayHost(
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
    val state = remember { ShellOverlayState(shellVm.playerMode, latestPlaylistLabel) }
    // Registered before [content], so every handler the shell and its screens add wins over it.
    BackHandler(enabled = state.isHostOverlayActive) {
        when (state.backAction) {
            BackAction.CLOSE_AVATAR_PICKER -> state.showAvatarPicker = false
            BackAction.CLOSE_PLAYLIST_PICKER -> state.showPlaylistPicker = false
            BackAction.CLOSE_EXIT_DIALOG -> state.showExit = false
            else -> Unit
        }
    }
    val settingsRepo = koinInject<SettingsRepository>()
    val directTuneEnabled by settingsRepo.directTune.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutsEnabled by settingsRepo.chNavEnabled.collectAsStateWithLifecycle(initialValue = true)
    val remoteShortcutBindings by settingsRepo.remoteShortcutBindings.collectAsStateWithLifecycle(
        initialValue = RemoteShortcutBindings.defaults,
    )
    val remoteShortcutEnvironment = remember(remoteShortcutsEnabled, remoteShortcutBindings) {
        RemoteShortcutEnvironment(
            enabled = remoteShortcutsEnabled,
            bindings = remoteShortcutBindings,
            dispatch = { action -> state.hooks?.onRemoteShortcut?.invoke(action) },
        )
    }

    // Outside the locals below, as before they moved here.
    DownloadDestinationDialogs()
    // A one-stream playlist that a download was using: core paused the download; this asks what next.
    DownloadWatchPrompt(onClosePlayer = { state.hooks?.onClosePlayer?.invoke() })

    CompositionLocalProvider(
        LocalRemoteShortcuts provides remoteShortcutEnvironment,
        LocalShowChannelNumbers provides directTuneEnabled,
        LocalClockWeather provides (weatherInfo to weatherFahrenheit),
    ) {
        Box(
            modifier = Modifier.fillMaxSize()
                .onPreviewKeyEvent { e -> state.hooks?.onPreviewKey?.invoke(e) ?: false }
                .onKeyEvent { e -> state.hooks?.onKey?.invoke(e) ?: false },
        ) {
            state.content()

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
        }
    }
}
