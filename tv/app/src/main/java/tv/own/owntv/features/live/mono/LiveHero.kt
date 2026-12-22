package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The previewed channel over its picture: logo, name, quality, what is on now, else why there is no picture.
 * With no channel in the list it says the list's name ([emptyList]). It takes no focus. Each line keeps its room, so nothing moves whatever arrives.
 */
@Composable
internal fun LiveHero(
    hero: LiveHeroState,
    liveVm: LiveViewModel,
    now: State<Long>,
    offline: Boolean,
    emptyList: String?,
    /** Over the guide it tells of the programme focus is on, else of the one on now. */
    guide: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    // The channel of the list before is gone with the first frame of an empty one.
    val channel = hero.channel.takeIf { emptyList == null }
    val note = rememberPreviewNote(liveVm, channel, offline)
    Column(modifier) {
        Row(
            Modifier.heightIn(min = NAME_ROW),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (channel != null) HeroName(channel)
            if (emptyList != null) {
                MonoText(emptyList.westernDigits(), style = MonoThemeTokens.typography.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(spacing.sm))
        val formatTime = rememberSystemTimeFormatter()
        // The programme waits for its channel, so the two never belong to different rows.
        val lines = if (guide) hero.programme?.takeIf { it.channelId == channel?.id }?.let { linesOf(it, now.value, formatTime) }
        else rememberHeroProgramme(channel, liveVm)?.let { linesOf(it, now.value) }
        HeroNow(lines, note)
    }
}

private val NAME_ROW = 44.dp

@Composable
private fun HeroName(channel: ChannelEntity) {
    val names = LocalChannelNames.current
    val shown = remember(channel, names) { names.of(channel) }
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md), verticalAlignment = Alignment.CenterVertically) {
        if (!channel.displayLogoUrl.isNullOrBlank()) {
            ChannelLogoTile(
                logoUrl = channel.displayLogoUrl,
                modifier = Modifier.size(72.dp, NAME_ROW),
                fill = Color.Transparent,
                surface = MonoThemeTokens.colors.background,
            ) {}
        }
        MonoText(
            text = shown.name.westernDigits(),
            style = MonoThemeTokens.typography.title,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        shown.quality?.let { MonoTechBadge(it) }
    }
}

/** The programme on air: the provider's own answer for this channel when there is one, else the stored guide's. */
@Composable
private fun rememberHeroProgramme(channel: ChannelEntity?, liveVm: LiveViewModel): XtEpgEntry? {
    val asked by liveVm.zapGuide.collectAsStateWithLifecycle()
    val stored by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val shown by liveVm.previewChannel.collectAsStateWithLifecycle()
    if (channel == null) return null
    return asked?.now?.takeIf { shown?.id == channel.id } ?: stored[channel.id]
}

/** What the hero says under the name. [left] is given while it runs, and the bar goes with it. */
private class HeroLines(val title: String, val times: String?, val left: Long?, val progress: Float?, val about: String?)

/** The cards name what is on now. */
private fun linesOf(programme: XtEpgEntry, nowMs: Long): HeroLines? = nowProgress(programme, nowMs)?.let { progress ->
    val minutes = ((programme.stopMs - nowMs).coerceAtLeast(0L) + 59_999L) / 60_000L
    HeroLines(programme.title, times = null, minutes, progress, about = null)
}

/** The guide names the programme focus is on, whenever it runs. */
private fun linesOf(shown: HeroProgramme, nowMs: Long, formatTime: (Long) -> String): HeroLines = with(shown.programme) {
    val runs = nowMs in startMs until stopMs
    HeroLines(
        title, formatTimeRange(formatTime(startMs), formatTime(stopMs)),
        left = if (runs) programmeMinutesRemaining(stopMs, nowMs).toLong().takeIf { it > 0 } else null,
        progress = if (runs) (nowMs - startMs).toFloat() / (stopMs - startMs) else null,
        about = shown.about,
    )
}

/** One line of text, the bar, and one more line: why there is no picture, else what the programme is about. */
@Composable
private fun HeroNow(lines: HeroLines?, note: PreviewNote?) {
    val colors = MonoThemeTokens.colors
    val body = MonoThemeTokens.typography.body
    val line = with(LocalDensity.current) { body.lineHeight.toDp() }
    Column(verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = line),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // The title and the times are texts of their own: a title in another direction cannot reorder a time.
            if (lines != null) {
                MonoText(lines.title.westernDigits(), Modifier.weight(1f, fill = false), body, maxLines = 1, overflow = TextOverflow.Ellipsis)
                for (part in listOfNotNull(lines.times, lines.left?.let { timeLeftText(it) })) {
                    MonoText("·", style = body, color = colors.onSurfaceMuted)
                    MonoText(part.westernDigits(), style = body, color = colors.onSurfaceMuted, maxLines = 1)
                }
            }
        }
        Box(Modifier.height(4.dp)) { lines?.progress?.let { MonoProgressBar(it, Modifier.width(240.dp)) } }
        Row(
            Modifier.fillMaxWidth().heightIn(min = line).semantics { liveRegion = LiveRegionMode.Polite },
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val about = lines?.about
            if (about != null) {
                MonoText(about.westernDigits(), style = body, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else if (note != null) {
                OwnTVIcon(OwnTVIcon.INFO, colors.onSurfaceMuted, Modifier.size(15.dp))
                MonoText(stringResource(note.text), style = body, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
