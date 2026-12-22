package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalWindowInfo
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.metadata.MetadataRepository

/**
 * When a focused title may be looked up. First only on this device, early enough to be there when the hero
 * turns to the title (`HERO_FOCUS_REST_MS`); over the network only after the full
 * [MetadataRepository.FOCUS_DEBOUNCE_MS]. While a key is held neither begins: on a slow TV one step can take
 * longer than the short wait, and every card passed would be read. Run it in a job that moving on cancels.
 */
internal class FocusedLookup(
    private val wait: suspend (Long) -> Unit = { delay(it) },
    private val keyReleased: suspend () -> Unit = HeldKey::released,
) {
    /** Before the database may be read. */
    suspend fun beforeStored() = rest(STORED_READ_MS)

    /** After [beforeStored], before the network may be asked. */
    suspend fun beforeNetwork() = rest(MetadataRepository.FOCUS_DEBOUNCE_MS - STORED_READ_MS)

    private suspend fun rest(ms: Long) {
        wait(ms)
        keyReleased()
    }

    companion object {
        /** Leaves half of the hero's rest for the read itself. */
        const val STORED_READ_MS = 150L
    }
}

/** Whether a key is being held down, as the root of the app's screen sees it ([watchHeldKey]). */
internal object HeldKey {
    /** The last resort for a release that was never seen: without a repeat this long, it is over. */
    private const val EXPIRES_MS = 1_000L

    /** Counts the repeats of the held key; 0 while none is held. */
    private val repeats = MutableStateFlow(0)

    fun onKey(down: Boolean, repeatCount: Int) {
        repeats.value = if (down) repeatCount else 0
    }

    /** Nothing counts as held any more, until the next repeat: the release may go to another window or page. */
    fun reset() {
        repeats.value = 0
    }

    suspend fun released() {
        while (repeats.value > 0) {
            val seen = repeats.value
            val moved = withTimeoutOrNull(EXPIRES_MS) { repeats.first { it != seen } }
            if (moved == null) repeats.compareAndSet(seen, 0)
        }
    }
}

/** For the root of the app's screen: only watches, every key goes on untouched. */
internal fun Modifier.watchHeldKey(): Modifier = onPreviewKeyEvent {
    HeldKey.onKey(it.type == KeyEventType.KeyDown, it.nativeKeyEvent.repeatCount)
    false
}

/** Beside [watchHeldKey]: a window that loses focus (another app, a panel, a dialog) sees no release. */
@Composable
internal fun HeldKeyResets() {
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(focused) { if (!focused) HeldKey.reset() }
}
