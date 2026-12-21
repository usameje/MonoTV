package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A home row's 16:9 card with its title consistently rendered on one line underneath.
 *
 * Uses the wide [image] when available; otherwise fills the 16:9 frame with [poster] cropped from
 * `TopCenter` to preserve faces, or a clean dark monochrome placeholder if neither exists.
 */
@Composable
fun LandscapeCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Portrait artwork fallback when no wide backdrop is available. */
    poster: Any? = null,
    /** 0 to 1, for partly watched items in Continue watching. */
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.cardTitle
    val shape = MonoThemeTokens.shapes.medium
    var imageFailed by remember(image) { mutableStateOf(false) }
    var posterFailed by remember(poster) { mutableStateOf(false) }
    val wide = image != null && (image as? String)?.isBlank() != true && !imageFailed
    val hasPoster = poster != null && (poster as? String)?.isBlank() != true && !posterFailed
    val lineHeight = with(LocalDensity.current) { style.lineHeight.toDp() }
    FocusableCard(
        onClick = onClick,
        width = CardSizes.landscapeWidth,
        artworkHeight = CardSizes.landscapeHeight,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = { focused ->
            Spacer(Modifier.height(spacing.md))
            Box(Modifier.height(lineHeight)) {
                MonoText(
                    title,
                    style = style,
                    color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        Box(Modifier.fillMaxSize().clip(shape).background(colors.surface)) {
            when {
                wide -> LandscapeArtwork(image, Alignment.Center) { imageFailed = true }
                hasPoster -> LandscapeArtwork(poster, Alignment.TopCenter) { posterFailed = true }
            }
            if (progress != null) {
                CardProgressBar(progress, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun LandscapeArtwork(model: Any?, alignment: Alignment, onError: () -> Unit) {
    AsyncImage(
        model = model,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        alignment = alignment,
        onError = { onError() },
        modifier = Modifier.fillMaxSize(),
    )
}

@Composable
private fun CardProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .height(4.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.50f)),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            Modifier
                .fillMaxWidth(clamped)
                .fillMaxHeight()
                .clip(CircleShape)
                .background(colors.accent),
        )
    }
}
