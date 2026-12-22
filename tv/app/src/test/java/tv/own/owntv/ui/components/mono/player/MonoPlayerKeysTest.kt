package tv.own.owntv.ui.components.mono.player

import androidx.compose.ui.input.key.Key
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoPlayerKeysTest {
    private val minute = 60_000L

    private class FakePlayback(var position: Long = 60_000L) : MonoPlayback {
        val seeks = mutableListOf<Long>()
        val calls = mutableListOf<String>()
        override fun positionMs() = position
        override fun durationMs() = 10 * 60_000L
        override fun bufferedMs() = 0L
        override fun togglePlay() { calls += "toggle" }
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun seekTo(positionMs: Long) { seeks += positionMs; position = positionMs }
    }

    /** One full press (down, then up) through a fresh handler; returns the seeks, calls and reveals. */
    private fun press(key: PlayerKey, area: PlayerKeyArea): Triple<FakePlayback, List<Boolean>, Pair<Boolean, Boolean>> {
        val playback = FakePlayback()
        val reveals = mutableListOf<Boolean>()
        val keys = PlayerKeyHandler(SeekScrubber())
        val down = keys.onKey(key, true, 0, 0L, area, playback) { reveals += it }
        val up = keys.onKey(key, false, 0, 50L, area, playback) { reveals += it }
        return Triple(playback, reveals, down to up)
    }

    @Test
    fun mediaKeysArePhysical_rewindBack_fastForwardForward() {
        // Compose's Key is the remote's key code: no layout direction goes in, so the Arabic (RTL) UI maps the same.
        assertEquals(PlayerKey.REWIND, playerKeyOf(Key.MediaRewind))
        assertEquals(PlayerKey.FAST_FORWARD, playerKeyOf(Key.MediaFastForward))
        assertEquals(PlayerKey.LEFT, playerKeyOf(Key.DirectionLeft))
        assertEquals(PlayerKey.RIGHT, playerKeyOf(Key.DirectionRight))
        assertEquals(PlayerKey.PLAY_PAUSE, playerKeyOf(Key.MediaPlayPause))
        assertEquals(PlayerKey.PLAY, playerKeyOf(Key.MediaPlay))
        assertEquals(PlayerKey.PAUSE, playerKeyOf(Key.MediaPause))
        assertEquals(PlayerKey.OK, playerKeyOf(Key.DirectionCenter))
        assertEquals(PlayerKey.OK, playerKeyOf(Key.Enter))
        assertEquals(PlayerKey.OK, playerKeyOf(Key.NumPadEnter))
        assertEquals(null, playerKeyOf(Key.Back))
    }

    @Test
    fun rewindAndFastForward_seekInEveryState_revealingTheBarOnlyWhenHidden() {
        PlayerKeyArea.entries.forEach { area ->
            val hidden = area == PlayerKeyArea.CONTROLS_HIDDEN
            assertEquals(PlayerKeyAction.Seek(false, hidden), playerKeyAction(PlayerKey.REWIND, area))
            assertEquals(PlayerKeyAction.Seek(true, hidden), playerKeyAction(PlayerKey.FAST_FORWARD, area))
            val (rw, rwReveals, rwConsumed) = press(PlayerKey.REWIND, area)
            assertEquals("$area rewind", listOf(minute - 10_000L), rw.seeks)
            assertEquals(listOf(hidden), rwReveals)
            assertEquals(true to true, rwConsumed)
            val (ff, _, _) = press(PlayerKey.FAST_FORWARD, area)
            assertEquals("$area fast-forward", listOf(minute + 10_000L), ff.seeks)
        }
    }

    @Test
    fun leftRight_seekOnlyHiddenOrOnTheBar_elsewhereMoveFocus() {
        assertEquals(PlayerKeyAction.Seek(false, true), playerKeyAction(PlayerKey.LEFT, PlayerKeyArea.CONTROLS_HIDDEN))
        assertEquals(PlayerKeyAction.Seek(true, false), playerKeyAction(PlayerKey.RIGHT, PlayerKeyArea.SEEK_BAR))
        listOf(PlayerKeyArea.BUTTON_ROW, PlayerKeyArea.SIDE_PANEL).forEach { area ->
            assertEquals(PlayerKeyAction.Pass, playerKeyAction(PlayerKey.LEFT, area))
            assertEquals(PlayerKeyAction.Pass, playerKeyAction(PlayerKey.RIGHT, area))
            val (playback, reveals, consumed) = press(PlayerKey.LEFT, area)
            assertTrue(playback.seeks.isEmpty())
            assertTrue(reveals.isEmpty())
            assertEquals("not consumed: focus moves", false to false, consumed)
        }
    }

    @Test
    fun playPauseKeys_everywhere_onceAPress_focusNotMoved() {
        PlayerKeyArea.entries.forEach { area ->
            val (toggle, reveals, consumed) = press(PlayerKey.PLAY_PAUSE, area)
            assertEquals(listOf("toggle"), toggle.calls)
            assertEquals("never moves focus", listOf(false), reveals)
            assertEquals("down and up both consumed", true to true, consumed)
            assertEquals(listOf("play"), press(PlayerKey.PLAY, area).first.calls)
            assertEquals(listOf("pause"), press(PlayerKey.PAUSE, area).first.calls)
        }
    }

    @Test
    fun heldPlayPause_togglesOnce() {
        val playback = FakePlayback()
        val keys = PlayerKeyHandler(SeekScrubber())
        repeat(5) { keys.onKey(PlayerKey.PLAY_PAUSE, true, it, it * 50L, PlayerKeyArea.BUTTON_ROW, playback) {} }
        keys.onKey(PlayerKey.PLAY_PAUSE, false, 0, 300L, PlayerKeyArea.BUTTON_ROW, playback) {}
        assertEquals(listOf("toggle"), playback.calls)
    }

    @Test
    fun heldRewind_speedsUpLikeLeft_andSeeksOnceOnRelease() {
        val playback = FakePlayback(position = 5 * minute)
        val scrubber = SeekScrubber()
        val keys = PlayerKeyHandler(scrubber)
        keys.onKey(PlayerKey.REWIND, true, 0, 0L, PlayerKeyArea.BUTTON_ROW, playback) {}
        keys.onKey(PlayerKey.REWIND, true, 12, SEEK_REPEAT_INTERVAL_MS, PlayerKeyArea.BUTTON_ROW, playback) {}
        assertEquals("target shown while held", 5 * minute - 30_000L, scrubber.targetMs)
        assertTrue("no real seek while held", playback.seeks.isEmpty())
        keys.onKey(PlayerKey.REWIND, false, 0, 500L, PlayerKeyArea.BUTTON_ROW, playback) {}
        assertEquals(listOf(5 * minute - 30_000L), playback.seeks)
    }

    @Test
    fun firstHeldSeekKeyWins() {
        val playback = FakePlayback()
        val keys = PlayerKeyHandler(SeekScrubber())
        val area = PlayerKeyArea.SEEK_BAR
        keys.onKey(PlayerKey.LEFT, true, 0, 0L, area, playback) {}
        assertTrue("fast-forward swallowed", keys.onKey(PlayerKey.FAST_FORWARD, true, 0, 300L, area, playback) {})
        assertTrue(keys.onKey(PlayerKey.FAST_FORWARD, false, 0, 350L, area, playback) {})
        assertTrue("no seek from the swallowed key", playback.seeks.isEmpty())
        keys.onKey(PlayerKey.LEFT, false, 0, 400L, area, playback) {}
        assertEquals(listOf(minute - 10_000L), playback.seeks)

        // The other way round, on the button row: Left would move the focus, but Rewind is held.
        val row = PlayerKeyArea.BUTTON_ROW
        keys.onKey(PlayerKey.REWIND, true, 0, 1_000L, row, playback) {}
        assertTrue("left swallowed, focus stays", keys.onKey(PlayerKey.LEFT, true, 0, 1_100L, row, playback) {})
        assertTrue(keys.onKey(PlayerKey.LEFT, false, 0, 1_150L, row, playback) {})
        keys.onKey(PlayerKey.REWIND, false, 0, 1_200L, row, playback) {}
        assertEquals(listOf(minute - 10_000L, minute - 20_000L), playback.seeks)

        // Released: the next key is free again.
        assertFalse(keys.onKey(PlayerKey.RIGHT, true, 0, 2_000L, row, playback) {})
    }

    @Test
    fun ok_togglesOnlyOnTheSeekBar_focusStays() {
        assertEquals(PlayerKeyAction.TogglePlay, playerKeyAction(PlayerKey.OK, PlayerKeyArea.SEEK_BAR))
        val (bar, reveals, consumed) = press(PlayerKey.OK, PlayerKeyArea.SEEK_BAR)
        assertEquals(listOf("toggle"), bar.calls)
        assertEquals("focus stays on the bar", listOf(false), reveals)
        assertEquals(true to true, consumed)
        // Hidden: not the player's, so the controls' "any key only shows them" takes it. Row and panel: presses the focused item.
        listOf(PlayerKeyArea.CONTROLS_HIDDEN, PlayerKeyArea.BUTTON_ROW, PlayerKeyArea.SIDE_PANEL).forEach { area ->
            assertEquals(PlayerKeyAction.Pass, playerKeyAction(PlayerKey.OK, area))
            val (playback, _, notConsumed) = press(PlayerKey.OK, area)
            assertTrue("$area", playback.calls.isEmpty())
            assertEquals(false to false, notConsumed)
        }
    }

    @Test
    fun heldOk_togglesOnce() {
        val playback = FakePlayback()
        val keys = PlayerKeyHandler(SeekScrubber())
        repeat(6) { keys.onKey(PlayerKey.OK, true, it, it * 50L, PlayerKeyArea.SEEK_BAR, playback) {} }
        assertTrue(keys.onKey(PlayerKey.OK, false, 0, 400L, PlayerKeyArea.SEEK_BAR, playback) {})
        assertEquals(listOf("toggle"), playback.calls)
    }

    @Test
    fun ok_whileASeekIsHeld_doesNothing() {
        val playback = FakePlayback()
        val keys = PlayerKeyHandler(SeekScrubber())
        val bar = PlayerKeyArea.SEEK_BAR
        keys.onKey(PlayerKey.RIGHT, true, 0, 0L, bar, playback) {}
        assertTrue("swallowed", keys.onKey(PlayerKey.OK, true, 0, 100L, bar, playback) {})
        assertTrue(keys.onKey(PlayerKey.OK, false, 0, 150L, bar, playback) {})
        assertTrue("no toggle", playback.calls.isEmpty())
        keys.onKey(PlayerKey.RIGHT, false, 0, 200L, bar, playback) {}
        assertEquals(listOf(minute + 10_000L), playback.seeks)
        keys.onKey(PlayerKey.OK, true, 0, 300L, bar, playback) {}
        assertEquals("released: OK works again", listOf("toggle"), playback.calls)
    }
}
