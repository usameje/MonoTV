package tv.own.owntv.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

/**
 * The player's zap OSD and direct-tune channel-number entry cards, styled in the active Mono theme
 * with genuine translucent overlay surfaces and hairline borders.
 */
@Composable
internal fun ChannelOsdCard(
    title: String?,
    subtitle: String?,
    logoUrl: String?,
    modifier: Modifier = Modifier,
    guide: (@Composable () -> Unit)? = null,
) {
    val palette = PlayerHudTheme.palette
    val shape = MonoThemeTokens.shapes.large
    val cleanedTitle = cleanLiveChannelTitle(title)
    Row(
        modifier = modifier
            .widthIn(min = 240.dp, max = if (guide != null) 440.dp else 360.dp)
            .clip(shape)
            .background(palette.panelSurface)
            .border(1.dp, palette.panelBorder, shape)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        HudChannelLogoTile(logoUrl = logoUrl, name = cleanedTitle, size = 46.dp)
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            MonoText(
                text = cleanedTitle,
                style = MonoThemeTokens.typography.heading,
                color = palette.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
            subtitle?.takeIf { it.isNotBlank() }?.let {
                MonoText(
                    text = it.westernDigits(),
                    style = MonoThemeTokens.typography.meta,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            guide?.invoke()
        }
    }
}

@Composable
internal fun ChannelCard(player: PlaybackEngine, modifier: Modifier = Modifier, guide: (@Composable () -> Unit)? = null) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val displayTitle = meta.title?.takeIf { it.isNotBlank() }
        ?: meta.episodeNumber?.let { stringResource(R.string.player_episode_number, it) }
        ?: ""
    ChannelOsdCard(
        title = displayTitle,
        subtitle = if (player.isLiveContent) null else meta.localizedSubtitle(),
        logoUrl = meta.logoUrl,
        modifier = modifier,
        guide = guide,
    )
}

/** Direct-tune digit entry OSD card with animated countdown bar and blinking caret. */
@Composable
internal fun ChannelNumberCard(digits: String, modifier: Modifier = Modifier, error: String? = null) {
    val colors = MonoThemeTokens.colors
    val palette = PlayerHudTheme.palette
    val shape = MonoThemeTokens.shapes.large
    val caretAlpha = if (!animationsOn) 1f else {
        val caret = rememberInfiniteTransition(label = "tuneCaret")
        val blink by caret.animateFloat(
            initialValue = 1f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(tween(600, easing = LinearEasing), RepeatMode.Reverse),
            label = "tuneCaretAlpha",
        )
        blink
    }
    val countdown = remember { Animatable(0f) }
    val accent = colors.accent
    LaunchedEffect(digits, error) {
        if (error != null) {
            countdown.snapTo(0f)
            return@LaunchedEffect
        }
        countdown.snapTo(1f)
        countdown.animateTo(0f, tween(DIRECT_TUNE_TIMEOUT_MS.toInt(), easing = LinearEasing))
    }
    val track = colors.onBackground.copy(alpha = 0.08f)
    Column(
        modifier
            .widthIn(min = 148.dp, max = 340.dp)
            .clip(shape)
            .background(palette.panelSurface)
            .border(1.dp, palette.panelBorder, shape)
            .drawWithContent {
                drawContent()
                val barHeight = 3.dp.toPx()
                val top = Offset(0f, size.height - barHeight)
                drawRect(track, topLeft = top, size = Size(size.width, barHeight))
                drawRect(accent, topLeft = top, size = Size(size.width * countdown.value, barHeight))
            }
            .padding(bottom = 3.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 20.dp, top = 12.dp, bottom = 12.dp)) {
            MonoText(
                text = stringResource(R.string.player_channel_label),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.5.sp),
                color = accent,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
            Row(verticalAlignment = Alignment.Bottom) {
                MonoText(
                    text = digits.westernDigits(),
                    style = MonoThemeTokens.typography.display.copy(letterSpacing = 3.sp),
                    color = colors.onBackground,
                    maxLines = 1,
                    textDirection = TextDirection.Ltr,
                )
                if (error == null) {
                    Box(
                        Modifier
                            .padding(start = 4.dp, bottom = 8.dp)
                            .width(3.dp)
                            .height(22.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(accent.copy(alpha = caretAlpha)),
                    )
                }
            }
            error?.let {
                MonoText(
                    text = it,
                    style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.error,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
    }
}
