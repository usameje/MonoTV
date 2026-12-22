package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

/**
 * What the hero shows while focus moves over cards: a title once focus has rested on it for
 * [HERO_FOCUS_REST_MS], until then the one before. The rest counts per title: details that arrive for the
 * title under focus do not start it again, and once it is shown they show at once.
 */
internal class RestedTitle<T : Any>(
    /** The first title shows at once (the grid); without, it rests too (a hub row entered from the hero). */
    private val firstAtOnce: Boolean,
    private val wait: suspend (Long) -> Unit = { delay(it) },
) {
    private var restedKey by mutableStateOf<Any?>(null)
    private var last: T? = null

    /** What to show while [key]'s [content] is under focus; null key or content: nothing. */
    fun shown(key: Any?, content: T?): T? {
        if (key == null || content == null) last = null
        else if (key == restedKey || (firstAtOnce && last == null)) last = content
        return last
    }

    /** Runs once per [key]; cancelled when focus moves on. */
    suspend fun rest(key: Any?) {
        if (key != null && key != restedKey && !(firstAtOnce && restedKey == null)) wait(HERO_FOCUS_REST_MS)
        restedKey = key
    }
}

@Composable
internal fun <T : Any> rememberRestedTitle(key: Any?, content: T?, firstAtOnce: Boolean): T? {
    val rested = remember { RestedTitle<T>(firstAtOnce) }
    LaunchedEffect(key) { rested.rest(key) }
    return rested.shown(key, content)
}
