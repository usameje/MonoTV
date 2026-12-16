package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.multiview.MultiviewState
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.player.MediaKind
import tv.own.owntv.player.MpvPlaybackEngine
import tv.own.owntv.ui.components.InAppToastState

/**
 * What the shell under [ShellOverlayHost] lends the host: what the host's key handlers and playback
 * do to the shell's own navigation.
 */
internal class ShellNavigationHooks(
    val onFocusChrome: () -> Unit,
    /** Every key that passes the root, so the shell knows when its navigation is being used. */
    val onChromeKey: (KeyEvent) -> Unit,
    /** A remote shortcut is about to open a section. */
    val onShortcutSection: (MainSection) -> Unit,
)

/** What the host offers the shell. */
@Stable
internal interface ShellHostScope {
    /** True while Back is the host's to answer; the shell's own handler must be disabled then. */
    val isHostOverlayActive: Boolean
    val showExit: Boolean
    val showAvatarPicker: Boolean
    val showPlaylistPicker: Boolean

    /** The playlist filter's name, as the pill and the rail show it. */
    val playlistLabel: String
    /** The one mpv engine wrapper: the audio bar, the HUD and the system's media session must share it. */
    val mpvEngine: MpvPlaybackEngine

    /** Audio Mode's now-playing bar for the shell's top cluster, or null outside Audio Mode. */
    val audioBarContent: (@Composable () -> Unit)?

    /** Where "Now Playing" sends focus in Audio Mode. */
    val audioEntryFocus: FocusRequester
    /** The Multiview grid while it is up, and which of its tiles is waiting for a channel. */
    var multiview: MultiviewState?
    var multiviewPickFor: Int?

    /** Turns [first], the channel on screen, into tile 1 of a new grid. */
    fun openMultiview(first: ChannelEntity?)
    // The overlays of the full-screen player. Closing the player clears the two channel lists only.
    var showChannelList: Boolean
    var showHistoryList: Boolean
    var showSubtitleSearch: Boolean
    var showLocalSubPicker: Boolean
    var showFolderSubs: Boolean
    var showSubFolderPicker: Boolean

    /** The mini player's way in, and the browse UI's way back out of it. The shell attaches the latter. */
    val miniEntryFocus: FocusRequester
    val shellContentFocus: FocusRequester
    var miniHasFocus: Boolean
    /** The player's mode changes. */
    val playback: ShellPlayback

    /** One-shot: set when leaving the player so the returning browse screen re-focuses the item you played. */
    var restoreFocus: Boolean
    /** OK on the rail's Now Playing item moves focus INTO the window; it navigates nowhere. */
    fun enterNowPlaying()
    fun openExitDialog()
    fun openAvatarPicker()
    fun openPlaylistPicker()

    /** Where the shell's playlist pill is on screen, so the menu can redraw it above its scrim. */
    fun updatePlaylistPillBounds(bounds: Rect)

    /** The shell's short notice at the bottom of the screen, above every shell and the player. */
    fun showToast(message: String)

    /** [hooks] is asked on every use, so it must return the latest ones. Returns the call that unregisters. */
    fun registerNavigationHooks(hooks: () -> ShellNavigationHooks): () -> Unit
}

/** The host's own state. It lives as long as the shell is shown, as the state it replaces did. */
@Stable
internal class ShellOverlayState(
    private val playerModeState: State<PlayerMode>,
    private val playlistLabelState: State<String>,
    private val audioBackKeepsPlaying: State<Boolean>,
    override val mpvEngine: MpvPlaybackEngine,
) : ShellHostScope {
    val playerMode: PlayerMode get() = playerModeState.value
    override val audioEntryFocus = FocusRequester()
    private val audioBar: @Composable () -> Unit = { ShellAudioBar(this) }
    override val audioBarContent: (@Composable () -> Unit)?
        get() = audioBar.takeIf { playerMode == PlayerMode.AUDIO }

    override val playlistLabel: String get() = playlistLabelState.value
    override var showPlaylistPicker by mutableStateOf(false)
    var playlistPillBounds by mutableStateOf<Rect?>(null)
        private set
    override var showExit by mutableStateOf(false)

    override var showAvatarPicker by mutableStateOf(false)
    var showAvatarChooser by mutableStateOf(false)

    /** The host's Back winner; its handler is enabled exactly when there is one. */
    val backAction: BackAction?
        get() = hostBackAction(playerMode, audioBackKeepsPlaying.value, showAvatarPicker, showPlaylistPicker, showExit)

    override val isHostOverlayActive: Boolean get() = backAction != null

    override fun openExitDialog() {
        showExit = true
    }

    override fun openAvatarPicker() {
        showAvatarPicker = true
    }

    override fun openPlaylistPicker() {
        showPlaylistPicker = true
    }

    override fun updatePlaylistPillBounds(bounds: Rect) {
        playlistPillBounds = bounds
    }

    val toast = InAppToastState()
    val guideMatchToast = InAppToastState()

    override fun showToast(message: String) = toast.show(message)

    override var multiview by mutableStateOf<MultiviewState?>(null)
    override var multiviewPickFor by mutableStateOf<Int?>(null)
    override var showChannelList by mutableStateOf(false)
    override var showHistoryList by mutableStateOf(false)
    override var showSubtitleSearch by mutableStateOf(false)
    override var showLocalSubPicker by mutableStateOf(false)
    override var showFolderSubs by mutableStateOf(false)
    override var showSubFolderPicker by mutableStateOf(false)
    override val miniEntryFocus = FocusRequester()
    override val shellContentFocus = FocusRequester()
    override var miniHasFocus by mutableStateOf(false)
    override var restoreFocus by mutableStateOf(false)

    /** Set by [ShellPlaybackEffects], composed before anything that reads it. */
    override lateinit var playback: ShellPlayback

    /** Set by [ShellMultiview], which holds what building a grid needs. */
    var newGrid: ((ChannelEntity?, List<ChannelEntity>) -> MultiviewState)? = null

    override fun openMultiview(first: ChannelEntity?) {
        multiview = newGrid?.invoke(first, emptyList()) ?: return
    }

    /** Set by [ShellRemoteKeys], composed before anything that reads it. */
    lateinit var keys: ShellKeys

    override fun enterNowPlaying() {
        when (playerMode) {
            PlayerMode.MINI -> runCatching { miniEntryFocus.requestFocus() }
            PlayerMode.AUDIO -> runCatching { audioEntryFocus.requestFocus() }
            else -> Unit
        }
    }

    private var hooksProvider by mutableStateOf<(() -> ShellNavigationHooks)?>(null)

    val isShellRegistered: Boolean get() = hooksProvider != null

    /** Null until the shell has registered. */
    val hooks: ShellNavigationHooks? get() = hooksProvider?.invoke()

    override fun registerNavigationHooks(hooks: () -> ShellNavigationHooks): () -> Unit {
        hooksProvider = hooks
        return { if (hooksProvider === hooks) hooksProvider = null }
    }
}

// The shell's overlay, Back and playback decisions as plain functions, so they can be tested.

/** What one Back press does, when no screen or overlay nearer to focus has claimed it. */
internal enum class BackAction {
    MINIMIZE_AUDIO,
    EXIT_PLAYER,
    CLOSE_AVATAR_PICKER,
    CLOSE_PLAYLIST_PICKER,
    CLOSE_EXIT_DIALOG,
    SETTINGS_TO_MORE,
    RETURN_TO_SEARCH,
    OPEN_EXIT_DIALOG,
    FOCUS_CHROME,
}

/** The order is the behaviour: the player wins over the pickers, the pickers over navigation. */
internal fun resolveBackAction(
    playerMode: PlayerMode,
    audioBackKeepsPlaying: Boolean,
    showAvatarPicker: Boolean,
    showPlaylistPicker: Boolean,
    showExit: Boolean,
    selectedSection: MainSection,
    searchReturn: MainSection?,
    chromeFocused: Boolean,
): BackAction = when {
    // Back shrinks the music player to the top bar, or stops the music, as the user chose.
    playerMode == PlayerMode.AUDIO_HUD -> if (audioBackKeepsPlaying) BackAction.MINIMIZE_AUDIO else BackAction.EXIT_PLAYER
    playerMode == PlayerMode.FULLSCREEN -> BackAction.EXIT_PLAYER
    showAvatarPicker -> BackAction.CLOSE_AVATAR_PICKER
    showPlaylistPicker -> BackAction.CLOSE_PLAYLIST_PICKER
    showExit -> BackAction.CLOSE_EXIT_DIALOG
    // Settings is reached through More now, so Back out of its root goes back there — one
    // level out, not two. `SettingsScreen` passes its own `onBack` for the same purpose, but
    // its root handler does not always win against this one, which left Back looking dead on
    // the first press: the fallback below simply moved focus to the rail and nothing else
    // happened. Handled here as well so the answer is the same whichever handler fires; a
    // sub-screen of Settings still wins, because its handler is composed deeper than this.
    selectedSection == MainSection.SETTINGS -> BackAction.SETTINGS_TO_MORE
    // Reached from a Search result: Back returns to Search once, its query, tab and row kept.
    searchReturn == selectedSection && !chromeFocused -> BackAction.RETURN_TO_SEARCH
    chromeFocused -> BackAction.OPEN_EXIT_DIALOG
    else -> BackAction.FOCUS_CHROME
}

/** Long-press Back reaches the mini player only when no dialog of the shell's is up. */
internal fun isLongPressBackArmed(
    playerMode: PlayerMode,
    showExit: Boolean,
    showAvatarPicker: Boolean,
    showPlaylistPicker: Boolean,
): Boolean = playerMode == PlayerMode.MINI && !showExit && !showAvatarPicker && !showPlaylistPicker

/** The playlist being watched, so core's background catalogue drain can step aside. */
internal fun resolveWatchingSourceId(
    playerMode: PlayerMode,
    zapSource: MainSection?,
    liveSourceId: Long?,
    movieSourceId: Long?,
    seriesSourceId: Long?,
): Long? = if (playerMode == PlayerMode.NONE) {
    null
} else {
    when (zapSource) {
        MainSection.LIVE_TV -> liveSourceId
        MainSection.MOVIES -> movieSourceId
        MainSection.SERIES -> seriesSourceId
        else -> null
    }
}

/** The browse UI leaves composition while a player covers the screen. */
internal fun shouldShowBrowseContent(playerMode: PlayerMode): Boolean =
    playerMode != PlayerMode.FULLSCREEN && playerMode != PlayerMode.AUDIO_HUD

internal fun shouldShowSyncPill(playerMode: PlayerMode): Boolean = playerMode != PlayerMode.FULLSCREEN

/** Whether a guide is what the user sees: the TV Guide, or Live TV in Guide view. */
internal fun isGuideOnScreen(
    playerMode: PlayerMode,
    multiviewOpen: Boolean,
    selectedSection: MainSection,
    liveViewIsGuide: Boolean,
): Boolean = playerMode != PlayerMode.FULLSCREEN && !multiviewOpen &&
    (selectedSection == MainSection.EPG || (selectedSection == MainSection.LIVE_TV && liveViewIsGuide))

/** Where the mini player's (or audio bar's) expand goes. */
internal fun resolveExpandMode(zapSource: MainSection?, mediaKind: MediaKind): PlayerMode =
    if (zapSource == MainSection.FILES && mediaKind == MediaKind.AUDIO) PlayerMode.AUDIO_HUD else PlayerMode.FULLSCREEN

/** Opening content while docked keeps it docked; the mini player just swaps streams. */
internal fun resolveOpenFullscreenMode(current: PlayerMode): PlayerMode =
    if (current == PlayerMode.MINI) PlayerMode.MINI else PlayerMode.FULLSCREEN

/** The Back actions the host's own handler takes. */
internal val HostBackActions = setOf(
    BackAction.MINIMIZE_AUDIO,
    BackAction.EXIT_PLAYER,
    BackAction.CLOSE_AVATAR_PICKER,
    BackAction.CLOSE_PLAYLIST_PICKER,
    BackAction.CLOSE_EXIT_DIALOG,
)

/**
 * The Back action the host's handler takes now, or null when the winner is the shell's. Where the user
 * is in the browse UI never changes the answer.
 */
internal fun hostBackAction(
    playerMode: PlayerMode,
    audioBackKeepsPlaying: Boolean,
    showAvatarPicker: Boolean,
    showPlaylistPicker: Boolean,
    showExit: Boolean,
): BackAction? = resolveBackAction(
    playerMode, audioBackKeepsPlaying, showAvatarPicker, showPlaylistPicker, showExit,
    selectedSection = MainSection.HOME, searchReturn = null, chromeFocused = false,
).takeIf { it in HostBackActions }

/** While anything is drawn over the player HUD, it must not grab D-pad focus. */
internal fun isPlayerHudInert(
    showChannelList: Boolean,
    showHistoryList: Boolean,
    showCategoryBrowser: Boolean,
    showSubtitleSearch: Boolean,
    showLocalSubPicker: Boolean,
    showFolderSubs: Boolean,
    showSubFolderPicker: Boolean,
    showOtherChannels: Boolean,
    showArchive: Boolean,
): Boolean = showChannelList || showHistoryList || showCategoryBrowser || showSubtitleSearch || showLocalSubPicker ||
    showFolderSubs || showSubFolderPicker || showOtherChannels || showArchive
