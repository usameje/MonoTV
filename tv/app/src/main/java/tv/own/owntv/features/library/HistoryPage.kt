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
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.live.mono.rememberLiveMinute
import tv.own.owntv.features.shell.components.ClearHistoryDialog
import tv.own.owntv.features.more.HistoryEntry
import tv.own.owntv.features.more.HistoryLists
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.shared.format.westernDigits

/** A film, show or channel watched, and where its playback stands. */
internal class WatchedCard(val card: TitleCard, val entry: HistoryEntry)

/** Films and shows together, last watched first, then the channels. */
internal fun watchedTitles(lists: HistoryLists): List<WatchedCard> = (lists.movies + lists.series)
    .sortedByDescending { it.watchedAt }
    .mapNotNull { entry ->
        val card = entry.movie?.let(::FilmCard) ?: entry.series?.let(::ShowCard) ?: return@mapNotNull null
        WatchedCard(card, entry)
    }

/** What was watched. OK goes on where it stopped; the pill over it clears the list. */
@Composable
internal fun HistoryPage(
    host: LibraryPageHost,
    cards: TitleCards,
    /** Plays an entry from where it stopped. */
    onPlay: (TitleCard, HistoryEntry) -> Unit,
    onOpen: (TitleCard) -> Unit,
    vm: MoreCountsViewModel = koinViewModel(),
    settingsVm: SettingsViewModel = koinViewModel(),
) {
    val lists by vm.historyLists.collectAsStateWithLifecycle()
    var held by remember { mutableStateOf<WatchedCard?>(null) }
    var clearing by remember { mutableStateOf(false) }
    val now = rememberLiveMinute()
    val rows = historyRows(lists)
    val clear = LibraryTool(stringResource(R.string.settings_clear_history), OwnTVIcon.TRASH) { clearing = true }
    LibraryRowsPage(
        rows = rows,
        keyOf = { it.card.key },
        host = host,
        content = { watchedContent(it, titleCardContent(it.card, cards, now)) },
        hintHidden = held != null || clearing,
        empty = { modifier, _ ->
            EmptyState(
                stringResource(R.string.more_history_empty), stringResource(R.string.library_history_empty_body), modifier, OwnTVIcon.HISTORY,
                messageLines = 3,
            )
        },
        tool = clear.takeUnless { rows.isNullOrEmpty() },
    ) { item ->
        TitleCardView(item.card, cards, now, onClick = { onPlay(item.card, item.entry) }, onHold = { held = item }, hint = MonoHint.PLAY)
    }
    held?.let { HistoryPanel(it, onOpen, vm::removeHistory) { held = null } }
    if (clearing) ClearHistoryDialog(onClear = { settingsVm.clearWatchHistory(it); clearing = false }, onDismiss = { clearing = false })
}

@Composable
private fun historyRows(lists: HistoryLists): List<LibraryRow<WatchedCard>>? {
    if (!lists.loaded) return null
    val titles = stringResource(R.string.more_fav_movies_series)
    val channels = stringResource(R.string.content_category_recently_watched)
    return remember(lists, titles, channels) {
        listOf(
            LibraryRow(ROW_FILMS, titles, watchedTitles(lists)),
            LibraryRow(ROW_CHANNELS, channels, lists.live.mapNotNull { e -> e.channel?.let { WatchedCard(ChannelCard(it), e) } }, gap = null),
        ).filter { it.items.isNotEmpty() }
    }
}

/** The episode, what is left and when it was, in place of the title's own facts. */
@Composable
private fun watchedContent(item: WatchedCard, title: HeroContent): HeroContent {
    val entry = item.entry
    val episode = entry.episode?.let { stringResource(R.string.content_season_episode, it.seasonNumber, it.episodeNumber) }
    val left = minutesLeft(entry.positionMs, entry.durationMs)?.let { timeLeftText(it) }
    val at = stringResource(R.string.library_watched_at, recordingWhen(entry.watchedAt))
    return title.copy(details = listOfNotNull(episode, left, at).map { it.westernDigits() }, rating = null, ageRating = null, genresIndex = null)
}

/** Whole minutes from [positionMs] to the end, or null when it was not started, is over or has no length. */
internal fun minutesLeft(positionMs: Long, durationMs: Long): Long? =
    if (positionMs <= 0 || positionMs >= durationMs) null else (durationMs - positionMs + 59_999L) / 60_000L

@Composable
private fun HistoryPanel(item: WatchedCard, onOpen: (TitleCard) -> Unit, onRemove: (HistoryEntry) -> Unit, onDismiss: () -> Unit) {
    val details = PanelAction("details", stringResource(R.string.details_more_details), OwnTVIcon.INFO) { onDismiss(); onOpen(item.card) }
    val remove = PanelAction("remove", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY) { onDismiss(); onRemove(item.entry) }
    MonoOptionsPanel(
        title = cardName(item.card),
        pages = PanelPages(listOfNotNull(details.takeUnless { item.entry.type == MediaType.LIVE }, remove)),
        onDismiss = onDismiss,
    )
}
