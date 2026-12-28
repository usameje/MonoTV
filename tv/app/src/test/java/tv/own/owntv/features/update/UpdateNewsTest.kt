package tv.own.owntv.features.update

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.update.UpdateManager.Failure
import tv.own.owntv.core.update.UpdateManager.State
import tv.own.owntv.core.update.UpdateManager.UpdateInfo

class UpdateNewsTest {
    private val info = UpdateInfo("9.9.9", "", "")

    @Test
    fun `a found update is downloaded without a word, also while something plays`() {
        assertEquals(UpdateNewsStep.DOWNLOAD, updateNewsStep(State.Available(info), windowOpen = false, free = false))
    }

    @Test
    fun `nothing is shown while something plays`() {
        listOf(State.Ready(info), State.UpToDate, State.Failed(Failure.CheckNetwork)).forEach {
            assertEquals(UpdateNewsStep.WAIT, updateNewsStep(it, windowOpen = false, free = false))
        }
    }

    @Test
    fun `a ready update is offered in a window, the rest is a toast`() {
        assertEquals(UpdateNewsStep.OFFER, updateNewsStep(State.Ready(info), windowOpen = false, free = true))
        assertEquals(UpdateNewsStep.SAY, updateNewsStep(State.UpToDate, windowOpen = false, free = true))
        assertEquals(UpdateNewsStep.SAY, updateNewsStep(State.Failed(Failure.CheckNetwork), windowOpen = false, free = true))
    }

    @Test
    fun `a ready update waits for a running recording`() {
        assertEquals(UpdateNewsStep.WAIT, updateNewsStep(State.Ready(info), windowOpen = false, free = true, recording = true))
        assertEquals(UpdateNewsStep.SAY, updateNewsStep(State.UpToDate, windowOpen = false, free = true, recording = true))
    }

    @Test
    fun `the permission is a step of its own only until it was given`() {
        assertEquals(R.string.window_update_step_allow, installSteps(mayInstall = false).first())
        assertEquals(installSteps(mayInstall = true), installSteps(mayInstall = false).drop(1))
    }

    @Test
    fun `an open update window says it itself`() {
        listOf(State.Ready(info), State.UpToDate, State.Failed(Failure.CheckNetwork)).forEach {
            assertEquals(UpdateNewsStep.SKIP, updateNewsStep(it, windowOpen = true, free = true))
        }
    }

    @Test
    fun `release notes become headings, bullets and text without marks`() {
        assertEquals(
            listOf(
                NoteLine(NoteKind.HEADING, "Fixed"),
                NoteLine(NoteKind.BULLET, "The guide opens faster"),
                NoteLine(NoteKind.BULLET, "New icons"),
                NoteLine(NoteKind.TEXT, "Thanks"),
            ),
            noteLines("### Fixed\r\n\r\n- The **guide** opens faster\r\n* New icons\r\nThanks\r\n"),
        )
    }
}
