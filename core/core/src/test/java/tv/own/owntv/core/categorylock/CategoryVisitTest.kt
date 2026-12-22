package tv.own.owntv.core.categorylock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.CategoryUnlockSession
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType

/** A category the PIN opened stays open while the user is inside it, and no longer. */
class CategoryVisitTest {
    private val session = CategoryUnlockSession()
    private val leaves = mutableListOf<Boolean>()
    private val visit = CategoryVisit { tuned -> leaves += tuned; session.closeCategories() }

    private val locked = LiveKey.Folder(7)
    private val other = LiveKey.Folder(8)
    private fun live(key: LiveKey) = CategoryPlace(MediaType.LIVE, key)

    /** Chooses [key] and enters the right PIN. */
    private fun open(key: LiveKey = locked, type: MediaType = MediaType.LIVE) {
        visit.at(CategoryPlace(type, key))
        assertTrue(session.unlockOnly(1, type, key.toString(), session.visit()))
    }

    private fun isOpen(key: LiveKey = locked, type: MediaType = MediaType.LIVE) = session.isUnlocked(1, type, key.toString())

    @Test
    fun `another category and back asks for the PIN again`() {
        open()
        visit.at(live(other))
        assertFalse(isOpen())
        visit.at(live(locked))
        assertFalse(isOpen())
    }

    @Test
    fun `another section or a page without a category closes it, in every section`() {
        for (type in listOf(MediaType.LIVE, MediaType.MOVIE, MediaType.SERIES)) {
            open(type = type)
            visit.at(null)
            assertFalse(type.name, isOpen(type = type))
        }
    }

    @Test
    fun `opening another category closes the first`() {
        open()
        open(other)
        assertFalse(isOpen())
        assertTrue(isOpen(other))
    }

    @Test
    fun `the player and back to the same category does not ask again`() {
        open()
        visit.tuned(categoryId = 7, from = locked)
        visit.tuned(categoryId = 7, from = null) // CH+/- in a list rebuilt around the channel
        visit.at(live(locked))
        assertTrue(isOpen())
        assertEquals(1, leaves.size) // only the arrival
    }

    @Test
    fun `a channel of another category closes it, and coming back asks again`() {
        open()
        visit.tuned(categoryId = 8, from = other)
        assertFalse(isOpen())
        assertTrue("what plays now goes on", leaves.last())
        visit.at(live(locked))
        assertFalse(isOpen())
    }

    @Test
    fun `a category of the user's own holds channels of many folders`() {
        val mine = LiveKey.Custom("custom:a")
        open(mine)
        visit.tuned(categoryId = 8, from = mine)
        assertTrue(isOpen(mine))
        visit.tuned(categoryId = 8, from = LiveKey.All)
        assertFalse(isOpen(mine))
    }

    @Test
    fun `a channel closes a film category`() {
        open(type = MediaType.MOVIE)
        visit.tuned(categoryId = 7, from = locked)
        assertFalse(isOpen(type = MediaType.MOVIE))
    }

    @Test
    fun `a PIN result that comes after leaving opens nothing`() {
        visit.at(live(locked))
        val asked = session.visit()
        visit.at(live(other))
        visit.at(live(locked))
        assertFalse(session.unlockOnly(1, MediaType.LIVE, locked.toString(), asked))
        assertFalse(isOpen())
    }
}
