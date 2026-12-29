package tv.own.owntv.ui.format

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.ui.shared.format.ClockHours
import tv.own.owntv.ui.shared.format.clockFormat
import tv.own.owntv.ui.shared.format.formatClockHour
import tv.own.owntv.ui.shared.format.formatClockMinutes
import tv.own.owntv.ui.shared.format.steadyClockPattern
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/** Every time of day has two digits for the hour and the minute, in 12 and in 24 hours. */
@RunWith(RobolectricTestRunner::class)
@Config(application = android.app.Application::class, sdk = [34])
class ClockFormatTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val afternoon = 14 * 60 + 18
    private val early = 7 * 60 + 5

    @After fun reset() {
        ClockHours.use24 = null
    }

    @Test fun `24 hours have no mark and always two digits`() {
        ClockHours.use24 = true
        assertEquals("14:18", formatClockMinutes(context, afternoon))
        assertEquals("07:05", formatClockMinutes(context, early))
        assertEquals("00:00", formatClockMinutes(context, 0))
        assertEquals("14", formatClockHour(context, 14))
    }

    @Test fun `12 hours have the mark and always two digits`() {
        ClockHours.use24 = false
        assertEquals("02:18 PM", formatClockMinutes(context, afternoon))
        assertEquals("07:05 AM", formatClockMinutes(context, early))
        assertEquals("12:00 AM", formatClockMinutes(context, 0))
        assertEquals("02 PM", formatClockHour(context, 14))
    }

    @Test @Config(qualifiers = "ar-rEG-ldrtl") fun `Arabic writes the mark after the time, and a range starts at the right`() {
        ClockHours.use24 = false
        assertEquals("02:18 م", formatClockMinutes(context, afternoon))
        assertEquals("07:05 ص", formatClockMinutes(context, early))
        // Bare digits have no direction of their own, so the text brings it.
        assertEquals("\u200F14:18 – 15:30", context.getString(R.string.content_epg_time_range, "14:18", "15:30"))
    }

    @Test fun `no language writes an hour of one digit or another sign in between`() {
        val time = Regex("(?:^|\\D)\\d\\d:\\d\\d(?:\\D|$)")
        val utc = TimeZone.getTimeZone("UTC")
        listOf("en", "bn", "ckb", "cs", "da", "de", "es", "es-US", "eu", "fr", "fr-CA", "fi", "hi", "hu", "it", "ja", "ko", "ml", "nb", "nl", "pl", "pt", "ru", "sv", "tr", "uk", "zh-CN", "zh-TW").forEach { tag ->
            for (is24 in listOf(true, false)) {
                val text = clockFormat(Locale.forLanguageTag(tag), is24, utc).format(Date(early * 60_000L))
                assertTrue("$tag: $text", text.replace(Regex("\\p{Nd}")) { Character.getNumericValue(it.value[0]).toString() }.contains(time))
            }
        }
    }

    @Test fun `a date before the time keeps its own form`() {
        assertEquals("d MMM, HH:mm", steadyClockPattern("d MMM, H:mm"))
        assertEquals("d. MMM 'um' HH:mm", steadyClockPattern("d. MMM 'um' HH.mm"))
        assertEquals("HH:mm", steadyClockPattern("HH 'h' mm"))
        assertEquals("ahh:mm", steadyClockPattern("Bh:mm"))
        assertEquals("EEE d MMM", steadyClockPattern("EEE d MMM"))
    }
}
