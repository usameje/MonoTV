package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Where Live opens, and where it is when the user comes back to it. */
class LivePlacesTest {
    private fun opened(asked: Boolean = false, back: Boolean = false, guideSaved: Boolean = false, remember: Boolean = false) =
        LivePlaces().apply { opened(asked, back); start(guideSaved, remember) }.now

    @Test
    fun `the first time after the app's start`() {
        assertEquals("saved view channels", LivePlace.HOME, opened())
        assertEquals("saved view guide", LivePlace.LIST, opened(guideSaved = true))
        assertEquals("Remember last category", LivePlace.LIST, opened(remember = true))
        assertEquals("Go to channel, the start-up channel or the guide", LivePlace.LIST, opened(asked = true))
        assertEquals("back from a channel the app started with", LivePlace.LIST, opened(back = true))
    }

    @Test
    fun `nothing is on show until it is known`() {
        val places = LivePlaces()
        places.opened(asked = false, back = false)
        assertNull(places.now)
        assertNull(places.changes.value)
    }

    @Test
    fun `later it is where the user was`() {
        val places = LivePlaces().apply { opened(asked = false, back = false); start(guideSaved = false, rememberList = false) }
        places.toList()
        places.opened(asked = false, back = false)
        assertEquals("another tab", LivePlace.LIST, places.now)
        places.toHome()
        places.opened(asked = false, back = true)
        assertEquals("the player", LivePlace.HOME, places.now)
        assertEquals(LivePlace.HOME, places.changes.value)
        places.opened(asked = true, back = false)
        assertEquals("Go to channel wins", LivePlace.LIST, places.now)
    }

    @Test
    fun `settings read late change nothing any more, and another profile starts over`() {
        val places = LivePlaces()
        places.opened(asked = true, back = false)
        places.start(guideSaved = false, rememberList = false)
        assertEquals(LivePlace.LIST, places.now)
        places.forget()
        places.start(guideSaved = false, rememberList = false)
        assertEquals(LivePlace.HOME, places.now)
    }

    @Test
    fun `the end of a search leads back to where it was started`() {
        val places = LivePlaces().apply { opened(asked = false, back = false); start(guideSaved = false, rememberList = false) }
        places.toSearch()
        assertEquals(LivePlace.SEARCH, places.now)
        places.toSearch()
        places.endSearch()
        assertEquals("a second search started from the results", LivePlace.HOME, places.now)
        places.toList()
        places.toSearch()
        places.opened(asked = false, back = true)
        assertEquals("back from the player", LivePlace.SEARCH, places.now)
        places.endSearch()
        assertEquals(LivePlace.LIST, places.now)
    }

    @Test
    fun `Go to channel and a chosen list end a search`() {
        val places = LivePlaces().apply { opened(asked = false, back = false); start(guideSaved = false, rememberList = false) }
        places.toSearch()
        places.opened(asked = true, back = false)
        assertEquals(LivePlace.LIST, places.now)
        places.toSearch()
        places.toList()
        places.endSearch()
        assertEquals("nothing is left to end", LivePlace.LIST, places.now)
    }
}
