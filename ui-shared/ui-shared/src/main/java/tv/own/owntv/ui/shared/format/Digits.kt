package tv.own.owntv.ui.shared.format

import android.content.Context
import android.text.format.DateFormat
import java.util.Date

/**
 * The new UI writes numbers with Western digits in every language. This turns the Arabic and Persian
 * digits and separators a locale's formatter gives back into those.
 */
fun String.westernDigits(): String {
    if (none { it in '\u0660'..'\u06F9' }) return this
    return buildString(length) {
        for (c in this@westernDigits) {
            append(
                when (c) {
                    in '\u0660'..'\u0669' -> '0' + (c - '\u0660')
                    in '\u06F0'..'\u06F9' -> '0' + (c - '\u06F0')
                    '\u066B' -> '.'
                    '\u066C' -> ','
                    else -> c
                },
            )
        }
    }
}

/** A time of day in the device's 12 or 24 hour setting, for the clock and programme times alike. */
fun formatClock(context: Context, millis: Long): String =
    DateFormat.getTimeFormat(context).format(Date(millis)).westernDigits()
