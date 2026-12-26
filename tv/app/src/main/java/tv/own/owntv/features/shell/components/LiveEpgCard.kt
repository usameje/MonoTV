package tv.own.owntv.features.shell.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.player.LivePulseDot
import tv.own.owntv.player.PlayerHudAccents
import tv.own.owntv.player.PlayerHudTheme
import tv.own.owntv.player.cleanEpgProgrammeTitle
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Which pair of slots a [LiveEpgCard] describes: live on air, or replayed archive. */
enum class EpgCardVariant { LIVE, ARCHIVE }

/**
 * In-player Now / Next info strip styled in the active Mono theme ([PlayerHudTheme.palette]):
 * genuine translucent surface (`0.78f` + hairline border, zero blur), pulsing red [LivePulseDot],
 * clean programme titles, theme-colored progress bar, Western digits, and RTL-safe LTR time ranges.
 */
@Composable
fun LiveEpgCard(
    epg: EpgNowNext?,
    modifier: Modifier = Modifier,
    variant: EpgCardVariant = EpgCardVariant.LIVE,
    atMs: Long? = null,
) {
    if (epg == null || (epg.now == null && epg.next == null)) return
    val archive = variant == EpgCardVariant.ARCHIVE
    val palette = PlayerHudTheme.palette
    val formatTime = rememberSystemTimeFormatter()
    var wallNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); wallNow = System.currentTimeMillis() } }
    val nowMs = if (archive) (atMs ?: wallNow) else wallNow
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.small

    Row(
        modifier = if (!archive) {
            modifier
        } else {
            modifier
                .clip(shape)
                .background(palette.panelSurface)
                .border(1.dp, palette.panelBorder, shape)
                .padding(horizontal = spacing.md, vertical = spacing.xs)
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        epg.now?.let { entry ->
            LiveEpgNowSlot(
                entry = entry,
                nowMs = nowMs,
                archive = archive,
                formatTime = formatTime,
                modifier = Modifier.weight(1f, fill = false).widthIn(max = 300.dp),
            )
        }
        if (epg.now != null && epg.next != null) {
            Box(Modifier.height(34.dp).width(1.dp).background(palette.panelBorder))
        }
        epg.next?.let { entry ->
            LiveEpgNextSlot(
                entry = entry,
                formatTime = formatTime,
                modifier = Modifier.widthIn(min = 130.dp, max = 220.dp),
            )
        }
    }
}

@Composable
private fun LiveEpgNowSlot(
    entry: XtEpgEntry,
    nowMs: Long,
    archive: Boolean,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (archive) {
            SlotLabel(stringResource(R.string.content_archive_playing), PlayerHudAccents.BehindAmber)
        } else {
            LiveIndicatorLabel()
        }
        MonoText(
            text = cleanEpgProgrammeTitle(entry.title),
            style = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        MonoText(
            text = remainingTimeText(entry, nowMs, formatTime),
            style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
            color = palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Ltr,
            textAlign = TextAlign.Start,
        )
        entry.description?.takeIf { it.isNotBlank() }?.let { synopsis ->
            MonoText(
                text = synopsis,
                style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = palette.inkMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (entry.stopMs > entry.startMs) {
            Spacer(Modifier.height(4.dp))
            MonoProgressBar(
                progress = programmeProgress(entry.startMs, entry.stopMs, nowMs),
                modifier = Modifier.fillMaxWidth(),
                height = 3.dp,
                alwaysLtr = true,
            )
        }
    }
}

@Composable
private fun LiveEpgNextSlot(
    entry: XtEpgEntry,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        SlotLabel(stringResource(R.string.content_archive_then), palette.inkMuted)
        MonoText(
            text = cleanEpgProgrammeTitle(entry.title),
            style = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = palette.inkSubtle,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        MonoText(
            text = formatTimeRange(formatTime(entry.startMs), formatTime(entry.stopMs)).westernDigits(),
            style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
            color = palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Ltr,
            textAlign = TextAlign.Start,
        )
    }
}

/**
 * Compact Now / Next guide lines under the channel-change zap banner in [PlayerHudTheme.palette].
 * Renders the current programme with [LivePulseDot] and LTR time range on its own rows, and
 * separates `Next: <title>` onto its own spaced row so live and next labels never collide.
 */
@Composable
fun ZapGuideLines(epg: EpgNowNext?, modifier: Modifier = Modifier) {
    if (epg == null || (epg.now == null && epg.next == null)) return
    val palette = PlayerHudTheme.palette
    val formatTime = rememberSystemTimeFormatter()
    val nowMs = remember(epg) { System.currentTimeMillis() }
    val typography = MonoThemeTokens.typography
    Column(
        modifier = modifier.padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        epg.now?.let { entry ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LiveIndicatorLabel()
                MonoText(
                    text = remainingTimeText(entry, nowMs, formatTime),
                    style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
            MonoText(
                text = cleanEpgProgrammeTitle(entry.title),
                style = typography.label.copy(fontWeight = FontWeight.SemiBold),
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            if (entry.stopMs > entry.startMs) {
                Spacer(Modifier.height(2.dp))
                MonoProgressBar(
                    progress = programmeProgress(entry.startMs, entry.stopMs, nowMs),
                    modifier = Modifier.fillMaxWidth(),
                    height = 3.dp,
                    alwaysLtr = true,
                )
            }
        }
        epg.next?.let { entry ->
            if (epg.now != null) Spacer(Modifier.height(4.dp))
            MonoText(
                text = stringResource(R.string.player_next_up_inline, cleanEpgProgrammeTitle(entry.title)),
                style = typography.meta.copy(fontWeight = FontWeight.Medium),
                color = palette.inkSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            MonoText(
                text = formatTimeRange(formatTime(entry.startMs), formatTime(entry.stopMs)).westernDigits(),
                style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
                color = palette.inkMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Ltr,
                textAlign = TextAlign.Start,
            )
        }
    }
}

@Composable
private fun LiveIndicatorLabel() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        LivePulseDot(size = 9.dp)
        SlotLabel(stringResource(R.string.home_row_on_now), PlayerHudTheme.palette.ink)
    }
}

@Composable
private fun remainingTimeText(entry: XtEpgEntry, nowMs: Long, formatTime: (Long) -> String): String {
    val range = formatTimeRange(formatTime(entry.startMs), formatTime(entry.stopMs))
    val remaining = programmeMinutesRemaining(entry.stopMs, nowMs).toInt()
    return if (remaining in 1..600) {
        stringResource(R.string.content_live_time_remaining, range, remaining).westernDigits()
    } else {
        range.westernDigits()
    }
}

@Composable
private fun SlotLabel(text: String, color: Color) {
    MonoText(
        text = text.uppercase(Locale.current.platformLocale),
        style = MonoThemeTokens.typography.meta.copy(
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.5.sp,
        ),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
