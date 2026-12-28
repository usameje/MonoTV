package tv.own.owntv.ui.components.mono.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private val CARD_WIDTH = 480.dp
private val PICTURE_WIDTH = 176.dp
private val PICTURE_HEIGHT = 99.dp

/** What the next-episode card says: [heading] in bold, under it [code] and [title]; [seasonPremiere] on cross-season jumps. */
@Immutable
internal data class NextEpisodeContent(
    val heading: String?,
    val code: String?,
    val title: String?,
    /** Best first; the next one is tried when one does not load. */
    val pictures: List<String> = emptyList(),
    /** Non-null when the next episode starts a later season than the current episode. */
    val seasonPremiere: Int? = null,
)

/** The queue's next item as the card's content, with nothing said twice (see [ownEpisodeTitle]). */
internal fun nextEpisodeContent(next: MediaMeta?, currentSeason: Int? = null): NextEpisodeContent {
    val rawShow = next?.subtitle?.trim().orEmpty()
    val show = if (rawShow.isEmpty()) null else TitleNormalizer.cleanTitle(null, rawShow)
    val season = next?.seasonNumber
    val number = next?.episodeNumber
    val title = next?.title?.let { ownEpisodeTitle(it, listOfNotNull(rawShow, show), season, number) }
    val premiere = if (season != null && currentSeason != null && season > currentSeason) season else null
    return NextEpisodeContent(
        heading = show ?: title,
        code = if (season != null && number != null) formatSeasonEpisodeBadge(season, number) else null,
        title = title.takeIf { show != null },
        pictures = next?.pictureUrls.orEmpty(),
        seasonPremiere = premiere,
    )
}

private fun ownEpisodeTitle(raw: String, shows: List<String>, season: Int?, number: Int?): String? {
    val code = if (season != null && number != null) {
        Regex("""\b(?:S0*$season\s*E0*$number|0*${season}x0*$number)\b""", RegexOption.IGNORE_CASE).find(raw)
    } else {
        null
    }
    val after = code?.let { cleaned(raw.substring(it.range.last + 1), shows) }
    if (after != null) return after
    val before = cleaned(if (code == null) raw else raw.substring(0, code.range.first), shows) ?: return null
    val namesShow = shows.any { it.isNotEmpty() && (before.contains(it, ignoreCase = true) || it.contains(before, ignoreCase = true)) }
    return before.takeUnless { code != null && namesShow }
}

private fun cleaned(text: String, shows: List<String>): String? =
    shows.fold(text as String?) { left, show -> left?.let { EpisodeTitles.clean(it, show) } }?.trimEnd(' ', '-', '–', '—', ':', '|')?.ifBlank { null }

/**
 * Apple TV+ style corner Next Episode card (no outer box): 16:9 thumbnail + optional `SEASON N PREMIERE`
 * accent overline + bold episode title + quiet show/code line, above a primary `focusFill` countdown button
 * and a frameless `Watch Credits` action.
 */
@Composable
internal fun MonoNextEpisodeCard(
    next: NextEpisodeContent,
    countdown: NextCountdown?,
    playFocus: FocusRequester,
    onPlayNow: () -> Unit,
    onStay: () -> Unit,
    atCredits: Boolean,
    bottom: Dp,
    modifier: Modifier = Modifier,
) = NextEpisodeCorner(bottom, modifier) {
    NextEpisodeInfo(next)
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        val main = Modifier.focusRequester(playFocus)
        if (countdown != null) {
            CountingButton(countdown, onPlayNow, main)
        } else {
            NextActionButton(stringResource(R.string.content_action_next_episode), null, onPlayNow, main)
        }
        QuietStayButton(stringResource(if (atCredits) R.string.player_watch_credits else R.string.common_cancel), onStay)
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

@Composable
private fun NextEpisodeCorner(bottom: Dp, modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    val spacing = MonoThemeTokens.spacing
    val shade = MonoThemeTokens.colors.pictureShade
    val gradient = remember(shade) {
        Brush.verticalGradient(0f to shade.copy(alpha = 0f), 0.4f to shade.copy(alpha = 0.60f), 1f to shade.copy(alpha = 0.88f))
    }
    Box(
        modifier
            .fillMaxWidth()
            .background(gradient)
            .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = 96.dp, bottom = bottom),
        contentAlignment = Alignment.BottomEnd,
    ) {
        Column(Modifier.width(CARD_WIDTH), verticalArrangement = Arrangement.spacedBy(spacing.lg), content = content)
    }
}

@Composable
private fun NextEpisodeInfo(next: NextEpisodeContent) {
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val colors = MonoThemeTokens.colors
    val sep = stringResource(R.string.player_metadata_separator)
    val headline = next.title ?: next.heading
    val metaLine = buildList {
        if (next.title != null && !next.heading.isNullOrBlank()) add(next.heading)
        next.code?.let { add(it.westernDigits()) }
    }.joinToString(sep)

    Row(horizontalArrangement = Arrangement.spacedBy(spacing.lg), verticalAlignment = Alignment.CenterVertically) {
        NextEpisodePicture(next.pictures)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            next.seasonPremiere?.let { season ->
                MonoText(
                    text = stringResource(R.string.player_season_premiere, season).uppercase().westernDigits(),
                    style = type.meta.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp),
                    color = colors.accent,
                    maxLines = 1,
                )
            }
            headline?.let {
                MonoText(
                    text = it,
                    style = type.title,
                    color = VideoChrome.Ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (metaLine.isNotBlank()) {
                MonoText(
                    text = metaLine,
                    style = type.meta,
                    color = VideoChrome.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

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

@Composable
private fun CountingButton(countdown: NextCountdown, onClick: () -> Unit, modifier: Modifier) {
    val latest by rememberUpdatedState(countdown)
    val left by remember { derivedStateOf { ((latest.msLeft() + 999L) / 1000L).toInt().coerceIn(0, 30) } }
    val fill = rememberCountdownFill(countdown)
    NextActionButton(
        text = stringResource(R.string.player_next_episode_countdown, left).westernDigits(),
        progress = { fill.value },
        onClick = onClick,
        modifier = modifier,
        widestText = stringResource(R.string.player_next_episode_countdown, 30).westernDigits(),
    )
}

@Composable
private fun NextActionButton(
    text: String,
    progress: (() -> Float)?,
    onClick: () -> Unit,
    modifier: Modifier,
    widestText: String? = null,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val baseBg = if (focused) colors.focusFill else colors.buttonFill
    val ink = if (focused) colors.onFocus else VideoChrome.Ink
    val textStyle = MonoThemeTokens.typography.button.copy(fontWeight = FontWeight.SemiBold)
    Row(
        modifier = modifier
            .height(48.dp)
            .clip(shape)
            .background(baseBg)
            .drawBehind {
                if (progress != null && focused) {
                    drawRect(colors.onFocus.copy(alpha = 0.08f), size = Size(size.width * progress(), size.height))
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        OwnTVIcon(OwnTVIcon.PLAY, tint = ink, filled = true, modifier = Modifier.size(16.dp))
        Box(contentAlignment = Alignment.Center) {
            if (widestText != null) {
                MonoText(
                    text = widestText,
                    style = textStyle,
                    color = ink,
                    maxLines = 1,
                    modifier = Modifier.alpha(0f).clearAndSetSemantics {},
                )
            }
            MonoText(
                text = text,
                style = textStyle,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun QuietStayButton(text: String, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = if (focused) colors.onFocus else VideoChrome.Ink.copy(alpha = 0.85f)
    Box(
        modifier = Modifier
            .height(48.dp)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) colors.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.button.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = ink,
            maxLines = 1,
        )
    }
}
