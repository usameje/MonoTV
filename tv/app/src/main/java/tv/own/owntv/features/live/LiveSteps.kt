package tv.own.owntv.features.live

import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** Where the guide's time cursor stands, seen from now. */
internal enum class CursorPlace { EARLIER, NOW, LATER }

/** Where a key leads out of the grid or the category list. */
internal enum class LiveExit { STEP_BACK, NOW, CATEGORY_LIST, TABS }

/** What to do with focus that wants into the grid. */
internal enum class GridEntry { ENTER, WAIT, CATEGORY_LIST }

/**
 * Which way the keys lead on the Live page: START, Back, and the way into a list whose rows may still be
 * loading, closed or missing. Decisions only, so any layout of the page can use them.
 */
internal object LiveSteps {
    private const val MINUTE_MS = 60_000L

    /**
     * [programme] is the one under the cursor, null in a gap. The clock runs on while the user waits, so the
     * programme tells where the cursor is, not the distance to now.
     */
    fun placeOf(cursorMs: Long, programme: EpgProgrammeEntity?, nowMs: Long): CursorPlace = when {
        programme != null -> if (programme.startMs > nowMs) CursorPlace.LATER else if (programme.stopMs > nowMs) CursorPlace.NOW else CursorPlace.EARLIER
        cursorMs > nowMs + MINUTE_MS -> CursorPlace.LATER
        cursorMs < nowMs - MINUTE_MS -> CursorPlace.EARLIER
        else -> CursorPlace.NOW
    }

    /** START: a later programme steps back towards the current one; from there on it is the way to the list. */
    fun onStart(place: CursorPlace): LiveExit = if (place == CursorPlace.LATER) LiveExit.STEP_BACK else LiveExit.CATEGORY_LIST

    /** Back: another time returns to now, then the grid to the list, then the list to the tabs. */
    fun onBack(inGrid: Boolean, place: CursorPlace): LiveExit = when {
        !inGrid -> LiveExit.TABS
        place != CursorPlace.NOW -> LiveExit.NOW
        else -> LiveExit.CATEGORY_LIST
    }

    /** Into the grid when it has a channel ([target]), else wait while it loads, else back to the list. */
    fun enterGrid(target: Int?, loading: Boolean): GridEntry =
        if (target != null) GridEntry.ENTER else if (loading) GridEntry.WAIT else GridEntry.CATEGORY_LIST
}

/** What [focusCategory] needs of the list on screen. */
internal interface CategoryListPort {
    /** The chosen category's row; null while the list does not have it. */
    val selectedRow: Int?

    /** Brings [row] into view and returns once it is placed; false when it never was. */
    suspend fun show(row: Int): Boolean
    fun focusRow(row: Int): Boolean
    fun focusSearch(): Boolean
}

/** Focus to the chosen category, scrolled into view first; to the search field above the list if that fails. */
internal suspend fun focusCategory(list: CategoryListPort): Boolean {
    val row = list.selectedRow
    if (row != null && list.show(row) && list.focusRow(row)) return true
    return list.focusSearch()
}
