package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.ui.focus.FocusRequester
import kotlin.math.abs
import tv.own.owntv.core.live.LiveKey

/** The pills above the cards and the guide, from the start side: Home, the lists, then what works on them. */
internal enum class LivePill { HOME, CATEGORY, FAVORITES, RECENT, DAY, GUIDE, SEARCH }

/** What the pill row shows and where its keys lead. */
internal object LivePills {
    /** Favourites and Recently watched stand there only while [lists] has them, the category pill not in the [guide]: its list is always open there, unless it shows the [favourites] alone. The day is the guide's alone. */
    fun shown(lists: Collection<LiveKey>, guide: Boolean, favourites: Boolean = false): List<LivePill> = LivePill.entries.filter {
        when (it) {
            LivePill.CATEGORY -> !guide || favourites
            LivePill.DAY -> guide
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

    /** The pill to go to in the guide while the list [key] is on show: its own one, else Home. */
    fun inGuide(key: LiveKey): LivePill = of(key).takeIf { it != LivePill.CATEGORY } ?: LivePill.HOME

    /** The way out of the timetable leads to the category list [rows] beside it, not to a pill: a hidden category's neighbour is there too. */
    fun ownRow(key: LiveKey, rows: List<LiveKey>): Boolean = key in rows || (rows.isNotEmpty() && of(key) == LivePill.CATEGORY)

    /** The category pill opens the guide itself: on Home, when the lists open in the guide. */
    fun categoriesInGuide(atHome: Boolean, guideView: Boolean): Boolean = atHome && guideView

    /** The row of the guide's category list to go to for the list [chosen] last: its own, else the first; null without any. */
    fun guideRow(chosen: LiveKey, rows: List<LiveKey>): LiveKey? = chosen.takeIf { it in rows } ?: rows.firstOrNull()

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

    /** Down in the guide: the pills of the lists stand over the category list, the others over the timetable. */
    fun overCategories(pill: LivePill): Boolean = pill != LivePill.DAY && pill != LivePill.GUIDE && pill != LivePill.SEARCH
}

/** The pills' focus, and where each stands. */
@Stable
internal class LivePillFocus {
    private val requesters = LivePill.entries.associateWith { FocusRequester() }
    private val centres = HashMap<LivePill, Float>()

    /** Focus is in the row. */
    var hasFocus = false
        set(value) { field = value; if (!value) held = false }

    /** The pill focus is on, or was on last. */
    var last = LivePill.CATEGORY
        private set

    /** The pill under the focus went away, and Home has it only until the page has a place for it. */
    private var held = false

    /** Focus is in the row because the user put it there. */
    val settled: Boolean get() = hasFocus && !held

    fun focused(pill: LivePill) { last = pill; held = false }

    fun hold() { held = request(LivePill.HOME) }

    var shown: List<LivePill> = LivePill.entries
        set(value) { field = value; centres.keys.retainAll(value.toSet()) }

    fun requester(pill: LivePill): FocusRequester = requesters.getValue(pill)

    /** Focus to [pill], or to the category pill when that one is not there; in the guide, which has none, to Home. */
    fun request(pill: LivePill): Boolean = ask(pill) || (pill != LivePill.CATEGORY && ask(LivePill.CATEGORY)) || ask(LivePill.HOME)

    fun placed(pill: LivePill, centre: Float) { centres[pill] = centre }

    fun above(column: Int, columns: Int): LivePill = LivePills.above(column, columns, centres)

    fun nearest(at: Float): LivePill = LivePills.nearest(at, centres)

    private fun ask(pill: LivePill): Boolean = pill in shown && runCatching { requester(pill).requestFocus() }.getOrDefault(false)
}
