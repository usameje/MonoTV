package tv.own.owntv.features.home.foryou

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.home.ContinueCard
import tv.own.owntv.features.home.ContinueRowFocus
import tv.own.owntv.features.shell.ContinueCallbacks
import tv.own.owntv.features.shell.mono.MonoHomeHost
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoVodSidePanel

/** For you's Continue watching row: what OK and Hold OK do, and the card whose panel is open. */
@Stable
internal class ForYouContinue(
    /** The page's current host. */
    private val host: () -> MonoHomeHost,
    private val openSeries: (tv.own.owntv.core.database.entity.SeriesEntity) -> Unit,
    private val message: (Int) -> Unit,
) {
    val rowFocus = ContinueRowFocus()

    /** The held card and its title. */
    private var held by mutableStateOf<Pair<ContinueCard, String>?>(null)

    val panelOpen: Boolean get() = held != null

    fun resume(card: ContinueCard) = host().continueActions.resume(card, ContinueCallbacks(beforePlayer = {}, openShow = openSeries, message = message))

    fun hold(card: ContinueCard, title: String) { held = card to title }

    /** The hub's Hold-OK panel with this row's two actions (the rest is row 10e). */
    @Composable
    fun Panel() {
        val (card, title) = held ?: return
        val close = { held = null }
        MonoVodSidePanel(
            title = title,
            menu = if (card.isEpisode) ContentMenu.SERIES else ContentMenu.MOVIE,
            actions = listOf(
                MenuAction("tmdb_details", stringResource(R.string.details_more_details), OwnTVIcon.INFO) {
                    close(); host().continueActions.openDetails(card, message)
                },
                MenuAction("remove_continue", stringResource(R.string.content_remove_continue), OwnTVIcon.HISTORY) {
                    close(); host().continueActions.remove(card)
                },
            ),
            disabled = emptySet(),
            onDismiss = close,
            continueCard = true,
        )
    }
}

/** The card's place in the row, the same before and after its show moves on to another episode. */
internal val ContinueCard.rowKey: String get() = if (showId != null) "show:$showId" else "film:$playId"
