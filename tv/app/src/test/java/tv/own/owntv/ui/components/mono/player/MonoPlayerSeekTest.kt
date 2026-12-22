package tv.own.owntv.ui.components.mono.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoPlayerSeekTest {
    private val minute = 60_000L
    private val duration = 10 * minute

    @Test
    fun step_is10s_andGrowsWhileHeld() {
        assertEquals(10_000L, seekStepMs(0))
        assertEquals(10_000L, seekStepMs(9))
        assertEquals(20_000L, seekStepMs(10))
        assertEquals(30_000L, seekStepMs(25))
        assertEquals(60_000L, seekStepMs(45))
        assertEquals(60_000L, seekStepMs(500))
    }

    @Test
    fun leftGoesBack_rightGoesForward_targetPendingUntilCommit() {
        val s = SeekScrubber()
        assertEquals(70_000L, s.press(forward = true, repeatCount = 0, nowMs = 0, positionMs = minute, durationMs = duration))
        assertEquals(60_000L, s.press(forward = false, repeatCount = 0, nowMs = 50, positionMs = minute, durationMs = duration))
        assertEquals(60_000L, s.targetMs)
        assertEquals(60_000L, s.commit())
        assertNull(s.targetMs)
        assertNull(s.commit())
    }

    @Test
    fun held_movesFromThePendingTarget_throttled_andFaster() {
        val s = SeekScrubber()
        s.press(true, 0, nowMs = 0, positionMs = 0, durationMs = duration)
        assertNull("repeat inside the interval is skipped", s.press(true, 1, nowMs = 100, positionMs = 0, durationMs = duration))
        assertEquals(20_000L, s.press(true, 2, nowMs = SEEK_REPEAT_INTERVAL_MS, positionMs = 0, durationMs = duration))
        assertEquals(40_000L, s.press(true, 12, nowMs = 2 * SEEK_REPEAT_INTERVAL_MS, positionMs = 0, durationMs = duration))
    }

    @Test
    fun clampsToStartAndBeforeTheEnd_andNeverSeeksWithoutALength() {
        val s = SeekScrubber()
        assertEquals(0L, s.press(false, 0, 0, positionMs = 3_000L, durationMs = duration))
        s.commit()
        assertEquals(duration - 1_000L, s.press(true, 0, 0, positionMs = duration - 2_000L, durationMs = duration))
        s.commit()
        assertNull(s.press(true, 0, 0, positionMs = 0L, durationMs = 0L))
        assertNull(s.targetMs)
    }

    @Test
    fun back_oneStepAtATime() {
        assertEquals(PlayerBackStep.ToStyleList, playerBackStep(PlayerPanel.SUBTITLE_STYLE, styleSettingOpen = true, controlsVisible = true))
        assertEquals(
            PlayerBackStep.ToPanel(PlayerPanel.SUBTITLES),
            playerBackStep(PlayerPanel.SUBTITLE_STYLE, styleSettingOpen = false, controlsVisible = true),
        )
        PlayerPanel.entries.filter { it != PlayerPanel.SUBTITLE_STYLE }.forEach {
            assertEquals(PlayerBackStep.ClosePanel, playerBackStep(it, styleSettingOpen = false, controlsVisible = true))
        }
        assertEquals(PlayerBackStep.HideControls, playerBackStep(null, styleSettingOpen = false, controlsVisible = true))
        assertEquals(PlayerBackStep.Exit, playerBackStep(null, styleSettingOpen = false, controlsVisible = false))
    }

    @Test
    fun hud_backHidesThenLeaves() {
        val hud = MonoPlayerHud()
        var exits = 0
        hud.back { exits++ }
        assertFalse(hud.visible)
        assertEquals(0, exits)
        hud.back { exits++ }
        assertEquals(1, exits)
        hud.visible = true
        hud.panel = PlayerPanel.AUDIO
        hud.back { exits++ }
        assertTrue("an open panel handles its own Back", hud.visible)
        assertEquals(1, exits)
    }
}
