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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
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

/** Lightweight VOD episode projection for the expanded `Episodes` shelf. */
data class HudEpisodeItem(
    val id: Long,
    val seasonNumber: Int,
    val episodeNumber: Int,
    val title: String,
    val artworkUrl: String?,
    val progressFraction: Float?,
    val playing: Boolean,
)

/** Lightweight Live TV channel projection for the expanded `On now` shelf. */
data class HudLiveChannelItem(
    val id: Long,
    val name: String,
    val logoUrl: String?,
    val programmeTitle: String?,
    val progressFraction: Float? = null,
    val playing: Boolean,
)

private val EPISODE_CARD_WIDTH = 216.dp
private val EPISODE_CARD_HEIGHT = 122.dp
private val EPISODE_PLAY_BADGE_SIZE = 32.dp
private val LIVE_CARD_WIDTH = 188.dp
private val LIVE_CARD_HEIGHT = 104.dp
private val CARD_GAP = 14.dp

/**
 * Sleek, low-profile bottom affordance cue (`⌄ Episodes` on series / `⌄ On now` on Live TV)
 * replacing the tall sliced-card peek strip so the video frame stays calm and unobstructed.
 * Pressing Down from the action row (or clicking the cue) hides the HUD and opens the shelf.
 */
@Composable
internal fun HudShelfAffordanceCue(
    isLive: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Box(
            modifier = modifier.fillMaxWidth(),
            contentAlignment = Alignment.CenterStart,
        ) {
            Row(
                modifier = Modifier
                    .focusProperties { canFocus = false }
                    .clickable(onClick = onClick)
                    .padding(top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                OwnTVIcon(
                    OwnTVIcon.CHEVRON_DOWN,
                    tint = PlayerCinemaColors.InkMuted,
                    modifier = Modifier.size(15.dp),
                )
                MonoText(
                    text = stringResource(if (isLive) R.string.home_row_on_now else R.string.content_episodes),
                    style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Medium),
                    color = PlayerCinemaColors.InkMuted,
                    maxLines = 1,
                    textDirection = TextDirection.Content,
                )
            }
        }
    }
}

/**
 * Full expanded horizontal shelf over a dark bottom gradient scrim.
 * - VOD `Episodes`: defaults to ONLY the currently playing season, focused on the playing episode,
 *   with a compact neutral-charcoal Season switcher pill + popover when `seasons.size > 1`.
 * - Live TV `On now`: compact dark-charcoal broadcast channel tiles with well-padded logos, thin
 *   white EPG progress bars, and `LivePulseDot` exclusively beside the currently playing channel.
 * - `Back` closes the season popover first (if open), then closes the shelf cleanly back to the HUD.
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
    val isLive = shelf == HudShelf.LIVE_ON_NOW
    val seasons = remember(episodes) {
        episodes.map { it.seasonNumber }.distinct().sortedBy { if (it == 0) Int.MAX_VALUE else it }
    }
    val playingSeason = remember(episodes, seasons) {
        episodes.firstOrNull { it.playing }?.seasonNumber ?: seasons.firstOrNull() ?: 1
    }
    var selectedSeason by remember(shelf, playingSeason) { mutableIntStateOf(playingSeason) }
    var seasonPopoverOpen by remember(shelf) { mutableStateOf(false) }
    var returnFocusToPill by remember(shelf) { mutableStateOf(false) }

    val visibleEpisodes = remember(episodes, selectedSeason) {
        episodes.filter { it.seasonNumber == selectedSeason }
    }
    val hasSeasonSwitcher = !isLive && seasons.size > 1
    val activeIdx = remember(shelf, isLive, visibleEpisodes, liveChannels) {
        if (isLive) liveChannels.indexOfFirst { it.playing }.coerceAtLeast(0)
        else visibleEpisodes.indexOfFirst { it.playing }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = activeIdx)
    val initialFocus = remember { FocusRequester() }
    val seasonPillFocus = remember { FocusRequester() }
    val seasonOptionFocus = remember { FocusRequester() }

    BackHandler {
        if (seasonPopoverOpen) {
            returnFocusToPill = true
            seasonPopoverOpen = false
        } else {
            onClose()
        }
    }

    LaunchedEffect(shelf, selectedSeason, seasonPopoverOpen) {
        if (seasonPopoverOpen) return@LaunchedEffect
        if (returnFocusToPill) {
            returnFocusToPill = false
            repeat(6) {
                withFrameNanos { }
                if (runCatching { seasonPillFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                delay(25)
            }
            return@LaunchedEffect
        }
        val count = if (isLive) liveChannels.size else visibleEpisodes.size
        if (count > 0) {
            listState.scrollToItem(activeIdx.coerceIn(0, count - 1))
        }
        repeat(6) {
            withFrameNanos { }
            if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            delay(30)
        }
    }

    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BOTTOM_BAR_SCRIM)
            .padding(top = 44.dp, bottom = spacing.tvSafeVertical)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (seasonPopoverOpen && hasSeasonSwitcher) {
            SeasonSwitcherPopover(
                seasons = seasons,
                activeSeason = selectedSeason,
                initialFocus = seasonOptionFocus,
                onPick = { picked ->
                    selectedSeason = picked
                    returnFocusToPill = false
                    seasonPopoverOpen = false
                },
                onDismiss = {
                    returnFocusToPill = true
                    seasonPopoverOpen = false
                },
                modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
            )
        }

        Row(
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            MonoText(
                text = stringResource(if (isLive) R.string.home_row_on_now else R.string.content_episodes),
                style = MonoThemeTokens.typography.title,
                color = PlayerCinemaColors.Ink,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
            if (hasSeasonSwitcher) {
                SeasonSwitcherPill(
                    season = selectedSeason,
                    expanded = seasonPopoverOpen,
                    onClick = { seasonPopoverOpen = !seasonPopoverOpen },
                    onUpClose = onClose,
                    onDownToRow = { runCatching { initialFocus.requestFocus() } },
                    modifier = Modifier.focusRequester(seasonPillFocus),
                )
            }
        }

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
            horizontalArrangement = Arrangement.spacedBy(CARD_GAP),
            verticalAlignment = Alignment.Top,
            modifier = Modifier.onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp && !seasonPopoverOpen) {
                    if (hasSeasonSwitcher) {
                        runCatching { seasonPillFocus.requestFocus() }
                    } else {
                        onClose()
                    }
                    true
                } else false
            },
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
                itemsIndexed(visibleEpisodes, key = { _, ep -> ep.id }) { idx, ep ->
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
private fun SeasonSwitcherPill(
    season: Int,
    expanded: Boolean,
    onClick: () -> Unit,
    onUpClose: () -> Unit,
    onDownToRow: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val bg = when {
        focused -> colors.focusFill
        expanded -> PlayerCinemaColors.ButtonFillExpanded
        else -> colors.buttonFill
    }
    val ink = if (focused) colors.onFocus else PlayerCinemaColors.Ink

    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(bg)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || expanded) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpClose(); true }
                    Key.DirectionDown -> { onDownToRow(); true }
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        MonoText(
            text = seasonDisplayLabel(season),
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = ink,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
        OwnTVIcon(
            if (expanded) OwnTVIcon.CHEVRON_UP else OwnTVIcon.CHEVRON_DOWN,
            tint = ink,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun SeasonSwitcherPopover(
    seasons: List<Int>,
    activeSeason: Int,
    initialFocus: FocusRequester,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    UpwardTrackPopover(
        title = stringResource(R.string.content_seasons),
        initialFocus = initialFocus,
        onDismiss = onDismiss,
        modifier = modifier,
    ) {
        seasons.forEach { season ->
            val checked = season == activeSeason
            PopoverOptionRow(
                text = seasonDisplayLabel(season),
                checked = checked,
                onClick = { onPick(season) },
                modifier = if (checked) Modifier.focusRequester(initialFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun seasonDisplayLabel(season: Int): String =
    if (season == 0) stringResource(R.string.content_season_specials)
    else stringResource(R.string.content_season, season).westernDigits()

@Composable
private fun EpisodeShelfCard(
    item: HudEpisodeItem,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val epBadge = formatSeasonEpisodeBadge(item.seasonNumber, item.episodeNumber).westernDigits()
    val displayTitle = item.title.ifBlank { epBadge }

    Column(
        modifier = modifier
            .width(EPISODE_CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EpisodeCardArt(
            item = item,
            focused = focused,
            modifier = Modifier.size(EPISODE_CARD_WIDTH, EPISODE_CARD_HEIGHT),
        )
        MonoText(
            text = displayTitle,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused || item.playing) FontWeight.Bold else FontWeight.Medium,
            ),
            color = if (focused || item.playing) PlayerCinemaColors.Ink else PlayerCinemaColors.InkSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        MonoText(
            text = epBadge,
            style = MonoThemeTokens.typography.meta.copy(
                fontWeight = if (item.playing) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (item.playing) PlayerCinemaColors.Ink else PlayerCinemaColors.InkMuted,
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
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 10.dp, bottom = 10.dp)
                    .size(EPISODE_PLAY_BADGE_SIZE)
                    .clip(CircleShape)
                    .background(PlayerCinemaColors.ThumbnailPlayBadgeFill),
                contentAlignment = Alignment.Center,
            ) {
                OwnTVIcon(
                    OwnTVIcon.PLAY,
                    tint = PlayerCinemaColors.Ink,
                    filled = true,
                    modifier = Modifier.size(16.dp),
                )
            }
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
    val channelName = cleanHudTitle(item.name)
    val programme = item.programmeTitle?.takeIf { it.isNotBlank() && !it.equals(channelName, ignoreCase = true) }
    val typography = MonoThemeTokens.typography
    val metaHeight = with(LocalDensity.current) {
        typography.label.lineHeight.toDp() + typography.meta.lineHeight.toDp() + 4.dp
    }

    Column(
        modifier = modifier
            .width(LIVE_CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LiveChannelCardArt(
            item = item,
            focused = focused,
            modifier = Modifier.size(LIVE_CARD_WIDTH, LIVE_CARD_HEIGHT),
        )
        Column(
            modifier = Modifier.fillMaxWidth().height(metaHeight),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.playing) {
                    LivePulseDot(size = 10.dp)
                }
                MonoText(
                    text = channelName,
                    style = typography.label.copy(
                        fontWeight = if (focused || item.playing) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (focused || item.playing) PlayerCinemaColors.Ink else PlayerCinemaColors.InkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (!programme.isNullOrBlank()) {
                MonoText(
                    text = programme,
                    style = typography.meta,
                    color = PlayerCinemaColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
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
    Box(
        modifier = modifier
            .clip(shape)
            .background(PlayerCinemaColors.CardSurface)
            .then(if (focused) Modifier.border(2.5.dp, PlayerCinemaColors.FocusFill, shape) else Modifier),
    ) {
        if (!item.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 18.dp),
            )
        } else {
            val initials = cleanHudTitle(item.name).take(4).uppercase()
            MonoText(
                text = initials,
                style = MonoThemeTokens.typography.title.copy(fontWeight = FontWeight.Bold),
                color = PlayerCinemaColors.InkSubtle,
                maxLines = 1,
                modifier = Modifier.align(Alignment.Center),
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
