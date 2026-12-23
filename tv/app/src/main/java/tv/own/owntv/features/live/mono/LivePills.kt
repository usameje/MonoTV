package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.ui.focus.FocusRequester
import kotlin.math.abs
import tv.own.owntv.core.live.LiveKey

/** The pills above the cards and the guide, from the start side: Home, the lists, then what works on them. */
internal enum class LivePill { HOME, CATEGORY, FAVORITES, RECENT, GUIDE, SEARCH }

/** What the pill row shows and where its keys lead. */
internal object LivePills {
    /** Favourites and Recently watched stand there only while [lists] has them. */
    fun shown(lists: Collection<LiveKey>): List<LivePill> = LivePill.entries.filter {
        when (it) {
            LivePill.FAVORITES -> LiveKey.Favorites in lists
            LivePill.RECENT -> LiveKey.History in lists
            else -> true
        }
    }

    /** The pill of the list on show. */
    fun of(key: LiveKey): LivePill = when (key) {
        LiveKey.Favorites -> LivePill.FAVORITES
        LiveKey.History -> LivePill.RECENT
        else -> LivePill.CATEGORY
    }

    /**
     * Where focus goes when the list [key] has no channel: its own pill. Beside the timetable ([guide]) that is only
     * for the lists the category list does not have; null: to that list.
     */
    fun ofEmpty(key: LiveKey, guide: Boolean): LivePill? = of(key).takeIf { !guide || it != LivePill.CATEGORY }

    /** One step along the row; null at its end. */
    fun beside(pill: LivePill, shown: List<LivePill>, towardsEnd: Boolean): LivePill? =
        shown.getOrNull(shown.indexOf(pill) + if (towardsEnd) 1 else -1)

    /**
     * The pill nearest above a card in [column] of [columns]. [centres] are the pills' middles as a share of the
     * row's width from the start side, so it is the same in both writing directions.
     */
    fun above(column: Int, columns: Int, centres: Map<LivePill, Float>): LivePill =
        nearest((column + 0.5f) / columns.coerceAtLeast(1), centres)

    /** The pill nearest above the place [at], a share of the width like the [centres]. */
    fun nearest(at: Float, centres: Map<LivePill, Float>): LivePill =
        centres.minByOrNull { (_, centre) -> abs(centre - at) }?.key ?: LivePill.CATEGORY

    /** Down in the guide: the pills of the lists stand over the category list, the other two over the timetable. */
    fun overCategories(pill: LivePill): Boolean = pill != LivePill.GUIDE && pill != LivePill.SEARCH
}

/** The pills' focus, and where each stands. */
@Stable
internal class LivePillFocus {
    private val requesters = LivePill.entries.associateWith { FocusRequester() }
    private val centres = HashMap<LivePill, Float>()

    /** Focus is in the row. */
    var hasFocus = false

    /** The pill focus is on, or was on last. */
    var last = LivePill.CATEGORY

    var shown: List<LivePill> = LivePill.entries
        set(value) { field = value; centres.keys.retainAll(value.toSet()) }

    fun requester(pill: LivePill): FocusRequester = requesters.getValue(pill)

    /** Focus to [pill], or to the category pill when that one is not there. */
    fun request(pill: LivePill): Boolean = ask(pill) || (pill != LivePill.CATEGORY && ask(LivePill.CATEGORY))

    fun placed(pill: LivePill, centre: Float) { centres[pill] = centre }

    fun above(column: Int, columns: Int): LivePill = LivePills.above(column, columns, centres)

    fun nearest(at: Float): LivePill = LivePills.nearest(at, centres)

    private fun ask(pill: LivePill): Boolean = pill in shown && runCatching { requester(pill).requestFocus() }.getOrDefault(false)
}
