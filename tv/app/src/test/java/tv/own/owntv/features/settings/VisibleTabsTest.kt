package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.settings.page.MENU_SECTIONS
import tv.own.owntv.features.settings.page.VISIBLE_LIBRARY_TABS
import tv.own.owntv.features.settings.page.VISIBLE_TABS
import tv.own.owntv.features.settings.page.VISIBLE_TOP_BAR_TABS
import tv.own.owntv.features.settings.page.toggleHiddenNavSection
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.mono.MonoTab
import tv.own.owntv.features.shell.mono.label
import tv.own.owntv.features.shell.mono.libraryPages
import tv.own.owntv.features.shell.mono.monoTabs
import tv.own.owntv.features.shell.mono.sectionForTab
import tv.own.owntv.ui.components.OwnTVIcon

class VisibleTabsTest {

    @Test
    fun `switches follow the top bar order then Library with their names and icons`() {
        assertEquals(
            listOf(
                MainSection.LIVE_TV,
                MainSection.EPG,
                MainSection.MOVIES,
                MainSection.SERIES,
                MainSection.SPORTS,
            ),
            VISIBLE_TOP_BAR_TABS.map { it.section },
        )
        assertEquals(
            listOf(MainSection.DOWNLOADS, MainSection.FILES),
            VISIBLE_LIBRARY_TABS.map { it.section },
        )
        assertEquals(VISIBLE_TABS.map { it.section }, MENU_SECTIONS)
        assertFalse(MainSection.HOME in MENU_SECTIONS)
        assertEquals(
            listOf(
                MonoTab.LIVE.label,
                R.string.common_nav_guide,
                MonoTab.MOVIES.label,
                MonoTab.SERIES.label,
                MonoTab.SPORTS.label,
                R.string.common_nav_downloads,
                R.string.files_title,
            ),
            VISIBLE_TABS.map { it.labelRes },
        )
        assertEquals(
            listOf(
                OwnTVIcon.LIVE_TV,
                OwnTVIcon.EPG,
                OwnTVIcon.MOVIES,
                OwnTVIcon.SERIES,
                OwnTVIcon.SPORTS,
                OwnTVIcon.DOWNLOADS,
                OwnTVIcon.FOLDER,
            ),
            VISIBLE_TABS.map { it.icon },
        )
    }

    @Test
    fun `toggling a switch keeps unoffered and unknown stored keys`() {
        val stored = setOf(MainSection.HOME.name, MainSection.MOVIES.name)
        assertEquals(
            setOf(MainSection.HOME.name),
            toggleHiddenNavSection(stored, MainSection.MOVIES, hidden = false),
        )

        val withLegacy = setOf(MainSection.HOME.name, "OLD_TAB")
        val hiddenSports = toggleHiddenNavSection(withLegacy, MainSection.SPORTS, hidden = true)
        assertEquals(setOf(MainSection.HOME.name, "OLD_TAB", MainSection.SPORTS.name), hiddenSports)
        assertEquals(withLegacy, toggleHiddenNavSection(hiddenSports, MainSection.SPORTS, hidden = false))
    }

    @Test
    fun `every offered switch hides a real page and Home hides nothing`() {
        val all = MainSection.staticVisible(emptySet())
        for (item in VISIBLE_TABS) {
            val without = MainSection.staticVisible(setOf(item.section.name))
            when (item.section) {
                MainSection.LIVE_TV -> {
                    assertEquals(MainSection.LIVE_TV, sectionForTab(MonoTab.LIVE, all))
                    assertEquals(MainSection.EPG, sectionForTab(MonoTab.LIVE, without))
                }
                MainSection.EPG -> {
                    assertTrue(MonoTab.LIVE in monoTabs(all - MainSection.LIVE_TV))
                    assertFalse(MonoTab.LIVE in monoTabs(without - MainSection.LIVE_TV))
                }
                MainSection.MOVIES, MainSection.SERIES, MainSection.SPORTS -> {
                    assertNotEquals(monoTabs(all), monoTabs(without))
                }
                MainSection.DOWNLOADS, MainSection.FILES -> {
                    val page = requireNotNull(LibraryPage.of(item.section))
                    assertTrue(page in libraryPages(all))
                    assertFalse(page in libraryPages(without))
                }
                else -> throw AssertionError("Unexpected offered section: ${item.section}")
            }
        }

        val withoutHome = MainSection.staticVisible(setOf(MainSection.HOME.name))
        assertEquals(monoTabs(all), monoTabs(withoutHome))
        assertEquals(libraryPages(all), libraryPages(withoutHome))
        assertEquals(MainSection.HOME, sectionForTab(MonoTab.FOR_YOU, withoutHome))
    }
}
