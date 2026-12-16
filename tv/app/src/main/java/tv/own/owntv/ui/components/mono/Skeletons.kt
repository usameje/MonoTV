package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.background
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextStyle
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
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

// What a card shows while its data loads: the same size as the card, so nothing moves when it arrives.
// Flat and still, and never focusable.

@Composable
fun PosterSkeleton(modifier: Modifier = Modifier) =
    MediaSkeleton(CardSizes.posterWidth, CardSizes.posterHeight, rated = true, modifier)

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
            .background(colors.surface, MonoThemeTokens.shapes.card)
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
        Box(Modifier.fillMaxWidth().height(spacing.xs).background(colors.surfaceVariant, MonoThemeTokens.shapes.pill))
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

/** The hero's text and buttons while they load, where they will be. It fills the screen. */
@Composable
fun HeroSkeleton(modifier: Modifier = Modifier) {
    val spacing = MonoThemeTokens.spacing
    val type = MonoThemeTokens.typography
    val density = LocalDensity.current
    fun height(style: TextStyle) = with(density) { style.lineHeight.toDp() }
    BoxWithConstraints(modifier.fillMaxSize()) {
        val layout = rememberHeroLayout(maxHeight)
        val width = heroTextWidth(maxWidth)
        val button = height(type.button) + spacing.sm * 2

        @Composable
        fun Line(style: TextStyle, fraction: Float) {
            Box(Modifier.height(height(style)), Alignment.CenterStart) { Bone(width * fraction, spacing.md) }
        }
        Column(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = layout.textBottomFeatured.dp),
        ) {
            repeat(layout.titleLines) { Line(type.title, if (it == 0) 0.8f else 0.5f) }
            Spacer(Modifier.height(spacing.sm))
            Line(type.meta, 0.4f)
            if (layout.descriptionLines > 0) Spacer(Modifier.height(spacing.md))
            repeat(layout.descriptionLines) { Line(type.body, if (it == 0) 1f else 0.7f) }
        }
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .padding(start = spacing.tvSafeHorizontal, bottom = layout.buttonsBottom.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            Bone(spacing.xxl * 3, button, MonoThemeTokens.shapes.pill)
            Bone(spacing.xxl * 3, button, MonoThemeTokens.shapes.pill)
        }
        if (!layout.rowHiddenWhenFeatured) {
            RowSkeleton(5, Modifier.padding(top = layout.rowTop.dp)) { LandscapeSkeleton() }
        }
    }
}

@Composable
private fun MediaSkeleton(width: Dp, height: Dp, rated: Boolean, modifier: Modifier) {
    val spacing = MonoThemeTokens.spacing
    val lineHeight = with(LocalDensity.current) { MonoThemeTokens.typography.cardTitle.lineHeight.toDp() }
    Column(modifier.width(width)) {
        Box(Modifier.size(width, height).background(MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.card))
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
                .background(MonoThemeTokens.colors.surfaceVariant, MonoThemeTokens.shapes.pill),
        )
    }
}

@Composable
private fun Bone(width: Dp, height: Dp, shape: Shape = MonoThemeTokens.shapes.small) {
    Box(Modifier.size(width, height).background(MonoThemeTokens.colors.surfaceVariant, shape))
}
