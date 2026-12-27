package tv.own.owntv.features.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.CategoryMove
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.MoveKind
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.customize.categoriesInOrder
import tv.own.owntv.core.customize.mergeCategoryPositions
import tv.own.owntv.core.customize.railCategories
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.customize.CustomizeVisibilityFilter.ALL
import tv.own.owntv.features.customize.CustomizeVisibilityFilter.HIDDEN
import tv.own.owntv.features.customize.CustomizeVisibilityFilter.VISIBLE

/** The Customize page and the browse screens read and save the same places, whatever is hidden. */
class CustomizeOrderTest {
    private val cats = listOf("h1", "h2", "F1", "x", "h3", "F2", "y", "F3").mapIndexed { i, name ->
        CategoryEntity(id = i + 1L, sourceId = 1, mediaType = MediaType.LIVE, name = name, remoteId = name)
    }

    private fun key(name: String) = CustomizeKeys.category(cats.first { it.name == name })

    private val start = SectionCustomizations(
        hiddenCategories = setOf(key("h1"), key("h2"), key("h3")),
        favouriteCategories = setOf(key("F1"), key("F2"), key("F3")),
    )

    private fun stored(c: SectionCustomizations, alphabetical: Boolean = false) = customizeOrder(
        cats.map {
            val key = CustomizeKeys.category(it)
            CustomizeCatRow(key, it.id, it.name, it.name, hidden = key in c.hiddenCategories, renamed = false, favourite = key in c.favouriteCategories)
        },
        c.categoryPositions, alphabetical,
    )

    private fun page(c: SectionCustomizations, filter: CustomizeVisibilityFilter = ALL) = customizeRows(stored(c), filter).map { it.displayName }

    private fun rail(c: SectionCustomizations) = cats.railCategories(c, kids = false).map { it.displayName }

    private fun SectionCustomizations.moved(name: String, kind: MoveKind, filter: CustomizeVisibilityFilter = ALL, to: String = name): SectionCustomizations {
        val rows = page(this, filter)
        val move = customizeMove(stored(this), filter, rows.indexOf(name), rows.indexOf(to), kind)!!
        return copy(categoryPositions = mergeCategoryPositions(categoryPositions, move.order, move.carried, move.untouched))
    }

    @Test
    fun favouritesStandFirst_andHiddenOnesNearTheirPlace() {
        assertEquals(listOf("F1", "F2", "F3", "h1", "h2", "x", "h3", "y"), page(start))
        assertEquals(rail(start), page(start, VISIBLE))
        val az = stored(start, alphabetical = true).filter { !it.hidden }.map { it.displayName }
        assertEquals(cats.categoriesInOrder(start, kids = false, alphabetical = true).map { it.displayName }, az)
    }

    @Test
    fun aMoveOnThePageIsTheOrderOfTheBrowseScreens() {
        val once = start.moved("F2", MoveKind.UP)
        assertEquals(listOf("F2", "F1", "F3", "x", "y"), rail(once))
        assertEquals(rail(once), page(once, VISIBLE))
        // Every row, every way, twice over, with and without the hidden rows on screen.
        for (filter in listOf(ALL, VISIBLE)) for (name in listOf("F1", "F2", "F3", "x", "y")) for (first in MoveKind.entries) for (second in MoveKind.entries) {
            var c = start
            for (kind in listOf(first, second)) {
                val before = page(c, VISIBLE)
                val at = page(c, filter).indexOf(name)
                if (customizeMove(stored(c), filter, at, at, kind) == null) continue
                c = c.moved(name, kind, filter)
                assertEquals("$name $first $second", rail(c), page(c, VISIBLE))
                assertEquals("it did move", false, before == page(c, VISIBLE))
            }
        }
    }

    @Test
    fun aMoveOnABrowseScreenIsTheOrderOfThePage() {
        val move = CategoryMove.begin(cats.categoriesInOrder(start, kids = false), key("F1"))!!.moved(MoveKind.DOWN)!!
        val c = start.copy(categoryPositions = mergeCategoryPositions(emptyMap(), move.keys, move.carried))
        assertEquals(listOf("F2", "F1", "F3", "x", "y"), rail(c))
        assertEquals(rail(c), page(c, VISIBLE))
    }

    @Test
    fun aBlockMovesTogether() {
        val c = start.moved("F2", MoveKind.TOP, to = "F3")
        assertEquals(listOf("F2", "F3", "F1", "x", "y"), rail(c))
        val across = start.moved("x", MoveKind.DOWN, to = "h3")
        assertEquals("the shown part of the block", listOf("F1", "F2", "F3", "y", "x"), rail(across))
    }

    @Test
    fun aHiddenRowMovesWithoutChangingTheShownOnes() {
        val pinned = start.moved("F2", MoveKind.UP)
        for (filter in listOf(ALL, HIDDEN)) {
            val c = pinned.moved("h2", MoveKind.UP, filter)
            assertEquals(rail(pinned), rail(c))
            assertEquals(pinned.categoryPositions[key("F2")], c.categoryPositions[key("F2")])
            assertEquals(listOf("h2", "h1", "h3"), page(c, HIDDEN))
            assertEquals(listOf("h1", "h2", "h3"), page(c.moved("h2", MoveKind.DOWN, filter), HIDDEN))
        }
        assertNull(customizeMove(stored(start), ALL, 2, 2, MoveKind.DOWN))
    }
}
