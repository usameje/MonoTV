package tv.own.owntv.features.more

import tv.own.owntv.ui.theme.stageTone
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.home.ChannelPlate
import tv.own.owntv.features.home.OnNowCard
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.shell.LibraryItem
import tv.own.owntv.features.shell.restoreIndex
import tv.own.owntv.features.shell.components.ClearHistoryDialog
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.stage.StageFocus
import tv.own.owntv.ui.stage.StageMenu
import tv.own.owntv.ui.stage.StageMenuHeader
import tv.own.owntv.ui.stage.StageMenuItem
import tv.own.owntv.ui.stage.StagePoster
import tv.own.owntv.ui.stage.StageProgress
import tv.own.owntv.ui.stage.StageSegmented
import tv.own.owntv.ui.stage.StageSurface
import tv.own.owntv.ui.stage.StageTool
import tv.own.owntv.ui.stage.stageFocusLook
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.ui.theme.mpxSp
import tv.own.owntv.ui.theme.stageAccent
import tv.own.owntv.ui.theme.stageText
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

// ---------------------------------------------------------------------------------------------
// Shared parts
// ---------------------------------------------------------------------------------------------

/** "Favourites" 42/800 −1, then whatever sits beside it (the segmented control, a count, tools). */
@Composable
private fun PageHead(title: String, trailing: @Composable RowScope.() -> Unit = {}) {
    Row(Modifier.fillMaxWidth().heightIn(min = 60.mpx), horizontalArrangement = Arrangement.spacedBy(22.mpx), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = stageText(42, 800, (-1).mpxSp), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
        trailing()
    }
}

/** `.tool.box` on a focused row ("▶ Resume", "✕ Remove"): 44 high, 16/700. */
data class RowAction(val text: String, val icon: OwnTVIcon, val onClick: () -> Unit)

/**
 * A `.dl` row (History, paired devices, the error log): radius 24, padding 22, gap 24. The row itself
 * holds focus and takes OK; its [actions] show only while it is focused, to its right, so ▶ reaches them
 * and ▲ ▼ move between rows. [extra] draws under the line (a progress bar, the raw error).
 */
@Composable
internal fun StageActionRow(
    height: Dp,
    focus: FocusRequester?,
    onClick: () -> Unit,
    leading: @Composable (focused: Boolean) -> Unit,
    title: String,
    line: String?,
    modifier: Modifier = Modifier,
    actions: List<RowAction> = emptyList(),
    titleSize: Int = 24,
    trailing: (@Composable () -> Unit)? = null,
    extra: @Composable (focused: Boolean) -> Unit = {},
) {
    var hasFocus by remember { mutableStateOf(false) }
    Box(
        modifier
            .padding(bottom = 10.mpx)
            .fillMaxWidth()
            .heightIn(min = height)
            .onFocusChanged { hasFocus = it.hasFocus }
            .then(if (hasFocus) Modifier.stageFocusLook(StageFocus.FX, 24.mpx) else Modifier)
            .focusGroup()
            .padding(horizontal = 22.mpx, vertical = 10.mpx),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(24.mpx), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                    .clickable(interactionSource = null, indication = null, onClick = onClick),
                horizontalArrangement = Arrangement.spacedBy(24.mpx),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading(hasFocus)
                Column(Modifier.weight(1f)) {
                    Text(title, style = stageText(titleSize, 700), color = if (hasFocus) StageColors.FxText else StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (line != null) Text(line, style = stageText(17, 400), color = StageColors.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.mpx))
                    extra(hasFocus)
                }
                trailing?.invoke()
            }
            if (hasFocus) actions.forEach { a ->
                StageSurface(
                    onClick = a.onClick, radius = 15.mpx, modifier = Modifier.height(44.mpx),
                    idle = Modifier.background(StageColors.ControlFill, RoundedCornerShape(15.mpx)),
                ) { focused ->
                    val c = if (focused) stageAccent.onAccent else StageColors.Text
                    Row(Modifier.padding(horizontal = 16.mpx), horizontalArrangement = Arrangement.spacedBy(9.mpx), verticalAlignment = Alignment.CenterVertically) {
                        OwnTVIcon(a.icon, c, Modifier.size(18.mpx), filled = a.icon == OwnTVIcon.PLAY)
                        Text(a.text, style = stageText(16, 700), color = c, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        }
    }
}

/** Scrolls to [index] unless it is wholly on screen already. */
private suspend fun LazyListState.showItem(index: Int) {
    val info = layoutInfo
    val shown = info.visibleItemsInfo.any {
        it.index == index && it.offset >= info.viewportStartOffset && it.offset + it.size <= info.viewportEndOffset
    }
    if (!shown) scrollToItem(index)
}

/** What a page says when its list is empty. */
@Composable
private fun EmptyNote(title: String, body: String? = null) {
    Column(Modifier.padding(top = 34.mpx)) {
        Text(title, style = stageText(24, 800), color = StageColors.Text)
        if (body != null) Text(body, style = stageText(18, 500), color = StageColors.Muted, modifier = Modifier.padding(top = 8.mpx))
    }
}

/** "Live TV 2" — a segment's name and its count. */
@Composable
private fun counted(nameRes: Int, n: Int) = stringResource(nameRes) + " " + n

// ---------------------------------------------------------------------------------------------
// Favourites
// ---------------------------------------------------------------------------------------------

private enum class FavFilter { ALL, LIVE, MOVIES, SERIES }

@Composable
internal fun FavouritesPage(
    vm: MoreCountsViewModel,
    /** Hands More what OK / ▶ on the sheet does: focus the first card, or the filter when there is none. */
    setEntry: (() -> Boolean) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    /** Top-tab shell, after the player: the item to take focus again. */
    restore: LibraryItem? = null,
    onRestored: () -> Unit = {},
) {
    val counts by vm.favorites.collectAsStateWithLifecycle()
    val lists by vm.favouriteLists.collectAsStateWithLifecycle()
    val move by vm.move.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf(FavFilter.ALL) }
    val segFocus = remember { FocusRequester() }
    // Hold OK: the item whose small menu is open, and the card to return to when it closes.
    var menu by remember { mutableStateOf<Triple<MediaType, Long, String>?>(null) }
    val itemFocus = remember { HashMap<Pair<MediaType, Long>, FocusRequester>() }
    fun focusOf(type: MediaType, id: Long) = itemFocus.getOrPut(type to id) { FocusRequester() }
    var returnTo by remember { mutableStateOf<FocusRequester?>(null) }
    LaunchedEffect(menu, move) {
        if (menu == null && move == null) returnTo?.let { withFrameNanos { }; runCatching { it.requestFocus() }; returnTo = null }
    }

    val showLive = filter == FavFilter.ALL || filter == FavFilter.LIVE
    val vodShown = when (filter) {
        FavFilter.ALL -> lists.movies.map { MediaType.MOVIE to it } + lists.series.map { MediaType.SERIES to it }
        FavFilter.MOVIES -> lists.movies.map { MediaType.MOVIE to it }
        FavFilter.SERIES -> lists.series.map { MediaType.SERIES to it }
        FavFilter.LIVE -> emptyList()
    }
    // OK / ▶ from the sheet lands on the first card, as drawn; on the filter when there is none.
    val firstTarget = when {
        showLive && lists.live.isNotEmpty() -> focusOf(MediaType.LIVE, lists.live.first().id)
        vodShown.isNotEmpty() -> vodShown.first().let { (t, item) -> focusOf(t, (item as? tv.own.owntv.core.database.entity.MovieEntity)?.id ?: (item as tv.own.owntv.core.database.entity.SeriesEntity).id) }
        else -> segFocus
    }

    val liveRow = rememberLazyListState()
    val vodRow = rememberLazyListState()
    LaunchedEffect(restore, lists, filter) {
        val target = restore ?: return@LaunchedEffect
        if (counts.total > 0 && lists.live.isEmpty() && vodShown.isEmpty()) return@LaunchedEffect
        // The cards as drawn: the live row, then the films and shows.
        val liveCards = if (showLive) lists.live.map { MediaType.LIVE to it.id } else emptyList()
        val cards = liveCards + vodShown.map { (type, item) ->
            type to ((item as? tv.own.owntv.core.database.entity.MovieEntity)?.id ?: (item as tv.own.owntv.core.database.entity.SeriesEntity).id)
        }
        val index = restoreIndex(cards, target.type to target.id)
        withFrameNanos { }
        if (index != null) {
            if (index < liveCards.size) liveRow.showItem(index) else vodRow.showItem(index - liveCards.size)
        }
        withFrameNanos { }
        val item = index?.let { focusOf(cards[it].first, cards[it].second) } ?: segFocus
        runCatching { item.requestFocus() }
        onRestored()
    }

    Column(Modifier.fillMaxSize().focusGroup()) {
        PageHead(stringResource(R.string.content_category_favorites)) {
            StageSegmented(
                options = listOf(
                    counted(R.string.content_epg_all, counts.total), counted(R.string.common_nav_live_tv, counts.live),
                    counted(R.string.common_nav_movies, counts.movies), counted(R.string.common_nav_series, counts.series),
                ),
                selected = filter.ordinal,
                onSelect = { filter = FavFilter.entries[it] },
                modifier = Modifier.focusRequester(segFocus),
            )
        }
        androidx.compose.runtime.SideEffect { setEntry { runCatching { firstTarget.requestFocus() }.getOrDefault(false) } }
        if (counts.total == 0) {
            EmptyNote(stringResource(R.string.more_fav_empty_title), stringResource(R.string.more_fav_empty_body))
            return@Column
        }
        if (showLive && lists.live.isNotEmpty()) {
            RowHead(stringResource(R.string.common_nav_live_tv), stringResource(R.string.home_row_on_now), top = 34.mpx)
            LazyRow(state = liveRow, horizontalArrangement = Arrangement.spacedBy(20.mpx), contentPadding = PaddingValues(end = 24.mpx)) {
                items(lists.live, key = { it.id }) { ch ->
                    val f = focusOf(MediaType.LIVE, ch.id)
                    OnNowCard(
                        channel = ch, programme = lists.onNow[ch.id]?.now, now = lists.now,
                        onClick = { onPlayChannel(ch.id) },
                        onLongClick = { returnTo = f; menu = Triple(MediaType.LIVE, ch.id, ch.name) },
                        width = 420.mpx, oneLine = true,
                        modifier = Modifier.focusRequester(f),
                    )
                }
            }
        }
        if (vodShown.isNotEmpty()) {
            val heading = when (filter) {
                FavFilter.MOVIES -> stringResource(R.string.common_nav_movies)
                FavFilter.SERIES -> stringResource(R.string.common_nav_series)
                else -> stringResource(R.string.more_fav_movies_series)
            }
            RowHead(heading, null, top = if (showLive && lists.live.isNotEmpty()) 36.mpx else 34.mpx)
            LazyRow(state = vodRow, horizontalArrangement = Arrangement.spacedBy(24.mpx), contentPadding = PaddingValues(end = 24.mpx, bottom = 24.mpx)) {
                items(vodShown, key = { (t, item) -> t.name + ((item as? tv.own.owntv.core.database.entity.MovieEntity)?.id ?: (item as tv.own.owntv.core.database.entity.SeriesEntity).id) }) { (type, item) ->
                    val movie = item as? tv.own.owntv.core.database.entity.MovieEntity
                    val series = item as? tv.own.owntv.core.database.entity.SeriesEntity
                    val id = movie?.id ?: series!!.id
                    val name = movie?.name ?: series!!.name
                    val f = focusOf(type, id)
                    StagePoster(
                        title = name,
                        line = stringResource(if (type == MediaType.MOVIE) R.string.search_movie else R.string.search_series),
                        onClick = { if (movie != null) onPlayMovie(id) else onOpenSeries(id) },
                        onLongClick = { returnTo = f; menu = Triple(type, id, name) },
                        width = 200.mpx, height = 300.mpx,
                        modifier = Modifier.focusRequester(f),
                    ) {
                        val art = movie?.posterUrl ?: series?.posterUrl
                        if (!art.isNullOrBlank()) AsyncImage(model = art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        else Box(Modifier.fillMaxSize().background(StageColors.ControlFill), contentAlignment = Alignment.Center) {
                            OwnTVIcon(if (movie != null) OwnTVIcon.MOVIES else OwnTVIcon.SERIES, StageColors.Dim, Modifier.size(40.mpx))
                        }
                    }
                }
            }
        }
    }

    menu?.let { (type, id, name) ->
        val close = { menu = null }
        OwnTVPopup(onDismissRequest = close, stageLayout = true) {
            val first = remember { FocusRequester() }
            LaunchedEffect(Unit) { withFrameNanos { }; runCatching { first.requestFocus() } }
            BackHandler { close() }
            // Opened by a held OK: the guard keeps its repeats off the first item (Remove).
            Box(Modifier.fillMaxSize().background(stageTone(Color.Black.copy(alpha = 0.45f), StageColors.Scrim)).longPressMenuGuard().trapAllFocusExit().focusGroup(), contentAlignment = Alignment.Center) {
                StageMenu(Modifier.width(440.mpx)) {
                    StageMenuHeader(name, null)
                    StageMenuItem(stringResource(R.string.content_remove_favourite), onClick = { vm.removeFavourite(type, id); returnTo = segFocus; close() }, icon = OwnTVIcon.FAVORITE, modifier = Modifier.focusRequester(first))
                    StageMenuItem(stringResource(R.string.content_move), onClick = { close(); vm.startMove(type, id) }, icon = OwnTVIcon.MOVE)
                }
            }
        }
    }
    move?.let { m ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = m.names,
            activeIndex = m.index,
            onMove = vm::move,
            onCommit = vm::commitMove,
            onCancel = vm::cancelMove,
        )
    }
}

/** `.rowh`: a 26/800 heading with an optional dim 17/700 word ("Live TV  On now"), 16 above the row. */
@Composable
private fun RowHead(title: String, small: String?, top: Dp) {
    Row(Modifier.padding(top = top, bottom = 16.mpx), horizontalArrangement = Arrangement.spacedBy(14.mpx)) {
        Text(title, style = stageText(26, 800), color = StageColors.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
        if (small != null) Text(small, style = stageText(17, 700), color = StageColors.Dim, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.alignByBaseline())
    }
}

// ---------------------------------------------------------------------------------------------
// History
// ---------------------------------------------------------------------------------------------

@Composable
internal fun HistoryPage(
    vm: MoreCountsViewModel,
    setEntry: (() -> Boolean) -> Unit,
    onClearHistory: (MediaType?) -> Unit,
    onPlayChannel: (Long) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
    onOpenSeries: (Long) -> Unit,
    /** Top-tab shell, after the player: the item to take focus again. */
    restore: LibraryItem? = null,
    onRestored: () -> Unit = {},
) {
    val counts by vm.history.collectAsStateWithLifecycle()
    val lists by vm.historyLists.collectAsStateWithLifecycle()
    // Opens on the type watched most recently.
    val latest = listOfNotNull(
        lists.live.firstOrNull()?.let { MediaType.LIVE to it.watchedAt },
        lists.movies.firstOrNull()?.let { MediaType.MOVIE to it.watchedAt },
        lists.series.firstOrNull()?.let { MediaType.SERIES to it.watchedAt },
    ).maxByOrNull { it.second }?.first ?: MediaType.MOVIE
    var tab by rememberSaveable { mutableStateOf<MediaType?>(null) }
    val type = tab ?: latest
    val rows = when (type) { MediaType.LIVE -> lists.live; MediaType.MOVIE -> lists.movies; else -> lists.series }
    var showClear by remember { mutableStateOf(false) }
    val clearFocus = remember { FocusRequester() }
    val segFocus = remember { FocusRequester() }
    val rowFocus = remember { HashMap<Long, FocusRequester>() }
    fun focusOf(id: Long) = rowFocus.getOrPut(id) { FocusRequester() }
    var clearWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(showClear) { if (showClear) clearWasOpen = true else if (clearWasOpen) { clearWasOpen = false; withFrameNanos { }; runCatching { clearFocus.requestFocus() } } }

    val sep = stringResource(R.string.content_epg_bits_separator)
    val play: (HistoryEntry) -> Unit = { e ->
        when (e.type) {
            MediaType.LIVE -> onPlayChannel(e.id)
            MediaType.MOVIE -> onPlayMovie(e.id, e.positionMs)
            else -> e.episode?.let { onPlayEpisode(e.id, it.id, e.positionMs) } ?: onOpenSeries(e.id)
        }
    }

    val listState = rememberLazyListState()
    // History reloads after playback and the played row moves to the top; the list goes with it.
    var followed by remember { mutableStateOf<Long?>(null) }
    val followedAt = rows.indexOfFirst { it.id == followed }
    LaunchedEffect(followedAt) {
        if (followedAt >= 0) listState.showItem(followedAt)
    }
    LaunchedEffect(restore, type, rows.isEmpty()) {
        val target = restore ?: return@LaunchedEffect
        if (target.id >= 0 && target.type != type) {
            tab = target.type
            return@LaunchedEffect
        }
        val index = restoreIndex(rows.map { it.id }, target.id)
        val row = index?.let { rows[it] }
        withFrameNanos { }
        if (index != null) listState.showItem(index)
        withFrameNanos { }
        runCatching { (row?.let { focusOf(it.id) } ?: segFocus).requestFocus() }
        followed = row?.id
        onRestored()
    }

    Column(Modifier.fillMaxSize().focusGroup()) {
        PageHead(stringResource(R.string.content_category_history)) {
            val order = listOf(MediaType.LIVE, MediaType.MOVIE, MediaType.SERIES)
            StageSegmented(
                options = listOf(counted(R.string.common_nav_live_tv, counts.live), counted(R.string.common_nav_movies, counts.movies), counted(R.string.common_nav_series, counts.series)),
                selected = order.indexOf(type),
                onSelect = { tab = order[it] },
                modifier = Modifier.focusRequester(segFocus),
            )
            Spacer(Modifier.weight(1f))
            if (counts.total > 0) StageTool(stringResource(R.string.settings_clear_history), onClick = { showClear = true }, icon = OwnTVIcon.TRASH, danger = true, modifier = Modifier.focusRequester(clearFocus))
        }
        androidx.compose.runtime.SideEffect { setEntry { runCatching { (rows.firstOrNull()?.let { r -> focusOf(r.id) } ?: segFocus).requestFocus() }.getOrDefault(false) } }
        if (rows.isEmpty()) {
            EmptyNote(stringResource(R.string.more_history_empty))
            return@Column
        }
        LazyColumn(Modifier.padding(top = 26.mpx).fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 40.mpx)) {
            items(rows, key = { it.type.name + it.id }) { e ->
                val left = when {
                    e.durationMs > 0 && e.positionMs > 0 -> timeLeftText(((e.durationMs - e.positionMs).coerceAtLeast(0L) + 59_999L) / 60_000L)
                    // "0:14 watched": hours and minutes.
                    e.positionMs > 0 -> (e.positionMs / 60_000L).let { m -> stringResource(R.string.content_watched_duration, String.format(androidx.compose.ui.platform.LocalConfiguration.current.locales[0], "%d:%02d", m / 60, m % 60)) }
                    else -> null
                }
                val line = when (e.type) {
                    MediaType.LIVE -> listOf(stringResource(R.string.common_nav_live_tv), recordingWhen(e.watchedAt))
                    MediaType.MOVIE -> listOfNotNull(stringResource(R.string.search_movie), e.year?.toString(), recordingWhen(e.watchedAt), left)
                    else -> listOfNotNull(
                        e.episode?.let { ep -> stringResource(R.string.content_season_episode, ep.seasonNumber, ep.episodeNumber) + (ep.name.takeIf { it.isNotBlank() }?.let { " $it" } ?: "") },
                        recordingWhen(e.watchedAt), left,
                    )
                }.joinToString(sep)
                StageActionRow(
                    height = 118.mpx,
                    focus = focusOf(e.id),
                    onClick = { play(e) },
                    leading = {
                        Box(Modifier.size(176.mpx, 99.mpx).clip(RoundedCornerShape(14.mpx)).background(tv.own.owntv.ui.stage.stageStillBack), contentAlignment = Alignment.Center) {
                            when {
                                e.channel != null -> ChannelPlate(e.channel, Modifier.size(110.mpx, 70.mpx))
                                !e.art.isNullOrBlank() -> AsyncImage(model = e.art, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                else -> OwnTVIcon(if (e.type == MediaType.MOVIE) OwnTVIcon.MOVIES else OwnTVIcon.SERIES, StageColors.Dim, Modifier.size(36.mpx))
                            }
                        }
                    },
                    title = e.title,
                    line = line,
                    extra = {
                        if (e.durationMs > 0 && e.positionMs > 0) {
                            StageProgress((e.positionMs.toFloat() / e.durationMs).coerceIn(0f, 1f), Modifier.padding(top = 10.mpx).width(280.mpx))
                        }
                    },
                    actions = listOf(
                        if (e.type == MediaType.LIVE) RowAction(stringResource(R.string.content_key_watch), OwnTVIcon.PLAY) { play(e) }
                        else RowAction(stringResource(R.string.common_resume), OwnTVIcon.PLAY) { play(e) },
                        RowAction(stringResource(R.string.settings_customize_remove), OwnTVIcon.CLOSE) {
                            // The removed row takes its focus with it: the next one takes over.
                            val i = rows.indexOf(e)
                            followed = null
                            vm.removeHistory(e)
                            (rows.getOrNull(i + 1) ?: rows.getOrNull(i - 1))?.let { n -> runCatching { focusOf(n.id).requestFocus() } }
                        },
                    ),
                )
            }
        }
    }
    if (showClear) {
        ClearHistoryDialog(onClear = { t -> onClearHistory(t); showClear = false }, onDismiss = { showClear = false })
    }
}
