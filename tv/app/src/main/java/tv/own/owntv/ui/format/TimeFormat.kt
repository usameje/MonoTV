package tv.own.owntv.ui.format

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.ui.shared.format.ClockHours
import tv.own.owntv.ui.shared.format.clockFormat
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.steadyClockPattern
import tv.own.owntv.ui.shared.format.westernDigits
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

internal data class DateFormatterKey(
    val locale: Locale,
    val skeleton: String,
    val timeZoneId: String,
)

@Composable
fun rememberSystemTimeFormatter(): (Long) -> String {
    val context = LocalContext.current
    val configuration = LocalConfiguration.current
    val is24 = ClockHours.is24(context)
    val zone = TimeZone.getDefault()
    val formatter = remember(configuration, is24, zone.id) { clockFormat(configuration.locales[0], is24, zone) }
    return remember(formatter) {
        val date = Date(0L)
        val format: (Long) -> String = { ms ->
            date.time = ms
            formatter.format(date).westernDigits()
        }
        format
    }
}

fun formatSystemTime(context: Context, ms: Long): String = formatClock(context, ms)

@Composable
fun rememberBestDateFormatter(
    skeleton: String,
): (Long) -> String {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val timeZone = TimeZone.getDefault()
    val key = DateFormatterKey(locale, skeleton, timeZone.id)
    val formatter = remember(key) {
        bestDateFormatter(locale, skeleton, timeZone)
    }
    return remember(formatter) { { ms -> formatter.format(Date(ms)) } }
}

/**
 * A localized day for an episode's air date, formatted **in UTC** — see `AirDate` in core. An air
 * date is a calendar day rather than an instant, and formatting UTC midnight in the device's own
 * zone would show the day before to everyone west of it.
 */
@Composable
fun rememberAirDateFormatter(): (Long) -> String {
    val configuration = LocalConfiguration.current
    val locale = configuration.locales[0]
    val formatter = remember(locale) {
        bestDateFormatter(locale, AIR_DATE_SKELETON, tv.own.owntv.core.content.AirDate.UTC)
    }
    return remember(formatter) { { ms -> formatter.format(Date(ms)) } }
}

/** Year, abbreviated month, day — the shortest form that still identifies a specific broadcast. */
private const val AIR_DATE_SKELETON = "yMMMd"

fun formatBestDate(
    context: Context,
    skeleton: String,
    ms: Long,
): String {
    val locale = context.resources.configuration.locales[0]
    return bestDateFormatter(locale, skeleton, TimeZone.getDefault()).format(Date(ms))
}

fun formatBestDateTime(
    context: Context,
    dateSkeleton: String,
    ms: Long,
): String {
    val skeleton = combinedDateTimeSkeleton(dateSkeleton, ClockHours.is24(context))
    return formatBestDate(context, skeleton, ms).westernDigits()
}

/** The date part of [dateSkeleton] plus the time in the chosen hours. Any time fields the
 *  caller left in are dropped first: two hour fields ("jm" + "Hm") make getBestDateTimePattern throw. */
internal fun combinedDateTimeSkeleton(dateSkeleton: String, is24Hour: Boolean): String =
    dateSkeleton.filterNot { it in TIME_FIELDS } + if (is24Hour) "Hm" else "hm"

/** Skeleton letters for hour, minute, second and day period. */
private const val TIME_FIELDS = "hHkKjJCmsabB"

private fun bestDateFormatter(
    locale: Locale,
    skeleton: String,
    timeZone: TimeZone,
): SimpleDateFormat {
    val pattern = steadyClockPattern(DateFormat.getBestDateTimePattern(locale, skeleton))
    return SimpleDateFormat(pattern, locale).apply { this.timeZone = timeZone }
}
