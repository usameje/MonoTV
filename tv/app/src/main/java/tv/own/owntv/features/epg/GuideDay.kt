package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R

/**
 * "Today", "Tomorrow", "Yesterday", else the weekday and date ("Thu 2 Oct"). [day] is local midnight.
 * [dateToday] adds the date to today, for the top-tab shell, whose bar has none.
 */
@Composable
internal fun guideDayLabel(day: Long, dateToday: Boolean = false): String {
    val today = localMidnight(System.currentTimeMillis())
    val formatDay = tv.own.owntv.ui.format.rememberBestDateFormatter("EEEdMMM")
    return when ((day - today) / DAY_MS_APPROX) {
        0L -> {
            val name = stringResource(R.string.content_epg_today)
            if (dateToday) name + stringResource(R.string.content_epg_bits_separator) + formatDay(day) else name
        }
        1L -> stringResource(R.string.content_epg_tomorrow)
        -1L -> stringResource(R.string.content_epg_yesterday)
        else -> formatDay(day)
    }
}

private const val DAY_MS_APPROX = 24L * 60 * 60 * 1000

/** Local midnight of [ms], so days are counted as the viewer lives them (DST included). */
internal fun localMidnight(ms: Long): Long = java.util.Calendar.getInstance().apply {
    timeInMillis = ms
    set(java.util.Calendar.HOUR_OF_DAY, 0); set(java.util.Calendar.MINUTE, 0)
    set(java.util.Calendar.SECOND, 0); set(java.util.Calendar.MILLISECOND, 0)
}.timeInMillis
