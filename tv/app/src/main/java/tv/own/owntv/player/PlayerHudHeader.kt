package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.keepsToastBelow
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private val LIVE_DOT_RED = Color(0xFFEF4444)
private val BEHIND_AMBER = Color(0xFFE8A33D)

/** Borderless clock (Western digits) ticking every 10s. */
@Composable
internal fun HudBorderlessClock(watchingMs: Long? = null, modifier: Modifier = Modifier) {
    val formatTime = rememberSystemTimeFormatter()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000L); nowMs = System.currentTimeMillis() } }
    val timeText = formatTime(nowMs).westernDigits()
    val watchingText = watchingMs?.let { formatTime(it).westernDigits() }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (watchingText != null) {
            MonoText(
                text = watchingText,
                style = MonoThemeTokens.typography.clock,
                color = MonoThemeTokens.colors.accent,
                maxLines = 1,
            )
        }
        MonoText(
            text = timeText,
            style = MonoThemeTokens.typography.clock,
            color = VideoChrome.Ink.copy(alpha = 0.90f),
            maxLines = 1,
        )
    }
}

/** Quiet inline clock used in Direction B's bottom action bar. */
@Composable
internal fun HudInlineClock(modifier: Modifier = Modifier) {
    val formatTime = rememberSystemTimeFormatter()
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000L); nowMs = System.currentTimeMillis() } }
    MonoText(
        text = formatTime(nowMs).westernDigits(),
        style = MonoThemeTokens.typography.label,
        color = VideoChrome.InkMuted,
        maxLines = 1,
        modifier = modifier.padding(horizontal = 8.dp),
    )
}

/** Direction A VOD top band: quiet top-start title/metadata + borderless top-end clock. */
@Composable
internal fun DirectionAVodTopHeader(
    meta: MediaMeta,
    specs: List<String>,
    watchingMs: Long?,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.player_metadata_separator)
    val overline = vodOverline(meta, sep)
    val title = cleanHudTitle(meta.title).ifBlank {
        meta.episodeNumber?.let { stringResource(R.string.player_episode_number, it).westernDigits() }.orEmpty()
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .keepsToastBelow()
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (overline.isNotBlank()) {
                MonoText(
                    text = overline,
                    style = MonoThemeTokens.typography.label,
                    color = VideoChrome.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (title.isNotBlank()) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.title,
                    color = VideoChrome.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (specs.isNotEmpty()) {
                MonoText(
                    text = specs.joinToString(sep).westernDigits(),
                    style = MonoThemeTokens.typography.meta,
                    color = VideoChrome.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
        }
        Spacer(Modifier.width(spacing.lg))
        HudBorderlessClock(watchingMs = watchingMs)
    }
}

/**
 * Direction B VOD bottom metadata block (100% empty top frame):
 * Anchored above the start of the timeline; softly fades when the seek-preview thumb scrubs
 * over the first ~25% of the bar so the thumbnail never collides with the title.
 */
@Composable
internal fun DirectionBVodBottomHeader(
    meta: MediaMeta,
    specs: List<String>,
    fadeForScrub: Boolean,
    modifier: Modifier = Modifier,
) {
    val sep = stringResource(R.string.player_metadata_separator)
    val overlineParts = buildList {
        val show = cleanHudTitle(meta.subtitle)
        if (show.isNotBlank()) add(show)
        val s = meta.seasonNumber
        val e = meta.episodeNumber
        if (s != null && e != null) add(formatSeasonEpisodeBadge(s, e).westernDigits())
        else meta.year?.takeIf { it.isNotBlank() }?.let { add(it.westernDigits()) }
        addAll(specs)
    }
    val title = cleanHudTitle(meta.title).ifBlank {
        meta.episodeNumber?.let { stringResource(R.string.player_episode_number, it).westernDigits() }.orEmpty()
    }
    Column(
        modifier = modifier.graphicsLayer { alpha = if (fadeForScrub) 0.15f else 1f },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (overlineParts.isNotEmpty()) {
            MonoText(
                text = overlineParts.joinToString(sep).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = VideoChrome.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        if (title.isNotBlank()) {
            MonoText(
                text = title,
                style = MonoThemeTokens.typography.title,
                color = VideoChrome.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}

/**
 * Direction A Live TV bottom-left editorial stack (95% of top clear, only top-end clock):
 * Channel · ● LIVE · specs / Programme title / 21:00 – 22:50 · 42m left · Up Next · 22:50 — Next
 */
@Composable
internal fun DirectionALiveBottomHeader(
    channelName: String,
    logoUrl: String?,
    specs: List<String>,
    epg: EpgNowNext?,
    timeshiftOffsetSec: Int?,
    matchLine: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val formatTime = rememberSystemTimeFormatter()
    val sep = stringResource(R.string.player_metadata_separator)
    val nowMs = System.currentTimeMillis()
    val nowProg = epg?.now
    val nextProg = epg?.next
    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LiveIdentityRow(channelName, logoUrl, specs, timeshiftOffsetSec)
        val headline = nowProg?.title?.takeIf { it.isNotBlank() } ?: channelName
        MonoText(
            text = headline,
            style = MonoThemeTokens.typography.title,
            color = VideoChrome.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        val details = buildList {
            nowProg?.let { p ->
                add(formatTimeRange(formatTime(p.startMs), formatTime(p.stopMs)).westernDigits())
                val minsLeft = ((p.stopMs - nowMs) / 60_000L).coerceAtLeast(1L).toInt()
                add(stringResource(R.string.player_minutes_left, minsLeft).westernDigits())
            }
            nextProg?.let { n ->
                add(stringResource(R.string.player_up_next_label))
                add(stringResource(R.string.player_live_scrub_at, formatTime(n.startMs).westernDigits(), n.title))
            }
        }
        if (details.isNotEmpty()) {
            MonoText(
                text = details.joinToString(sep),
                style = MonoThemeTokens.typography.meta,
                color = VideoChrome.InkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        matchLine?.invoke()
    }
}

/**
 * Direction B Live TV balanced bottom left/right split (100% empty top frame):
 * Start: Channel · ● LIVE · specs + Programme title.
 * End: Up Next · 22:50 — Next + 42m remaining · 21:50 (clock).
 */
@Composable
internal fun DirectionBLiveBottomHeader(
    channelName: String,
    logoUrl: String?,
    specs: List<String>,
    epg: EpgNowNext?,
    timeshiftOffsetSec: Int?,
    matchLine: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val formatTime = rememberSystemTimeFormatter()
    val sep = stringResource(R.string.player_metadata_separator)
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(10_000L); nowMs = System.currentTimeMillis() } }
    val nowProg = epg?.now
    val nextProg = epg?.next

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LiveIdentityRow(channelName, logoUrl, specs, timeshiftOffsetSec)
            MonoText(
                text = nowProg?.title?.takeIf { it.isNotBlank() } ?: channelName,
                style = MonoThemeTokens.typography.title,
                color = VideoChrome.Ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
            matchLine?.invoke()
        }
        Spacer(Modifier.width(24.dp))
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (nextProg != null) {
                val upNext = listOf(
                    stringResource(R.string.player_up_next_label),
                    stringResource(R.string.player_live_scrub_at, formatTime(nextProg.startMs).westernDigits(), nextProg.title),
                ).joinToString(sep)
                MonoText(
                    text = upNext,
                    style = MonoThemeTokens.typography.label,
                    color = VideoChrome.Ink.copy(alpha = 0.88f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            val metaEnd = buildList {
                nowProg?.let { p ->
                    val minsLeft = ((p.stopMs - nowMs) / 60_000L).coerceAtLeast(1L).toInt()
                    add(stringResource(R.string.player_minutes_remaining, minsLeft).westernDigits())
                }
                add(formatTime(nowMs).westernDigits())
            }.joinToString(sep)
            MonoText(
                text = metaEnd,
                style = MonoThemeTokens.typography.meta,
                color = VideoChrome.InkMuted,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
        }
    }
}

@Composable
private fun LiveIdentityRow(
    channelName: String,
    logoUrl: String?,
    specs: List<String>,
    timeshiftOffsetSec: Int?,
) {
    val sep = stringResource(R.string.player_metadata_separator)
    val behind = timeshiftOffsetSec != null && timeshiftOffsetSec > 1
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!logoUrl.isNullOrBlank()) {
            HudChannelLogoTile(logoUrl = logoUrl, name = channelName, size = 24.dp)
        }
        MonoText(
            text = channelName,
            style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = VideoChrome.Ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        Box(
            Modifier
                .size(7.dp)
                .clip(CircleShape)
                .background(if (behind) BEHIND_AMBER else LIVE_DOT_RED),
        )
        MonoText(
            text = if (behind) {
                stringResource(R.string.player_live_offset, mmss(timeshiftOffsetSec)).westernDigits()
            } else {
                stringResource(R.string.player_live)
            },
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
            color = if (behind) BEHIND_AMBER else VideoChrome.Ink,
            maxLines = 1,
        )
        if (specs.isNotEmpty()) {
            MonoText(
                text = sep + specs.joinToString(sep).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = VideoChrome.InkMuted,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
    }
}

/** Clean channel logo tile on a neutral dark Mono surface (zero legacy `#004F46` teal plates). */
@Composable
internal fun HudChannelLogoTile(
    logoUrl: String?,
    name: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    Box(
        modifier = modifier
            .size(size)
            .clip(MonoThemeTokens.shapes.small)
            .background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(2.dp),
            )
        } else {
            val initials = (name?.trim()?.takeIf { it.isNotEmpty() } ?: "?").take(3).uppercase()
            MonoText(
                text = initials,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold),
                color = colors.onBackground,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun vodOverline(meta: MediaMeta, sep: String): String {
    val parts = buildList {
        val show = cleanHudTitle(meta.subtitle)
        if (show.isNotBlank()) add(show)
        val s = meta.seasonNumber
        val e = meta.episodeNumber
        if (s != null && e != null) {
            add(
                listOf(
                    stringResource(R.string.player_season_number, s),
                    stringResource(R.string.player_episode_number, e),
                ).joinToString(sep).westernDigits(),
            )
        } else if (s != null) {
            add(stringResource(R.string.player_season_number, s).westernDigits())
        } else {
            meta.year?.takeIf { it.isNotBlank() }?.let { add(it.westernDigits()) }
        }
    }
    return parts.joinToString(sep)
}
