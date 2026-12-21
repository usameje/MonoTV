package tv.own.owntv.core.home.mono

import org.junit.Assert.assertEquals
import org.junit.Test

class ContinueWatchingLimitsTest {

    private data class Item(val id: Int, val movie: Boolean, val hidden: Boolean = false)

    /** Newest first: [films] films, then [episodes] episodes. */
    private fun history(films: Int, episodes: Int): List<Item> =
        (0 until films).map { Item(it, movie = true) } + (0 until episodes).map { Item(100 + it, movie = false) }

    @Test
    fun mixedKeepsTheNewestTen() {
        val items = history(films = 30, episodes = 30)
        assertEquals(items.take(10), ContinueWatchingLimits.mixed(items))
    }

    @Test
    fun eachTypeGetsTwentyEvenWhenTheOtherTypeIsNewer() {
        // 30 newer films used to push every episode out of a 10-item mixed list.
        val items = history(films = 30, episodes = 30)
        val films = ContinueWatchingLimits.perType(items, { it.movie }, { true })
        val episodes = ContinueWatchingLimits.perType(items, { !it.movie }, { true })
        assertEquals((0 until 20).toList(), films.map { it.id })
        assertEquals((100 until 120).toList(), episodes.map { it.id })
    }

    @Test
    fun hiddenItemsDoNotUseUpTheRow() {
        val items = (0 until 25).map { Item(it, movie = true, hidden = it % 5 == 0) }
        val films = ContinueWatchingLimits.perType(items, { it.movie }, { !it.hidden })
        assertEquals(20, films.size)
        assertEquals(items.filterNot { it.hidden }, films)
    }

    @Test
    fun shownStopsOnceTheRowIsFull() {
        val items = history(films = 50, episodes = 0)
        var checked = 0
        ContinueWatchingLimits.perType(items, { it.movie }, { checked++; true })
        assertEquals(20, checked)
    }

    @Test
    fun shortHistoryKeepsEverything() {
        val items = history(films = 3, episodes = 2)
        assertEquals(items.take(3), ContinueWatchingLimits.perType(items, { it.movie }, { true }))
        assertEquals(items, ContinueWatchingLimits.mixed(items))
    }
}
