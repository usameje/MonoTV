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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.keepsToastBelow
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
                color = PlayerCinemaColors.BehindAmber,
                maxLines = 1,
            )
        }
        MonoText(
            text = timeText,
            style = MonoThemeTokens.typography.clock,
            color = PlayerCinemaColors.Ink.copy(alpha = 0.90f),
            maxLines = 1,
        )
    }
}

/**
 * Prime Video Cinema VOD top header: quiet top-start cleaned title + episode subtitle (if series)
 * + clean monochrome tech specs, and a quiet borderless top-end clock (Western digits).
 */
@Composable
internal fun PrimeVodTopHeader(
    meta: MediaMeta,
    specs: List<String>,
    watchingMs: Long?,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.player_metadata_separator)
    val overline = vodOverline(meta, sep)
    val rawTitle = if (meta.seasonNumber != null || meta.episodeNumber != null) {
        cleanEpisodeDisplayTitle(meta.title, meta.subtitle, meta.seasonNumber, meta.episodeNumber)
    } else {
        cleanHudTitle(meta.title)
    }
    val title = rawTitle.ifBlank {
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
                    color = PlayerCinemaColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (title.isNotBlank()) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.title,
                    color = PlayerCinemaColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (specs.isNotEmpty()) {
                MonoText(
                    text = specs.joinToString(sep).westernDigits(),
                    style = MonoThemeTokens.typography.meta,
                    color = PlayerCinemaColors.InkMuted,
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
 * Cinema Live TV top header: neutral channel logo tile + bold programme title + subtitle (if
 * distinct) + sleek inline pulsing red `LivePulseDot` + uppercase live label + LTR-isolated time
 * range, and a quiet borderless top-end clock.
 */
@Composable
internal fun PrimeLiveTopHeader(
    channelName: String,
    logoUrl: String?,
    epg: EpgNowNext?,
    timeshiftOffsetSec: Int?,
    watchingMs: Long?,
    matchLine: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val formatTime = rememberSystemTimeFormatter()
    val cleanChannel = cleanHudTitle(channelName)
    val nowProg = epg?.now
    val headline = nowProg?.title?.takeIf { it.isNotBlank() }?.let(::cleanEpgProgrammeTitle) ?: cleanChannel
    val subtitle = cleanChannel.takeIf { it.isNotBlank() && !it.equals(headline, ignoreCase = true) }
    val behind = timeshiftOffsetSec != null && timeshiftOffsetSec > 1
    val timeRange = nowProg?.let { formatTimeRange(formatTime(it.startMs), formatTime(it.stopMs)).westernDigits() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .keepsToastBelow()
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            HudChannelLogoTile(logoUrl = logoUrl, name = cleanChannel, size = 48.dp)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                MonoText(
                    text = headline,
                    style = MonoThemeTokens.typography.title,
                    color = PlayerCinemaColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
                if (!subtitle.isNullOrBlank()) {
                    MonoText(
                        text = subtitle,
                        style = MonoThemeTokens.typography.label,
                        color = PlayerCinemaColors.InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                    )
                }
                LiveOnNowMetaRow(behind = behind, timeshiftOffsetSec = timeshiftOffsetSec, timeRange = timeRange)
                matchLine?.invoke()
            }
        }
        Spacer(Modifier.width(spacing.lg))
        HudBorderlessClock(watchingMs = watchingMs)
    }
}

@Composable
private fun LiveOnNowMetaRow(
    behind: Boolean,
    timeshiftOffsetSec: Int?,
    timeRange: String?,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        if (behind && timeshiftOffsetSec != null) {
            MonoText(
                text = stringResource(R.string.player_live_offset, mmss(timeshiftOffsetSec)).westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = PlayerCinemaColors.BehindAmber,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        } else {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LivePulseDot(size = 11.dp)
                MonoText(
                    text = stringResource(R.string.home_row_on_now).uppercase(),
                    style = MonoThemeTokens.typography.meta.copy(
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.6.sp,
                    ),
                    color = PlayerCinemaColors.Ink,
                    maxLines = 1,
                )
            }
        }
        if (!timeRange.isNullOrBlank()) {
            MonoText(
                text = timeRange,
                style = MonoThemeTokens.typography.meta,
                color = PlayerCinemaColors.InkMuted,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
    }
}

/**
 * Quiet minimal top-start header shown ONLY while a player menu, bottom bar, side panel, or
 * bottom shelf is open (strict mutual exclusion: zero clock, zero timeline, zero icons).
 */
@Composable
internal fun MinimalQuietHeader(
    isLive: Boolean,
    meta: MediaMeta,
    channelName: String,
    logoUrl: String?,
    epg: EpgNowNext?,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.player_metadata_separator)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
    ) {
        if (isLive) {
            val cleanChannel = cleanHudTitle(channelName)
            val programme = epg?.now?.title?.takeIf { it.isNotBlank() }?.let(::cleanEpgProgrammeTitle) ?: cleanChannel
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                HudChannelLogoTile(logoUrl = logoUrl, name = cleanChannel, size = 32.dp)
                MonoText(
                    text = programme,
                    style = MonoThemeTokens.typography.title,
                    color = PlayerCinemaColors.Ink.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        } else {
            val title = if (meta.seasonNumber != null || meta.episodeNumber != null) {
                cleanEpisodeDisplayTitle(meta.title, meta.subtitle, meta.seasonNumber, meta.episodeNumber)
            } else {
                cleanHudTitle(meta.title)
            }
            val overline = vodOverline(meta, sep)
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (overline.isNotBlank()) {
                    MonoText(
                        text = overline,
                        style = MonoThemeTokens.typography.meta,
                        color = PlayerCinemaColors.InkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                    )
                }
                if (title.isNotBlank()) {
                    MonoText(
                        text = title,
                        style = MonoThemeTokens.typography.title,
                        color = PlayerCinemaColors.Ink.copy(alpha = 0.92f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                    )
                }
            }
        }
    }
}

/** Clean channel logo tile on a neutral dark surface (zero legacy teal plates). */
@Composable
internal fun HudChannelLogoTile(
    logoUrl: String?,
    name: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(MonoThemeTokens.shapes.small)
            .background(PlayerCinemaColors.SurfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        if (!logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize().padding(3.dp),
            )
        } else {
            val initials = (name?.trim()?.takeIf { it.isNotEmpty() } ?: "?").take(3).uppercase()
            MonoText(
                text = initials,
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold),
                color = PlayerCinemaColors.Ink,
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
