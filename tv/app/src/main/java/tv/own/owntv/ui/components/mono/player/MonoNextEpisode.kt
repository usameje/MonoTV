package tv.own.owntv.ui.components.mono.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.components.EpisodeTitleLine
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val CARD_WIDTH = 480.dp
private val PICTURE_WIDTH = 160.dp
private val PICTURE_HEIGHT = 90.dp

/** What the next-episode card says: [heading] in bold, under it the [code] and the [title]; what is unknown is null. */
@Immutable
internal data class NextEpisodeContent(
    val heading: String?,
    val code: String?,
    val title: String?,
    /** Best first; the next one is tried when one does not load. */
    val pictures: List<String> = emptyList(),
)

/** The queue's next item as the card's content, with nothing said twice (see [ownEpisodeTitle]). */
internal fun nextEpisodeContent(next: MediaMeta?): NextEpisodeContent {
    val rawShow = next?.subtitle?.trim().orEmpty()
    val show = if (rawShow.isEmpty()) null else TitleNormalizer.cleanTitle(null, rawShow)
    val season = next?.seasonNumber
    val number = next?.episodeNumber
    val title = next?.title?.let { ownEpisodeTitle(it, listOfNotNull(rawShow, show), season, number) }
    return NextEpisodeContent(
        heading = show ?: title,
        code = if (season != null && number != null) formatSeasonEpisodeBadge(season, number) else null,
        title = title.takeIf { show != null },
        pictures = next?.pictureUrls.orEmpty(),
    )
}

/**
 * The episode's own part of the playlist's [raw] title: without the show's name and without the episode's code,
 * also when a tag stands before them ("EN - Lost - S01E03 - Tabula Rasa" → "Tabula Rasa"). Null when nothing
 * else is left.
 */
private fun ownEpisodeTitle(raw: String, shows: List<String>, season: Int?, number: Int?): String? {
    val code = if (season != null && number != null) {
        Regex("""\b(?:S0*$season\s*E0*$number|0*${season}x0*$number)\b""", RegexOption.IGNORE_CASE).find(raw)
    } else {
        null
    }
    val after = code?.let { cleaned(raw.substring(it.range.last + 1), shows) }
    if (after != null) return after
    val before = cleaned(if (code == null) raw else raw.substring(0, code.range.first), shows) ?: return null
    // Before a code usually stands the show's name, perhaps with a tag: not a title.
    val namesShow = shows.any { it.isNotEmpty() && (before.contains(it, ignoreCase = true) || it.contains(before, ignoreCase = true)) }
    return before.takeUnless { code != null && namesShow }
}

private fun cleaned(text: String, shows: List<String>): String? =
    shows.fold(text as String?) { left, show -> left?.let { EpisodeTitles.clean(it, show) } }?.trimEnd(' ', '-', '–', '—', ':', '|')?.ifBlank { null }

/**
 * The card at the end of an episode, as on Prime Video: over a soft dark gradient, in the bottom end corner, the
 * next episode's picture and names, then the button that plays it, counting down, and the one that stays. No
 * panel, no blur. [seconds] is read by the button alone, so the countdown redraws nothing else; null (auto-play
 * next is off) is no countdown: the button says "Next episode" and waits for a press.
 */
@Composable
internal fun MonoNextEpisodeCard(
    next: NextEpisodeContent,
    seconds: (() -> Int)?,
    playFocus: FocusRequester,
    onPlayNow: () -> Unit,
    onStay: () -> Unit,
    /** At the start of the end credits, staying means watching them: "Watch credits" instead of Cancel. */
    atCredits: Boolean,
    /** What the player keeps free below the card: the safe area, or its controls while they show. */
    bottom: Dp,
    modifier: Modifier = Modifier,
) = NextEpisodeCorner(bottom, modifier) {
    NextEpisodeInfo(next)
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        val main = Modifier.focusRequester(playFocus)
        if (seconds != null) CountingButton(seconds, onPlayNow, main) else NextButton(stringResource(R.string.content_action_next_episode), onPlayNow, main)
        PillButton(stringResource(if (atCredits) R.string.player_watch_credits else R.string.common_cancel), onStay, translucent = true)
    }
}

/** The 3-second notice at the end credits when they are skipped automatically: any key stays on them. */
@Composable
internal fun MonoNextEpisodeNotice(next: NextEpisodeContent, bottom: Dp, modifier: Modifier = Modifier) = NextEpisodeCorner(bottom, modifier) {
    val type = MonoThemeTokens.typography
    val colors = MonoThemeTokens.colors
    MonoText(stringResource(R.string.content_action_next_episode), style = type.label, color = colors.accent, maxLines = 1)
    NextEpisodeInfo(next)
    MonoText(stringResource(R.string.player_keep_credits), style = type.label, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
}

/** The bottom end corner over the video. Always the theme's dark palette: what lies behind is dark in every theme. */
@Composable
private fun NextEpisodeCorner(bottom: Dp, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    CompositionLocalProvider(LocalMonoColors provides MonoPalettes.dark(LocalMonoThemeId.current)) {
        val spacing = MonoThemeTokens.spacing
        val shade = MonoThemeTokens.colors.pictureShade
        val gradient = remember(shade) {
            Brush.verticalGradient(0f to shade.copy(alpha = 0f), 0.4f to shade.copy(alpha = 0.60f), 1f to shade.copy(alpha = 0.85f))
        }
        Box(
            modifier.fillMaxWidth().background(gradient)
                .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = 96.dp, bottom = bottom),
            contentAlignment = Alignment.BottomEnd,
        ) {
            Column(Modifier.width(CARD_WIDTH), verticalArrangement = Arrangement.spacedBy(spacing.lg), content = content)
        }
    }
}

@Composable
private fun NextEpisodeInfo(next: NextEpisodeContent) {
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val colors = MonoThemeTokens.colors
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        NextEpisodePicture(next.pictures)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
            next.heading?.let {
                MonoText(it, style = type.heading.copy(fontWeight = FontWeight.Bold), color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val line = next.title ?: next.code
            when {
                next.code != null && next.title != null -> EpisodeTitleLine(next.code, next.title, type.body, colors.onBackground)
                line != null -> MonoText(line, style = type.body, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** 16:9; a plain tile with an icon when no picture is known or none loads. */
@Composable
private fun NextEpisodePicture(pictures: List<String>) {
    val colors = MonoThemeTokens.colors
    var failed by remember(pictures) { mutableIntStateOf(0) }
    Box(
        Modifier.size(PICTURE_WIDTH, PICTURE_HEIGHT).clip(MonoThemeTokens.shapes.medium).background(colors.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        val picture = pictures.getOrNull(failed)
        if (picture != null) {
            AsyncImage(picture, contentDescription = null, contentScale = ContentScale.Crop, onError = { failed++ }, modifier = Modifier.fillMaxSize())
        } else {
            OwnTVIcon(OwnTVIcon.SERIES, colors.onSurfaceMuted, Modifier.size(28.dp))
        }
    }
}

/** Plays the next episode at once; its label counts down. The only reader of [seconds], once per whole second. */
@Composable
private fun CountingButton(seconds: () -> Int, onClick: () -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(seconds)
    val left by remember { derivedStateOf { latest() } }
    NextButton(stringResource(R.string.player_next_up_in, left).westernDigits(), onClick, modifier)
}

@Composable
private fun NextButton(text: String, onClick: () -> Unit, modifier: Modifier) {
    PillButton(
        text = text,
        onClick = onClick,
        modifier = modifier,
        primary = true,
        leadingIcon = { OwnTVIcon(OwnTVIcon.SKIP_NEXT, it, Modifier.size(18.dp), filled = true) },
    )
}
