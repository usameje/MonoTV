package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.mono.rememberLiveMinute
import tv.own.owntv.features.more.FavouriteLists
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.vod.mono.cardTitle
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages

internal const val ROW_FILMS = "films"
internal const val ROW_SHOWS = "shows"
internal const val ROW_CHANNELS = "channels"

/** The starred films, shows and channels, each kind in the user's own order. */
@Composable
internal fun MyListPage(
    host: LibraryPageHost,
    cards: TitleCards,
    /** Opens a film or show, plays a channel. */
    onOpen: (TitleCard) -> Unit,
    vm: MoreCountsViewModel = koinViewModel(),
) {
    val lists by vm.favouriteLists.collectAsStateWithLifecycle()
    val move by vm.move.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<TitleCard?>(null) }
    val now = rememberLiveMinute()
    LibraryRowsPage(
        rows = myListRows(lists),
        keyOf = TitleCard::key,
        host = host,
        content = { titleCardContent(it, cards, now) },
        hintHidden = held != null || move != null,
        empty = { modifier, _ ->
            EmptyState(
                stringResource(R.string.more_fav_empty_title), stringResource(R.string.more_fav_empty_body),
                modifier, OwnTVIcon.FAVORITE, messageLines = 3,
            )
        },
    ) { card -> TitleCardView(card, cards, now, onClick = { onOpen(card) }, onHold = { held = card }) }
    held?.let { MyListPanel(it, vm, onDismiss = { held = null }) }
    move?.let { m ->
        MoveOrderOverlay(stringResource(R.string.content_move), m.names, m.index, vm::move, vm::commitMove, vm::cancelMove)
    }
}

@Composable
private fun myListRows(lists: FavouriteLists): List<LibraryRow<TitleCard>>? {
    if (!lists.loaded) return null
    val films = stringResource(R.string.common_nav_movies)
    val shows = stringResource(R.string.common_nav_series)
    val channels = stringResource(R.string.home_row_favorite_channels)
    return remember(lists, films, shows, channels) {
        listOf(
            LibraryRow<TitleCard>(ROW_FILMS, films, lists.movies.map(::FilmCard)),
            LibraryRow<TitleCard>(ROW_SHOWS, shows, lists.series.map(::ShowCard)),
            LibraryRow<TitleCard>(ROW_CHANNELS, channels, lists.live.map { ChannelCard(it, lists.onNow[it.id]?.now) }, gap = null),
        ).filter { it.items.isNotEmpty() }
    }
}

@Composable
private fun MyListPanel(card: TitleCard, vm: MoreCountsViewModel, onDismiss: () -> Unit) {
    val (type, id) = card.typeAndId
    val remove = if (type == MediaType.LIVE) R.string.content_remove_favourite else R.string.details_my_list_remove
    MonoOptionsPanel(
        title = cardName(card),
        pages = PanelPages(
            listOf(
                PanelAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE) { onDismiss(); vm.startMove(type, id) },
                PanelAction("remove", stringResource(remove), OwnTVIcon.FAVORITE) { onDismiss(); vm.removeFavourite(type, id) },
            ),
        ),
        onDismiss = onDismiss,
    )
}

internal val TitleCard.typeAndId: Pair<MediaType, Long>
    get() = when (this) {
        is FilmCard -> MediaType.MOVIE to movie.id
        is ShowCard -> MediaType.SERIES to series.id
        is ChannelCard -> MediaType.LIVE to channel.id
    }

/** The name a card's menu shows. */
@Composable
internal fun cardName(card: TitleCard): String = when (card) {
    is FilmCard -> card.movie.cardTitle()
    is ShowCard -> card.series.cardTitle()
    is ChannelCard -> LocalChannelNames.current.of(card.channel).name
}
