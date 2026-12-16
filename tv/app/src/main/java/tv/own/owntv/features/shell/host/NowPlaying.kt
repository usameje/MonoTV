package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.shell.PlayerMode
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.shell.components.NowPlayingRail

/** What a shell's navigation shows while the player is docked or in Audio Mode; null otherwise. */
@Composable
internal fun nowPlayingRail(host: ShellHostScope): NowPlayingRail? {
    val shellVm = koinViewModel<ShellViewModel>()
    val playerMode by shellVm.playerMode
    val zapSource by shellVm.zapSource
    val liveVm = koinViewModel<LiveViewModel>()
    val liveOnExo by liveVm.liveOnExo.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    // Whichever engine is on the speaker right now — what the rail item pictures.
    val dockedEngine = if (liveOnExo) liveVm.previewEngine else host.mpvEngine
    val dockedPlaying by dockedEngine.isPlaying.collectAsStateWithLifecycle()
    return when (playerMode) {
        PlayerMode.MINI, PlayerMode.AUDIO -> NowPlayingRail(
            // Only a live channel has a logo to show; a movie or an episode falls back to the play mark.
            logoUrl = if (zapSource == MainSection.LIVE_TV) previewChannel?.displayLogoUrl else null,
            audioMode = playerMode == PlayerMode.AUDIO,
            playing = dockedPlaying,
        )
        else -> null
    }
}
