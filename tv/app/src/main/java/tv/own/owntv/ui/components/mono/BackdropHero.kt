package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.relocation.BringIntoViewModifierNode
import androidx.compose.ui.relocation.bringIntoView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.memory.MemoryCache
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlinx.coroutines.delay
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val CHANGE_DELAY_MS = 200L
private val TEXT_WIDTH = 440.dp

/** What the hero shows: one title's artwork and facts. */
@Immutable
data class HeroContent(
    val title: String,
    val backdrop: Any?,
    val description: String,
    val year: String? = null,
    val rating: Double? = null,
    val ratingSource: RatingSource = RatingSource.IMDB,
)

/**
 * The featured title: its backdrop, fading into the page at the bottom and behind the text, with its
 * name, rating line, two lines of description and two buttons.
 *
 * A new [content] shows after it has stayed for 200 ms, so scrolling past titles loads none of them.
 */
@Composable
fun BackdropHero(
    content: HeroContent,
    playLabel: String,
    onPlay: () -> Unit,
    detailsLabel: String,
    onDetails: () -> Unit,
    modifier: Modifier = Modifier,
    playModifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    var shown by remember { mutableStateOf(content) }
    val play = remember { FocusRequester() }
    LaunchedEffect(content) {
        if (content != shown) {
            delay(CHANGE_DELAY_MS)
            shown = content
        }
    }
    Box(modifier.fillMaxWidth().height(CardSizes.heroHeight).then(WholeInViewElement)) {
        Backdrop(shown.backdrop, colors.background)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(horizontal = spacing.tvSafeHorizontal)
                .width(TEXT_WIDTH),
        ) {
            // Medium, not the display ramp's bold: above 500 this font's ellipsis on a cut Arabic line is
            // measured too narrow and loses dots.
            MonoText(
                shown.title,
                style = typography.display.copy(fontWeight = FontWeight.Medium),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            RatingLabel(shown.year, shown.rating, shown.ratingSource)
            Spacer(Modifier.height(spacing.sm))
            MonoText(
                shown.description,
                style = typography.body,
                maxLines = 2,
                minLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(spacing.md))
            Row(
                // Focus coming from the bar or a row lands on Play, not on whichever button is nearer.
                Modifier.focusProperties { onEnter = { runCatching { play.requestFocus() } } }.focusGroup(),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            ) {
                PillButton(playLabel, onPlay, playModifier.focusRequester(play), primary = true)
                PillButton(detailsLabel, onDetails)
            }
        }
    }
}

/**
 * A scrolling page brings the focused item into view, which for a button low in the hero cuts the top of
 * the hero off. This asks for all of it instead.
 */
private class WholeInViewNode : Modifier.Node(), BringIntoViewModifierNode {
    override suspend fun bringIntoView(childCoordinates: LayoutCoordinates, boundsProvider: () -> Rect?) {
        bringIntoView()
    }
}

private object WholeInViewElement : ModifierNodeElement<WholeInViewNode>() {
    override fun create() = WholeInViewNode()

    override fun update(node: WholeInViewNode) = Unit

    override fun hashCode() = javaClass.hashCode()

    override fun equals(other: Any?) = other === this
}

/**
 * The picture and its fades into [page]. It is decoded at the size it is drawn, and replaced without a
 * crossfade: the old one stays until the new one is ready.
 */
@Composable
private fun Backdrop(image: Any?, page: Color) {
    val context = LocalContext.current
    var previous by remember { mutableStateOf<MemoryCache.Key?>(null) }
    val request = remember(image, context) {
        ImageRequest.Builder(context).data(image).crossfade(false).placeholderMemoryCacheKey(previous).build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        onSuccess = { previous = it.result.memoryCacheKey },
        modifier = Modifier.fillMaxSize().drawWithCache {
            val rtl = layoutDirection == LayoutDirection.Rtl
            // Nearly solid under the text, so it reads over a white picture, then eased out: a straight ramp
            // shows a line where it ends.
            val side = Brush.horizontalGradient(
                0f to page.copy(alpha = 0.96f),
                0.45f to page.copy(alpha = 0.90f),
                0.55f to page.copy(alpha = 0.66f),
                0.65f to page.copy(alpha = 0.36f),
                0.75f to page.copy(alpha = 0.12f),
                0.85f to page.copy(alpha = 0f),
                startX = if (rtl) size.width else 0f,
                endX = if (rtl) 0f else size.width,
            )
            val bottom = Brush.verticalGradient(
                0f to page,
                0.06f to page.copy(alpha = 0.45f),
                0.16f to page.copy(alpha = 0f),
                0.45f to page.copy(alpha = 0f),
                0.60f to page.copy(alpha = 0.15f),
                0.75f to page.copy(alpha = 0.45f),
                0.88f to page.copy(alpha = 0.80f),
                1f to page,
            )
            onDrawWithContent {
                drawContent()
                drawRect(side)
                drawRect(bottom)
            }
        },
    )
}
