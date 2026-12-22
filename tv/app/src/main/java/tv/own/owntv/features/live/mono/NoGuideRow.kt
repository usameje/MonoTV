package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.vod.mono.MonoVodToolbarPill
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.components.mono.softRowEdges
import tv.own.owntv.ui.shared.format.formatCount
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** "Without a guide (N)": the channels that have none, side by side as small cards. Only those on screen are read. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun NoGuideRow(slot: TimetableSlot, channels: List<Long>, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxWidth().height(LiveGuideMetrics.noGuideHeight())) {
        MonoText(
            text = stringResource(R.string.live_without_guide, formatCount(channels.size)).westernDigits(),
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = MonoThemeTokens.spacing.xs).semantics { heading() },
        )
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            LazyRow(
                state = slot.focus.cards,
                horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md),
                // Room for the focused card to grow, which the list would cut.
                contentPadding = PaddingValues(horizontal = LiveGuideMetrics.CardGrowth, vertical = LiveGuideMetrics.CardGrowth),
                modifier = Modifier.fillMaxWidth().softRowEdges(slot.focus.cards, MonoThemeTokens.colors.background, slot.focus::focusedCard),
            ) {
                itemsIndexed(channels, key = { _, id -> id }, contentType = { _, _ -> "no_guide_card" }) { index, id -> NoGuideCard(slot, id, index) }
            }
        }
    }
}

@Composable
private fun NoGuideCard(slot: TimetableSlot, id: Long, index: Int) {
    val row = remember(slot, id) { slot.loader.row(id) }
    FocusableCard(
        onClick = { row.channel?.let(slot.onPlay) },
        onLongClick = { row.channel?.let(slot.onMenu) },
        width = LiveGuideMetrics.CardWidth,
        artworkHeight = LiveGuideMetrics.CardHeight,
        modifier = Modifier
            .keyHint(MonoHint.WATCH)
            .focusRequester(slot.focus.requester(id))
            .onFocusChanged { if (it.isFocused) slot.focus.focused(TimetablePlace.Card(index), id) },
    ) {
        val channel = row.channel ?: return@FocusableCard
        val names = LocalChannelNames.current
        val name = remember(channel, names) { names.of(channel).name }
        var noLogo by remember(channel.displayLogoUrl) { mutableStateOf(channel.displayLogoUrl.isNullOrBlank()) }
        Column(
            Modifier.fillMaxSize().padding(horizontal = MonoThemeTokens.spacing.sm, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!noLogo) {
                ChannelLogoTile(
                    channel.displayLogoUrl,
                    // Gives way to the name when the user's font is large.
                    Modifier.weight(1f, fill = false).width(64.dp).heightIn(max = 28.dp),
                    fill = Color.Transparent, surface = MonoThemeTokens.colors.surface,
                ) { SideEffect { noLogo = true } }
            }
            MonoText(
                text = name.westernDigits(),
                style = MonoThemeTokens.typography.cardTitle.copy(fontSize = 12.sp, lineHeight = 16.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** No channel of the list has a guide: one line, what to do about it, and all of them in their row below. */
@Composable
internal fun NoGuideAtAll(slot: TimetableSlot, list: TimetableList, onAddGuide: () -> Unit, onMatchGuide: () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.lg)) {
        Row(
            Modifier.fillMaxWidth().padding(top = spacing.md, start = LiveGuideMetrics.CardGrowth),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoText(
                stringResource(R.string.live_no_guide_in_list), Modifier.weight(1f, fill = false), MonoThemeTokens.typography.body,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Box(Modifier.onFocusChanged { if (it.hasFocus) slot.focus.focused(TimetablePlace.Button, null) }) {
                MonoVodToolbarPill(
                    label = stringResource(if (list.anyGuide) R.string.live_match_guide else R.string.content_epg_add),
                    icon = OwnTVIcon.EPG,
                    onClick = if (list.anyGuide) onMatchGuide else onAddGuide,
                    modifier = Modifier.focusRequester(slot.focus.button),
                )
            }
        }
        NoGuideRow(slot, list.groups.withoutGuide.asList())
    }
}
