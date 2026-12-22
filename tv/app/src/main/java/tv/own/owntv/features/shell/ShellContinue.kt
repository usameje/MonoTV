package tv.own.owntv.features.shell

import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.home.ContinueCard
import tv.own.owntv.features.home.ContinueLookup
import tv.own.owntv.features.home.ContinueOutcome
import tv.own.owntv.features.home.continueOutcome

/** The screen's side of [ContinueActions.resume]. */
internal class ContinueCallbacks(
    /** Just before the player covers the screen: where focus goes back to. */
    val beforePlayer: () -> Unit,
    val openShow: (SeriesEntity) -> Unit,
    /** A short message (a string resource) for the screen's toast. */
    val message: (Int) -> Unit,
)

/** What a Continue watching card does, on For you and on the Movies and Series hubs. */
internal class ContinueActions(private val state: ShellContentState, private val lookup: ContinueLookup) {
    /** The card being started. */
    private var starting: Job? = null

    /**
     * OK: plays at the saved position at once, without Details or a question. A locked category plays nothing.
     * Presses while one is starting are ignored.
     */
    fun resume(card: ContinueCard, callbacks: ContinueCallbacks) = with(state) {
        if (starting?.isActive == true) return@with
        fun fullscreen(section: MainSection) {
            callbacks.beforePlayer()
            host.playback.openFullscreen(section)
        }
        starting = scope.launch {
            when (val outcome = continueOutcome(card, lookup)) {
                is ContinueOutcome.PlayMovie -> movieVm.playByIdAsync(outcome.movie.id, card.positionMs) { fullscreen(MainSection.MOVIES) }
                is ContinueOutcome.PlayEpisode -> {
                    val played = seriesVm.resumeEpisode(outcome.show, outcome.episode, card.positionMs) { fullscreen(MainSection.SERIES) }
                    if (!played) callbacks.openShow(outcome.show)
                }
                is ContinueOutcome.OpenShow -> callbacks.openShow(outcome.show)
                ContinueOutcome.Locked -> callbacks.message(R.string.content_category_locked_placeholder)
                ContinueOutcome.Gone -> callbacks.message(R.string.content_title_gone)
            }
        }
    }

    /** "More details". */
    fun openDetails(card: ContinueCard, message: (Int) -> Unit) {
        state.scope.launch {
            when (val outcome = continueOutcome(card, lookup)) {
                is ContinueOutcome.PlayMovie -> state.openDetachedMovie(outcome.movie)
                is ContinueOutcome.PlayEpisode -> state.openDetachedSeries(outcome.show)
                is ContinueOutcome.OpenShow -> state.openDetachedSeries(outcome.show)
                ContinueOutcome.Locked -> message(R.string.content_category_locked_placeholder)
                ContinueOutcome.Gone -> message(R.string.content_title_gone)
            }
        }
    }

    /** "Remove from Continue watching": the resume points and history the row is built from, a show's whole. */
    fun remove(card: ContinueCard) {
        if (card.showId != null) state.seriesVm.removeFromHistory(card.showId) else state.movieVm.removeFromHistory(card.playId)
    }
}
