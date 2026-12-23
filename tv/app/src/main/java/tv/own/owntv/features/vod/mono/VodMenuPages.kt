package tv.own.owntv.features.vod.mono

import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.joined
import tv.own.owntv.ui.components.mono.panelPages

/** What the hold-OK panel of a film or a series can hold. [MOVE] and [FIX_INFO] open the rows joined under them. */
internal enum class VodMenuRow(
    /** The shared key of a row that changes the list (`MenuChangeGate.guarding`); null for every other row. */
    val changeKey: String? = null,
) {
    DETAILS, FAVORITE, WATCHED, TRAILER,
    REMOVE_HISTORY("remove_history"),
    DOWNLOAD,
    MOVE, CHANGE_PLACE("move"), MOVE_TO_CATEGORY("move_to_category"),
    FIX_INFO, REFETCH, SET_NAME,
    HIDE("hide"),
}

/** What decides which rows the panel of a film or a series has. */
internal data class VodMenuFacts(
    /** A film can be marked as watched; a series only by its episodes. */
    val film: Boolean,
    /** There is a trailer to play. */
    val trailer: Boolean = false,
    /** Held on its Continue watching card. */
    val continueCard: Boolean = false,
    /** The profile may download. */
    val downloads: Boolean = true,
    /** Held in a list with an order of its own. */
    val canMove: Boolean = false,
    /** Details come from TMDB. */
    val enrich: Boolean = true,
)

/** The two pages. On a Continue watching card "Remove" takes the place of the trailer, which then goes to the second page. */
internal fun vodMenuPages(facts: VodMenuFacts): PanelPages<PanelRow<VodMenuRow>> {
    val trailer = VodMenuRow.TRAILER.takeIf { facts.trailer }
    val first = listOfNotNull(
        VodMenuRow.DETAILS,
        VodMenuRow.FAVORITE,
        VodMenuRow.WATCHED.takeIf { facts.film },
        if (facts.continueCard) VodMenuRow.REMOVE_HISTORY else trailer,
    )
    val watching = listOfNotNull(trailer.takeIf { facts.continueCard }, VodMenuRow.DOWNLOAD.takeIf { facts.downloads })
    val setUp = listOfNotNull(
        joined(VodMenuRow.MOVE, if (facts.canMove) listOf(VodMenuRow.CHANGE_PLACE, VodMenuRow.MOVE_TO_CATEGORY) else emptyList()),
        joined(VodMenuRow.FIX_INFO, if (facts.enrich) listOf(VodMenuRow.REFETCH, VodMenuRow.SET_NAME) else emptyList()),
    )
    return panelPages(first.map { PanelRow(it) }, listOf(watching.map { PanelRow(it) }, setUp, listOf(PanelRow(VodMenuRow.HIDE))))
}
