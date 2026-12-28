package tv.own.owntv.features.search

import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.library.ChannelCard
import tv.own.owntv.features.library.FilmCard
import tv.own.owntv.features.library.ShowCard
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.features.shell.openDetachedMovie
import tv.own.owntv.features.shell.openDetachedSeries

/** What a result does; each remembers the card, so the way back leads to it. */
internal class SearchCalls(private val shell: ShellContentState) {
    /** OK: Details of a film or show, a channel plays. A programme that has not begun shows its channel in Live TV. */
    fun open(result: SearchCard) = when (val card = result.card) {
        is FilmCard -> leave(result) { openDetachedMovie(card.movie) }
        is ShowCard -> leave(result) { openDetachedSeries(card.series) }
        is ChannelCard -> if (card.isOn(System.currentTimeMillis())) watch(result, card.channel) else showInLive(result, card.channel)
    }

    fun watch(result: SearchCard, channel: ChannelEntity) = leave(result) { playChannel(channel.id) }

    fun showInLive(result: SearchCard, channel: ChannelEntity) = leave(result) {
        host.restoreFocus = false
        liveVm.revealChannel(channel)
        // The first Back there leads here again.
        searchReturn = MainSection.LIVE_TV
        onSelectSection(MainSection.LIVE_TV)
    }

    private fun leave(result: SearchCard, go: ShellContentState.() -> Unit) {
        shell.searchVm.onOpened(result.key)
        shell.go()
    }
}
