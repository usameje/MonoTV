package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.LastBaseline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.ChannelDisplayName
import tv.own.owntv.core.live.EqualName
import tv.own.owntv.core.live.EqualNames
import tv.own.owntv.core.live.LiveListAsk
import tv.own.owntv.core.live.rows
import tv.own.owntv.features.live.LocalMeasuredSizes
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The channels of the list on show that have another one's name, by id. A state, so only their cards are redrawn. */
internal val LocalEqualNames = staticCompositionLocalOf<State<Map<Long, EqualName>>> { mutableStateOf(emptyMap()) }

/** Looks up once per list which of its names are equal, away from the main thread and after the list itself is read. */
@Stable
internal class LiveEqualNames(private val dao: LiveRowDao) {
    private val found = mutableStateOf<Map<Long, EqualName>>(emptyMap())
    val names: State<Map<Long, EqualName>> get() = found

    suspend fun follow(asks: Flow<LiveListAsk?>) = asks.collectLatest { ask ->
        if (ask == null) { found.value = emptyMap(); return@collectLatest }
        delay(LIST_FIRST_MS)
        dao.rows(ask).conflate().collect { rows ->
            found.value = withContext(Dispatchers.Default) { EqualNames.of(ask, rows) }
            delay(REST_MS)
        }
    }

    private companion object {
        /** The cards are read and drawn first. */
        const val LIST_FIRST_MS = 300L

        /** A sync changes the list many times in a row. */
        const val REST_MS = 1_000L
    }
}

/** The word to say after the channel's name; null for nearly all of them. */
@Composable
private fun equalWord(channel: ChannelEntity): String? {
    val equal = LocalEqualNames.current
    val sizes = LocalMeasuredSizes.current
    val word by remember(equal, sizes, channel.id) { derivedStateOf { equal.value[channel.id]?.wordWith(sizes.value) } }
    return word
}

/**
 * A channel's name with the provider's label as a badge right after it. Where the list has an equal name, the provider's
 * quality word goes with it, small and muted: behind it after a dot, or with [wordBelow] on a line of its own under it,
 * so a long name keeps its middle.
 */
@Composable
internal fun LiveChannelNameText(
    channel: ChannelEntity, shown: ChannelDisplayName, style: TextStyle, maxLines: Int, modifier: Modifier = Modifier,
    textAlign: TextAlign = TextAlign.Unspecified, wordBelow: Boolean = false,
) {
    val word = equalWord(channel)
    val text = shown.name.westernDigits()
    val label = shown.label
    val color = MonoThemeTokens.colors.onBackground
    if (word == null && label == null) return MonoText(text, modifier, style, color, maxLines, overflow = TextOverflow.Ellipsis, textAlign = textAlign)
    val small = MonoThemeTokens.typography.meta.copy(fontSize = WORD_SIZE)
    val muted = MonoThemeTokens.colors.onSurfaceMuted
    val centred = textAlign == TextAlign.Center
    if (word != null && wordBelow) return Column(modifier) {
        NameAndLabel(text, label, style, color, maxLines, textAlign, Modifier.fillMaxWidth())
        MonoText(word, Modifier.fillMaxWidth(), small.copy(lineHeight = LIVE_WORD_LINE), muted, maxLines = 1, textAlign = textAlign)
    }
    if (word == null) return NameAndLabel(text, label, style, color, maxLines, textAlign, modifier)
    Row(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs, if (centred) Alignment.CenterHorizontally else Alignment.Start),
    ) {
        MonoText(
            text, Modifier.weight(1f, fill = false).alignBy { it[LastBaseline] }, style, color, maxLines,
            overflow = TextOverflow.Ellipsis, textAlign = textAlign,
        )
        // On a card its line is the lower one, so what stands under the pair is as high as without the word.
        val wordStyle = if (centred) small.copy(lineHeight = LIVE_WORD_LINE) else small
        MonoText("·", Modifier.alignBy { it[LastBaseline] }, wordStyle, muted, maxLines = 1)
        MonoText(word, Modifier.alignBy { it[LastBaseline] }, wordStyle, muted, maxLines = 1)
        label?.let { MonoLabelBadge(it, Modifier.align(Alignment.CenterVertically), compact = true) }
    }
}

/** Where room is short the name is cut, not the badge. */
@Composable
private fun NameAndLabel(text: String, label: String?, style: TextStyle, color: Color, maxLines: Int, textAlign: TextAlign, modifier: Modifier) = Row(
    modifier,
    horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs, if (textAlign == TextAlign.Center) Alignment.CenterHorizontally else Alignment.Start),
    verticalAlignment = Alignment.CenterVertically,
) {
    MonoText(text, Modifier.weight(1f, fill = false), style, color, maxLines, overflow = TextOverflow.Ellipsis, textAlign = textAlign)
    label?.let { MonoLabelBadge(it, compact = true) }
}

private val WORD_SIZE = 11.sp

/** The height of the word's own line under a name. */
internal val LIVE_WORD_LINE = 14.sp
