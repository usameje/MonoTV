package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A key's name is smaller than the word beside it: a label of the remote, not a button. */
private val CAP_TEXT = 11.sp
private val CAP_LINE = 14.sp
private val CAP_LEAST = 20.dp
private val CAP_TO_WORD = 6.dp

/**
 * What keys of the remote do: each of [keys] as a small quiet cap, then [label], all on one baseline and in the
 * reading direction: from the right in Arabic. It takes no focus.
 */
@Composable
fun MonoKeyHint(keys: List<String>, label: String, modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(CAP_TO_WORD)) {
        Row(Modifier.alignByBaseline(), horizontalArrangement = Arrangement.spacedBy(spacing.xs)) {
            keys.forEach { KeyCap(it, Modifier.alignByBaseline()) }
        }
        MonoText(
            label, Modifier.alignByBaseline(), MonoThemeTokens.typography.meta, MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1,
        )
    }
}

@Composable
private fun KeyCap(key: String, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    MonoText(
        text = inReadingDirection(key, LocalLayoutDirection.current == LayoutDirection.Rtl),
        style = MonoThemeTokens.typography.meta.copy(
            fontSize = CAP_TEXT, lineHeight = CAP_LINE, fontWeight = FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
            lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
        ),
        color = colors.onSurfaceMuted,
        maxLines = 1,
        textAlign = TextAlign.Center,
        modifier = modifier
            .background(colors.keyFill, MonoThemeTokens.shapes.small)
            .padding(horizontal = 5.dp, vertical = 2.dp)
            .widthIn(min = CAP_LEAST - 10.dp),
    )
}

/** A key's name with words of a right-to-left language reads that way, also when it begins with "OK"; "CH+" stays as it is. */
internal fun inReadingDirection(key: String, rtl: Boolean): String =
    if (rtl && key.any { Character.getDirectionality(it).let { d -> d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC } }) "\u200F$key"
    else key
