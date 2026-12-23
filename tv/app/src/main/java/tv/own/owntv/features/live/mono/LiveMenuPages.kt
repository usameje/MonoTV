package tv.own.owntv.features.live.mono

import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.panelPages

/** What a channel's hold-OK panel can hold. */
internal enum class LiveMenuRow {
    WATCH, WATCH_FROM_START, REMIND, DETAILS, FAVORITE, RECORD,
    CATCHUP_JUMP, SCHEDULE, EXTERNAL, MULTIVIEW, GO_TO_DAY, MATCH_GUIDE, TIME_OFFSET, RENAME, PLAYLIST,
    MOVE, MOVE_TO_CATEGORY, REMOVE_FROM_CATEGORY, REMOVE_RECENT, HIDE,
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
    /** Held in the timetable: it can go to another day. */
    val inGuide: Boolean = false,
    val severalPlaylists: Boolean = false,
    /** Held in the row of Recently watched. */
    val inRecent: Boolean = false,
    /** Multiview is on in the settings. */
    val multiviewOn: Boolean = false,
    /** Held in a list with an order of its own ([hasOwnOrder]): the channel can be moved in it, and out of it. */
    val canMove: Boolean = false,
    /** Held in one of the user's own categories. */
    val inOwnCategory: Boolean = false,
)

/** The provider's categories, the user's own and Favourites; the other lists are worked out and cannot be put in order. */
internal val LiveKey.hasOwnOrder: Boolean get() = this is LiveKey.Folder || this is LiveKey.Custom || this == LiveKey.Favorites

/**
 * The two pages of a channel's panel. A programme that is over or still to come has its own action first; the
 * favourite then gives up its place and leads the second page.
 */
internal fun liveMenuPages(facts: LiveMenuFacts): PanelPages<LiveMenuRow> {
    val own = when {
        facts.time == LiveMenuTime.FUTURE -> LiveMenuRow.REMIND
        facts.time == LiveMenuTime.PAST && facts.canReplay -> LiveMenuRow.WATCH_FROM_START
        else -> null
    }
    val first = listOfNotNull(
        own,
        LiveMenuRow.WATCH,
        LiveMenuRow.FAVORITE.takeIf { own == null },
        LiveMenuRow.DETAILS.takeIf { facts.hasProgramme },
        LiveMenuRow.RECORD,
    )
    val watching = listOfNotNull(
        LiveMenuRow.FAVORITE.takeIf { own != null },
        LiveMenuRow.WATCH_FROM_START.takeIf { facts.canReplay && own == null },
        LiveMenuRow.CATCHUP_JUMP.takeIf { facts.catchup },
        LiveMenuRow.SCHEDULE,
        LiveMenuRow.EXTERNAL,
        LiveMenuRow.MULTIVIEW.takeIf { facts.multiviewOn },
    )
    val setUp = listOfNotNull(
        LiveMenuRow.GO_TO_DAY.takeIf { facts.inGuide },
        LiveMenuRow.MATCH_GUIDE,
        LiveMenuRow.TIME_OFFSET,
        LiveMenuRow.RENAME,
        LiveMenuRow.PLAYLIST.takeIf { facts.severalPlaylists },
    )
    val organise = listOfNotNull(
        LiveMenuRow.MOVE.takeIf { facts.canMove },
        LiveMenuRow.MOVE_TO_CATEGORY.takeIf { facts.canMove },
        LiveMenuRow.REMOVE_FROM_CATEGORY.takeIf { facts.inOwnCategory },
    )
    return panelPages(first, listOf(watching, setUp, organise, listOfNotNull(LiveMenuRow.REMOVE_RECENT.takeIf { facts.inRecent }, LiveMenuRow.HIDE)))
}

/** The lists whose order "Sort channels" changes have a menu; Favourites and Recently watched keep their own order. */
internal val LiveRailItem.hasLiveMenu: Boolean get() = key != LiveKey.Favorites && key != LiveKey.History
