package tv.own.owntv.features.live.mono

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.SettingsRepository.LiveView

/** Which of the two views the Live page opens with. That the choice is kept is ProfilePositionsTest's. */
class LiveViewChoiceTest {
    /** A visit of the page after the app started, with [saved] in the settings. */
    private fun visit(saved: LiveView, guideAsked: Boolean = false) = LiveViewChoice().apply { opened(guideAsked); read(saved) }

    @Test
    fun `nothing shows before the saved view is known, unless one was asked for`() {
        assertFalse(LiveViewChoice().ready)
        assertTrue(LiveViewChoice().apply { opened(guideAsked = true) }.run { ready && guide })
    }

    @Test
    fun `the saved view shows, also after a restart`() {
        assertFalse(visit(LiveView.LIST).guide)
        assertTrue(visit(LiveView.GUIDE).guide)
        val chosen = visit(LiveView.LIST).apply { chosen(LiveView.GUIDE) }
        assertTrue(chosen.guide)
        chosen.opened(guideAsked = false)
        assertTrue("and on the next visit", chosen.guide)
    }

    @Test
    fun `go to channel and the guide asked for win for one visit alone`() {
        val view = visit(LiveView.GUIDE).apply { ask(LiveView.LIST) }
        assertFalse(view.guide)
        view.opened(guideAsked = false)
        assertTrue(view.guide)

        val other = visit(LiveView.LIST, guideAsked = true)
        assertTrue(other.guide)
        other.guideGone()
        assertFalse(other.guide)
    }

    @Test
    fun `the pill wins over what was asked for`() {
        val view = visit(LiveView.LIST, guideAsked = true).apply { chosen(LiveView.LIST) }
        assertFalse(view.guide)
        view.guideGone()
        assertFalse(view.guide)
    }

    @Test
    fun `a guide no longer asked for leaves a wish for the cards alone`() {
        assertFalse(visit(LiveView.GUIDE).apply { ask(LiveView.LIST); guideGone() }.guide)
    }
}
