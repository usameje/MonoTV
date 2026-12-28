package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.ChannelNames
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.channelNamesInside
import tv.own.owntv.features.shell.host.PlayerListMove
import tv.own.owntv.features.shell.host.PlayerListPane
import tv.own.owntv.features.shell.host.builtInListTitles
import tv.own.owntv.player.cleanEpgProgrammeTitle
import tv.own.owntv.ui.components.mono.MonoSideList
import tv.own.owntv.ui.components.mono.SideListPaging
import tv.own.owntv.ui.components.mono.SideListRow
import tv.own.owntv.ui.format.rememberMinuteClock
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What the player's channel list shows: the [channels] of category [key], as they are looked through. */
internal data class PlayerListChannels(
    val key: LiveKey?,
    val title: CategoryLabel,
    val channels: List<ChannelEntity>,
    val playingId: Long?,
    val programmes: Map<Long, XtEpgEntry>,
    val favouriteIds: Set<Long>,
)

/** What its category list shows; [shown] is the category whose channels the other list holds. */
internal data class PlayerListCategories(
    val items: List<LiveRailItem>,
    val counts: Map<LiveKey, Int>,
    val shown: LiveKey?,
)

/**
 * The live player's list, one [pane] at a time at the start edge: the channels, or the categories in their place.
 * The video darkens gradually from that edge. The arrow toward the edge, the opposite one and Back are [onMove].
 * [onRestOnChannel] gets the channel the focus has stayed on.
 */
@Composable
internal fun PlayerListOverlay(
    pane: PlayerListPane,
    channels: PlayerListChannels,
    categories: PlayerListCategories,
    entryChannelId: () -> Long?,
    paging: SideListPaging,
    onMove: (PlayerListMove) -> Unit,
    onPickCategory: (LiveKey) -> Unit,
    onFocusChannel: (ChannelEntity) -> Unit,
    onRestOnChannel: (ChannelEntity) -> Unit,
    onWatch: (ChannelEntity) -> Unit,
    onMinute: (List<ChannelEntity>) -> Unit,
) {
    val direction = LocalLayoutDirection.current
    val colors = MonoThemeTokens.colors
    BackHandler { onMove(PlayerListMove.BACK) }
    Box(
        Modifier
            .fillMaxSize()
            .background(playerListVeil(colors, direction == LayoutDirection.Rtl))
            .onPreviewKeyEvent { e ->
                val side = e.key.horizontalDirection(direction) ?: return@onPreviewKeyEvent false
                // A held arrow opens one list, never two.
                if (e.type == KeyEventType.KeyDown && e.nativeKeyEvent.repeatCount == 0) {
                    onMove(if (side == HorizontalDirection.START) PlayerListMove.TOWARD else PlayerListMove.AWAY)
                }
                true
            },
    ) {
        val place = Modifier.align(Alignment.CenterStart).padding(start = 24.dp, top = 28.dp).width(400.dp).fillMaxHeight()
        if (pane == PlayerListPane.CATEGORIES) {
            CategoryPane(categories, paging, onPickCategory, place)
        } else {
            key(channels.key, channels.channels) {
                ChannelPane(channels, entryChannelId, paging, onFocusChannel, onRestOnChannel, onWatch, onMinute, place)
            }
        }
    }
}

@Composable
private fun ChannelPane(
    list: PlayerListChannels,
    entryChannelId: () -> Long?,
    paging: SideListPaging,
    onFocusChannel: (ChannelEntity) -> Unit,
    onRestOnChannel: (ChannelEntity) -> Unit,
    onWatch: (ChannelEntity) -> Unit,
    onMinute: (List<ChannelEntity>) -> Unit,
    modifier: Modifier,
) {
    val channels = list.channels
    val nowMs = rememberMinuteClock()
    val entry = remember {
        val id = entryChannelId()
        channels.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }
    var focused by remember { mutableStateOf(channels.getOrNull(entry)) }
    // Again on each minute, for the programme that follows; never for a row only passed on the way.
    LaunchedEffect(focused?.id, nowMs) {
        delay(REST_MS)
        focused?.let(onRestOnChannel)
    }
    val names = channelNamesInside(list.title)
    MonoSideList(
        title = list.title,
        subtitle = channelCount(channels.size),
        keys = remember { channels.map { it.id } },
        entryIndex = entry,
        row = { index -> channelRow(channels[index], names, list, nowMs) },
        onClick = { onWatch(channels[it]) },
        modifier = modifier,
        paging = paging,
        tick = nowMs,
        onFocusRow = {
            focused = channels[it]
            onFocusChannel(channels[it])
        },
        onVisible = { shown -> onMinute(shown.mapNotNull(channels::getOrNull)) },
    )
}

@Composable
private fun channelRow(channel: ChannelEntity, names: ChannelNames, list: PlayerListChannels, nowMs: Long): SideListRow {
    val programme = list.programmes[channel.id]
    val airing = programme?.takeIf { it.stopMs > it.startMs && nowMs in it.startMs until it.stopMs }
    val left = airing?.let { programmeMinutesRemaining(it.stopMs, nowMs).toInt() }?.takeIf { it in 1..600 }
    return SideListRow(
        name = names.of(channel).let { CategoryLabel(it.name, it.label) },
        channel = true,
        logoUrl = channel.displayLogoUrl,
        line = programme?.title?.let(::cleanEpgProgrammeTitle),
        progress = airing?.let { programmeProgress(it.startMs, it.stopMs, nowMs) },
        timeLeft = left?.let { stringResource(R.string.player_minutes_left, it).westernDigits() },
        playing = channel.id == list.playingId,
        favourite = channel.id in list.favouriteIds,
    )
}

@Composable
private fun CategoryPane(list: PlayerListCategories, paging: SideListPaging, onPick: (LiveKey) -> Unit, modifier: Modifier) {
    val builtInName = builtInListTitles()
    val items = list.items
    key(items.map { it.key }) {
        MonoSideList(
            title = CategoryLabel(stringResource(R.string.content_category_browser_title)),
            subtitle = null,
            keys = items.map { it.key.toString() },
            entryIndex = remember { items.indexOfFirst { it.key == list.shown }.coerceAtLeast(0) },
            row = { index ->
                val item = items[index]
                SideListRow(
                    name = item.label ?: CategoryLabel(builtInName(item.key)),
                    icon = item.icon,
                    line = if (item.locked) null else list.counts[item.key]?.let { channelCount(it) },
                    favourite = item.favourite,
                    locked = item.locked,
                )
            },
            onClick = { onPick(items[it].key) },
            modifier = modifier,
            paging = paging,
        )
    }
}

@Composable
private fun channelCount(count: Int): String =
    pluralStringResource(R.plurals.content_live_channel_count, count, count).westernDigits()

/** The palette's dark colour over the video: nearly solid under the list, so it reads on a white picture, and clear at the far side. */
internal fun playerListVeil(colors: MonoColors, rtl: Boolean): Brush {
    val dark = colors.background
    val stops = listOf(0f to dark.copy(alpha = 0.96f), 0.45f to dark.copy(alpha = 0.88f), 1f to dark.copy(alpha = 0f))
    return Brush.horizontalGradient(*(if (rtl) stops.reversed().map { (at, color) -> 1f - at to color } else stops).toTypedArray())
}

/** How long the focus stays on a channel before its programme is asked for, as on the Live page. */
private const val REST_MS = 350L
