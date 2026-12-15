package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A live channel: its logo, its name, what is on now and how far along that is. */
@Composable
fun ChannelCard(
    name: String,
    logo: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    programme: String? = null,
    /** 0 to 1, or null when the programme's times are unknown. */
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    FocusableCard(
        onClick = onClick,
        width = CardSizes.channelWidth,
        artworkHeight = CardSizes.channelHeight,
        modifier = modifier,
        onLongClick = onLongClick,
    ) { focused ->
        Column(Modifier.fillMaxSize().padding(spacing.md)) {
            ChannelLogoTile(
                logoUrl = logo,
                modifier = Modifier.fillMaxWidth().weight(1f),
                fill = Color.Transparent,
                surface = colors.surface,
            ) {
                MonoText(name.take(1), style = typography.title, color = colors.onSurfaceMuted, maxLines = 1)
            }
            Spacer(Modifier.height(spacing.xs))
            MonoText(
                name,
                Modifier.fillMaxWidth(),
                style = typography.label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            MonoText(
                programme.orEmpty(),
                Modifier.fillMaxWidth(),
                style = typography.label,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(spacing.sm))
            ProgressBar(progress, colors.surfaceVariant, colors.accent)
        }
    }
}

/** Fills from the reading direction's start. Takes its place even with nothing to show. */
@Composable
private fun ProgressBar(progress: Float?, track: Color, fill: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(4.dp)
            .drawBehind {
                if (progress == null) return@drawBehind
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val done = size.width * progress.coerceIn(0f, 1f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f
                drawRoundRect(fill, Offset(left, 0f), Size(done, size.height), radius)
            },
    )
}
