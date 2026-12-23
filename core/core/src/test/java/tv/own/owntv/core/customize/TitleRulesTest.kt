package tv.own.owntv.core.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

class TitleRulesTest {
    private val film = MovieEntity(sourceId = 1, remoteId = "f1", categoryId = 7, name = "DE| Film", streamUrl = "")
    private val show = SeriesEntity(sourceId = 1, remoteId = "s1", categoryId = 8, name = "DE| Show")
    private val filmKey = CustomizeKeys.movie(film)
    private val showKey = CustomizeKeys.series(show)

    @Test
    fun `a hidden title and one of a closed category are left out everywhere`() {
        val hidden = SectionCustomizations(hiddenItems = mapOf(filmKey to "x", showKey to "x")).titleRules(emptySet())
        assertFalse(hidden.shows(film))
        assertFalse(hidden.shows(show))
        val closed = SectionCustomizations(sealedCategoryIds = setOf(8)).titleRules(setOf(7))
        assertFalse(closed.shows(film))
        assertFalse(closed.shows(show))
        assertTrue(closed.shows(film.copy(categoryId = null)))
    }

    @Test
    fun `a moved title leaves only the folder it was in`() {
        val rules = SectionCustomizations(movedFromOrigin = mapOf(filmKey to "folder")).titleRules(emptySet())
        assertFalse(rules.shows(film, "folder"))
        assertTrue(rules.shows(film, "other"))
        assertTrue(rules.shows(film))
    }

    @Test
    fun `the user's own name is put on as typed`() {
        val rules = SectionCustomizations(itemNames = mapOf(filmKey to "DE| mine", showKey to "ours")).titleRules(emptySet())
        assertEquals("DE| mine", rules.named(film).ownName)
        assertEquals("ours", rules.named(show).name)
        assertNull(rules.named(film.copy(remoteId = "f2")).ownName)
        assertFalse(rules.changeNothing)
        assertTrue(SectionCustomizations().titleRules(emptySet()).changeNothing)
    }
}
