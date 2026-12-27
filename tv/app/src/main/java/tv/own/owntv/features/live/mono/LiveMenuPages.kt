package tv.own.owntv.features.live.mono

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.joined
import tv.own.owntv.ui.components.mono.panelPages

/** What a channel's hold-OK panel can hold. [MOVE], [FIX_GUIDE] and [RECORD] open the rows joined under them. */
internal enum class LiveMenuRow {
    WATCH, WATCH_FROM_START, REMIND, FAVORITE, DETAILS,
    RECORD, STOP_RECORDING, RECORD_NOW, SCHEDULE,
    CATCHUP_JUMP,
    MOVE, CHANGE_PLACE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY, MOVE_ROW,
    RENAME,
    FIX_GUIDE, MATCH_GUIDE, TIME_OFFSET,
    REMOVE_RECENT, HIDE,
}

/** When the held programme runs; [NONE] on a channel card and in a gap of the guide. */
internal enum class LiveMenuTime { NONE, PAST, NOW, FUTURE }

/** What decides which rows a channel's panel has. */
internal data class LiveMenuFacts(
    val time: LiveMenuTime,
    /** There is a programme to tell about: the held one, or the one on the channel now. */
    val hasProgramme: Boolean,
    /** The held programme can be played from its start. */
    val canReplay: Boolean = false,
    /** The channel keeps an archive. */
    val catchup: Boolean = false,
    /** The channel, or the held programme, is being recorded or will be. */
    val recording: Boolean = false,
    /** Held in Recently watched. */
    val inRecent: Boolean = false,
    /** Held in a list with an order of its own ([hasOwnOrder]): the channel can be moved in it, and out of it. */
    val canMove: Boolean = false,
    /** Held in one of the user's own categories. */
    val inOwnCategory: Boolean = false,
    /** Held in the row of a favourite category on Home: the row can be moved from here. */
    val inFavouriteRow: Boolean = false,
)

/** The provider's categories, the user's own and Favourites; the other lists are worked out and cannot be put in order. */
internal val LiveKey.hasOwnOrder: Boolean get() = this is LiveKey.Folder || this is LiveKey.Custom || this == LiveKey.Favorites

/**
 * The two pages of a channel's panel. A programme that is over or still to come has its own action in the place of
 * [LiveMenuRow.WATCH]. In Recently watched "Remove" takes the place of the record row, which then goes to the second page.
 * In a favourite category's row on Home [LiveMenuRow.MOVE_ROW] stands right after Favourite, and the record row goes
 * to the second page there too.
 */
internal fun liveMenuPages(facts: LiveMenuFacts): PanelPages<PanelRow<LiveMenuRow>> {
    val own = when {
        facts.time == LiveMenuTime.FUTURE -> LiveMenuRow.REMIND
        facts.time == LiveMenuTime.PAST && facts.canReplay -> LiveMenuRow.WATCH_FROM_START
        else -> LiveMenuRow.WATCH
    }
    val record =
        if (facts.recording) PanelRow(LiveMenuRow.STOP_RECORDING)
        else joined(LiveMenuRow.RECORD, listOf(LiveMenuRow.RECORD_NOW, LiveMenuRow.SCHEDULE))
    val first = listOfNotNull(
        PanelRow(own),
        PanelRow(LiveMenuRow.FAVORITE),
        PanelRow(LiveMenuRow.MOVE_ROW).takeIf { facts.inFavouriteRow },
        PanelRow(LiveMenuRow.DETAILS).takeIf { facts.hasProgramme },
        if (facts.inRecent) PanelRow(LiveMenuRow.REMOVE_RECENT) else record.takeIf { !facts.inFavouriteRow },
    )
    val moves = listOfNotNull(
        LiveMenuRow.CHANGE_PLACE.takeIf { facts.canMove },
        LiveMenuRow.MOVE_TO_CATEGORY.takeIf { facts.canMove },
        LiveMenuRow.REMOVE_FROM_CATEGORY.takeIf { facts.inOwnCategory },
    )
    val watching = listOfNotNull(
        PanelRow(LiveMenuRow.CATCHUP_JUMP).takeIf { facts.catchup },
        record.takeIf { facts.inRecent || facts.inFavouriteRow },
    )
    val setUp = listOfNotNull(
        joined(LiveMenuRow.MOVE, moves),
        PanelRow(LiveMenuRow.RENAME),
        joined(LiveMenuRow.FIX_GUIDE, listOf(LiveMenuRow.MATCH_GUIDE, LiveMenuRow.TIME_OFFSET)),
    )
    return panelPages(first, listOf(watching, setUp, listOf(PanelRow(LiveMenuRow.HIDE))))
}

/** The lists whose order "Sort channels" changes have a menu; Favourites and Recently watched keep their own order. */
internal val LiveRailItem.hasLiveMenu: Boolean get() = key != LiveKey.Favorites && key != LiveKey.History
