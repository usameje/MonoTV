package tv.own.owntv.features.shell

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection

class LockedSettingsExitTest {

    private val visible = setOf(MainSection.HOME, MainSection.LIVE_TV, MainSection.MOVIES)

    @Test
    fun `returns to the section Settings was opened from`() {
        assertEquals(MainSection.LIVE_TV, sectionAfterLockedSettings(MainSection.LIVE_TV, visible))
        assertEquals(MainSection.SEARCH, sectionAfterLockedSettings(MainSection.SEARCH, visible))
    }

    @Test
    fun `falls back to For you when that section has left the bar`() {
        assertEquals(MainSection.HOME, sectionAfterLockedSettings(MainSection.SERIES, visible))
    }

    @Test
    fun `never returns to Settings itself`() {
        assertEquals(MainSection.HOME, sectionAfterLockedSettings(MainSection.SETTINGS, visible))
    }
}
