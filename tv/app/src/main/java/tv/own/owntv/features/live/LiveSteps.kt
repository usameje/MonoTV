package tv.own.owntv.features.live

import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** Where the guide's time cursor stands, seen from now. */
internal enum class CursorPlace { EARLIER, NOW, LATER }

/** Where Back leads. */
internal enum class LiveExit { NOW, CATEGORIES, PILLS, END_SEARCH, TABS }

/** Where time stands and where Back leads on the Live page. Decisions only, so any layout of the page can use them. */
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

    /**
     * Back: another time returns to now, then everything to the pills, then a search ends, then the pills to the tabs.
     * Beside the timetable the category list takes the pills' part when the list on show has a row there ([ownRow]).
     */
    fun onBack(inPills: Boolean, place: CursorPlace, searching: Boolean = false, inCategories: Boolean = false, ownRow: Boolean = false): LiveExit = when {
        inPills && searching -> LiveExit.END_SEARCH
        inPills || inCategories -> LiveExit.TABS
        place != CursorPlace.NOW -> LiveExit.NOW
        ownRow -> LiveExit.CATEGORIES
        else -> LiveExit.PILLS
    }
}
