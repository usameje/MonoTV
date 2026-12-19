package tv.own.owntv.features.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.live.ProviderName
import tv.own.owntv.core.parser.EpgDetails
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.player.ExoPreviewSurface
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.MonoLiveBadge
import tv.own.owntv.ui.components.mono.MonoProgressBar
import tv.own.owntv.ui.components.mono.MonoTagChip
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelNumber
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.shownColor

private const val TABULAR = "tnum"

/** Live TV section header: title + category crumb + Western-digit channel count. */
@Composable
internal fun LiveHeader(category: String, count: Int?, showChevron: Boolean, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
        MonoText(
            text = stringResource(R.string.common_nav_live_tv),
            style = typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            if (showChevron) OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, colors.onSurfaceMuted, Modifier.size(16.dp))
            MonoText(
                text = category,
                style = typography.heading,
                color = colors.accent,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (count != null) {
                MonoText(
                    text = "· " + pluralStringResource(R.plurals.content_live_channel_count, count, count).westernDigits(),
                    style = typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/**
 * Mono channel row shared by Live TV and in-player channel overlays.
 * Enforces strict `focusFill`/`onFocus`/`onFocusMuted` contrast (>= 7:1) with fixed height and zero blur.
 */
@Composable
internal fun LiveStageRow(
    channel: ChannelEntity,
    name: ProviderName,
    now: XtEpgEntry?,
    nowTitle: String?,
    isFavorite: Boolean,
    showNumber: Boolean,
    mark: PlaylistMark?,
    onFocus: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    nowMs: Long = System.currentTimeMillis(),
    trailing: (@Composable (focused: Boolean) -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    val bg = if (focused) colors.focusFill else Color.Transparent

    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 58.dp)
            .background(bg, MonoThemeTokens.shapes.medium)
            .onFocusChanged { if (it.hasFocus) onFocus() }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showNumber) {
            MonoText(
                text = formatChannelNumber(channel.number),
                style = typography.meta.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR),
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Ltr,
                textAlign = TextAlign.End,
                modifier = Modifier.width(34.dp),
            )
        }
        LivePlate(channel.displayLogoUrl, 44.dp, 32.dp, radius = 6.dp, onFocusSurface = focused)
        LiveRowInfoColumn(name.name, now, nowTitle, nowMs, focused, fg, muted, Modifier.weight(1f))
        if (trailing != null) {
            trailing(focused)
        } else {
            LiveRowTrailingBadges(name.tags, channel.catchup, isFavorite, mark, focused, muted)
        }
    }
}

@Composable
private fun LiveRowInfoColumn(
    channelName: String,
    now: XtEpgEntry?,
    nowTitle: String?,
    nowMs: Long,
    focused: Boolean,
    fg: Color,
    muted: Color,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(modifier) {
        MonoText(
            text = channelName,
            style = typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        val title = now?.title ?: nowTitle
        if (!title.isNullOrBlank()) {
            val left = now?.let { timeLeftText(minutesLeft(it, nowMs)).westernDigits() }
            val line = if (left != null) "$title · $left" else title
            MonoText(
                text = line,
                style = typography.meta,
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
        if (now != null) {
            Spacer(Modifier.height(4.dp))
            MonoProgressBar(
                fraction = progressOf(now, nowMs),
                modifier = Modifier.width(180.dp),
                height = 3.dp,
                trackColor = if (focused) colors.onFocus.copy(alpha = 0.22f) else colors.onBackground.copy(alpha = 0.16f),
                fillColor = if (focused) colors.onFocus else colors.accent,
            )
        }
    }
}

@Composable
private fun LiveRowTrailingBadges(
    tags: List<String>,
    catchup: Boolean,
    isFavorite: Boolean,
    mark: PlaylistMark?,
    focused: Boolean,
    muted: Color,
) {
    val colors = MonoThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        tags.forEach { MonoTagChip(it, onFocusSurface = focused) }
        if (catchup) OwnTVIcon(OwnTVIcon.REWIND, muted, Modifier.size(16.dp))
        if (isFavorite) OwnTVIcon(OwnTVIcon.FAVORITE, if (focused) colors.onFocus else colors.accent, Modifier.size(16.dp), filled = true)
        mark?.let { m ->
            Box(Modifier.size(8.dp).background(if (focused) colors.onFocus else m.shownColor, CircleShape))
        }
    }
}

/** Channel logo plate using Mono theme surfaces (never `StageColors`). */
@Composable
internal fun LivePlate(
    logoUrl: String?,
    width: Dp,
    height: Dp,
    radius: Dp = 8.dp,
    onFocusSurface: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val fill = if (onFocusSurface) colors.onFocus.copy(alpha = 0.10f) else colors.surfaceVariant
    val surface = if (onFocusSurface) colors.focusFill else colors.surface
    val fallbackTint = if (onFocusSurface) colors.onFocusMuted else colors.onSurfaceMuted
    Box(Modifier.size(width, height).clip(RoundedCornerShape(radius))) {
        ChannelLogoTile(logoUrl = logoUrl, modifier = Modifier.fillMaxSize(), fill = fill, surface = surface) {
            OwnTVIcon(OwnTVIcon.LIVE_TV, tint = fallbackTint, modifier = Modifier.align(Alignment.Center).size(height * 0.55f))
        }
    }
}

internal fun minutesLeft(p: XtEpgEntry, nowMs: Long = System.currentTimeMillis()): Long =
    programmeMinutesRemaining(p.stopMs, nowMs)

internal fun progressOf(p: XtEpgEntry, nowMs: Long = System.currentTimeMillis()): Float =
    programmeProgress(p.startMs, p.stopMs, nowMs)

/** Wall clock ticking on each minute boundary so row progress and time left stay current. */
@Composable
internal fun rememberMinuteClock(): Long {
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - (System.currentTimeMillis() % 60_000))
            nowMs = System.currentTimeMillis()
        }
    }
    return nowMs
}

@Composable
private fun liveStageDetailsLine(now: XtEpgEntry, details: EpgDetails?): String {
    val formatTime = rememberSystemTimeFormatter()
    val length = details?.lengthMin?.let { stringResource(R.string.player_duration_minutes, it).westernDigits() }
    return (
        listOf(formatTimeRangeLtr(formatTime(now.startMs), formatTime(now.stopMs))) +
            details?.categoryList.orEmpty() +
            listOfNotNull(details?.year?.toString()?.westernDigits(), details?.rating, length)
        ).joinToString(" · ")
}

/** Right-hand Live TV preview pane: 16:9 live preview + now/next programme details. */
@Composable
internal fun LiveStagePane(
    channel: ChannelEntity?,
    channelName: String?,
    nowNext: EpgNowNext?,
    previewEngine: LivePreviewEngine,
    showVideo: Boolean,
    singleSessionBlocked: Boolean,
    showNumber: Boolean,
    modifier: Modifier = Modifier,
) {
    val previewState by previewEngine.state.collectAsStateWithLifecycle()
    val streamChips by previewEngine.streamChips.collectAsStateWithLifecycle()
    val playing = showVideo && previewState != LivePreviewEngine.State.ERROR && previewState != LivePreviewEngine.State.IDLE
    val loading = showVideo && previewState == LivePreviewEngine.State.LOADING
    val spacing = MonoThemeTokens.spacing
    Column(modifier) {
        LiveStageVideoBox(channel, channelName, previewEngine, playing, loading, streamChips, singleSessionBlocked, showNumber)
        LiveStageProgrammeInfo(nowNext, Modifier.fillMaxWidth().padding(top = spacing.lg))
    }
}

@Composable
private fun LiveStageVideoBox(
    channel: ChannelEntity?,
    channelName: String?,
    previewEngine: LivePreviewEngine,
    playing: Boolean,
    loading: Boolean,
    streamChips: List<String>,
    singleSessionBlocked: Boolean,
    showNumber: Boolean,
) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.card
    val spacing = MonoThemeTokens.spacing
    Box(
        Modifier
            .fillMaxWidth()
            .aspectRatio(16f / 9f)
            .clip(shape)
            .background(Color.Black)
            .border(1.dp, colors.popupBorder, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (channel != null) {
            ChannelLogoTile(logoUrl = channel.displayLogoUrl, modifier = Modifier.size(120.dp), fill = Color.Transparent, surface = Color.Black) {
                OwnTVIcon(OwnTVIcon.LIVE_TV, tint = colors.onSurfaceMuted, modifier = Modifier.size(36.dp))
            }
        }
        if (playing) ExoPreviewSurface(engine = previewEngine, modifier = Modifier.fillMaxSize())
        if (loading) OwnTVSpinner(sizeDp = 24)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.55f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.78f))))
        if (channel != null) {
            Box(Modifier.align(Alignment.TopStart).padding(spacing.md)) { MonoLiveBadge(stringResource(R.string.player_live)) }
            if (playing && streamChips.isNotEmpty()) {
                Row(Modifier.align(Alignment.TopEnd).padding(spacing.md), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
                    streamChips.filterNot { it.contains(':') || it.endsWith("Mbps") }.forEach { chip ->
                        Box(Modifier.background(Color.Black.copy(alpha = 0.65f), MonoThemeTokens.shapes.small).padding(horizontal = 6.dp, vertical = 2.dp)) {
                            MonoText(chip.westernDigits(), style = MonoThemeTokens.typography.meta, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
            Row(
                Modifier.align(Alignment.BottomStart).padding(spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LivePlate(channel.displayLogoUrl, 40.dp, 28.dp, radius = 6.dp)
                Column {
                    channel.number?.takeIf { showNumber }?.let {
                        MonoText(formatChannelNumber(it), style = MonoThemeTokens.typography.meta.copy(fontFeatureSettings = TABULAR), color = Color.White.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    MonoText(channelName.orEmpty(), style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
                }
            }
        }
        if (singleSessionBlocked && !playing) {
            Box(Modifier.align(Alignment.Center).background(Color.Black.copy(alpha = 0.75f), MonoThemeTokens.shapes.small).padding(horizontal = spacing.md, vertical = spacing.xs)) {
                MonoText(stringResource(R.string.content_preview_single_stream), style = MonoThemeTokens.typography.meta, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun LiveStageProgrammeInfo(nowNext: EpgNowNext?, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val now = nowNext?.now
    val clockMs = rememberMinuteClock()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        if (now != null) {
            MonoText(now.title, style = typography.title, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            MonoText(liveStageDetailsLine(now, nowNext.nowDetails), style = typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            Row(Modifier.padding(top = spacing.xs), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
                MonoProgressBar(progressOf(now, clockMs), Modifier.weight(1f), height = 4.dp)
                MonoText(timeLeftText(minutesLeft(now, clockMs)).westernDigits(), style = typography.meta.copy(fontFeatureSettings = TABULAR), color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            now.description?.takeIf { it.isNotBlank() }?.let {
                MonoText(it, style = typography.body, color = colors.onSurfaceMuted, maxLines = 3, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start, modifier = Modifier.padding(top = spacing.xs))
            }
        }
        val next = nowNext?.next
        val later = nowNext?.upcoming?.firstOrNull()
        if (next != null) {
            Column(Modifier.padding(top = spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
                LiveScheduleItem(next, accentTime = true)
                if (later != null) LiveScheduleItem(later, accentTime = false)
            }
        }
    }
}

@Composable
private fun LiveScheduleItem(p: XtEpgEntry, accentTime: Boolean) {
    val formatTime = rememberSystemTimeFormatter()
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        MonoText(
            text = formatTime(p.startMs).westernDigits(),
            style = typography.meta.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = TABULAR),
            color = if (accentTime) colors.accent else colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Ltr,
        )
        MonoText(
            text = p.title,
            style = typography.meta,
            color = if (accentTime) colors.onBackground else colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** Edge-only bring-into-view spec keeping one row of room ahead of D-pad movement. */
@OptIn(ExperimentalFoundationApi::class)
internal val edgeScrollSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float {
        val room = size.coerceAtMost((containerSize - size).coerceAtLeast(0f) / 2f)
        val lead = offset - room
        val trailing = offset + size + room - containerSize
        return when {
            lead >= 0f && trailing <= 0f -> 0f
            lead < 0f || size > containerSize -> lead
            else -> trailing
        }
    }
}
