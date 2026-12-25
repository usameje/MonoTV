package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.R

/**
 * Direct-tune (channel-number entry) state, key transitions, and timers for [PlayerHud].
 * Split out of [PlayerHud] — behaviour unchanged; these are `internal` rather than file-private
 * only because [PlayerHud] and [PlayerHudKeyHandler] live in sibling files.
 */

internal const val DIRECT_TUNE_TIMEOUT_MS = 2_000L
private const val DIRECT_TUNE_FEEDBACK_MS = 1_500L
private const val DIRECT_TUNE_PLAYBACK_WAIT_MS = 8_000L
internal const val MAX_DIRECT_TUNE_DIGITS = 5

/** What the top-left channel OSD shows for direct tune: the digits being typed, the channel a number
 *  resolved to, or a failure message. All three render as the same card as the channel OSD. */
internal sealed interface TuneOsd {
    data class Entry(val digits: String) : TuneOsd
    data class Tuned(val info: DirectTuneChannelInfo) : TuneOsd
    data class Message(val digits: String, val text: String) : TuneOsd
}

/**
 * Holds direct-tune entry and OSD state and performs all synchronous state transitions.
 * Timed side-effects (timeout, lookup coroutine, OSD expiry, cancellation triggers) are wired by
 * [rememberDirectTuneController].
 */
internal class DirectTuneState {
    var digitBuffer by mutableStateOf("")
    var submissionRequest by mutableStateOf<Int?>(null)
    var submissionTick by mutableIntStateOf(0)

    var lookupInFlight by mutableStateOf(false)

    var tuneOsd by mutableStateOf<TuneOsd?>(null)
    var tuneOsdTick by mutableIntStateOf(0)

    val digitsActive: Boolean get() = digitBuffer.isNotEmpty()
    val heldDigitKeys = mutableSetOf<Key>()

    fun cancel() {
        digitBuffer = ""
        submissionRequest = null
        tuneOsd = null
        heldDigitKeys.clear()
        submissionTick++
        tuneOsdTick++
    }

    fun onTimeout() {
        val num = digitBuffer.toIntOrNull()
        digitBuffer = ""
        if (num != null) { submissionRequest = num; submissionTick++ }
        else tuneOsd = null
    }

    fun applyResult(
        num: Int,
        result: DirectTuneResult?,
        tuneNotFound: String,
        multipleChannels: String,
        tuneFailed: String,
    ) {
        tuneOsd = when (result) {
            is DirectTuneResult.Found -> TuneOsd.Tuned(result.channel)
            is DirectTuneResult.NotFound -> TuneOsd.Message(num.toString(), tuneNotFound)
            is DirectTuneResult.Ambiguous -> TuneOsd.Message(num.toString(), multipleChannels)
            is DirectTuneResult.Failed -> TuneOsd.Message(num.toString(), tuneFailed)
            is DirectTuneResult.Cancelled -> null
            null -> null
        }
        if (tuneOsd != null) tuneOsdTick++
    }

    fun onContextKeyChanged() {
        if (digitBuffer.isNotEmpty() || submissionRequest != null) {
            digitBuffer = ""
            submissionRequest = null
            heldDigitKeys.clear()
            submissionTick++
            // Abandoned digits have no timer of their own — drop the card with the entry it belonged to.
            if (tuneOsd is TuneOsd.Entry) tuneOsd = null
        }
    }

    fun onBackCancel() {
        digitBuffer = ""; tuneOsd = null
    }

    fun onKeyEvent(key: Key, type: KeyEventType): Boolean {
        val digit = keyToDigit(key)
        if (digit != null) {
            if (type == KeyEventType.KeyUp) {
                heldDigitKeys.remove(key)
                return true
            }
            if (type == KeyEventType.KeyDown) {
                if (lookupInFlight || !heldDigitKeys.add(key)) {
                    return true
                }
                val enteredDigits = digitBuffer + digit
                tuneOsd = TuneOsd.Entry(enteredDigits)
                tuneOsdTick++
                if (enteredDigits.length == MAX_DIRECT_TUNE_DIGITS) {
                    digitBuffer = ""
                    submissionRequest = enteredDigits.toIntOrNull()
                    submissionTick++
                } else {
                    digitBuffer = enteredDigits
                }
                return true
            }
        }
        // Enter/Center/NumpadEnter: submit immediately while digits are pending.
        if (type == KeyEventType.KeyDown && !lookupInFlight && digitsActive &&
            (key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter)
        ) {
            val num = digitBuffer.toIntOrNull()
            digitBuffer = ""
            if (num != null) { submissionRequest = num; submissionTick++ }
            return true
        }
        return false
    }
}

@Composable
internal fun rememberDirectTuneController(
    onTuneToNumber: (suspend (Int) -> DirectTuneResult)?,
    directTuneContextKey: Long,
    inert: Boolean,
    dialog: HudDialog,
    isPlaying: Boolean,
    buffering: Boolean,
    hasError: Boolean,
): DirectTuneState {
    val controller = remember { DirectTuneState() }
    val tuneNotFound = stringResource(R.string.player_channel_not_found)
    val multipleChannels = stringResource(R.string.player_multiple_channels)
    val tuneFailed = stringResource(R.string.player_tune_failed)
    val playingNow by rememberUpdatedState(isPlaying)
    val bufferingNow by rememberUpdatedState(buffering)
    val hasErrorNow by rememberUpdatedState(hasError)

    // Restartable timeout: each new digit restarts the ~2 s window. On expiry, submit.
    LaunchedEffect(controller.digitBuffer) {
        if (controller.digitBuffer.isEmpty()) return@LaunchedEffect
        delay(DIRECT_TUNE_TIMEOUT_MS)
        controller.onTimeout()
    }
    // Submission: keyed on the immutable tick so setting submissionRequest=null doesn't cancel us.
    // lookupInFlight covers only the suspend callback, not the result-display period.
    LaunchedEffect(controller.submissionTick) {
        val num = controller.submissionRequest ?: return@LaunchedEffect
        controller.submissionRequest = null
        controller.lookupInFlight = true
        val result = try {
            onTuneToNumber?.invoke(num)
        } finally {
            controller.lookupInFlight = false
            // A KeyUp can be lost when focus or the window changes mid-entry (dialog, PiP, app switch),
            // which would strand that digit in the held set and make the key dead until the next KeyUp.
            // A completed submission ends the entry, so no held state can legitimately survive it.
            controller.heldDigitKeys.clear()
        }
        controller.applyResult(num, result, tuneNotFound, multipleChannels, tuneFailed)
    }
    // Result-feedback expiry, keyed on tuneOsdTick so a new entry invalidates the old timer. A tuned
    // channel holds the OSD until the new stream is actually on screen (the lookup returns the moment
    // playback is KICKED OFF, not when it starts) and then DIRECT_TUNE_FEEDBACK_MS longer.
    LaunchedEffect(controller.tuneOsdTick) {
        when (val osd = controller.tuneOsd) {
            is TuneOsd.Tuned -> {
                if (osd.info.restarted) {
                    withTimeoutOrNull(DIRECT_TUNE_PLAYBACK_WAIT_MS) {
                        // Two phases: the outgoing stream can still report playing for a beat (Stalker/mpv
                        // resolve their URL asynchronously), so wait for the teardown before the start.
                        snapshotFlow { playingNow && !bufferingNow && !hasErrorNow }.first { !it }
                        snapshotFlow { (playingNow && !bufferingNow) || hasErrorNow }.first { it }
                    }
                }
                delay(DIRECT_TUNE_FEEDBACK_MS)
                controller.tuneOsd = null
            }
            is TuneOsd.Message -> { delay(DIRECT_TUNE_FEEDBACK_MS); controller.tuneOsd = null }
            is TuneOsd.Entry, null -> Unit
        }
    }
    // Cancellation triggers (CH+/-, D-pad, overlay open, HUD dialog open).
    LaunchedEffect(inert) { if (inert) controller.cancel() }
    LaunchedEffect(dialog) { if (dialog != HudDialog.NONE) controller.cancel() }
    // Channel-key cleanup: narrow to pending entry state only. Do not clear timed result feedback
    // from a successful tune that changed the playing channel.
    LaunchedEffect(directTuneContextKey) { controller.onContextKeyChanged() }
    // Back cancels digit entry before it hides/exits controls.
    BackHandler(enabled = controller.digitsActive) { controller.onBackCancel() }

    return controller
}
