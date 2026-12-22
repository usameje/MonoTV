package tv.own.owntv.ui.shared.epg

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class EpgFormattersTest {

    @Test
    fun `programmePhase classifies past, now, and later boundaries`() {
        assertEquals(EpgProgrammePhase.PAST, programmePhase(100L, 200L, 200L))
        assertEquals(EpgProgrammePhase.PAST, programmePhase(100L, 200L, 250L))
        assertEquals(EpgProgrammePhase.NOW, programmePhase(100L, 200L, 100L))
        assertEquals(EpgProgrammePhase.NOW, programmePhase(100L, 200L, 199L))
        assertEquals(EpgProgrammePhase.LATER, programmePhase(100L, 200L, 99L))
    }

    @Test
    fun `programmeProgress clamps to zero-one and handles invalid intervals`() {
        assertEquals(0f, programmeProgress(100L, 100L, 100L), 0.0001f)
        assertEquals(0f, programmeProgress(200L, 100L, 150L), 0.0001f)
        assertEquals(0f, programmeProgress(100L, 200L, 50L), 0.0001f)
        assertEquals(0.5f, programmeProgress(100L, 200L, 150L), 0.0001f)
        assertEquals(1f, programmeProgress(100L, 200L, 250L), 0.0001f)
    }

    @Test
    fun `remaining and until-start minutes round up cleanly`() {
        assertEquals(0L, programmeMinutesRemaining(stopMs = 60_000L, nowMs = 60_000L))
        assertEquals(0L, programmeMinutesRemaining(stopMs = 60_000L, nowMs = 90_000L))
        assertEquals(1L, programmeMinutesRemaining(stopMs = 60_001L, nowMs = 60_000L))
        assertEquals(2L, programmeMinutesRemaining(stopMs = 120_001L, nowMs = 60_000L))
        assertEquals(1L, programmeMinutesUntilStart(startMs = 60_001L, nowMs = 60_000L))
        assertEquals(0L, programmeMinutesUntilStart(startMs = 50_000L, nowMs = 60_000L))
    }

    @Test
    fun `durationMinutes returns positive whole minutes or null`() {
        assertNull(programmeDurationMinutes(1_000L, 1_000L))
        assertNull(programmeDurationMinutes(1_000L, 30_000L))
        assertEquals(95, programmeDurationMinutes(0L, 95 * 60_000L))
    }

    @Test
    fun `formatTimeRangeLtr converts Arabic digits and wraps in LTR isolate`() {
        val formatted = formatTimeRangeLtr("٢٠:٠٥", "٢١:٤٠")
        assertEquals("\u206620:05 – 21:40\u2069", formatted)
    }

    @Test
    fun `formatChannelLabel respects showNumber and trims name`() {
        assertEquals("259 · Sky Cinema", formatChannelLabel(259, true, " Sky Cinema "))
        assertEquals("Sky Cinema", formatChannelLabel(259, false, " Sky Cinema "))
        assertEquals("Sky Cinema", formatChannelLabel(null, true, "Sky Cinema"))
        assertEquals("259", formatChannelLabel(259, true, "   "))
        assertEquals("42", formatChannelNumber(42))
        assertEquals("", formatChannelNumber(null))
    }

    @Test
    fun `matchScorePercent clamps between 0 and 100`() {
        assertEquals(0, matchScorePercent(-0.2))
        assertEquals(85, matchScorePercent(0.846))
        assertEquals(100, matchScorePercent(1.4))
    }

    @Test
    fun `ageText shows the tier and never a raw code`() {
        assertEquals("\u2066+12\u2069", ageText("PG-13"))
        assertEquals("\u2066+16\u2069", ageText("FSK 16"))
        assertEquals("\u2066+18\u2069", ageText("TV-MA"))
        assertNull(ageText("NR"))
        assertNull(ageText(null))
    }

    @Test
    fun `isolated wraps a text in its own direction`() {
        assertEquals("\u2068Late Film\u2069", isolated("Late Film"))
    }
}
