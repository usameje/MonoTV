package tv.own.owntv.ui.shared.format

import android.content.Context
import android.text.format.DateFormat
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Whether a time of day has 24 hours or 12, for the whole app. Reading it in a composition follows a change. */
object ClockHours {
    /** The user's choice in Settings; null: as the device has it. */
    var use24: Boolean? by mutableStateOf(null)

    fun is24(context: Context): Boolean = use24 ?: DateFormat.is24HourFormat(context)
}

// The hours and minutes of a pattern, with whatever a language writes between them.
private val HOUR_AND_MINUTE = Regex("([HhKk])[HhKk]*(?:'[^']*'|[^\\p{L}'])*m+")
private val DAY_PERIOD = Regex("[bB]+")

/** [pattern] with two digits for the hour and the minute and a colon between them; the rest stays the language's own. */
fun steadyClockPattern(pattern: String): String = HOUR_AND_MINUTE
    .replace(pattern) { if (it.groupValues[1] in "Hk") "HH:mm" else "hh:mm" }
    .replace(DAY_PERIOD, "a")
    .replace('\u202F', ' ')

/** How [locale] writes a time of day on its own: "14:18", or "02:18 PM" with the mark where the language has it. */
fun clockFormat(locale: Locale, is24: Boolean, zone: TimeZone = TimeZone.getDefault()): SimpleDateFormat {
    val pattern = DateFormat.getBestDateTimePattern(locale, if (is24) "Hm" else "hm")
    return SimpleDateFormat(steadyClockPattern(pattern), locale).apply { timeZone = zone }
}

/** A time of day in the hours the user has chosen, for the clock and programme times alike. */
fun formatClock(context: Context, millis: Long, zone: TimeZone = TimeZone.getDefault()): String =
    clockFormat(context.resources.configuration.locales[0], ClockHours.is24(context), zone).format(Date(millis)).westernDigits()

/** Minutes since midnight as a time of day. */
fun formatClockMinutes(context: Context, minuteOfDay: Int): String =
    formatClock(context, minuteOfDay * 60_000L, TimeZone.getTimeZone("UTC"))

/** The hour alone: "14", or "02 PM". */
fun formatClockHour(context: Context, hour: Int): String = formatClockMinutes(context, hour * 60).replace(Regex(":\\d+"), "")
