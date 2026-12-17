package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import coil3.compose.AsyncImage
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * A home row's 16:9 card, with its title alone on one line underneath: the hero panel says the rest.
 *
 * Without a wide [image] it shows the whole [poster] at its start with the title beside it, and without
 * either just the title. Neither has a second title under it, but both keep its place.
 */
@Composable
fun LandscapeCard(
    title: String,
    image: Any?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** The portrait artwork, for a title with no wide one. */
    poster: Any? = null,
    /** 0 to 1, for partly watched items in Continue watching. */
    progress: Float? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.cardTitle
    val shape = MonoThemeTokens.shapes.card
    // A picture that fails to load is treated as one that is not there.
    var imageFailed by remember(image) { mutableStateOf(false) }
    var posterFailed by remember(poster) { mutableStateOf(false) }
    val wide = image != null && !imageFailed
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
                if (wide) {
                    MonoText(
                        title,
                        style = style,
                        color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
    ) {
        Box(Modifier.fillMaxSize().clip(shape)) {
            if (wide) {
                AsyncImage(
                    model = image,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    onError = { imageFailed = true },
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Row(
                    Modifier.fillMaxSize().background(colors.surfaceVariant),
                    horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    val beside = poster != null && !posterFailed
                    if (beside) {
                        AsyncImage(
                            model = poster,
                            contentDescription = null,
                            // The whole poster: never cropped.
                            contentScale = ContentScale.Fit,
                            onError = { posterFailed = true },
                            modifier = Modifier.width(CardSizes.landscapeHeight * 2 / 3).fillMaxHeight(),
                        )
                    }
                    MonoText(
                        title,
                        Modifier.weight(1f).padding(end = spacing.sm, start = if (beside) spacing.xs else spacing.sm),
                        style = style,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (beside) TextAlign.Unspecified else TextAlign.Center,
                    )
                }
            }
            if (progress != null) {
                CardProgressBar(progress, Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun CardProgressBar(progress: Float, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Box(
        modifier
            .fillMaxWidth()
            .height(4.dp)
            .drawBehind {
                drawRect(colors.surfaceVariant.copy(alpha = 0.85f))
                val done = size.width * progress.coerceIn(0f, 1f)
                val left = if (rtl) size.width - done else 0f
                drawRect(colors.accent, Offset(left, 0f), Size(done, size.height))
            },
    )
}
