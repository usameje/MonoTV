package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.ShellViewModel

/** The full-screen audio player. Its pop-ups are windows of their own. */
@Composable
internal fun ShellAudioHud(state: ShellOverlayState) {
    if (state.playerMode != PlayerMode.AUDIO_HUD) return
    tv.own.owntv.player.AudioPlayerHud(
        player = state.player,
        onMinimize = { state.playback.toAudioMode() },
        onClose = { state.playback.exitPlayer() },
        onReturnToVideo = { state.playback.expandPlayer() },
    )
}

/**
 * Audio Mode: the now-playing bar — in the top bar left of the weather chip, or in the Stage
 * cluster in the Continue pill's place. Present only while PlayerMode.AUDIO.
 */
@Composable
internal fun ShellAudioBar(state: ShellOverlayState) {
    val player = state.player
    val shellVm = koinViewModel<ShellViewModel>()
    val liveVm = koinViewModel<LiveViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val liveCanZap by liveVm.canZap.collectAsStateWithLifecycle()
    val zapSource by shellVm.zapSource
    val favorite = playingFavorite(zapSource, liveVm, movieVm, seriesVm)

    val audioEngine = if (liveOnExo) liveVm.previewEngine else player
    val isLiveStream = audioEngine.isLiveContent
    val zapFn: ((Int) -> Unit)? = when {
        !isLiveStream -> null
        zapSource == MainSection.LIVE_TV && liveCanZap -> liveVm::zap
        else -> null
    }
    val vodNav by audioEngine.nav.collectAsStateWithLifecycle()
    tv.own.owntv.player.AudioNowPlayingBar(
        player = audioEngine,
        isLive = isLiveStream,
        canPrev = if (isLiveStream) zapFn != null else vodNav.hasPrev,
        canNext = if (isLiveStream) zapFn != null else vodNav.hasNext,
        onPrev = { if (isLiveStream) zapFn?.invoke(-1) else player.previous() },
        onNext = { if (isLiveStream) zapFn?.invoke(1) else player.next() },
        onExpand = { state.playback.expandPlayer() },
        onClose = { state.playback.exitPlayer() },
        // Always reachable while Audio Mode is active (from the Search/Continue
        // pills on the left or the playlist chip on the right) — not gated on the
        // nav panel like the other chips, because its own D-pad trap keeps focus
        // inside once entered and Back is the only way out.
        focusable = true,
        entryFocusRequester = state.audioEntryFocus,
        favorite = favorite.active,
        onToggleFavorite = favorite.toggle,
    )
}
