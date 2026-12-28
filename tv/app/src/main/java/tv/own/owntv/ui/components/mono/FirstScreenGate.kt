package tv.own.owntv.ui.components.mono

import android.app.ActivityManager
import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

/** Short fade-out of the skeleton once the first screen is ready; skipped on low-RAM devices. */
private const val SKELETON_FADE_MS = 120

/** Pages that remember whether their first-screen gate already opened for this profile and playlist. */
enum class FirstScreenGatePage { FOR_YOU, MOVIES, SERIES }

/** Shared by a gate's composables while it is on screen. */
@Stable
internal class FirstScreenGateScope(
    private val memory: FirstScreenGateMemory?,
    private val scopeKey: Any?,
    private val pageKey: Any?,
) {
    private val alreadyOpen = memory != null && pageKey != null && memory.isOpened(scopeKey, pageKey)
    val controller = FirstScreenGateController().also { if (alreadyOpen) it.markOpened() }

    var isOpen by mutableStateOf(alreadyOpen)
        private set

    val isCovered: Boolean get() = !isOpen

    fun open() {
        if (isOpen) return
        isOpen = true
        if (memory != null && pageKey != null) memory.markOpened(scopeKey, pageKey)
    }
}

internal val LocalFirstScreenGate = staticCompositionLocalOf<FirstScreenGateScope?> { null }

/**
 * Covers [content] with an opaque [skeleton] until [dataReady] is true, the first screen's pictures
 * finish, and a short settle delay passes. The pictures have 4 seconds from [contentReady] on, the moment
 * the lists are there and their pictures begin to load; the whole wait has 10.
 *
 * The opened state is remembered in [memory] under ([scopeKey], [pageKey]), so returning from
 * Details or the player or switching tabs opens immediately without showing the skeleton again.
 */
@Composable
internal fun FirstScreenGate(
    contentReady: Boolean,
    dataReady: Boolean,
    memory: FirstScreenGateMemory?,
    scopeKey: Any?,
    pageKey: Any?,
    skeleton: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val scope = remember(memory, scopeKey, pageKey) { FirstScreenGateScope(memory, scopeKey, pageKey) }
    GateLoopEffect(scope, contentReady, dataReady)

    val context = LocalContext.current
    val lowRam = remember(context) {
        context.getSystemService(ActivityManager::class.java)?.isLowRamDevice == true
    }
    val fadeOpen = animationsOn && !lowRam
    val covered = scope.isCovered
    val overlayAlpha = remember(scope) { Animatable(if (scope.isOpen) 0f else 1f) }
    var showSkeleton by remember(scope) { mutableStateOf(!scope.isOpen) }

    LaunchedEffect(scope, covered) {
        if (covered) {
            showSkeleton = true
            overlayAlpha.snapTo(1f)
        } else if (showSkeleton) {
            if (fadeOpen) overlayAlpha.animateTo(0f, tween(SKELETON_FADE_MS))
            else overlayAlpha.snapTo(0f)
            showSkeleton = false
        }
    }

    Box(
        modifier
            .fillMaxSize()
            .onPreviewKeyEvent { event -> covered && shouldConsumeWhileCovered(event.key) },
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .focusProperties { onEnter = { if (covered) cancelFocusChange() } }
                .focusGroup(),
        ) {
            CompositionLocalProvider(LocalFirstScreenGate provides scope) { content() }
        }
        if (showSkeleton) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .background(MonoThemeTokens.colors.background),
            ) {
                skeleton()
            }
        }
    }
}

@Composable
private fun GateLoopEffect(scope: FirstScreenGateScope, contentReady: Boolean, dataReady: Boolean) {
    val wake = remember(scope) { Channel<Unit>(Channel.CONFLATED) }
    DisposableEffect(scope) {
        if (!scope.isOpen) scope.controller.onChanged = { wake.trySend(Unit) }
        onDispose { scope.controller.onChanged = null }
    }
    LaunchedEffect(scope, contentReady) {
        if (contentReady && !scope.isOpen) scope.controller.onContent(SystemClock.uptimeMillis())
    }
    LaunchedEffect(scope, dataReady) {
        if (!scope.isOpen) scope.controller.setDataReady(dataReady)
    }
    LaunchedEffect(scope) {
        if (scope.isOpen) return@LaunchedEffect
        val controller = scope.controller
        controller.onShown(SystemClock.uptimeMillis())
        while (!scope.isOpen) {
            val now = SystemClock.uptimeMillis()
            if (controller.evaluate(now)) {
                scope.open()
                break
            }
            val waitMs = controller.nextDelayMs(now)
            if (waitMs == null) wake.receive()
            else withTimeoutOrNull(waitMs.coerceAtLeast(1L)) { wake.receive() }
        }
    }
}

/** Up and Back still reach the top bar; every other key stays blocked while the page is covered. */
internal fun shouldConsumeWhileCovered(key: Key): Boolean =
    key != Key.DirectionUp && key != Key.Back

/**
 * Registers a picture under a closed gate. Returns null at zero cost outside a gate, once the gate
 * is already open, or for a blank source.
 */
@Composable
internal fun rememberFirstScreenPicture(source: Any?): FirstScreenGatePicture? {
    val scope = LocalFirstScreenGate.current ?: return null
    if (scope.controller.isOpened) return null
    if (source == null || (source is String && source.isBlank())) return null
    val picture = remember(scope, source) { FirstScreenGatePicture(scope.controller) }
    DisposableEffect(picture) {
        picture.begin()
        onDispose { picture.done() }
    }
    return picture
}
