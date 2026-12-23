package tv.own.owntv.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/** What a toast says, shown by its leading icon. */
enum class ToastKind { INFO, ERROR, SUCCESS }

/** One message handed to the toast. Compared by identity: the same words said twice are two messages. */
class ToastMessage internal constructor(
    val text: String,
    val durationMs: Long,
    val kind: ToastKind,
    /** The names of a place in the app, outermost first, on a line of their own under [text]. */
    val path: List<String> = emptyList(),
    /** What a finished job brought, on a smaller line under [text]. */
    val details: List<String> = emptyList(),
)

/**
 * The app's one toast (`docs/design/prime-ux-spec.md`, §3 "Toast"). Every page sends to it through
 * [rememberInAppToast]; [MonoToastLayer][tv.own.owntv.ui.components.mono.MonoToastLayer] draws it. A new
 * message replaces the shown one, wherever either came from.
 */
@Stable
class InAppToastState {
    /** What was asked for last; null once its time is over. */
    private var requested by mutableStateOf<ToastMessage?>(null)

    /** What is drawn: stays through the fade out. */
    internal var shown by mutableStateOf<ToastMessage?>(null)
        private set
    internal val progress = Animatable(0f)

    /** The open popups, the topmost last. Each is a window over the page, so the topmost one draws the toast. */
    private val popups = mutableStateListOf<Any>()

    /** The bottom edges, in window pixels, of what else stands in the toast's corner (see [keepsToastBelow]). */
    private val edges = mutableStateMapOf<Any, Float>()

    /** The tab bar's height, once it was drawn. Kept on pages without the bar, so the toast has one place. */
    internal var tabBarHeightPx by mutableIntStateOf(0)

    fun show(
        text: String,
        durationMs: Long? = null,
        kind: ToastKind = ToastKind.INFO,
        path: List<String> = emptyList(),
        details: List<String> = emptyList(),
    ): ToastMessage =
        ToastMessage(text, durationMs ?: readingTimeMs(text, *details.toTypedArray()), kind, path, details).also { requested = it }

    /** Takes [message] away early. Does nothing when another one has replaced it. */
    fun dismiss(message: ToastMessage) {
        if (requested === message) requested = null
    }

    /** Shows each message for its time. Runs once, at the top of the app, whichever window draws. */
    internal suspend fun run() {
        snapshotFlow { requested }.collectLatest { message ->
            if (message == null) {
                progress.animateTo(0f, tween(FADE_MS))
                shown = null
            } else {
                shown = message
                coroutineScope {
                    launch { progress.animateTo(1f, tween(FADE_MS)) }
                    delay(message.durationMs)
                }
                dismiss(message)
            }
        }
    }

    internal fun openPopup(popup: Any) {
        popups += popup
    }

    internal fun closePopup(popup: Any) {
        popups -= popup
    }

    /** Whether [popup] draws the toast; null is the page itself. */
    internal fun drawsIn(popup: Any?): Boolean = popups.lastOrNull() === popup

    internal fun setEdge(owner: Any, bottom: Float) {
        edges[owner] = bottom
    }

    internal fun clearEdge(owner: Any) {
        edges.remove(owner)
    }

    internal fun lowestEdge(): Float = edges.values.maxOrNull() ?: 0f

    companion object {
        const val DEFAULT_DURATION_MS = 3_000L
        internal const val FADE_MS = 200

        /** Two lines, roughly. Only a few failures the player explains in full are longer. */
        private const val SHORT_CHARS = 90
        private const val LONG_MS_PER_CHAR = 35L

        internal fun readingTimeMs(vararg lines: String): Long = lines.sumOf { it.length }.let { chars ->
            if (chars <= SHORT_CHARS) DEFAULT_DURATION_MS else chars * LONG_MS_PER_CHAR
        }
    }
}

/** The app's one [InAppToastState], provided by the activity. */
val LocalInAppToast = staticCompositionLocalOf { InAppToastState() }

@Composable
fun rememberInAppToast(): InAppToastState = LocalInAppToast.current

/** For what shares the toast's corner (a card, a player's top bar): while it is on screen the toast stands under it. */
@Composable
fun Modifier.keepsToastBelow(): Modifier {
    val toast = LocalInAppToast.current
    val owner = remember { Any() }
    DisposableEffect(toast, owner) { onDispose { toast.clearEdge(owner) } }
    return onGloballyPositioned { toast.setEdge(owner, it.boundsInWindow().bottom) }
}
