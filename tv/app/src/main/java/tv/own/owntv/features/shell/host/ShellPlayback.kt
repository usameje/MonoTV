package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.categorylock.CategoryVisitEffect
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.SealedPlaybackEffect
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.player.OwnTVPlayer

/** The player's mode changes, as callbacks. */
internal class ShellPlayback(
    val openFullscreen: (MainSection) -> Unit,
    val expandPlayer: () -> Unit,
    val exitPlayer: () -> Unit,
    val dockPlayer: () -> Unit,
    val toAudioMode: () -> Unit,
    /** Resume the most recent item, as the top bar's Continue pill does. */
    val continueLastWatched: () -> Unit,
)

/**
 * Everything that moves the player between its modes, and the effects that live as long as a playback
 * session: the system's media session, the watched-playlist report, the sleep timer, sealed categories.
 * Composed before the shell, and publishes its callbacks as [ShellOverlayState.playback].
 * [selectedSection] is only read.
 */
@Composable
internal fun ShellPlaybackEffects(state: ShellOverlayState, selectedSection: MainSection) {
    val shellVm = koinViewModel<ShellViewModel>()
    var playerMode by shellVm.playerMode
    var zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val homeVm = koinViewModel<HomeViewModel>()
    val epgVm = koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val player = koinInject<OwnTVPlayer>()
    val playbackSession = koinInject<tv.own.owntv.player.PlaybackSession>()
    val subtitleController = koinInject<tv.own.owntv.core.subtitles.SubtitleController>()
    val mpvEngine = state.mpvEngine
    var restoreFocus by state::restoreFocus
    var multiview by state::multiview
    var multiviewPickFor by state::multiviewPickFor
    var showChannelList by state::showChannelList
    var showHistoryList by state::showHistoryList
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val playingMovie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    // The rail is the shell's; before the shell has registered there is nothing to focus.
    val focusChrome = { state.hooks?.onFocusChrome?.invoke(); Unit }
    // "Previous" from the system media controls on a live channel goes back a channel.
    DisposableEffect(playbackSession, liveVm) {
        playbackSession.livePrevious = { liveVm.previousChannel() }
        onDispose { playbackSession.livePrevious = null }
    }
    // Publish the active engine to the system (audio focus + MediaSession), and detach when the player
    // is closed — an inactive session must not keep answering the TV's transport keys or the Assistant.
    // During Multiview that is the tile with the sound; the preview engine it used to stay on is stopped.
    val multiviewAudibleEngine = multiview?.let { it.pool.peek(it.audible) }
    LaunchedEffect(liveOnExo, playerMode, multiviewAudibleEngine) {
        playbackSession.attach(
            when {
                multiview != null -> multiviewAudibleEngine
                playerMode == PlayerMode.NONE -> null
                liveOnExo -> liveVm.previewEngine
                else -> mpvEngine
            },
        )
    }
    // Tell core which playlist is on screen, so its background catalogue drain steps aside while the
    // user is watching. Core cannot work this out alone: the player engines are handed
    // a URL and have no notion of a sourceId, and fullscreen playback deliberately never claims a
    // connection in OpenStreamRegistry — that register is the Multiview/recording budget. This screen
    // holds the row, so this is the only place the answer exists.
    val watchSession = koinInject<tv.own.owntv.core.live.WatchSession>()
    val watchingSourceId = resolveWatchingSourceId(
        playerMode, zapSource,
        liveSourceId = previewChannel?.sourceId,
        movieSourceId = playingMovie?.sourceId,
        seriesSourceId = playingSeries?.sourceId,
    )
    // DisposableEffect, not LaunchedEffect: zapping to another playlist has to close the old session
    // before opening the new one, and leaving the shell has to close the last one — a leaked session
    // would hold the drain off for good.
    DisposableEffect(watchingSourceId) {
        watchingSourceId?.let { watchSession.open(it) }
        onDispose { watchingSourceId?.let { watchSession.close(it) } }
    }
    // Opening content from a browse screen goes fullscreen — UNLESS the player is already docked as a
    // mini-player, in which case it stays docked and just swaps to the newly-selected stream (the VM
    // already started it), so picking a channel updates the PiP window in place (#6).
    fun openFullscreen(source: MainSection) {
        restoreFocus = false
        zapSource = source
        homeVm.stopPreview()
        // Only Live TV promotes a channel to the ExoPlayer engine. Movies/Series/Search/EPG/Downloads all
        // play on mpv — clear any stale live-on-ExoPlayer flag so the shell renders mpv, not the old channel.
        if (source != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        // Only Movies/Series/Downloads carry an external-subtitle item context (set by their play
        // paths). Anything else (Live/EPG/Search-channel) clears it so ADD SUBTITLES never shows stale.
        if (source != MainSection.MOVIES && source != MainSection.SERIES && source != MainSection.DOWNLOADS) {
            subtitleController.clear()
        }
        // A new stream is opening — make sure any Audio Mode video-off state is cleared, else mpv keeps
        // `vid=no` and the new item would play with no picture.
        player.exitAudioOnly(); runCatching { liveVm.previewEngine.exitAudioOnly() }
        playerMode = resolveOpenFullscreenMode(playerMode)
    }
    // Restore video output on both engines (no-op unless we were in Audio Mode). mpv `vid=auto` /
    // ExoPlayer surface is re-attached by the surface remount right after.
    val resumeVideo = {
        player.exitAudioOnly()
        runCatching { liveVm.previewEngine.exitAudioOnly() }
    }
    // The mini-player's own expand button always maximizes.
    val expandPlayer = {
        // Before the mode flips, so the HUD's first frame already shows the channel playing, not the
        // row last highlighted behind the mini player.
        liveVm.onPlayerMode(mini = false, open = true)
        restoreFocus = false
        if (resolveExpandMode(zapSource, player.currentMeta.value.kind) == PlayerMode.AUDIO_HUD) {
            playerMode = PlayerMode.AUDIO_HUD
        } else {
            resumeVideo()
            playerMode = PlayerMode.FULLSCREEN
        }
    }
    // Every other mode change (the mini player opening, the player closing) reaches Live TV here.
    LaunchedEffect(playerMode) { liveVm.onPlayerMode(mini = playerMode == PlayerMode.MINI, open = playerMode != PlayerMode.NONE) }
    val exitPlayer = {
        // Flush the resume position BEFORE the stream is torn down — stop() drops the loaded item's
        // identity, after which neither view model can tell the position was theirs. Both calls are
        // no-ops unless the player is on that section's item.
        movieVm.saveProgressNow()
        seriesVm.saveEpisodeProgressNow()
        resumeVideo() // restore mpv `vid=auto` before stop so the next played item isn't left video-less
        playerMode = PlayerMode.NONE
        showChannelList = false
        showHistoryList = false
        liveVm.hideCategoryBrowser()
        liveVm.onFullscreenExited() // no longer full-screen on ExoPlayer → let the preview re-take the engine
        player.stop()
        subtitleController.clear() // leaving the player drops the OpenSubtitles item context
        if (selectedSection != MainSection.LIVE_TV) liveVm.clearLiveOnExo()
        // Closing back into a guide: it focuses the channel that was playing (zapped-to included).
        epgVm.focusPlayingOnLoad = selectedSection == MainSection.EPG ||
            (selectedSection == MainSection.LIVE_TV && liveVm.liveView.value == tv.own.owntv.core.settings.SettingsRepository.LiveView.GUIDE)
        restoreFocus = true
        if (selectedSection != MainSection.FILES) focusChrome()
        Unit
    }
    CategoryVisitEffect(shellVm, liveVm, movieVm, seriesVm)
    SealedPlaybackEffect(shellVm, liveVm, movieVm, seriesVm, player, { state.multiview }, exitPlayer)
    // The sleep timer's "stop" on a television. Closing the player alone is not a stop here: a
    // live channel carries on in the preview pane, and a Multiview grid is not the player at all. So
    // all three go, in the order Multiview's own Back uses, and the preview last.
    val sleepTimer = koinInject<tv.own.owntv.player.SleepTimer>()
    val stopForSleep by rememberUpdatedState {
        multiview?.let { grid ->
            grid.releaseAll()
            multiview = null
            multiviewPickFor = null
        }
        if (playerMode != PlayerMode.NONE) exitPlayer()
        liveVm.stopPreview()
    }
    DisposableEffect(sleepTimer) {
        sleepTimer.stopPlayback = { stopForSleep() }
        onDispose { sleepTimer.stopPlayback = null }
    }
    DisposableEffect(shellVm) {
        shellVm.leavePlayback = { stopForSleep() }
        onDispose { shellVm.leavePlayback = null }
    }
    val dockPlayer = {
        resumeVideo()
        playerMode = PlayerMode.MINI
        restoreFocus = true
        focusChrome()
        Unit
    }
    // Switch the current stream to audio-only and surface the now-playing bar in the top bar. Stop the
    // video decoder FIRST, then drop the video surface by leaving FULLSCREEN/MINI.
    val toAudioMode = {
        val fromLocalAudio = playerMode == PlayerMode.AUDIO_HUD && selectedSection == MainSection.FILES
        (if (liveOnExo) liveVm.previewEngine else mpvEngine).enterAudioOnly()
        playerMode = PlayerMode.AUDIO
        restoreFocus = true
        if (!fromLocalAudio) focusChrome()
        Unit
    }

    val localMedia by player.currentMeta.collectAsStateWithLifecycle()
    LaunchedEffect(localMedia.localFile, zapSource) {
        if (localMedia.localFile == null || zapSource != MainSection.FILES || playerMode == PlayerMode.NONE) return@LaunchedEffect
        if (localMedia.kind == tv.own.owntv.player.MediaKind.AUDIO) {
            player.enterAudioOnly()
            if (playerMode != PlayerMode.AUDIO) playerMode = PlayerMode.AUDIO_HUD
        } else if (playerMode == PlayerMode.AUDIO || playerMode == PlayerMode.AUDIO_HUD) {
            expandPlayer()
        }
    }

    // A film whose playable link the portal would not give: said, not a silent no-op. The full-screen
    // player was opened before the link was asked for and was never handed the film, so it still shows
    // the previous film's title, length and error — and Retry would play that film. Close it.
    val filmOpenFailed = stringResource(R.string.player_external_could_not_open)
    LaunchedEffect(movieVm) {
        movieVm.openFailed.collect {
            if (playerMode == PlayerMode.FULLSCREEN) exitPlayer()
            state.showToast(filmOpenFailed)
        }
    }

    val scope = rememberCoroutineScope()
    // The single most-recent resumable item, surfaced as a shared top-bar "Continue" chip.
    val continueTarget by homeVm.continueTarget.collectAsStateWithLifecycle()
    val continueLastWatched = {
        continueTarget?.let { target ->
            scope.launch {
                when (target.kind) {
                    tv.own.owntv.features.home.ContinueKind.LIVE ->
                        if (liveVm.ensurePlayingByIdAsync(target.channelId)) openFullscreen(MainSection.LIVE_TV)
                    tv.own.owntv.features.home.ContinueKind.MOVIE ->
                        movieVm.playByIdAsync(target.movieId, target.positionMs) { openFullscreen(MainSection.MOVIES) }
                    tv.own.owntv.features.home.ContinueKind.EPISODE ->
                        seriesVm.playFromHomeAsync(target.seriesId, target.episodeId, target.positionMs) { openFullscreen(MainSection.SERIES) }
                }
            }
        }
        Unit
    }

    val latest by rememberUpdatedState(
        ShellPlayback(
            openFullscreen = { openFullscreen(it) },
            expandPlayer = expandPlayer,
            exitPlayer = exitPlayer,
            dockPlayer = dockPlayer,
            toAudioMode = toAudioMode,
            continueLastWatched = continueLastWatched,
        ),
    )
    // One object for the shell's life, so whoever holds it always reaches the latest callbacks.
    state.playback = remember {
        ShellPlayback(
            openFullscreen = { latest.openFullscreen(it) },
            expandPlayer = { latest.expandPlayer() },
            exitPlayer = { latest.exitPlayer() },
            dockPlayer = { latest.dockPlayer() },
            toAudioMode = { latest.toAudioMode() },
            continueLastWatched = { latest.continueLastWatched() },
        )
    }
}
