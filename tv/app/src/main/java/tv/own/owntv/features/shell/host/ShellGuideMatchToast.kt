package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.koin.androidx.compose.koinViewModel
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first


/**
 * A guide auto-match keeps running wherever the user goes, so its result is said here, on whatever page
 * is open by then.
 */
@Composable
internal fun ShellGuideMatchToast(state: ShellOverlayState) {
    val epgVm = koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    var finishedMatch by remember { mutableStateOf<tv.own.owntv.features.epg.EpgMatchSummary?>(null) }
    LaunchedEffect(epgVm) {
        epgVm.matchFinished.collect { finishedMatch = it }
    }
    finishedMatch?.let { summary ->
        val text = tv.own.owntv.features.epg.epgMatchSummaryText(summary)
        LaunchedEffect(summary) {
            // Not over a film or a channel: it can wait until the player closes.
            snapshotFlow { state.playerMode }.first { it != PlayerMode.FULLSCREEN }
            state.toast.show(text, EPG_MATCH_TOAST_MS)
            finishedMatch = null
        }
    }
}

/** Long enough to read "Auto-matched 12 channels. 40 channels need review." from the sofa. */
private const val EPG_MATCH_TOAST_MS = 6_000L
