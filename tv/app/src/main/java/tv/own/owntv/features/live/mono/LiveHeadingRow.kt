package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics

private val HEADING_HEIGHT = 30.dp

/** A playlist's divider as a section title across the list; a plain line when it has no text. */
@Composable
internal fun MonoLiveHeadingRow(title: String) {
    val colors = MonoThemeTokens.colors
    Row(
        Modifier.fillMaxWidth().height(HEADING_HEIGHT).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title.isNotEmpty()) {
            MonoText(
                text = title.westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Start,
                // A provider's text: it reads, and is cut, in its own direction.
                textDirection = TextDirection.Content,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
        }
        Box(Modifier.weight(1f).height(1.dp).background(colors.onBackground.copy(alpha = 0.18f)))
    }
}
