package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
        Column(Modifier.fillMaxSize().padding(spacing.md), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                ChannelLogoTile(
                    logoUrl = logo,
                    // Kept small, for the plate the tile puts behind a logo that would not show.
                    modifier = Modifier
                        .size(CardSizes.channelLogoWidth, CardSizes.channelLogoHeight)
                        .clip(MonoThemeTokens.shapes.medium),
                    imageModifier = Modifier.fillMaxSize().padding(spacing.xs),
                    fill = Color.Transparent,
                    surface = colors.surface,
                ) {
                    MonoText(name.take(1), style = typography.title, color = colors.onSurfaceMuted, maxLines = 1)
                }
            }
            Spacer(Modifier.height(spacing.xs))
            TitleText(name, focused, typography.cardTitle, colors.onBackground, centered = true)
            TitleText(
                programme.orEmpty(),
                focused,
                typography.meta,
                if (focused) colors.onBackground else colors.onSurfaceMuted,
                centered = true,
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
