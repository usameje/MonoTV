package tv.own.owntv.features.shell.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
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
