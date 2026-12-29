package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.features.settings.page.BadgeTone
import tv.own.owntv.features.settings.page.SettingsBadge
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

class SourceFactsAndGuideBadgeTest {

    private val playlistLabels = PlaylistFactLabels(
        type = "Type",
        channels = "Channels",
        movies = "Movies",
        series = "Series",
        expiry = "Expires",
        autoRefresh = "Auto refresh",
    )

    @Test
    fun `playlist facts include every known field with grouped numbers and never an address`() {
        val address = "http://provider.example.com:8080/get.php?username=u&password=p"
        val facts = buildPlaylistFacts(
            typeName = "Xtream",
            channels = 1707,
            movies = 12345,
            series = 42,
            expiry = "31 Dec 2026",
            autoRefreshLabel = "Every 12 hours",
            labels = playlistLabels,
            locale = Locale.US,
        )
        assertEquals(
            listOf(
                "Type" to "Xtream",
                "Channels" to "1,707",
                "Movies" to "12,345",
                "Series" to "42",
                "Expires" to "31 Dec 2026",
                "Auto refresh" to "Every 12 hours",
            ),
            facts.map { it.label to it.value },
        )
        facts.forEach { fact ->
            assertFalse(fact.value.contains("http"))
            assertFalse(fact.value.contains(address))
            assertFalse(fact.label.contains("http"))
        }
    }

    @Test
    fun `playlist facts contain only the type when nothing else is known`() {
        val facts = buildPlaylistFacts(
            typeName = "M3U",
            channels = 0,
            movies = 0,
            series = 0,
            expiry = null,
            autoRefreshLabel = null,
            labels = playlistLabels,
            locale = Locale.US,
        )
        assertEquals(listOf("Type" to "M3U"), facts.map { it.label to it.value })
    }

    @Test
    fun `guide badge covers failed, synced today, synced earlier, not synced and active states`() {
        val utc = TimeZone.getTimeZone("UTC")
        val now = utcMillis(2026, Calendar.MARCH, 15, 14, 30)
        val earlierToday = utcMillis(2026, Calendar.MARCH, 15, 9, 15)
        val yesterday = utcMillis(2026, Calendar.MARCH, 14, 22, 0)

        fun badge(
            lastSyncAt: Long? = null,
            lastError: String? = null,
            syncing: Boolean = false,
            deleting: Boolean = false,
        ) = epgSyncBadge(
            lastSyncAt = lastSyncAt,
            lastError = lastError,
            syncing = syncing,
            deleting = deleting,
            failedLabel = "Failed",
            notSyncedLabel = "Not synced",
            formatTime = { "09:15" },
            formatDayMonth = { "14 Mar" },
            nowMs = now,
            timeZone = utc,
        )

        assertEquals(SettingsBadge("Failed", BadgeTone.BAD), badge(lastSyncAt = earlierToday, lastError = "timeout"))
        assertEquals(SettingsBadge("09:15", BadgeTone.GOOD), badge(lastSyncAt = earlierToday))
        assertEquals(SettingsBadge("14 Mar", BadgeTone.GOOD), badge(lastSyncAt = yesterday))
        assertEquals(SettingsBadge("Not synced", BadgeTone.NEUTRAL), badge())
        assertNull(badge(lastSyncAt = earlierToday, syncing = true))
        assertNull(badge(lastSyncAt = earlierToday, deleting = true))
    }

    private fun utcMillis(year: Int, month: Int, day: Int, hour: Int, minute: Int): Long =
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, hour, minute, 0)
        }.timeInMillis
}
