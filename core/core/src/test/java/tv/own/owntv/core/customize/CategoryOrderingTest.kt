package tv.own.owntv.core.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.model.MediaType

/**
 * The rail and a category move must build the same list — the reason this file exists. Both apps
 * used to order categories twice, once for the rail and once for the move, and a move that walks a
 * different list reorders something the user is not looking at.
 */
class CategoryOrderingTest {

    private fun cat(id: Long, name: String) =
        CategoryEntity(id = id, sourceId = 1, mediaType = MediaType.LIVE, name = name, remoteId = "r$id")

    private val cats = listOf(cat(1, "Sports"), cat(2, "News"), cat(3, "Adult"), cat(4, "Movies"))

    private fun keyOf(id: Long) = CustomizeKeys.category(cats.first { it.id == id })

    @Test
    fun `rail keeps playlist order and applies hides and renames`() {
        val c = SectionCustomizations(
            hiddenCategories = setOf(keyOf(2)),
            categoryNames = mapOf(keyOf(1) to "Sport"),
        )
        val rows = cats.railCategories(c, kids = false)
        assertEquals(listOf("Sport", "Adult", "Movies"), rows.map { it.displayName })
    }

    @Test
    fun `a kids profile never sees an adult category`() {
        val rows = cats.railCategories(SectionCustomizations(), kids = true)
        assertEquals(listOf("Sports", "News", "Movies"), rows.map { it.displayName })
    }

    @Test
    fun `a moved category keeps its position, the rest follow provider order`() {
        val c = SectionCustomizations(
            customCategories = listOf(CustomCategory(id = "custom:x", name = "Mine")),
            categoryPositions = mapOf(keyOf(4) to 0),
        )
        val rows = cats.railCategories(c, kids = false)
        assertEquals(listOf("Movies", "Mine", "Sports", "News", "Adult"), rows.map { it.displayName })
    }

    @Test
    fun `A-Z sorts only the categories never moved, by shown name`() {
        val c = SectionCustomizations(
            customCategories = listOf(CustomCategory(id = "custom:x", name = "Mine")),
            categoryNames = mapOf(keyOf(1) to "Football"),
            categoryPositions = mapOf(keyOf(2) to 1),
        )
        val rows = cats.railCategories(c, kids = false, alphabetical = true)
        assertEquals(listOf("Adult", "News", "Football", "Mine", "Movies"), rows.map { it.displayName })
    }

    @Test
    fun `a move pins only the carried category, so the rest still follow the sort`() {
        val rows = cats.railCategories(SectionCustomizations(), kids = false)
        val moved = CategoryMove.begin(rows, keyOf(1))!!.moved(MoveKind.DOWN)!!.moved(MoveKind.DOWN)!!
        assertEquals(setOf(keyOf(1)), moved.carried)
        val c = SectionCustomizations(categoryPositions = pinnedAfterMove(moved.keys, emptySet(), moved.carried))

        assertEquals(mapOf(keyOf(1) to 2), c.categoryPositions)
        assertEquals(listOf("News", "Adult", "Sports", "Movies"), cats.railCategories(c, kids = false).map { it.displayName })
        assertEquals(listOf("Adult", "Movies", "Sports", "News"), cats.railCategories(c, kids = false, alphabetical = true).map { it.displayName })
    }

    @Test
    fun `an older saved category list is dropped, positions round-trip`() {
        val old = """{"catOrder":["${keyOf(4)}","${keyOf(1)}"]}"""
        assertEquals(emptyMap<String, Int>(), CustomizationJson.parse(old).categoryPositions)
        val c = SectionCustomizations(categoryPositions = mapOf(keyOf(4) to 2))
        assertEquals(c.categoryPositions, CustomizationJson.parse(CustomizationJson.serialize(c)).categoryPositions)
    }

    @Test
    fun `placePinned puts each pinned item at its position, past the end last`() {
        assertEquals(listOf("x", "a", "y", "b", "z"), placePinned(listOf("a", "b"), listOf("y" to 2, "x" to 0, "z" to 9)))
        assertEquals(listOf("a", "b"), placePinned(listOf("a", "b"), emptyList<Pair<String, Int>>()))
    }

    @Test
    fun `a move walks the rail's own list, and committing it reproduces that order`() {
        val c = SectionCustomizations()
        val rows = cats.railCategories(c, kids = false)
        val move = CategoryMove.begin(rows, keyOf(4))!!

        assertEquals(rows.map { it.key }, move.keys)
        assertEquals(3, move.activeIndex)

        val up = move.moved(MoveKind.UP)!!.moved(MoveKind.UP)!!
        assertEquals(listOf("Sports", "Movies", "News", "Adult"), up.items)
        assertEquals(1, up.activeIndex)

        // What the store is given must be what the rail then shows.
        val committed = c.copy(categoryPositions = pinnedAfterMove(up.keys, emptySet(), up.carried))
        assertEquals(up.items, cats.railCategories(committed, kids = false).map { it.displayName })
    }

    @Test
    fun `a move off either end is a no-op, and a category that is not on the rail cannot move`() {
        val rows = cats.railCategories(SectionCustomizations(), kids = false)
        assertNull(CategoryMove.begin(rows, keyOf(1))!!.moved(MoveKind.UP))
        assertNull(CategoryMove.begin(rows, keyOf(4))!!.moved(MoveKind.DOWN))
        assertNull(CategoryMove.begin(rows, "custom:gone"))
    }

    @Test
    fun `move to top and bottom reach the ends`() {
        val rows = cats.railCategories(SectionCustomizations(), kids = false)
        val top = CategoryMove.begin(rows, keyOf(3))!!.moved(MoveKind.TOP)!!
        assertEquals(listOf("Adult", "Sports", "News", "Movies"), top.items)
        assertEquals(0, top.activeIndex)

        val bottom = CategoryMove.begin(rows, keyOf(1))!!.moved(MoveKind.BOTTOM)!!
        assertEquals(listOf("News", "Adult", "Movies", "Sports"), bottom.items)
        assertEquals(3, bottom.activeIndex)
    }

    @Test
    fun `favourites lead and both groups keep their order, also A-Z`() {
        val c = SectionCustomizations(favouriteCategories = setOf(keyOf(2), keyOf(4)))
        assertEquals(
            listOf("News", "Movies", "Sports", "Adult"),
            cats.railCategories(c, kids = false).map { it.displayName },
        )
        assertEquals(
            listOf("Movies", "News", "Adult", "Sports"),
            cats.railCategories(c, kids = false, alphabetical = true).map { it.displayName },
        )
    }

    @Test
    fun `a move stays in its group, stepped and shifted`() {
        val c = SectionCustomizations(favouriteCategories = setOf(keyOf(1), keyOf(4)))
        val stored = cats.categoriesInOrder(c, kids = false)
        val movies = CategoryMove.begin(stored, keyOf(4))!!
        assertEquals(listOf("Sports", "Movies", "News", "Adult"), movies.items)
        assertNull(movies.moved(MoveKind.DOWN))
        val up = movies.moved(MoveKind.UP)!!
        assertEquals(listOf("Movies", "Sports", "News", "Adult"), up.items)
        assertEquals(0, up.activeIndex)
        assertNull(up.moved(MoveKind.UP))

        val news = CategoryMove.begin(stored, keyOf(2))!!
        assertNull(news.moved(MoveKind.UP))
        val bottom = news.moved(MoveKind.BOTTOM)!!
        assertEquals(listOf("Sports", "Movies", "Adult", "News"), bottom.items)
        assertEquals(3, bottom.activeIndex)

        assertNull(movies.shifted(1, 2))
        assertNull(movies.shifted(1, 4))
        assertNull(movies.shifted(-1, 0))
        assertNull(movies.shifted(1, 1))
        val shifted = movies.shifted(1, 0)!!
        assertEquals(listOf("Movies", "Sports", "News", "Adult"), shifted.items)
        assertEquals(0, shifted.activeIndex)
        assertEquals(keyOf(4), shifted.targetKey)
        assertEquals(setOf(keyOf(4)), shifted.carried)
        val restShifted = news.shifted(2, 3)!!
        assertEquals(listOf("Sports", "Movies", "Adult", "News"), restShifted.items)
        assertEquals(3, restShifted.activeIndex)
        assertEquals(keyOf(2), restShifted.targetKey)
    }

    @Test
    fun `committing a move of a non-favourite or a favourite reproduces the rail`() {
        val base = SectionCustomizations(favouriteCategories = setOf(keyOf(2), keyOf(4)))
        val stored = cats.categoriesInOrder(base, kids = false)
        val nonFavourite = CategoryMove.begin(stored, keyOf(3))!!.moved(MoveKind.UP)!!
        val afterNonFavourite = base.copy(
            categoryPositions = pinnedAfterMove(nonFavourite.keys, emptySet(), nonFavourite.carried),
        )
        assertEquals(
            nonFavourite.items,
            cats.railCategories(afterNonFavourite, kids = false).map { it.displayName },
        )
        val favourite = CategoryMove.begin(stored, keyOf(4))!!.moved(MoveKind.UP)!!
        val afterFavourite = base.copy(
            categoryPositions = pinnedAfterMove(favourite.keys, emptySet(), favourite.carried),
        )
        assertEquals(
            favourite.items,
            cats.railCategories(afterFavourite, kids = false).map { it.displayName },
        )
    }

    @Test
    fun `a block moves together inside its group, and is saved as shown`() {
        val many = (1L..7L).map { cat(it, "C$it") }
        fun key(id: Long) = CustomizeKeys.category(many.first { it.id == id })
        val c = SectionCustomizations(favouriteCategories = setOf(key(2), key(4), key(7)))
        // On screen: C2 C4 C7 | C1 C3 C5 C6
        val start = CategoryMove.begin(many.categoriesInOrder(c, kids = false), key(2))!!
        fun check(lo: Int, hi: Int, kind: MoveKind, vararg ids: Int) {
            val move = start.blockMoved(lo, hi, kind)!!
            assertEquals(ids.map { "C$it" }, move.items)
            val saved = c.copy(categoryPositions = pinnedAfterMove(move.keys, emptySet(), move.carried))
            assertEquals(move.items, many.railCategories(saved, kids = false).map { it.displayName })
        }
        check(1, 2, MoveKind.UP, 4, 7, 2, 1, 3, 5, 6)
        check(0, 1, MoveKind.BOTTOM, 7, 2, 4, 1, 3, 5, 6)
        check(2, 2, MoveKind.TOP, 7, 2, 4, 1, 3, 5, 6)
        check(3, 4, MoveKind.DOWN, 2, 4, 7, 5, 1, 3, 6)
        check(5, 6, MoveKind.TOP, 2, 4, 7, 5, 6, 1, 3)
        check(2, 4, MoveKind.UP, 2, 7, 4, 1, 3, 5, 6)
        assertNull(start.blockMoved(3, 4, MoveKind.UP))
        assertNull(start.blockMoved(0, 7, MoveKind.UP))
    }

    @Test
    fun `several categories carried in one go are all saved`() {
        val c = SectionCustomizations(favouriteCategories = setOf(keyOf(2), keyOf(4)))
        val move = CategoryMove.begin(cats.categoriesInOrder(c, kids = false), keyOf(4))!!.shifted(1, 0)!!.shifted(3, 2)!!
        assertEquals(listOf("Movies", "News", "Adult", "Sports"), move.items)
        assertEquals(0..1, move.groupOf(1))
        assertEquals(2..3, move.groupOf(2))
        val saved = c.copy(categoryPositions = pinnedAfterMove(move.keys, emptySet(), move.carried))
        assertEquals(move.items, cats.railCategories(saved, kids = false).map { it.displayName })
    }

    @Test
    fun `removing the mark puts the category back where it stood`() {
        val c = SectionCustomizations(favouriteCategories = setOf(keyOf(2), keyOf(4)))
        val stored = cats.categoriesInOrder(c, kids = false)
        val move = CategoryMove.begin(stored, keyOf(4))!!.moved(MoveKind.UP)!!
        assertEquals(listOf(keyOf(1), keyOf(4), keyOf(2), keyOf(3)), move.keys)
        val committed = c.copy(categoryPositions = pinnedAfterMove(move.keys, emptySet(), move.carried))
        val unmarked = committed.copy(favouriteCategories = emptySet())
        assertEquals(
            listOf("Sports", "Movies", "News", "Adult"),
            cats.railCategories(unmarked, kids = false).map { it.displayName },
        )
    }
}
