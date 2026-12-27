package tv.own.owntv.features.shell.host

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.features.live.mono.LivePlace
import tv.own.owntv.features.live.mono.LivePlaces
import tv.own.owntv.features.live.mono.LiveViewChoice

/** The guide button of the player, pressed on a channel that was started from Live's Home. */
class ShellPlayerGuideTest {
    @Test
    fun `it opens the guide, not the Home the channel was started from`() {
        var restoreFocus = false
        var section = MainSection.LIVE_TV
        var revealed = 0
        val hooks = ShellNavigationHooks(onFocusChrome = {}, onShortcutSection = { restoreFocus = false })
        val places = LivePlaces().apply { opened(asked = false, back = false); start(guideSaved = false) }
        val view = LiveViewChoice().apply { read(LiveView.LIST) }
        assertEquals(LivePlace.HOME, places.now)

        openGuideFromPlayer({ restoreFocus = true }, { hooks }, { section = it }) { revealed++ }

        // What the Live page does when it is drawn again.
        val guideAsked = section == MainSection.EPG
        places.opened(asked = !restoreFocus && guideAsked, back = restoreFocus)
        if (!restoreFocus) view.opened(guideAsked)
        assertEquals(LivePlace.LIST, places.now)
        assertTrue(view.guide)
        assertEquals(1, revealed)
    }
}
