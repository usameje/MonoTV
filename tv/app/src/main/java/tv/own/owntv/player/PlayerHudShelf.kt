package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal enum class HudShelf {
    NONE,
    VOD_EPISODES,
    LIVE_ON_NOW,
}

/** Lightweight VOD episode projection for the Prime-style bottom peek & expanded shelf. */
data class HudEpisodeItem(
    val id: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val artworkUrl: String?,
    val progressFraction: Float?,
    val playing: Boolean,
)

/** Lightweight Live TV channel projection for the Prime-style `On now` peek & expanded shelf. */
data class HudLiveChannelItem(
    val id: Long,
    val name: String,
    val logoUrl: String?,
    val programmeTitle: String?,
    val playing: Boolean,
)

private val CARD_WIDTH = 216.dp
private val CARD_HEIGHT = 122.dp
private val PEEK_VISIBLE_HEIGHT = 34.dp
private val CARD_GAP = 14.dp

/**
 * Quiet bottom-edge peek strip showing the section label (`Episodes` or `On now`) plus the top
 * ~28% of 16:9 cards peeking from the bottom edge of the screen. Pressing Down from the action
 * row hides the HUD and expands the full shelf.
 */
@Composable
internal fun HudBottomPeekStrip(
    isLive: Boolean,
    episodes: List<HudEpisodeItem>,
    liveChannels: List<HudLiveChannelItem>,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val hasItems = if (isLive) liveChannels.size > 1 else episodes.isNotEmpty()
    if (!hasItems) return

    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = spacing.tvSafeHorizontal),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            MonoText(
                text = stringResource(if (isLive) R.string.home_row_on_now else R.string.content_episodes),
                style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
                color = PlayerCinemaColors.InkSubtle,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
            OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, tint = PlayerCinemaColors.InkMuted, modifier = Modifier.size(16.dp))
        }
        Row(
            modifier = Modifier.fillMaxWidth().height(PEEK_VISIBLE_HEIGHT).clipToBounds(),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            if (isLive) {
                liveChannels.take(5).forEach { item ->
                    LiveChannelCardArt(item = item, focused = false, modifier = Modifier.size(CARD_WIDTH, CARD_HEIGHT))
                }
            } else {
                episodes.take(5).forEach { item ->
                    EpisodeCardArt(item = item, focused = false, modifier = Modifier.size(CARD_WIDTH, CARD_HEIGHT))
                }
            }
        }
    }
}

/**
 * Full expanded horizontal 16:9 shelf over a dark bottom gradient scrim.
 * Pressing Up or Back closes the shelf and returns cleanly to the main HUD.
 */
@Composable
internal fun HudExpandedShelfOverlay(
    shelf: HudShelf,
    episodes: List<HudEpisodeItem>,
    liveChannels: List<HudLiveChannelItem>,
    onPickEpisode: (Long) -> Unit,
    onPickChannel: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BackHandler { onClose() }
    val spacing = MonoThemeTokens.spacing
    val initialFocus = remember { FocusRequester() }
    val isLive = shelf == HudShelf.LIVE_ON_NOW
    val activeIdx = remember(shelf, episodes, liveChannels) {
        if (isLive) liveChannels.indexOfFirst { it.playing }.coerceAtLeast(0)
        else episodes.indexOfFirst { it.playing }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = activeIdx)

    LaunchedEffect(shelf) {
        repeat(6) {
            withFrameNanos { }
            if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(30)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BOTTOM_BAR_SCRIM)
            .padding(top = 48.dp, bottom = spacing.tvSafeVertical)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                    onClose()
                    true
                } else false
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        MonoText(
            text = stringResource(if (isLive) R.string.home_row_on_now else R.string.content_episodes),
            style = MonoThemeTokens.typography.title,
            color = PlayerCinemaColors.Ink,
            maxLines = 1,
            textDirection = TextDirection.Content,
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )
        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
        ) {
            if (isLive) {
                itemsIndexed(liveChannels, key = { _, ch -> ch.id }) { idx, ch ->
                    LiveChannelShelfCard(
                        item = ch,
                        onClick = { onPickChannel(ch.id); onClose() },
                        modifier = if (idx == activeIdx) Modifier.focusRequester(initialFocus) else Modifier,
                    )
                }
            } else {
                itemsIndexed(episodes, key = { _, ep -> ep.id }) { idx, ep ->
                    EpisodeShelfCard(
                        item = ep,
                        onClick = { onPickEpisode(ep.id); onClose() },
                        modifier = if (idx == activeIdx) Modifier.focusRequester(initialFocus) else Modifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun EpisodeShelfCard(
    item: HudEpisodeItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EpisodeCardArt(item = item, focused = focused, modifier = Modifier.size(CARD_WIDTH, CARD_HEIGHT))
        val epBadge = formatSeasonEpisodeBadge(item.seasonNumber, item.episodeNumber).westernDigits()
        MonoText(
            text = cleanHudTitle(item.title).ifBlank { epBadge },
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (focused) PlayerCinemaColors.Ink else PlayerCinemaColors.InkSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        MonoText(
            text = epBadge,
            style = MonoThemeTokens.typography.meta,
            color = PlayerCinemaColors.InkMuted,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

@Composable
private fun EpisodeCardArt(
    item: HudEpisodeItem,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = MonoThemeTokens.shapes.medium
    val borderColor = if (focused) PlayerCinemaColors.FocusFill else PlayerCinemaColors.PanelBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(PlayerCinemaColors.CardSurface)
            .border(if (focused) 2.5.dp else 1.dp, borderColor, shape),
    ) {
        if (!item.artworkUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.artworkUrl,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            OwnTVIcon(
                OwnTVIcon.VIDEO,
                tint = PlayerCinemaColors.InkMuted,
                modifier = Modifier.align(Alignment.Center).size(28.dp),
            )
        }
        if (item.playing) {
            ShelfTagPill(
                text = stringResource(R.string.player_now_playing_tag),
                showPlayIcon = true,
                modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
            )
        }
        item.progressFraction?.takeIf { it > 0.01f }?.let { frac ->
            MonoProgressBar(
                progress = frac,
                height = 3.dp,
                alwaysLtr = true,
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun LiveChannelShelfCard(
    item: HudLiveChannelItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val cleanChannel = cleanHudTitle(item.name)
    val headline = item.programmeTitle?.takeIf { it.isNotBlank() } ?: cleanChannel
    val subline = cleanChannel.takeIf { it != headline }

    Column(
        modifier = modifier
            .width(CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        LiveChannelCardArt(item = item, focused = focused, modifier = Modifier.size(CARD_WIDTH, CARD_HEIGHT))
        MonoText(
            text = headline,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (focused) PlayerCinemaColors.Ink else PlayerCinemaColors.InkSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (!subline.isNullOrBlank()) {
            MonoText(
                text = subline,
                style = MonoThemeTokens.typography.meta,
                color = PlayerCinemaColors.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}

@Composable
private fun LiveChannelCardArt(
    item: HudLiveChannelItem,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val shape = MonoThemeTokens.shapes.medium
    val borderColor = if (focused) PlayerCinemaColors.FocusFill else PlayerCinemaColors.PanelBorder
    Box(
        modifier = modifier
            .clip(shape)
            .background(PlayerCinemaColors.CardSurface)
            .border(if (focused) 2.5.dp else 1.dp, borderColor, shape),
    ) {
        HudChannelLogoTile(
            logoUrl = item.logoUrl,
            name = item.name,
            size = 54.dp,
            modifier = Modifier.align(Alignment.Center),
        )
        ShelfTagPill(
            text = stringResource(if (item.playing) R.string.player_now_playing_tag else R.string.home_row_on_now),
            showPlayIcon = item.playing,
            modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        )
    }
}

@Composable
private fun ShelfTagPill(
    text: String,
    showPlayIcon: Boolean,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(MonoThemeTokens.shapes.small)
            .background(PlayerCinemaColors.OnNowPillBg)
            .padding(horizontal = 8.dp, vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (showPlayIcon) {
            OwnTVIcon(OwnTVIcon.PLAY, tint = PlayerCinemaColors.OnNowPillInk, filled = true, modifier = Modifier.size(11.dp))
        }
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold),
            color = PlayerCinemaColors.OnNowPillInk,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}
