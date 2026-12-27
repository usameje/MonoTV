package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.ChannelQualityRoom
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The recordings' and reminders' start times, by channel. */
internal data class TimetableMarks(val records: Map<Long, Set<Long>> = emptyMap(), val reminders: Map<Long, Set<Long>> = emptyMap())

/** What every row needs. One for all of them and kept: a new one would redraw each row. */
@Stable
internal class TimetableSlot(
    val focus: TimetableFocus,
    val time: TimetableTime,
    val loader: TimetableLoader,
    /** The clock, minute by minute. */
    val now: State<Long>,
    val marks: State<TimetableMarks>,
    val favorites: State<Set<Long>>,
    val archived: (ChannelEntity, EpgProgrammeEntity, Long) -> Boolean,
    val onPlay: (ChannelEntity) -> Unit,
    val onMenu: (ChannelEntity) -> Unit,
)

/** What OK does on [programme], by the rule of the timetable's own OK; null is a gap in the guide. */
internal fun guideHint(programme: EpgProgrammeEntity?, nowMs: Long, archived: Boolean): MonoHint = when (cellOk(programme, nowMs, archived)) {
    CellOk.PLAY -> MonoHint.WATCH
    CellOk.CATCH_UP -> MonoHint.CATCH_UP
    CellOk.ASK -> MonoHint.REMIND
}

/** A channel and its time, one target for focus. It has the same height with and without it. */
@Composable
internal fun TimetableRowView(slot: TimetableSlot, id: Long, index: Int, height: Dp, style: StripStyle) {
    val row = remember(slot, id) { slot.loader.row(id) }
    var focused by remember { mutableStateOf(false) }
    val favorite by remember(slot, id) { derivedStateOf { id in slot.favorites.value } }
    val marks by remember(slot, row) {
        derivedStateOf {
            val channel = row.channel
            CellMarks(slot.marks.value.records[id].orEmpty(), slot.marks.value.reminders[id].orEmpty()) { cell ->
                val programme = cell.programme
                channel != null && channel.catchup && programme != null && slot.archived(channel, programme, slot.now.value)
            }
        }
    }
    val hint by remember(slot, row) {
        derivedStateOf {
            val cell = if (focused) row.cells?.at(slot.time.cursorMs) else null
            guideHint(cell?.programme, slot.now.value, archived = cell != null && marks.archived(cell))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .height(height)
            .keyHint(hint)
            .focusRequester(slot.focus.requester(id))
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) slot.focus.focused(index, id)
            }
            .focusable(),
        horizontalArrangement = Arrangement.spacedBy(LiveGuideMetrics.CellGap),
    ) {
        ChannelCell(row.channel, focused, favorite)
        Box(Modifier.weight(1f).fillMaxHeight()) {
            TimetableStrip(row, slot.time, { slot.now.value }, marks, style)
            if (focused) TimetableOutline(row, slot.time, style)
        }
    }
}

/** Logo, name in up to two lines, and room for the measured quality. Only a little lighter while its row has focus. */
@Composable
internal fun ChannelCell(channel: ChannelEntity?, focused: Boolean, favorite: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val fill = if (focused) colors.surfaceVariant else colors.surface
    Row(
        Modifier.width(LiveGuideMetrics.ChannelWidth).fillMaxHeight().background(fill, MonoThemeTokens.shapes.small).padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (channel == null) return@Row
        val names = LocalChannelNames.current
        val shown = remember(channel, names) { names.of(channel) }
        ChannelLogoTile(
            channel.displayLogoUrl, Modifier.size(40.dp, 30.dp),
            fill = Color.Transparent, surface = fill, corner = LiveGuideMetrics.LogoCorner,
        ) {
            OwnTVIcon(OwnTVIcon.LIVE_TV, colors.onSurfaceMuted, Modifier.size(18.dp))
        }
        LiveChannelNameText(
            channel, shown.name,
            style = MonoThemeTokens.typography.cardTitle.copy(fontSize = 13.sp, lineHeight = STRIP_LINE, fontWeight = FontWeight.Medium),
            maxLines = 2,
            modifier = Modifier.weight(1f),
        )
        if (favorite) OwnTVIcon(OwnTVIcon.FAVORITE, colors.accent, Modifier.size(14.dp), filled = true)
        ChannelQualityRoom(shown.qualityKey, Alignment.CenterEnd)
    }
}
