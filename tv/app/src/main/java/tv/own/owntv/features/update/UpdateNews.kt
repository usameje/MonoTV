package tv.own.owntv.features.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.recording.RecordingActivityTracker
import tv.own.owntv.core.update.UpdateManager
import tv.own.owntv.ui.shared.format.westernDigits

/** What the shell does with a new state of the update. */
internal enum class UpdateNewsStep { WAIT, DOWNLOAD, SAY, OFFER, SKIP }

/**
 * An open update window shows every state itself. Otherwise a found update is downloaded quietly, and the rest
 * waits until nothing plays ([free]): "ready" opens a window, "latest version" and a failure are one toast.
 * "Ready" also waits for a running recording, which an install would stop.
 */
internal fun updateNewsStep(
    state: UpdateManager.State,
    windowOpen: Boolean,
    free: Boolean,
    recording: Boolean = false,
): UpdateNewsStep = when (state) {
    is UpdateManager.State.Available -> UpdateNewsStep.DOWNLOAD
    UpdateManager.State.Idle, UpdateManager.State.Checking, is UpdateManager.State.Downloading -> UpdateNewsStep.WAIT
    else -> when {
        windowOpen -> UpdateNewsStep.SKIP
        !free -> UpdateNewsStep.WAIT
        state is UpdateManager.State.Ready -> if (recording) UpdateNewsStep.WAIT else UpdateNewsStep.OFFER
        else -> UpdateNewsStep.SAY
    }
}

/** Remembers across a rebuilt shell what was asked and said about the update since the app started. */
internal class UpdateNewsMemory {
    internal var checked = false
    internal var told: UpdateManager.State? = null
}

private const val CHECK_DELAY_MS = 5_000L

/**
 * The app's own update news on the pages: a quiet check shortly after the start ([checkOnStart]), a quiet
 * download, then one window. [free] is false in Settings and while something plays.
 */
@Composable
internal fun UpdateNews(memory: UpdateNewsMemory, checkOnStart: Boolean, free: Boolean, say: (text: String, failed: Boolean) -> Unit) {
    val manager: UpdateManager = koinInject()
    val state by manager.state.collectAsStateWithLifecycle()
    val recording = isRecordingNow()
    var offering by remember { mutableStateOf(false) }
    LaunchedEffect(checkOnStart) {
        if (!checkOnStart || memory.checked) return@LaunchedEffect
        delay(CHECK_DELAY_MS)
        memory.checked = true
        manager.check()
    }
    val latest = stringResource(R.string.update_latest, manager.currentVersion).westernDigits()
    val failure = (state as? UpdateManager.State.Failed)?.let { updateFailureText(it.failure).westernDigits() }
    LaunchedEffect(state, free, recording) {
        val news = state
        if (news == memory.told) return@LaunchedEffect
        when (updateNewsStep(news, openUpdateWindows > 0, free, recording)) {
            UpdateNewsStep.WAIT -> { if (news is UpdateManager.State.Checking) memory.told = null; return@LaunchedEffect }
            UpdateNewsStep.DOWNLOAD -> { manager.downloadInBackground(); return@LaunchedEffect }
            UpdateNewsStep.OFFER -> offering = true
            UpdateNewsStep.SAY -> say(failure ?: latest, failure != null)
            UpdateNewsStep.SKIP -> Unit
        }
        memory.told = news
    }
    if (offering) UpdateDialog(onDismiss = { offering = false })
}

/** True while the app records something. */
@Composable
internal fun isRecordingNow(): Boolean {
    val tracker: RecordingActivityTracker = koinInject()
    val active by tracker.active.collectAsStateWithLifecycle()
    return active.isNotEmpty()
}
