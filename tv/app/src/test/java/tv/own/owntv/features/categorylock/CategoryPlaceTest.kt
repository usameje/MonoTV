package tv.own.owntv.features.categorylock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.categorylock.CategoryPlace
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.mono.LivePlace
import tv.own.owntv.features.vod.mono.MonoBrowseLevel

/** Which category is on screen, by section. */
class CategoryPlaceTest {
    private val key = LiveKey.Folder(7)

    private fun place(section: MainSection, library: Boolean = false, movies: LiveKey? = key, series: LiveKey? = key) =
        placeOf(section, library, key, movies, series)

    @Test
    fun `Live, Movies and Series each have their own`() {
        assertEquals(CategoryPlace(MediaType.LIVE, key), place(MainSection.LIVE_TV))
        assertEquals(CategoryPlace(MediaType.LIVE, key), place(MainSection.EPG))
        assertEquals(CategoryPlace(MediaType.MOVIE, key), place(MainSection.MOVIES))
        assertEquals(CategoryPlace(MediaType.SERIES, key), place(MainSection.SERIES))
    }

    @Test
    fun `the Live page's Home shows no category, so leaving a locked one for it closes it`() {
        assertNull(liveKey(newUi = true, LivePlace.HOME, key))
        assertNull(placeOf(MainSection.LIVE_TV, false, liveKey(newUi = true, LivePlace.HOME, key), null, null))
        assertNull("nor does a search", liveKey(newUi = true, LivePlace.SEARCH, key))
        assertEquals(key, liveKey(newUi = true, LivePlace.LIST, key))
        assertEquals("before the page was opened", key, liveKey(newUi = true, null, key))
        assertEquals("the old page has no Home", key, liveKey(newUi = false, LivePlace.HOME, key))
    }

    @Test
    fun `a hub, Library and every other section have none`() {
        assertNull(gridKey(MonoBrowseLevel.Hub))
        assertEquals(key, gridKey(MonoBrowseLevel.Grid(key)))
        assertNull(place(MainSection.MOVIES, movies = null))
        assertNull(place(MainSection.LIVE_TV, library = true))
        (MainSection.entries - setOf(MainSection.LIVE_TV, MainSection.EPG, MainSection.MOVIES, MainSection.SERIES)).forEach { assertNull(it.name, place(it)) }
    }
}
