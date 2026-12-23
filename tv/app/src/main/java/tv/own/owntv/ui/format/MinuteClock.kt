package tv.own.owntv.ui.format

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/**
 * The wall clock, ticking on each minute boundary. A row's time left and progress read the clock only
 * when it recomposes, and a row whose programme has not changed is skipped — so without a ticking
 * input they freeze at the moment the list was drawn.
 */
@Composable
internal fun rememberMinuteClock(): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000 - (System.currentTimeMillis() % 60_000))
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}
