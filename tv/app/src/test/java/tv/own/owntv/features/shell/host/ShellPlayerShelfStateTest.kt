package tv.own.owntv.features.shell.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.parser.XtEpgEntry

class ShellPlayerShelfStateTest {
    @Test
    fun activeLiveProgrammeProgress_returnsFractionOnlyWhileAiring() {
        val entry = XtEpgEntry(
            title = "Evening News",
            description = null,
            startMs = 1_000_000L,
            stopMs = 2_000_000L,
        )

        assertNull(activeLiveProgrammeProgress(null, 1_500_000L))
        assertNull(activeLiveProgrammeProgress(entry.copy(stopMs = entry.startMs), 1_000_000L))
        assertNull(activeLiveProgrammeProgress(entry, 999_999L))
        assertEquals(0.0f, activeLiveProgrammeProgress(entry, 1_000_000L)!!, 0.0001f)
        assertEquals(0.5f, activeLiveProgrammeProgress(entry, 1_500_000L)!!, 0.0001f)
        assertNull(activeLiveProgrammeProgress(entry, 2_000_000L))
        assertNull(activeLiveProgrammeProgress(entry, 2_500_000L))
    }

    @Test
    fun scheduleWithNowNext_addsOnlyWhatTheDayLacks() {
        val channel = ChannelEntity(id = 7, sourceId = 1, name = "Channel", streamUrl = "u")
        fun entry(start: Long, stop: Long) = XtEpgEntry("P$start", null, start, stop)
        val named = EpgNowNext(now = null, next = entry(100, 200), upcoming = listOf(entry(200, 300)))

        val filled = scheduleWithNowNext(emptyList(), named, channel)
        assertEquals(listOf("P100", "P200"), filled.map { it.title })

        val day = listOf(EpgProgrammeEntity(id = 5, sourceId = 1, epgChannelId = "c", startMs = 90, stopMs = 210, title = "Stored"))
        assertEquals(day, scheduleWithNowNext(day, EpgNowNext(null, entry(100, 200)), channel))
        assertEquals(day, scheduleWithNowNext(day, null, channel))
        assertEquals(listOf(5L, -210L), scheduleWithNowNext(day, EpgNowNext(null, entry(210, 300)), channel).map { it.id })
    }

    @Test
    fun episodeProgressFraction_omitsUnstartedAndClampsValidProgress() {
        fun entity(pos: Long, dur: Long) = PlaybackProgressEntity(
            profileId = 1L,
            mediaType = MediaType.EPISODE,
            itemId = 42L,
            positionMs = pos,
            durationMs = dur,
        )

        assertNull(episodeProgressFraction(null))
        assertNull(episodeProgressFraction(entity(pos = 0L, dur = 1_000L)))
        assertNull(episodeProgressFraction(entity(pos = -10L, dur = 1_000L)))
        assertNull(episodeProgressFraction(entity(pos = 500L, dur = 0L)))
        assertEquals(0.25f, episodeProgressFraction(entity(pos = 250L, dur = 1_000L))!!, 0.0001f)
        assertEquals(1.0f, episodeProgressFraction(entity(pos = 1_500L, dur = 1_000L))!!, 0.0001f)
    }
}
