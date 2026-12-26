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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.keepsToastBelow
import tv.own.owntv.ui.format.rememberMinuteClock
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Subtle text shadow keeping header typography crisp over bright scenes with lighter HUD scrims. */
private val HudHeaderTextShadow = Shadow(
    color = Color.Black.copy(alpha = 0.48f),
    offset = Offset(0f, 1.5f),
    blurRadius = 4f,
)

/** Borderless clock (Western digits) ticking every 10s. */
@Composable
internal fun HudBorderlessClock(watchingMs: Long? = null, modifier: Modifier = Modifier) {
    val palette = PlayerHudTheme.palette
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
                style = MonoThemeTokens.typography.clock.copy(shadow = HudHeaderTextShadow),
                color = PlayerHudAccents.BehindAmber,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
        MonoText(
            text = timeText,
            style = MonoThemeTokens.typography.clock.copy(shadow = HudHeaderTextShadow),
            color = palette.ink.copy(alpha = 0.92f),
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

/**
 * VOD top header: quiet top-start cleaned title + episode overline + Design System [MonoTechBadge]
 * stream chips (resolution, FPS, HDR, audio), and a quiet borderless top-end clock (Western digits).
 */
@Composable
internal fun PrimeVodTopHeader(
    meta: MediaMeta,
    specs: List<String>,
    watchingMs: Long?,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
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
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            if (overline.isNotBlank()) {
                MonoText(
                    text = overline,
                    style = MonoThemeTokens.typography.label.copy(shadow = HudHeaderTextShadow),
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (title.isNotBlank()) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.title.copy(shadow = HudHeaderTextShadow),
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            StreamSpecBadgesRow(specs = specs)
        }
        Spacer(Modifier.width(spacing.lg))
        HudBorderlessClock(watchingMs = watchingMs)
    }
}

/**
 * Bottom-anchored Live TV metadata block positioned directly above the Live timeline (strict LTR):
 * - Physical Left: logo tile + cleaned channel name + red `LIVE` badge (or amber behind-live offset)
 *   + monochrome [MonoTechBadge] chips, with the current EPG programme title directly below.
 * - Physical Right (right-aligned, bottom-aligned): quiet `Up Next · <startTime> — <title>` above
 *   remaining minutes + `·` + current clock (or just the clock when EPG is absent).
 */
@Composable
internal fun LiveBottomMetadataBlock(
    channelName: String,
    logoUrl: String?,
    epg: EpgNowNext?,
    timeshiftOffsetSec: Int?,
    watchingMs: Long?,
    matchLine: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    specs: List<String> = emptyList(),
) {
    val cleanChannel = cleanLiveChannelTitle(channelName)
    val nowProg = epg?.now
    val nextProg = epg?.next
    val programmeTitle = nowProg?.title
        ?.takeIf { it.isNotBlank() }
        ?.let(::cleanEpgProgrammeTitle)
        ?.takeIf { !it.equals(cleanChannel, ignoreCase = true) }
    val behind = timeshiftOffsetSec != null && timeshiftOffsetSec > 1

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        LiveBottomLeadColumn(
            logoUrl = logoUrl,
            channelName = cleanChannel,
            programmeTitle = programmeTitle,
            behind = behind,
            timeshiftOffsetSec = timeshiftOffsetSec,
            specs = specs,
            matchLine = matchLine,
            modifier = Modifier.weight(1f),
        )
        LiveBottomMetaRightColumn(
            nowProg = nowProg,
            nextProg = nextProg,
            watchingMs = watchingMs,
            modifier = Modifier.widthIn(max = 380.dp),
        )
    }
}

@Composable
private fun LiveBottomLeadColumn(
    logoUrl: String?,
    channelName: String,
    programmeTitle: String?,
    behind: Boolean,
    timeshiftOffsetSec: Int?,
    specs: List<String>,
    matchLine: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val hasProgramme = !programmeTitle.isNullOrBlank()
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        LiveBottomChannelRow(
            logoUrl = logoUrl,
            channelName = channelName,
            hasProgramme = hasProgramme,
            behind = behind,
            timeshiftOffsetSec = timeshiftOffsetSec,
            specs = specs,
        )
        if (hasProgramme) {
            MonoText(
                text = programmeTitle,
                style = MonoThemeTokens.typography.title.copy(
                    fontWeight = FontWeight.Bold,
                    shadow = HudHeaderTextShadow,
                ),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        matchLine?.invoke()
    }
}

@Composable
private fun LiveBottomChannelRow(
    logoUrl: String?,
    channelName: String,
    hasProgramme: Boolean,
    behind: Boolean,
    timeshiftOffsetSec: Int?,
    specs: List<String>,
) {
    val palette = PlayerHudTheme.palette
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HudChannelLogoTile(
            logoUrl = logoUrl,
            name = channelName,
            size = if (hasProgramme) 34.dp else 40.dp,
        )
        if (channelName.isNotBlank()) {
            MonoText(
                text = channelName,
                style = (if (hasProgramme) MonoThemeTokens.typography.heading else MonoThemeTokens.typography.title).copy(
                    fontWeight = if (hasProgramme) FontWeight.SemiBold else FontWeight.Bold,
                    shadow = HudHeaderTextShadow,
                ),
                color = if (hasProgramme) palette.ink.copy(alpha = 0.94f) else palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (behind && timeshiftOffsetSec != null) {
            MonoText(
                text = stringResource(R.string.player_live_offset, mmss(timeshiftOffsetSec)).westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = HudHeaderTextShadow,
                ),
                color = PlayerHudAccents.BehindAmber,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        } else {
            LiveHeaderBadge()
        }
        StreamSpecBadgesRow(specs = specs)
    }
}

@Composable
private fun LiveBottomMetaRightColumn(
    nowProg: XtEpgEntry?,
    nextProg: XtEpgEntry?,
    watchingMs: Long?,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val formatTime = rememberSystemTimeFormatter()
    val nowMs = rememberMinuteClock()
    val sep = stringResource(R.string.player_metadata_separator)
    val nextTitle = nextProg?.title?.takeIf { it.isNotBlank() }?.let(::cleanEpgProgrammeTitle)
    val upNextLine = if (nextProg != null && !nextTitle.isNullOrBlank()) {
        val upNextLabel = stringResource(R.string.player_up_next_label)
        val startFormatted = formatTime(nextProg.startMs).westernDigits()
        buildString {
            append(upNextLabel)
            append(sep)
            append('\u2066')
            append(startFormatted)
            append('\u2069')
            append(' ')
            append('\u2014')
            append(' ')
            append(nextTitle)
        }
    } else null
    val remainingMin = nowProg?.let { programmeMinutesRemaining(it.stopMs, nowMs).toInt() }?.takeIf { it in 1..600 }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        if (!upNextLine.isNullOrBlank()) {
            MonoText(
                text = upNextLine,
                style = MonoThemeTokens.typography.meta.copy(shadow = HudHeaderTextShadow),
                color = palette.inkSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (remainingMin != null) {
                MonoText(
                    text = stringResource(R.string.player_minutes_remaining, remainingMin).westernDigits(),
                    style = MonoThemeTokens.typography.meta.copy(shadow = HudHeaderTextShadow),
                    color = palette.inkMuted,
                    maxLines = 1,
                    textDirection = TextDirection.Content,
                )
                MonoText(
                    text = sep.trim(),
                    style = MonoThemeTokens.typography.meta.copy(shadow = HudHeaderTextShadow),
                    color = palette.inkMuted,
                    maxLines = 1,
                )
            }
            HudBorderlessClock(watchingMs = watchingMs)
        }
    }
}

/** Solid red-fill localized `LIVE` badge with optical vertical centering for both Arabic and Latin. */
@Composable
internal fun LiveHeaderBadge(modifier: Modifier = Modifier) {
    val meta = MonoThemeTokens.typography.meta
    Box(
        modifier = modifier
            .clip(MonoThemeTokens.shapes.small)
            .background(PlayerHudAccents.LivePulseRed)
            .padding(horizontal = 9.dp, vertical = 3.5.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = stringResource(R.string.player_live).uppercase(Locale.current.platformLocale),
            style = meta.copy(
                lineHeight = meta.fontSize,
                fontWeight = FontWeight.Bold,
                letterSpacing = 0.5.sp,
                platformStyle = PlatformTextStyle(includeFontPadding = false),
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Center,
                    trim = LineHeightStyle.Trim.Both,
                ),
            ),
            color = Color.White,
            textAlign = TextAlign.Center,
            textDirection = TextDirection.Content,
            maxLines = 1,
        )
    }
}

/** Renders stream quality, frame-rate, and codec specs strictly with the Design System [MonoTechBadge]. */
@Composable
private fun StreamSpecBadgesRow(specs: List<String>, modifier: Modifier = Modifier) {
    if (specs.isEmpty()) return
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        specs.forEach { spec ->
            MonoTechBadge(text = spec, onPicture = true)
        }
    }
}

/**
 * Quiet minimal top-start header shown ONLY for VOD while a player menu, bottom bar, side panel,
 * or bottom shelf is open (Live TV keeps a 100% empty top frame).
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
    if (isLive) return
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.player_metadata_separator)
    val title = if (meta.seasonNumber != null || meta.episodeNumber != null) {
        cleanEpisodeDisplayTitle(meta.title, meta.subtitle, meta.seasonNumber, meta.episodeNumber)
    } else {
        cleanHudTitle(meta.title)
    }
    val overline = vodOverline(meta, sep)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (overline.isNotBlank()) {
                MonoText(
                    text = overline,
                    style = MonoThemeTokens.typography.meta,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (title.isNotBlank()) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.title,
                    color = palette.ink.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
    }
}

/** Clean channel logo tile on a translucent theme-tinted surface. */
@Composable
internal fun HudChannelLogoTile(
    logoUrl: String?,
    name: String?,
    size: Dp,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    Box(
        modifier = modifier
            .size(size)
            .clip(MonoThemeTokens.shapes.small)
            .background(palette.hudControlSurface),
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
                color = palette.ink,
                maxLines = 1,
                textDirection = TextDirection.Content,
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
