package tv.own.owntv.core.customize

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType

/**
 * The categories in saved order: the kids filter, the profile's custom combined categories, hides,
 * renames and the manual order (or A–Z when [alphabetical]).
 */
fun List<CategoryEntity>.categoriesInOrder(
    c: SectionCustomizations,
    kids: Boolean,
    alphabetical: Boolean = false,
): List<CustomizedCategory> {
    val cats = if (kids) filterNot { AdultCategoryClassifier.isAdult(it.name) } else this
    val customs =
        if (kids) c.customCategories.filterNot { AdultCategoryClassifier.isAdult(it.name) }
        else c.customCategories
    return cats.applyCustomizationsWithCustoms(c.forRail(), customs, alphabetical)
}

/**
 * The category rail, exactly as a browse screen shows it: [categoriesInOrder] with favourites leading.
 *
 * Both apps' Live / Movies / Series rails read this, and so does [CategoryMove] — which is the
 * point. A move that reorders a list built any other way reorders a list that is not the one on
 * screen, and the two implementations only have to drift once to be wrong.
 */
fun List<CategoryEntity>.railCategories(
    c: SectionCustomizations,
    kids: Boolean,
    alphabetical: Boolean = false,
): List<CustomizedCategory> = categoriesInOrder(c, kids, alphabetical).favouritesFirst()

/** Favourites first, each group keeping its order; returns this when there are none. */
fun List<CustomizedCategory>.favouritesFirst(): List<CustomizedCategory> {
    if (none { it.favourite }) return this
    val (favourites, rest) = partition { it.favourite }
    return favourites + rest
}

/**
 * One category being moved through the rail, before the new order is committed.
 *
 * [rows] is the rail's own list from [railCategories]; [activeIndex] is where the moved category
 * currently sits in it. The move is live on screen and only reaches the store on commit, so leaving
 * it costs nothing — the TV drives it from a D-pad overlay, the phone from a menu.
 */
data class CategoryMove(
    val rows: List<CustomizedCategory>,
    val activeIndex: Int,
    val targetKey: String,
    /** The categories carried in this move; only these (and ones moved before) keep a position. */
    val carried: Set<String> = emptySet(),
    /** The keys as saved positions count them, without favourites first. Every step moves the same row in here. */
    val inOrder: List<String> = rows.map { it.key },
) {
    /** Displayed names, in the order the move has them now. */
    val items: List<String> get() = rows.map { it.displayName }

    /** Stable keys in the order to save — what [CustomizationStore.saveCategoryMove] takes. */
    val keys: List<String> get() = inOrder

    /** The rows the one at [index] can go to: the favourites, or the rest. */
    fun groupOf(index: Int): IntRange {
        val favourite = rows.getOrNull(index)?.favourite ?: return IntRange.EMPTY
        return rows.indexOfFirst { it.favourite == favourite }..rows.indexOfLast { it.favourite == favourite }
    }

    /** The same move one step [kind]-ward, or null when it would run off the end of its group. */
    fun moved(kind: MoveKind): CategoryMove? {
        val group = groupOf(activeIndex)
        return shifted(
            activeIndex,
            when (kind) {
                MoveKind.UP -> activeIndex - 1
                MoveKind.DOWN -> activeIndex + 1
                MoveKind.TOP -> group.first
                MoveKind.BOTTOM -> group.last
            },
        )
    }

    /** The row at [from] carried to [to], or null when nothing moves or it would leave its group. */
    fun shifted(from: Int, to: Int): CategoryMove? {
        if (from == to || to !in groupOf(from)) return null
        val key = rows[from].key
        val next = rows.toMutableList().apply { add(to, removeAt(from)) }
        return copy(rows = next, activeIndex = to, targetKey = key, carried = carried + key, inOrder = inOrder.besideNeighbour(key, next, to))
    }

    /** The rows from [lo] to [hi] moved [kind]-ward together, favourites and the rest each in their own group; null when none can move. */
    fun blockMoved(lo: Int, hi: Int, kind: MoveKind): CategoryMove? {
        if (lo !in rows.indices || hi !in rows.indices) return null
        val steps = (lo..hi).groupBy { rows[it].favourite }.values.flatMap { stepsOf(it.first(), it.last(), kind) }
        if (steps.isEmpty()) return null
        return steps.fold(this) { move, (from, to) -> move.shifted(from, to) ?: move }
    }

    /** Where the rows from [lo] to [hi], all of one group, go one after the other. */
    private fun stepsOf(lo: Int, hi: Int, kind: MoveKind): List<Pair<Int, Int>> {
        val group = groupOf(lo)
        val atEnd = if (kind == MoveKind.UP || kind == MoveKind.TOP) lo == group.first else hi == group.last
        if (atEnd) return emptyList()
        return when (kind) {
            MoveKind.UP -> (lo..hi).map { it to it - 1 }
            MoveKind.DOWN -> (hi downTo lo).map { it to it + 1 }
            MoveKind.TOP -> (lo..hi).map { it to group.first + it - lo }
            MoveKind.BOTTOM -> (lo..hi).map { lo to group.last }
        }
    }

    /** [key] put next to its new neighbour in [next], so a favourite that loses its mark stands where it was put. */
    private fun List<String>.besideNeighbour(key: String, next: List<CustomizedCategory>, at: Int): List<String> {
        val without = this - key
        val sameGroup = { row: CustomizedCategory? -> row?.takeIf { it.favourite == next[at].favourite }?.key }
        val place = sameGroup(next.getOrNull(at - 1))?.let { without.indexOf(it) + 1 }
            ?: sameGroup(next.getOrNull(at + 1))?.let(without::indexOf) ?: return this
        return without.toMutableList().apply { add(place, key) }
    }

    companion object {
        /** Starts a move of [targetKey] within [categories] (stored order), or null when not on the rail. */
        fun begin(categories: List<CustomizedCategory>, targetKey: String): CategoryMove? {
            val rows = categories.favouritesFirst()
            val index = rows.indexOfFirst { it.key == targetKey }
            if (index < 0) return null
            return CategoryMove(rows, index, targetKey, inOrder = categories.map { it.key })
        }
    }
}

/**
 * Hiding and reordering a category from the browse screen that shows it, rather than from
 * Settings → Customize.
 *
 * Both apps offer this on a long press and both write the same [CustomizationStore] keys, so a
 * change made here shows up in Customize, and one made there shows up on the rail. The television
 * takes a move step by step through a D-pad overlay ([beginMove]); the phone commits one step at a
 * time from a menu ([move]).
 *
 * A move walks the rail as it is shown, in the current sort; the moved category keeps that position in
 * every sort.
 */
class CategoryRailEditor(
    private val customize: CustomizationStore,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
) {
    /** The customization key behind a rail selection, or null for All / Favorites / History / Catch-up. */
    suspend fun customizationKey(key: LiveKey): String? = when (key) {
        is LiveKey.Folder -> categoryDao.getById(key.id)?.let { CustomizeKeys.category(it) }
        is LiveKey.Custom -> key.id
        else -> null
    }

    /** The rail's categories, exactly as the screen has them. */
    private suspend fun rows(
        profileId: Long,
        sourceIds: List<Long>,
        type: MediaType,
        alphabetical: Boolean,
    ): List<CustomizedCategory> = categoryDao.observe(sourceIds, type).first().categoriesInOrder(
        customize.observe(profileId, type).first(),
        kids = profileDao.getById(profileId)?.isKids == true,
        alphabetical = alphabetical,
    )

    suspend fun hide(profileId: Long, type: MediaType, key: LiveKey) {
        customize.setCategoryHidden(profileId, type, customizationKey(key) ?: return, true)
    }

    suspend fun setFavourite(profileId: Long, type: MediaType, key: LiveKey, favourite: Boolean) {
        customize.setCategoryFavourite(profileId, type, customizationKey(key) ?: return, favourite)
    }

    /** Starts a move the caller then steps and commits itself — the television's overlay. */
    suspend fun beginMove(
        profileId: Long,
        sourceIds: List<Long>,
        type: MediaType,
        alphabetical: Boolean,
        key: LiveKey,
    ): CategoryMove? = CategoryMove.begin(
        rows(profileId, sourceIds, type, alphabetical),
        customizationKey(key) ?: return null,
    )

    /** Moves a category one step and stores the result — the phone's menu. */
    suspend fun move(
        profileId: Long,
        sourceIds: List<Long>,
        type: MediaType,
        alphabetical: Boolean,
        key: LiveKey,
        kind: MoveKind,
    ) {
        val moved = beginMove(profileId, sourceIds, type, alphabetical, key)?.moved(kind) ?: return
        customize.saveCategoryMove(profileId, type, moved.keys, moved.carried)
    }
}
