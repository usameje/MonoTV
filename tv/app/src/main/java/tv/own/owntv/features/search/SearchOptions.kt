package tv.own.owntv.features.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.library.ChannelCard
import tv.own.owntv.features.library.FilmCard
import tv.own.owntv.features.library.ShowCard
import tv.own.owntv.features.library.TitleCard
import tv.own.owntv.features.library.TitleCards
import tv.own.owntv.features.library.cardName
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.vod.mono.MonoMenuCallbacks
import tv.own.owntv.features.vod.mono.MonoVodModel
import tv.own.owntv.features.vod.mono.TmdbNameOverlay
import tv.own.owntv.features.vod.mono.TrailerOverlay
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.rememberInAppToast

/** What is open over the page: a held card's menu, or the window one of its rows opened. */
@Stable
internal class SearchWindows {
    var held by mutableStateOf<SearchCard?>(null)
    var naming by mutableStateOf<TitleCard?>(null)
    var trailer by mutableStateOf<Pair<String, String>?>(null)

    val anyOpen: Boolean get() = held != null || naming != null || trailer != null
}

/** Hold OK on a result: a film's or show's menu is the one of its own tab, a channel's is short. */
@Composable
internal fun SearchOptions(windows: SearchWindows, cards: TitleCards, liveVm: LiveViewModel, calls: SearchCalls) {
    val toast = rememberInAppToast()
    windows.held?.let { held ->
        when (val card = held.card) {
            is FilmCard -> TitleOptions(cards.films, card.movie, held, windows, toast, calls)
            is ShowCard -> TitleOptions(cards.shows, card.series, held, windows, toast, calls)
            is ChannelCard -> ChannelOptions(held, card.channel, liveVm, calls) { windows.held = null }
        }
    }
    when (val card = windows.naming) {
        is FilmCard -> TmdbNameOverlay(cards.films, card.movie, toast) { windows.naming = null }
        is ShowCard -> TmdbNameOverlay(cards.shows, card.series, toast) { windows.naming = null }
        else -> Unit
    }
    windows.trailer?.let { TrailerOverlay(it, toast) { windows.trailer = null } }
    // Asks which seasons to download.
    cards.shows.Extras()
}

@Composable
private fun <T : Any> TitleOptions(
    model: MonoVodModel<T>,
    item: T,
    held: SearchCard,
    windows: SearchWindows,
    toast: InAppToastState,
    calls: SearchCalls,
) {
    LaunchedEffect(model, item) { model.focused(item) }
    val callbacks = remember(windows, held, toast, calls) {
        MonoMenuCallbacks(
            toast = toast,
            openDetails = { calls.open(held) },
            playTrailer = { title, key -> windows.trailer = title to key },
            moveToCategory = { _, _ -> },
            setTmdbName = { windows.naming = held.card },
            dismiss = { windows.held = null },
            inList = false,
        )
    }
    model.OptionsMenu(item, callbacks)
}

@Composable
private fun ChannelOptions(held: SearchCard, channel: ChannelEntity, liveVm: LiveViewModel, calls: SearchCalls, onDismiss: () -> Unit) {
    val favourites by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val starred = channel.id in favourites
    MonoOptionsPanel(
        title = cardName(held.card),
        pages = PanelPages(
            listOf(
                PanelAction("watch", stringResource(R.string.content_epg_watch_channel), OwnTVIcon.PLAY) { onDismiss(); calls.watch(held, channel) },
                PanelAction(
                    "favourite",
                    stringResource(if (starred) R.string.content_epg_remove_favourite else R.string.content_epg_add_favourite),
                    OwnTVIcon.FAVORITE,
                ) { onDismiss(); liveVm.toggleFavorite(channel) },
                PanelAction("live", stringResource(R.string.home_go_to_live_tv), OwnTVIcon.LIVE_TV) { onDismiss(); calls.showInLive(held, channel) },
            ),
        ),
        onDismiss = onDismiss,
    )
}
