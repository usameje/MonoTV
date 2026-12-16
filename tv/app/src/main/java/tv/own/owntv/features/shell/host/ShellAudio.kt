package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.player.OwnTVPlayer

/** The full-screen audio player. Its pop-ups are windows of their own. */
@Composable
internal fun ShellAudioHud(state: ShellOverlayState) {
    if (state.playerMode != PlayerMode.AUDIO_HUD) return
    val player = koinInject<OwnTVPlayer>()
    tv.own.owntv.player.AudioPlayerHud(
        player = player,
        onMinimize = { state.hooks?.onMinimizeAudio?.invoke() },
        onClose = { state.hooks?.onClosePlayer?.invoke() },
    )
}

/**
 * Audio Mode: the now-playing bar — in the top bar left of the weather chip, or in the Stage
 * cluster in the Continue pill's place. Present only while PlayerMode.AUDIO.
 */
@Composable
internal fun ShellAudioBar(state: ShellOverlayState) {
    val player = koinInject<OwnTVPlayer>()
    val shellVm = koinViewModel<ShellViewModel>()
    val liveVm = koinViewModel<LiveViewModel>()
    val movieVm = koinViewModel<MovieViewModel>()
    val seriesVm = koinViewModel<SeriesViewModel>()
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val liveCanZap by liveVm.canZap.collectAsStateWithLifecycle()
    val zapSource by shellVm.zapSource
    val favorite = playingFavorite(zapSource, liveVm, movieVm, seriesVm)
    val mpvEngine = state.mpvEngine

    val isLiveStream = liveOnExo || player.isLiveContent
    val zapFn: ((Int) -> Unit)? = when {
        !isLiveStream -> null
        zapSource == MainSection.LIVE_TV && liveCanZap -> liveVm::zap
        else -> null
    }
    val audioEngine = if (liveOnExo) liveVm.previewEngine else mpvEngine
    val vodNav by audioEngine.nav.collectAsStateWithLifecycle()
    tv.own.owntv.player.AudioNowPlayingBar(
        player = audioEngine,
        tagSource = player.takeIf { audioEngine === mpvEngine },
        isLive = isLiveStream,
        canPrev = if (isLiveStream) zapFn != null else vodNav.hasPrev,
        canNext = if (isLiveStream) zapFn != null else vodNav.hasNext,
        onPrev = { if (isLiveStream) zapFn?.invoke(-1) else mpvEngine.previous() },
        onNext = { if (isLiveStream) zapFn?.invoke(1) else mpvEngine.next() },
        onExpand = { state.hooks?.onExpandPlayer?.invoke() },
        onClose = { state.hooks?.onClosePlayer?.invoke() },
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
