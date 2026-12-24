package tv.own.owntv.ui.components.mono

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Pages that remember whether their first-screen gate already opened for this profile and playlist. */
enum class FirstScreenGatePage { FOR_YOU, MOVIES, SERIES }

/** Remembers opened pages across tab switches for one profile and playlist. */
class FirstScreenGateMemory {
    private val opened = HashSet<Any>()

    fun isOpened(page: Any): Boolean = page in opened

    fun markOpened(page: Any) {
        opened.add(page)
    }
}

/** Shared by a gate's composables while it is on screen. */
@Stable
internal class FirstScreenGateScope(
    private val memory: FirstScreenGateMemory?,
    private val memoryKey: Any?,
) {
    private val alreadyOpen = memory != null && memoryKey != null && memory.isOpened(memoryKey)
    val controller = FirstScreenGateController().also { if (alreadyOpen) it.markOpened() }

    var isOpen by mutableStateOf(alreadyOpen)
        private set

    val isCovered: Boolean get() = !isOpen

    fun open() {
        if (isOpen) return
        isOpen = true
        if (memory != null && memoryKey != null) memory.markOpened(memoryKey)
    }
}

/** A picture's pending ticket. Completing it more than once is safe. */
internal class FirstScreenGatePicture(
    private val controller: FirstScreenGateController,
    private val token: Long,
) {
    fun done() {
        controller.finishPicture(token)
    }
}

internal val LocalFirstScreenGate = staticCompositionLocalOf<FirstScreenGateScope?> { null }

/**
 * Covers [content] with [skeleton] until [dataReady] is true, the first screen's pictures are done,
 * and a short settle delay passes (or the hard wait limit ends).
 * The gate remembers its opened state in [memory] under [memoryKey].
 */
@Composable
internal fun FirstScreenGate(
    dataReady: Boolean,
    memory: FirstScreenGateMemory?,
    memoryKey: Any?,
    skeleton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = remember(memory, memoryKey) { FirstScreenGateScope(memory, memoryKey) }
    val wake = remember(scope) { Channel<Unit>(Channel.CONFLATED) }
    val ready by rememberUpdatedState(dataReady)

    LaunchedEffect(scope, dataReady) { wake.trySend(Unit) }
    DisposableEffect(scope) {
        scope.controller.onChanged = { wake.trySend(Unit) }
        onDispose { scope.controller.onChanged = null }
    }
    LaunchedEffect(scope) {
        if (scope.isOpen) return@LaunchedEffect
        val controller = scope.controller
        controller.onShown(SystemClock.uptimeMillis())
        while (!scope.isOpen) {
            val now = SystemClock.uptimeMillis()
            controller.setDataReady(ready)
            if (controller.evaluate(now)) {
                scope.open()
                break
            }
            val waitMs = controller.nextDelayMs(now)?.coerceAtLeast(1L)
            if (waitMs == null) wake.receive()
            else withTimeoutOrNull(waitMs) { wake.receive() }
        }
    }

    val covered = scope.isCovered
    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event -> covered && shouldConsumeWhileCovered(event.key) },
    ) {
        CompositionLocalProvider(LocalFirstScreenGate provides scope) { content() }
        if (covered) {
            Box(Modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
                skeleton()
            }
        }
    }
}

/** Up and Down keep D-pad focus movement and the top bar usable; every action key stays blocked. */
private fun shouldConsumeWhileCovered(key: Key): Boolean =
    key != Key.DirectionUp && key != Key.DirectionDown && key != Key.Back

/** Registers an image under a gate. Returns null outside a gate or for a blank source. */
@Composable
internal fun rememberFirstScreenPicture(source: Any?): FirstScreenGatePicture? {
    val scope = LocalFirstScreenGate.current ?: return null
    if (source == null || (source is String && source.isBlank())) return null
    val picture = remember(scope, source) {
        FirstScreenGatePicture(scope.controller, scope.controller.beginPicture())
    }
    DisposableEffect(picture) {
        onDispose { picture.done() }
    }
    return picture
}
