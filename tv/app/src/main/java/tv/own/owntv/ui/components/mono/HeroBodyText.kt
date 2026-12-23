package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A hero's running text, the hub hero's overview as every hero shows it (hub, grid, Details, its collapsed
 * header and More): the full width, lined up with the app language's start edge (right in Arabic, left
 * otherwise) and read in the text's own direction ([MonoText]'s isolate), so an English overview in the
 * Arabic app sits on the right and still reads left to right. Runs of whitespace are folded first, because
 * a line break would end the isolate.
 */
@Composable
internal fun HeroBodyText(
    text: String?,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    minLines: Int = 1,
    style: TextStyle = MonoThemeTokens.typography.body,
    color: Color = MonoThemeTokens.colors.onSurfaceMuted,
    onTextLayout: ((TextLayoutResult) -> Unit)? = null,
) {
    val folded = remember(text) { collapseWhitespace(text) }
    MonoText(
        folded,
        modifier = modifier.fillMaxWidth(),
        style = style,
        color = color,
        maxLines = maxLines,
        minLines = minLines,
        overflow = if (maxLines == Int.MAX_VALUE) TextOverflow.Visible else TextOverflow.Ellipsis,
        onTextLayout = onTextLayout,
    )
}
