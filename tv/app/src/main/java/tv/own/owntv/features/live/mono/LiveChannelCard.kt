package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What every card needs. One for all of them and kept: a new one would redraw each card. */
@Stable
internal class LiveCardSlot(
    val focus: LiveCardsFocus,
    val programmes: State<Map<Long, XtEpgEntry>>,
    val favorites: State<Set<Long>>,
    /** The clock, minute by minute. */
    val now: State<Long>,
    val onPlay: (ChannelEntity) -> Unit,
    val onMenu: (ChannelEntity) -> Unit,
)

/** How far [programme] is at [nowMs], 0 to 1; null once it is over or without times. */
internal fun nowProgress(programme: XtEpgEntry, nowMs: Long): Float? =
    if (nowMs !in programme.startMs until programme.stopMs) null
    else (nowMs - programme.startMs).toFloat() / (programme.stopMs - programme.startMs)

/**
 * A channel: its logo, else its name as the picture; the name, the quality and the favourite mark; with a guide
 * what is on now. The card has the same size with and without a guide, so nothing moves when one arrives.
 */
@Composable
internal fun LiveChannelCard(slot: LiveCardSlot, channel: ChannelEntity, index: Int, width: Dp) {
    val names = LocalChannelNames.current
    val shown = remember(channel, names) { names.of(channel) }
    val programme by remember(slot, channel.id) { derivedStateOf { slot.programmes.value[channel.id] } }
    val favorite by remember(slot, channel.id) { derivedStateOf { channel.id in slot.favorites.value } }
    FocusableCard(
        onClick = { slot.onPlay(channel) },
        width = width,
        artworkHeight = CardSizes.channelHeight,
        onLongClick = { slot.onMenu(channel) },
        modifier = Modifier
            .focusRequester(slot.focus.requester(index))
            .onFocusChanged { if (it.isFocused) slot.focus.focused(index, channel) },
    ) { focused ->
        CardBody(shown.name, channel.displayLogoUrl, programme, slot.now, focused)
        CardMarks(shown.quality, favorite)
    }
}

@Composable
private fun CardBody(name: String, logo: String?, programme: XtEpgEntry?, now: State<Long>, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var logoFailed by remember(logo) { mutableStateOf(false) }
    val hasLogo = !logo.isNullOrBlank() && !logoFailed
    val progress = programme?.let { nowProgress(it, now.value) }
    Column(
        Modifier.fillMaxSize().padding(spacing.md),
        verticalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasLogo) {
            ChannelLogoTile(
                logoUrl = logo,
                // Gives way to the text when the user's font is large.
                modifier = Modifier.weight(1f, fill = false).width(CardSizes.channelLogoWidth).heightIn(max = CardSizes.channelLogoHeight)
                    .clip(MonoThemeTokens.shapes.medium),
                imageModifier = Modifier.fillMaxSize().padding(spacing.xs),
                fill = Color.Transparent,
                surface = colors.surface,
            ) { SideEffect { logoFailed = true } }
        }
        MonoText(
            text = name.westernDigits(),
            style = if (hasLogo) MonoThemeTokens.typography.cardTitle else MonoThemeTokens.typography.heading,
            color = colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        if (programme != null && progress != null) {
            MonoText(
                text = programme.title.westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            MonoProgressBar(progress, Modifier.fillMaxWidth())
        }
    }
}

/** The favourite mark and the quality, in the top corner at the end side. */
@Composable
private fun BoxScope.CardMarks(quality: String?, favorite: Boolean) {
    if (quality == null && !favorite) return
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.align(Alignment.TopEnd).padding(spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (favorite) OwnTVIcon(OwnTVIcon.FAVORITE, MonoThemeTokens.colors.accent, Modifier.size(14.dp), filled = true)
        if (quality != null) MonoTechBadge(quality)
    }
}

/** A card whose channel is not read yet: the same size, nothing in it moves later. */
@Composable
internal fun LiveCardSkeleton(width: Dp) {
    val colors = MonoThemeTokens.colors
    Box(
        Modifier.size(width, CardSizes.channelHeight).background(colors.surface, MonoThemeTokens.shapes.medium),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
            Box(Modifier.size(CardSizes.channelLogoWidth, CardSizes.channelLogoHeight).background(colors.surfaceVariant, MonoThemeTokens.shapes.small))
            Box(Modifier.width(width * 0.6f).padding(top = 2.dp).size(width * 0.6f, 12.dp).background(colors.surfaceVariant, MonoThemeTokens.shapes.small))
        }
    }
}
