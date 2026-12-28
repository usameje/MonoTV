package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.live.displayText
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.ui.components.ToastKind

/** The host's root key handlers and the action behind a remote shortcut. */
internal class ShellKeys(
    val onKey: (KeyEvent) -> Boolean,
    val onRemoteShortcut: (RemoteShortcutAction) -> Unit,
)

/**
 * The remote's shortcuts and the Back that bubbled up unclaimed. Publishes its handlers as [ShellOverlayState.keys]; the shell's navigation is reached
 * through [ShellNavigationHooks].
 */
@Composable
internal fun ShellRemoteKeys(
    state: ShellOverlayState,
    selectedSection: MainSection,
    onSelectSection: (MainSection) -> Unit,
    playlists: List<SourceEntity>,
    onSwitchProfile: () -> Unit,
    remoteShortcutsEnabled: Boolean,
    remoteShortcutBindings: List<RemoteShortcutBinding>,
) {
    val scope = rememberCoroutineScope()
    val shellVm = koinViewModel<ShellViewModel>()
    val playerMode by shellVm.playerMode
    val zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val player = state.player
    val settingsRepo = koinInject<SettingsRepository>()
    val resumeSettings = settingsRepo
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val timeshifted by remember(liveVm) {
        liveVm.timeshiftOffsetSec.map { it != null }.distinctUntilChanged()
    }.collectAsStateWithLifecycle(false)
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val liveFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val playingMovie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val movieFavoriteIds by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val seriesFavoriteIds by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    val expandPlayer = state.playback.expandPlayer
    // Whichever engine is on the speaker right now.
    val activeEngine = if (liveOnExo) liveVm.previewEngine else player
    val openShortcutSection: (MainSection) -> Unit = { section ->
        if (playerMode == PlayerMode.FULLSCREEN) {
            state.playback.exitPlayer()
            // The item just played is not on the screen being opened, so nothing there waits for it.
            if (section != selectedSection) state.restoreFocus = false
        }
        state.hooks?.onShortcutSection?.invoke(section)
        onSelectSection(section)
        // A shortcut may be fired by a control inside the destination being replaced (most notably
        // Settings). Once that screen leaves composition its focused node disappears, so hand focus
        // to the persistent sidebar after the new destination has rendered. Search takes it itself.
        if (section != MainSection.SEARCH) scope.launch {
            withFrameNanos { }
            state.hooks?.onFocusChrome?.invoke()
        }
    }
    // The remote's Favorite and Record keys act on what the user is looking at: the picture when the
    // player is full screen, else the row under the cursor (the Live list's preview follows it, and the
    // film and show lists keep theirs). Each says what it did, since a key press has no menu to show it.
    val shortcutRes = androidx.compose.ui.platform.LocalResources.current
    val shortcutSection = if (playerMode == PlayerMode.FULLSCREEN) zapSource else selectedSection
    val favoriteByShortcut: () -> Unit = {
        val full = playerMode == PlayerMode.FULLSCREEN
        val target: Triple<String, Boolean, () -> Unit>? = when (shortcutSection) {
            MainSection.LIVE_TV -> previewChannel?.let { ch -> Triple(liveVm.channelNames.value.of(ch).name, ch.id in liveFavoriteIds) { liveVm.toggleFavorite(ch) } }
            MainSection.MOVIES -> (if (full) playingMovie else movieVm.selectedMovie.value)
                ?.let { m -> Triple(tv.own.owntv.core.live.ProviderTags.parse(m.name).name, m.id in movieFavoriteIds) { movieVm.toggleFavorite(m) } }
            MainSection.SERIES -> (if (full) playingSeries else seriesVm.selectedSeries.value)
                ?.let { s -> Triple(tv.own.owntv.core.live.ProviderTags.parse(s.name).name, s.id in seriesFavoriteIds) { seriesVm.toggleFavorite(s) } }
            else -> null
        }
        target?.let { (name, wasFavorite, toggle) ->
            toggle()
            val said = if (wasFavorite) R.string.content_favourite_removed_named else R.string.content_favourite_added_named
            state.showToast(shortcutRes.getString(said, name), ToastKind.SUCCESS)
        }
    }
    val recordOrDownloadByShortcut: () -> Unit = {
        val full = playerMode == PlayerMode.FULLSCREEN
        when (shortcutSection) {
            MainSection.LIVE_TV -> previewChannel?.let { ch ->
                scope.launch {
                    val name = liveVm.channelNames.value.of(ch).name
                    when (val r = liveVm.toggleRecordingNow(ch)) {
                        tv.own.owntv.features.live.LiveViewModel.RecordToggle.Started ->
                            state.showToast(shortcutRes.getString(R.string.recording_pill_line, name), ToastKind.SUCCESS)
                        tv.own.owntv.features.live.LiveViewModel.RecordToggle.Stopped ->
                            state.showToast(shortcutRes.getString(R.string.recording_stopped_named, name), ToastKind.SUCCESS)
                        is tv.own.owntv.features.live.LiveViewModel.RecordToggle.Refused ->
                            state.showToast(r.grant.displayText(shortcutRes), ToastKind.ERROR)
                        tv.own.owntv.features.live.LiveViewModel.RecordToggle.Failed -> Unit
                    }
                }
            }
            MainSection.MOVIES -> (if (full) playingMovie else movieVm.selectedMovie.value)?.let { m ->
                scope.launch {
                    if (!resumeSettings.activeDownloadsAllowed.first()) return@launch
                    movieVm.download(m) { state.showToast(shortcutRes.getString(R.string.sync_status_download, m.name)) }
                }
            }
            // In the player, the episode on screen; in the list, the show — which asks first, saying how
            // many files that is, as its own Download all does.
            MainSection.SERIES -> scope.launch {
                if (!resumeSettings.activeDownloadsAllowed.first()) return@launch
                if (full) {
                    seriesVm.playingEpisode()?.let { ep ->
                        seriesVm.downloadEpisode(ep) {
                            state.showToast(shortcutRes.getString(R.string.sync_status_download, ep.name.ifBlank { playingSeries?.name.orEmpty() }))
                        }
                    }
                } else {
                    seriesVm.selectedSeries.value?.let { seriesVm.askBulkDownload(it, null) }
                }
            }
            else -> Unit
        }
    }
    val dispatchRemoteShortcut: (RemoteShortcutAction) -> Unit = { action ->
        when (action) {
            RemoteShortcutAction.OPEN_HOME -> openShortcutSection(MainSection.HOME)
            RemoteShortcutAction.OPEN_LIVE_TV -> openShortcutSection(MainSection.LIVE_TV)
            RemoteShortcutAction.OPEN_MOVIES -> openShortcutSection(MainSection.MOVIES)
            RemoteShortcutAction.OPEN_SERIES -> openShortcutSection(MainSection.SERIES)
            RemoteShortcutAction.OPEN_DOWNLOADS -> openShortcutSection(MainSection.DOWNLOADS)
            RemoteShortcutAction.OPEN_GUIDE -> openShortcutSection(MainSection.EPG)
            RemoteShortcutAction.OPEN_SEARCH -> openShortcutSection(MainSection.SEARCH)
            RemoteShortcutAction.OPEN_SETTINGS -> openShortcutSection(MainSection.SETTINGS)
            RemoteShortcutAction.OPEN_PROFILE_SWITCHER -> {
                if (playerMode == PlayerMode.FULLSCREEN) state.playback.exitPlayer()
                onSwitchProfile()
            }
            RemoteShortcutAction.OPEN_PLAYLIST_SWITCHER -> {
                if (playerMode == PlayerMode.FULLSCREEN) state.playback.exitPlayer()
                if (playlists.size > 1) state.openPlaylistPicker()
            }
            RemoteShortcutAction.CONTINUE_LAST_WATCHED -> state.playback.continueLastWatched()
            RemoteShortcutAction.FOCUS_NOW_PLAYING -> state.enterNowPlaying()
            RemoteShortcutAction.EXPAND_NOW_PLAYING -> if (playerMode == PlayerMode.AUDIO) expandPlayer()
            RemoteShortcutAction.PLAY_PAUSE -> if (playerMode != PlayerMode.NONE) activeEngine.togglePlayPause()
            RemoteShortcutAction.RETURN_TO_LIVE -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV && timeshifted) liveVm.goToLive()
            RemoteShortcutAction.PREVIOUS_CHANNEL -> if (playerMode != PlayerMode.NONE && zapSource == MainSection.LIVE_TV) liveVm.previousChannel()
            RemoteShortcutAction.TOGGLE_FAVORITE -> favoriteByShortcut()
            RemoteShortcutAction.RECORD_OR_DOWNLOAD -> recordOrDownloadByShortcut()
            // The television has neither; the phone does.
            RemoteShortcutAction.ENTER_MINI_PLAYER,
            RemoteShortcutAction.ENTER_AUDIO_MODE,
            RemoteShortcutAction.PAGE_TOWARD_FIRST,
            RemoteShortcutAction.PAGE_TOWARD_LAST,
            RemoteShortcutAction.JUMP_TO_FIRST,
            RemoteShortcutAction.JUMP_TO_LAST,
            RemoteShortcutAction.OPEN_SUBTITLE_CONTROLS,
            RemoteShortcutAction.OPEN_AUDIO_CONTROLS,
            RemoteShortcutAction.OPEN_ASPECT_CONTROLS,
            RemoteShortcutAction.TOGGLE_PLAYBACK_INFO,
            -> Unit
        }
    }
    val backDispatcher = androidx.activity.compose.LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher
    var shortcutKeyCode by remember { mutableIntStateOf(android.view.KeyEvent.KEYCODE_UNKNOWN) }
    var shortcutLongFired by remember { mutableStateOf(false) }
    var shortcutHoldJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    // Applied by the host's root Box, so it covers its overlays as well as the shell.
    val onRootKey: (androidx.compose.ui.input.key.KeyEvent) -> Boolean = key@{ e ->
        if (!state.isShellRegistered) return@key false
        val shortcutKey = e.nativeKeyEvent.keyCode
        val shellBindings = remoteShortcutBindings.filter {
            it.keyCode == shortcutKey &&
                it.action != RemoteShortcutAction.PAGE_TOWARD_FIRST &&
                it.action != RemoteShortcutAction.PAGE_TOWARD_LAST &&
                it.action != RemoteShortcutAction.JUMP_TO_FIRST &&
                it.action != RemoteShortcutAction.JUMP_TO_LAST
        }
        if (remoteShortcutsEnabled && shellBindings.isNotEmpty()) {
            when (e.type) {
                KeyEventType.KeyDown -> {
                    if (shortcutKeyCode != shortcutKey) {
                        shortcutHoldJob?.cancel()
                        shortcutKeyCode = shortcutKey
                        shortcutLongFired = false
                        shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.LONG }
                            ?.let { binding ->
                                shortcutHoldJob = scope.launch {
                                    kotlinx.coroutines.delay(600)
                                    if (shortcutKeyCode == shortcutKey) {
                                        shortcutLongFired = true
                                        dispatchRemoteShortcut(binding.action)
                                    }
                                }
                            }
                    }
                    return@key true
                }
                KeyEventType.KeyUp -> if (shortcutKeyCode == shortcutKey) {
                    shortcutHoldJob?.cancel()
                    shortcutHoldJob = null
                    if (!shortcutLongFired) {
                        shellBindings.firstOrNull { it.press == tv.own.owntv.core.settings.RemoteShortcutPress.SHORT }
                            ?.let { dispatchRemoteShortcut(it.action) }
                    }
                    shortcutKeyCode = android.view.KeyEvent.KEYCODE_UNKNOWN
                    shortcutLongFired = false
                    return@key true
                }
            }
        }
        // Back that bubbled all the way up here is a Back nothing nearer wanted as a key, so it
        // is ours to turn into a back-press. Compose would otherwise map it to
        // FocusDirection.Exit and spend it moving focus one level out of whatever focus target
        // holds it — silently, because the highlight usually does not visibly move. That
        // consumed the KeyDown before Activity.onKeyDown could startTracking(), so the KeyUp
        // was discarded as untracked and NO BackHandler ran: Back out of Settings looked dead
        // until a second press, by which time the exit had nowhere left to go. Running the
        // dispatcher here keeps the answer the same on the first press, everywhere.
        // Deeper key handlers (a text field's Back-to-close, the direct-tune cancel) still win,
        // because this is a bubbling handler and they have already declined by the time it runs.
        if (e.key == Key.Back) {
            if (e.type == KeyEventType.KeyUp && !e.nativeKeyEvent.isCanceled) backDispatcher?.onBackPressed()
            return@key backDispatcher != null
        }
        false
    }

    val latest by rememberUpdatedState(ShellKeys(onRootKey, dispatchRemoteShortcut))
    state.keys = remember {
        ShellKeys(
            onKey = { latest.onKey(it) },
            onRemoteShortcut = { latest.onRemoteShortcut(it) },
        )
    }
}
