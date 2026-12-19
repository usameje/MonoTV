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
import tv.own.owntv.ui.components.mono.MonoProgressBar
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Which pair of slots a [LiveEpgCard] describes: live on air, or replayed archive. */
enum class EpgCardVariant { LIVE, ARCHIVE }

private val HudInk = Color.White

/**
 * In-player Now / Next info strip in Mono design (zero blur, dark-scrim-safe high-contrast white ink,
 * Readex Pro via `MonoText`, Western digits, RTL-safe LTR time ranges).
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
    val formatTime = rememberSystemTimeFormatter()
    var wallNow by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(20_000); wallNow = System.currentTimeMillis() } }
    val nowMs = if (archive) (atMs ?: wallNow) else wallNow
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.small

    Row(
        modifier = if (!archive) {
            modifier
        } else {
            modifier
                .clip(shape)
                .background(colors.accent.copy(alpha = 0.14f))
                .border(1.dp, colors.accent.copy(alpha = 0.55f), shape)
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
            Box(Modifier.height(34.dp).width(1.dp).background(HudInk.copy(alpha = 0.22f)))
        }
        epg.next?.let { entry ->
            LiveEpgNextSlot(
                entry = entry,
                archive = archive,
                formatTime = formatTime,
                modifier = Modifier.widthIn(min = 130.dp, max = 210.dp),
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
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(modifier) {
        SlotLabel(stringResource(if (archive) R.string.content_archive_playing else R.string.content_live_now), colors.accent)
        MonoText(
            text = entry.title,
            style = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = HudInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        MonoText(
            text = remainingTimeText(entry, nowMs, formatTime),
            style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
            color = HudInk.copy(alpha = 0.70f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        entry.description?.takeIf { it.isNotBlank() }?.let { synopsis ->
            MonoText(
                text = synopsis,
                style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp),
                color = HudInk.copy(alpha = 0.72f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        if (entry.stopMs > entry.startMs) {
            Spacer(Modifier.height(5.dp))
            MonoProgressBar(
                fraction = programmeProgress(entry.startMs, entry.stopMs, nowMs),
                modifier = Modifier.fillMaxWidth(),
                height = 3.dp,
                trackColor = HudInk.copy(alpha = 0.22f),
                fillColor = colors.accent,
            )
        }
    }
}

@Composable
private fun LiveEpgNextSlot(
    entry: XtEpgEntry,
    archive: Boolean,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val typography = MonoThemeTokens.typography
    Column(modifier) {
        SlotLabel(stringResource(if (archive) R.string.content_archive_then else R.string.content_live_next), HudInk.copy(alpha = 0.62f))
        MonoText(
            text = entry.title,
            style = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = 18.sp),
            color = HudInk.copy(alpha = 0.85f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
        MonoText(
            text = formatTimeRangeLtr(formatTime(entry.startMs), formatTime(entry.stopMs)),
            style = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, fontFeatureSettings = "tnum"),
            color = HudInk.copy(alpha = 0.60f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Ltr,
        )
    }
}

/** Compact Now / Next guide lines under the channel-change zap banner. */
@Composable
fun ZapGuideLines(epg: EpgNowNext?, modifier: Modifier = Modifier) {
    if (epg == null || (epg.now == null && epg.next == null)) return
    val formatTime = rememberSystemTimeFormatter()
    val nowMs = remember(epg) { System.currentTimeMillis() }
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(modifier.padding(top = 8.dp)) {
        epg.now?.let { entry ->
            SlotLabel(stringResource(R.string.content_live_now), colors.accent)
            MonoText(entry.title, style = typography.label.copy(fontWeight = FontWeight.SemiBold), color = HudInk, maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            MonoText(remainingTimeText(entry, nowMs, formatTime), style = typography.meta.copy(fontFeatureSettings = "tnum"), color = HudInk.copy(alpha = 0.70f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            if (entry.stopMs > entry.startMs) {
                Spacer(Modifier.height(5.dp))
                MonoProgressBar(
                    fraction = programmeProgress(entry.startMs, entry.stopMs, nowMs),
                    modifier = Modifier.fillMaxWidth(),
                    height = 3.dp,
                    trackColor = HudInk.copy(alpha = 0.22f),
                    fillColor = colors.accent,
                )
            }
        }
        epg.next?.let { entry ->
            Spacer(Modifier.height(8.dp))
            SlotLabel(stringResource(R.string.content_live_next), HudInk.copy(alpha = 0.62f))
            MonoText(entry.title, style = typography.meta.copy(fontWeight = FontWeight.SemiBold), color = HudInk.copy(alpha = 0.85f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content, textAlign = TextAlign.Start)
            MonoText(formatTimeRangeLtr(formatTime(entry.startMs), formatTime(entry.stopMs)), style = typography.meta.copy(fontFeatureSettings = "tnum"), color = HudInk.copy(alpha = 0.60f), maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Ltr)
        }
    }
}

@Composable
private fun remainingTimeText(entry: XtEpgEntry, nowMs: Long, formatTime: (Long) -> String): String {
    val range = formatTimeRangeLtr(formatTime(entry.startMs), formatTime(entry.stopMs))
    val remaining = ((entry.stopMs - nowMs) / 60_000L).toInt()
    return if (remaining in 1..600) {
        stringResource(R.string.content_live_time_remaining, range, remaining).westernDigits()
    } else {
        range
    }
}

@Composable
private fun SlotLabel(text: String, color: Color) {
    MonoText(
        text = text.uppercase(Locale.current.platformLocale),
        style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(bottom = 1.dp),
    )
}
