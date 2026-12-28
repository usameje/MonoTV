package tv.own.owntv.features.live

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.live.ChannelQuality
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/**
 * The real picture sizes measured so far, by content key; the shell provides it. A state and not its value,
 * so a new measurement redraws the one badge it belongs to and nothing around it.
 */
val LocalMeasuredSizes = staticCompositionLocalOf<State<Map<String, VideoResolutionEntity>>> { mutableStateOf(emptyMap()) }

/** The measured quality of the channel stored under [qualityKey]; null while nothing was measured, and for SD. */
@Composable
internal fun measuredQuality(qualityKey: String?): String? {
    val sizes = LocalMeasuredSizes.current
    val quality by remember(sizes, qualityKey) { derivedStateOf { ChannelQuality.badge(qualityKey?.let(sizes.value::get)) } }
    return quality
}

/** A channel's quality badge: nothing until its real quality is known, then it fades in where it stands. */
@Composable
internal fun ChannelQualityBadge(qualityKey: String?, modifier: Modifier = Modifier, compact: Boolean = false) = key(qualityKey) {
    val quality = measuredQuality(qualityKey)
    val shown = remember { Animatable(if (quality != null) 1f else 0f) }
    val fade = ownTvTween<Float>(FADE_MS)
    LaunchedEffect(quality != null) { if (quality != null) shown.animateTo(1f, fade) else shown.snapTo(0f) }
    if (quality != null) {
        val fill = channelBadgeFill(MonoThemeTokens.colors)
        MonoTechBadge(quality, modifier.graphicsLayer { alpha = shown.value }, compact = compact, ink = Color.White, fill = fill)
    }
}

/** A step lighter than `badgeOnPicture`, so the box stands out on a card, and still dark enough for white text. */
internal fun channelBadgeFill(colors: MonoColors): Color =
    colors.onBackground.copy(alpha = 0.30f).compositeOver(colors.background).copy(alpha = 0.75f)

/** [ChannelQualityBadge] with the widest badge's room kept free from the start, so its text beside it never moves. */
@Composable
internal fun ChannelQualityRoom(qualityKey: String?, align: Alignment, modifier: Modifier = Modifier) {
    Box(modifier) {
        MonoTechBadge(WIDEST, Modifier.drawWithContent {}.clearAndSetSemantics {})
        ChannelQualityBadge(qualityKey, Modifier.align(align))
    }
}

private const val WIDEST = "FHD"
private const val FADE_MS = 180
