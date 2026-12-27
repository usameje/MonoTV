package tv.own.owntv.features.live.mono

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.LiveView
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon

/** The one row of pills over the cards, and the picker behind its first. */
class LivePillsTest {
    private val all = LivePill.entries.toList()

    @Test
    fun `Home stands first, then the lists, the guide and the search`() {
        assertEquals(
            listOf(LivePill.HOME, LivePill.CATEGORY, LivePill.FAVORITES, LivePill.RECENT, LivePill.GUIDE, LivePill.SEARCH),
            LivePills.shown(listOf(LiveKey.All, LiveKey.Favorites, LiveKey.History), guide = false),
        )
        assertEquals("Home needs no list", listOf(LivePill.HOME, LivePill.CATEGORY, LivePill.GUIDE, LivePill.SEARCH), LivePills.shown(listOf(LiveKey.All), guide = false))
    }

    @Test
    fun `the guide has the day too, and the same lists in the same order`() {
        val lists = listOf(LiveKey.All, LiveKey.Favorites, LiveKey.History)
        assertEquals(listOf(LivePill.HOME, LivePill.CATEGORY, LivePill.FAVORITES, LivePill.RECENT, LivePill.DAY, LivePill.GUIDE, LivePill.SEARCH), LivePills.shown(lists, guide = true))
        assertEquals(listOf(LivePill.HOME, LivePill.CATEGORY, LivePill.DAY, LivePill.GUIDE, LivePill.SEARCH), LivePills.shown(listOf(LiveKey.All), guide = true))
    }

    @Test
    fun `in the guide a list leads to its row, or to its pill when it has none`() {
        val rows = listOf(LiveKey.All, LiveKey.Folder(3))
        for (key in rows) assertTrue(LivePills.ownRow(key, rows))
        assertTrue("a hidden one: the row in its place", LivePills.ownRow(LiveKey.Folder(9), rows))
        for (key in listOf(LiveKey.Favorites, LiveKey.History)) assertFalse(LivePills.ownRow(key, rows))
        assertTrue("with a row of its own", LivePills.ownRow(LiveKey.Favorites, rows + LiveKey.Favorites))
        assertFalse("no playlist, no list", LivePills.ownRow(LiveKey.All, emptyList()))
    }

    @Test
    fun `the pill of the list on show is marked`() {
        assertEquals(LivePill.FAVORITES, LivePills.of(LiveKey.Favorites))
        assertEquals(LivePill.RECENT, LivePills.of(LiveKey.History))
        for (key in listOf(LiveKey.All, LiveKey.Folder(3))) assertEquals(LivePill.CATEGORY, LivePills.of(key))
    }

    @Test
    fun `sideways goes pill by pill and stops at both ends`() {
        assertNull(LivePills.beside(LivePill.HOME, all, towardsEnd = false))
        assertEquals(LivePill.HOME, LivePills.beside(LivePill.CATEGORY, all, towardsEnd = false))
        assertEquals(LivePill.FAVORITES, LivePills.beside(LivePill.CATEGORY, all, towardsEnd = true))
        assertEquals(LivePill.DAY, LivePills.beside(LivePill.GUIDE, all, towardsEnd = false))
        assertNull(LivePills.beside(LivePill.SEARCH, all, towardsEnd = true))
        val short = listOf(LivePill.CATEGORY, LivePill.GUIDE, LivePill.SEARCH)
        assertEquals("over the ones that are not there", LivePill.GUIDE, LivePills.beside(LivePill.CATEGORY, short, towardsEnd = true))
    }

    @Test
    fun `up from the first row goes to the nearest pill`() {
        val centres = mapOf(LivePill.CATEGORY to 0.10f, LivePill.FAVORITES to 0.28f, LivePill.RECENT to 0.42f, LivePill.GUIDE to 0.82f, LivePill.SEARCH to 0.94f)
        val from = (0..5).map { LivePills.above(it, columns = 6, centres) }
        assertEquals(listOf(LivePill.CATEGORY, LivePill.FAVORITES, LivePill.RECENT, LivePill.RECENT, LivePill.GUIDE, LivePill.SEARCH), from)
        assertEquals("before anything was measured", LivePill.CATEGORY, LivePills.above(5, 6, emptyMap()))
    }

    @Test
    fun `in the guide the lists' pills stand over the category list, the others over the timetable`() {
        assertEquals(listOf(LivePill.HOME, LivePill.CATEGORY, LivePill.FAVORITES, LivePill.RECENT), all.filter(LivePills::overCategories))
        val centres = mapOf(LivePill.CATEGORY to 0.12f, LivePill.FAVORITES to 0.28f, LivePill.RECENT to 0.42f, LivePill.GUIDE to 0.80f, LivePill.SEARCH to 0.91f)
        val pane = 1089.dp
        assertEquals(LivePill.CATEGORY, LivePills.nearest(LiveGuideMetrics.categoryShare(pane), centres))
        assertEquals(LivePill.SEARCH, LivePills.nearest(LiveGuideMetrics.stripShare(1f, pane), centres))
        assertEquals(LivePill.RECENT, LivePills.nearest(LiveGuideMetrics.stripShare(0.05f, pane), centres))
    }

    @Test
    fun `Categories on Home opens the guide when the lists open there, else the picker`() {
        val saved = { view: LiveView -> LiveViewChoice().apply { read(view); opened(guideAsked = false) }.guide }
        assertTrue(LivePills.categoriesInGuide(atHome = true, saved(LiveView.GUIDE)))
        assertFalse(LivePills.categoriesInGuide(atHome = true, saved(LiveView.LIST)))
        for (view in LiveView.entries) assertFalse("only on Home", LivePills.categoriesInGuide(atHome = false, saved(view)))
    }

    @Test
    fun `the way from Home to the guide's list goes to the list chosen last, else to the first category`() {
        val rows = listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2)).map { LiveRailItem(it) }
        assertEquals(LiveKey.Folder(2), LivePills.guideRow(LiveKey.Folder(2), rows))
        for (key in listOf(LiveKey.Favorites, LiveKey.History, LiveKey.Folder(9))) assertEquals(LiveKey.All, LivePills.guideRow(key, rows))
        assertNull("no category, no playlist", LivePills.guideRow(LiveKey.All, emptyList()))
    }

    @Test
    fun `after Favourites a closed category is passed over, but not the one on show`() {
        val rows = listOf(LiveRailItem(LiveKey.Folder(1), sealed = true), LiveRailItem(LiveKey.Folder(2)), LiveRailItem(LiveKey.Folder(3)))
        assertEquals(LiveKey.Folder(2), LivePills.guideRow(LiveKey.Favorites, rows))
        assertEquals("already chosen", LiveKey.Folder(1), LivePills.guideRow(LiveKey.Folder(1), rows))
        assertEquals("all closed", LiveKey.Folder(1), LivePills.guideRow(LiveKey.Favorites, rows.take(1)))
    }

    @Test
    fun `a hidden category used last leaves its row to the first, not to its neighbour`() {
        val rows = listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(3))
        val focus = LiveCategoryFocus().apply { focused(LiveKey.Folder(2), 2) }
        assertEquals(0, focus.placeOf(LivePills.guideRow(LiveKey.Folder(2), rows.map { LiveRailItem(it) })!!, rows))
    }

    @Test
    fun `a pill that went away is not aimed at any more`() {
        val focus = LivePillFocus()
        focus.placed(LivePill.CATEGORY, 0.1f)
        focus.placed(LivePill.FAVORITES, 0.3f)
        assertEquals(LivePill.FAVORITES, focus.above(1, 6))
        focus.shown = listOf(LivePill.CATEGORY, LivePill.GUIDE, LivePill.SEARCH)
        assertEquals(LivePill.CATEGORY, focus.above(1, 6))
    }

    @Test
    fun `only OK in the picker chooses a category, and once`() {
        val overlay = MonoLiveOverlayState()
        val item = LiveRailItem(LiveKey.Folder(1), "News", OwnTVIcon.LIST)
        overlay.openPicker()
        assertTrue("the preview's page knows a panel is up", overlay.hasAnyModal)
        assertNull("open, and nothing chosen", overlay.takePicked())
        overlay.pickerOpen = false
        assertNull("Back", overlay.takePicked())
        overlay.openPicker()
        overlay.pick(item)
        assertFalse(overlay.pickerOpen)
        assertEquals(item, overlay.takePicked())
        assertNull(overlay.takePicked())
    }
}
