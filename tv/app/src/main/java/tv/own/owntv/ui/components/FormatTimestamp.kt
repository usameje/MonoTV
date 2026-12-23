package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalResources
import tv.own.owntv.R

/**
 * 0:42 / 23:45 / 1:23:45 style timestamp — the app's one duration format.
 *
 * Used for a resume position, the player's elapsed/remaining readout and the audio bar alike. The
 * player used to carry two private copies of this arithmetic against a duplicate pair of string
 * resources (`player_track_*`), which were byte-identical to these in every locale.
 */
@Composable
fun formatTimestamp(ms: Long): String = formatTimestamp(LocalResources.current, ms)

/** The same format outside composition — a value read at a button press rather than on every tick. */
fun formatTimestamp(res: android.content.res.Resources, ms: Long): String {
    val totalSec = ms.coerceAtLeast(0L) / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) {
        res.getString(R.string.common_timestamp_hours, h, m, s)
    } else {
        res.getString(R.string.common_timestamp_minutes, m, s)
    }
}
