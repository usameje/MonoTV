package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.Shape
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.ceil
import tv.own.owntv.ui.shared.components.ratingLineHeight
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

// What a card shows while its data loads: the same size as the card, so nothing moves when it arrives.
// Flat and still, and never focusable.

/** A captioned poster: artwork, title line and rating line ([PosterCard] with its caption). */
@Composable
fun PosterSkeleton(
    modifier: Modifier = Modifier,
    width: Dp = CardSizes.posterWidth,
    height: Dp = CardSizes.posterHeight,
) = MediaSkeleton(width, height, rated = true, modifier)

/** A home-row poster (no caption): the hub rows and the Level 2 grid. */
@Composable
fun HomePosterSkeleton(
    modifier: Modifier = Modifier,
    width: Dp = CardSizes.homePosterWidth,
    height: Dp = CardSizes.homePosterHeight,
) = ArtworkSkeleton(width, height, modifier)

/** Card artwork with nothing under it (a poster or a 16:9 still), with the cards' radius. */
@Composable
fun ArtworkSkeleton(width: Dp, height: Dp, modifier: Modifier = Modifier) = Box(
    modifier
        .size(width, height)
        .background(MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.medium),
)

@Composable
fun LandscapeSkeleton(modifier: Modifier = Modifier) =
    MediaSkeleton(CardSizes.landscapeWidth, CardSizes.landscapeHeight, rated = false, modifier)

@Composable
fun ChannelSkeleton(modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier
            .size(CardSizes.channelWidth, CardSizes.channelHeight)
            .background(colors.surface, MonoThemeTokens.shapes.medium)
            .padding(spacing.md),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
            Bone(CardSizes.channelLogoWidth, CardSizes.channelLogoHeight)
        }
        Spacer(Modifier.height(spacing.xs))
        TextBone(0.6f, Alignment.Center)
        TextBone(0.8f, Alignment.Center)
        Spacer(Modifier.height(spacing.sm))
        Box(Modifier.fillMaxWidth().height(spacing.xs).background(colors.surfaceVariant, MonoThemeTokens.shapes.circle))
    }
}

/** A row as [ContentRow] lays it out: its title's place, then [count] cards. */
@Composable
fun RowSkeleton(count: Int, modifier: Modifier = Modifier, card: @Composable () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    val titleHeight = with(LocalDensity.current) { MonoThemeTokens.typography.heading.lineHeight.toDp() }
    Column(modifier.fillMaxWidth().padding(bottom = spacing.rowGap)) {
        Box(Modifier.padding(horizontal = spacing.tvSafeHorizontal).height(titleHeight), Alignment.CenterStart) {
            Bone(CardSizes.posterWidth, spacing.lg)
        }
        // More cards than fit run off the end, as the real row's do.
        Row(
            Modifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = spacing.tvSafeHorizontal, top = spacing.md),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) { repeat(count) { card() } }
    }
}

/**
 * The hero's state 1 (title, rating, facts, Play) while it loads, part for part where [BackdropHero] puts
 * it: the same bottom anchor and width, the title slot with the text title's line at its bottom start, the
 * rating chip, the facts line and the Play button. It fills the screen.
 */
@Composable
fun HeroSkeleton(modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val title = MonoThemeTokens.typography.title
    val density = LocalDensity.current
    val titleLine = with(density) { (title.lineHeight * HERO_TITLE_SCALE).toDp() }
    val titleBar = with(density) { (title.fontSize * HERO_TITLE_SCALE * TITLE_BAR_FRACTION).toDp() }
    val factsLine = ratingLineHeight()
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = rememberHeroLayout(maxHeight)
        val width = heroTextWidth(maxWidth)
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = layout.contentBottomFeatured.dp)
                .width(width),
        ) {
            Box(Modifier.fillMaxWidth().height(layout.titleSlot.dp), Alignment.BottomStart) {
                Box(Modifier.height(titleLine), Alignment.CenterStart) { Bone(width * 0.6f, titleBar) }
            }
            Spacer(Modifier.height(spacing.heroTitleToRating))
            // The rating chip: one facts line plus 2dp either side, as MonoRatingBadge draws it.
            Bone(RATING_CHIP_WIDTH, factsLine + 4.dp)
            Spacer(Modifier.height(spacing.heroRatingToFacts))
            Box(Modifier.height(factsLine), Alignment.CenterStart) { Bone(width * 0.4f, spacing.md) }
            Spacer(Modifier.height(spacing.heroOverviewToButtons))
            Bone(HERO_BUTTON_MIN_WIDTH, HERO_BUTTON_HEIGHT, MonoThemeTokens.shapes.medium)
        }
        RowSkeleton(5, Modifier.padding(top = layout.rowTopCompact.dp)) { LandscapeSkeleton() }
    }
}

@Composable
private fun MediaSkeleton(width: Dp, height: Dp, rated: Boolean, modifier: Modifier) {
    val spacing = MonoThemeTokens.spacing
    val lineHeight = with(LocalDensity.current) { MonoThemeTokens.typography.cardTitle.lineHeight.toDp() }
    Column(modifier.width(width)) {
        Box(Modifier.size(width, height).background(MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.medium))
        Spacer(Modifier.height(spacing.md))
        TextBone(0.8f)
        if (rated) {
            Spacer(Modifier.height(spacing.xs))
            // The rating line is held to exactly the line height, as RatingLabel is.
            Box(Modifier.height(lineHeight), contentAlignment = Alignment.CenterStart) {
                Bone(width * 0.5f, spacing.md)
            }
        }
    }
}

/** A bar in the place of one line of label text, as tall as the line a card really draws. */
@Composable
private fun TextBone(fraction: Float, alignment: Alignment = Alignment.CenterStart) {
    // Text rounds its line up to whole pixels, unlike the rating line's Dp height.
    val height = with(LocalDensity.current) { ceil(MonoThemeTokens.typography.cardTitle.lineHeight.toPx()).toDp() }
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = alignment) {
        Box(
            Modifier
                .fillMaxWidth(fraction)
                .height(MonoThemeTokens.spacing.md)
                .background(MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.small),
        )
    }
}

/** A text title's bar against its line: about the height of its capitals. */
private const val TITLE_BAR_FRACTION = 0.62f

/** About a rating chip's width: gauge, score and source. */
private val RATING_CHIP_WIDTH = 88.dp

@Composable
private fun Bone(width: Dp, height: Dp, shape: Shape = MonoThemeTokens.shapes.small) {
    Box(Modifier.size(width, height).background(MonoThemeTokens.colors.surfaceVariant, shape))
}
