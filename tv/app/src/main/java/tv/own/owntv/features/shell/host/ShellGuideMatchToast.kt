package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.shell.ShellViewModel

/**
 * A Guide auto-match keeps running when the Guide is left, and its review waits there for the
 * Guide to come back — but finishing off the Guide said nothing at all. Say how it went, here
 * because this layer is on screen everywhere, the player included. Not on the Guide itself:
 * there the line beside the button, or the review window, already says it.
 */
@Composable
internal fun ShellGuideMatchToast(state: ShellOverlayState, selectedSection: MainSection) {
    val shellVm = koinViewModel<ShellViewModel>()
    val playerMode by shellVm.playerMode
    val liveVm = koinViewModel<LiveViewModel>()
    val epgVm = koinViewModel<tv.own.owntv.features.epg.EpgViewModel>()
    val shellLiveView by liveVm.liveView.collectAsStateWithLifecycle()
    val guideOnScreen = isGuideOnScreen(
        playerMode, multiviewOpen = state.multiview != null, selectedSection,
        liveViewIsGuide = shellLiveView == SettingsRepository.LiveView.GUIDE,
    )
    val currentGuideOnScreen by rememberUpdatedState(guideOnScreen)
    var finishedMatch by remember { mutableStateOf<tv.own.owntv.features.epg.EpgMatchSummary?>(null) }
    LaunchedEffect(epgVm) {
        epgVm.matchFinished.collect { if (!currentGuideOnScreen) finishedMatch = it }
    }
    finishedMatch?.let { summary ->
        val text = tv.own.owntv.features.epg.epgMatchSummaryText(summary)
        LaunchedEffect(summary) {
            state.guideMatchToast.show(text, EPG_MATCH_TOAST_MS)
            finishedMatch = null
        }
    }
}

/** Long enough to read "Auto-matched 12 channels. 40 channels need review." from the sofa. */
private const val EPG_MATCH_TOAST_MS = 6_000L
