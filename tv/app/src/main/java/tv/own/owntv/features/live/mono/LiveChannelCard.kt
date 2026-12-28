package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ChannelDisplayName
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.ChannelQualityBadge
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.mono.MonoFavouriteMark
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.components.compactBadgeHeight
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

/** The card of a channel on the Live page, with its place in the page's focus: see [LiveChannelTile]. */
@Composable
internal fun LiveChannelCard(slot: LiveCardSlot, channel: ChannelEntity, index: Int, width: Dp, place: CardPlace = slot.focus) {
    val programme by remember(slot, channel.id) { derivedStateOf { slot.programmes.value[channel.id] } }
    val favorite by remember(slot, channel.id) { derivedStateOf { channel.id in slot.favorites.value } }
    LiveChannelTile(
        channel, programme, slot.now, favorite, width,
        onClick = { slot.onPlay(channel) },
        onLongClick = { slot.onMenu(channel) },
        modifier = Modifier
            .keyHint(MonoHint.WATCH)
            .focusRequester(place.requester(index))
            .onFocusChanged { if (it.isFocused) place.focused(index, channel) },
    )
}

/**
 * A channel: its logo, else its name as the picture; the name, the measured quality and the favourite mark; with a
 * guide what is on now, and the name in one line. Every card has the same size, and logo and name stand at the same
 * height on all of them ([CardPlaces]), so nothing moves when a guide or a quality arrives.
 */
@Composable
internal fun LiveChannelTile(
    channel: ChannelEntity,
    programme: XtEpgEntry?,
    now: State<Long>,
    favorite: Boolean,
    width: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
) {
    val names = LocalChannelNames.current
    val shown = remember(channel, names) { names.of(channel) }
    FocusableCard(
        onClick = onClick,
        width = width,
        artworkHeight = CardSizes.liveChannelHeight,
        onLongClick = onLongClick,
        modifier = modifier,
    ) { focused ->
        CardBody(channel, shown, programme, now, focused, logoWidth(width))
        CardMarks(shown.qualityKey, favorite)
    }
}

@Composable
private fun CardBody(
    channel: ChannelEntity,
    shown: ChannelDisplayName,
    programme: XtEpgEntry?,
    now: State<Long>,
    focused: Boolean,
    logoWidth: Dp,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val logo = channel.displayLogoUrl
    var logoFailed by remember(logo) { mutableStateOf(false) }
    val hasLogo = !logo.isNullOrBlank() && !logoFailed
    val progress = programme?.let { nowProgress(it, now.value) }
    val places = rememberCardPlaces()
    // From the top and not in the middle: the first line of the name stays where it is, whatever comes under it.
    Column(
        Modifier.fillMaxSize().padding(horizontal = CardSizes.liveCardSidePadding).padding(top = if (hasLogo) places.logoTop else places.nameTop),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (hasLogo) {
            ChannelLogoTile(
                logoUrl = logo,
                modifier = Modifier.size(logoWidth, places.logo),
                fill = Color.Transparent,
                surface = colors.surface,
            ) { SideEffect { logoFailed = true } }
            Spacer(Modifier.height(LOGO_GAP))
        }
        LiveChannelNameText(
            channel, shown,
            style = if (hasLogo) typography.cardTitle.copy(fontSize = CARD_NAME, lineHeight = CARD_LINE) else typography.heading,
            maxLines = if (progress == null) 2 else 1,
            textAlign = TextAlign.Center,
            wordBelow = progress == null,
            modifier = Modifier.fillMaxWidth(),
        )
        if (programme != null && progress != null) {
            MonoText(
                text = programme.title.westernDigits(),
                style = typography.meta.copy(lineHeight = CARD_LINE),
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(3.dp))
            MonoProgressBar(progress, Modifier.fillMaxWidth(), height = 3.dp)
        }
    }
}

/** One step under the design's smallest text, only here: channel names are long and the card is small. */
private val CARD_NAME = 12.sp
private val CARD_LINE = 17.sp
private val LOGO_GAP = 9.dp

/** The logo of a [card] this wide: narrower on a narrow card, so that the widest quality badge stays clear of it. */
internal fun logoWidth(card: Dp): Dp =
    (card - (CardSizes.liveMarkEdge + CardSizes.liveWidestBadge + 4.dp) * 2).coerceIn(0.dp, CardSizes.liveLogoWidth)

/** Where things stand on every card, whatever it has to say. [nameTop] is for a name in the logo's place. */
internal class CardPlaces(val logoTop: Dp, val logo: Dp, val nameTop: Dp)

/**
 * A card has room for its tallest text, which is [text] under a logo and [nameText] without one; the logo gives way
 * to it when the user's font is large, on every card alike. A name without a logo begins under the marks, [marks] tall.
 */
internal fun cardPlaces(text: Dp, nameText: Dp, marks: Dp): CardPlaces {
    val edge = CardSizes.liveMarkEdge
    val room = CardSizes.liveChannelHeight - edge * 2
    val logo = (room - LOGO_GAP - text).coerceIn(0.dp, CardSizes.liveLogoHeight)
    val spare = (room - LOGO_GAP - text - logo).coerceAtLeast(0.dp)
    return CardPlaces(edge + minOf(spare, LOGO_LOWER), logo, maxOf(edge + marks + 4.dp, edge + room - nameText))
}

/** The most a logo stands under the marks' upper edge: a card with a programme is then full to the same distance at both ends. */
private val LOGO_LOWER = 6.dp

@Composable
internal fun rememberCardPlaces(): CardPlaces {
    val density = LocalDensity.current
    val heading = MonoThemeTokens.typography.heading.lineHeight
    val marks = compactBadgeHeight()
    return remember(density, heading, marks) {
        with(density) {
            val word = LIVE_WORD_LINE.toDp()
            // Two lines of the name and the quality word, or one line, the programme and its bar.
            cardPlaces(maxOf(CARD_LINE.toDp() * 2 + word, CARD_LINE.toDp() * 2 + 6.dp), heading.toDp() * 2 + word, marks)
        }
    }
}

/** The favourite mark and the quality, in the two top corners beside the logo. */
@Composable
private fun BoxScope.CardMarks(qualityKey: String?, favorite: Boolean) {
    val edge = CardSizes.liveMarkEdge
    if (favorite) {
        // As tall as the badge, so the two stand on one line.
        Box(Modifier.align(Alignment.TopStart).padding(edge).height(compactBadgeHeight()), contentAlignment = Alignment.Center) {
            MonoFavouriteMark()
        }
    }
    ChannelQualityBadge(qualityKey, Modifier.align(Alignment.TopEnd).padding(edge), compact = true)
}

/** A card whose channel is not read yet: the same size, nothing in it moves later. */
@Composable
internal fun LiveCardSkeleton(width: Dp) {
    val colors = MonoThemeTokens.colors
    val places = rememberCardPlaces()
    Column(
        Modifier.size(width, CardSizes.liveChannelHeight).background(colors.surface, MonoThemeTokens.shapes.medium).padding(top = places.logoTop),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(logoWidth(width), places.logo).background(colors.surfaceVariant, MonoThemeTokens.shapes.small))
        Spacer(Modifier.height(LOGO_GAP + 2.dp))
        Box(Modifier.size(width * 0.6f, 12.dp).background(colors.surfaceVariant, MonoThemeTokens.shapes.small))
    }
}
