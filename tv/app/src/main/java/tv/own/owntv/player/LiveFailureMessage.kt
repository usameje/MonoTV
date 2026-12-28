package tv.own.owntv.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.live.ChannelDisplayName
import tv.own.owntv.features.live.measuredQuality
import tv.own.owntv.features.live.mono.LivePreviewPolicy
import tv.own.owntv.features.live.mono.PreviewNote
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.FAILURE_CARD_MIN
import tv.own.owntv.ui.shared.components.FAILURE_MARK_SIZE
import tv.own.owntv.ui.shared.components.MonoFailureCard
import tv.own.owntv.ui.shared.components.MonoFailureMark
import tv.own.owntv.ui.shared.components.MonoKeyHint
import tv.own.owntv.ui.shared.components.MonoQuietChannelName
import tv.own.owntv.ui.shared.components.failureCardWidth
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/** A live channel that does not play: the reason, and what can be pressed. */
internal class LiveFailure(val note: PreviewNote, val conflict: RecordingConflict?) {
    val button = LiveFailurePolicy.button(note, conflict != null)
}

/** The failure on screen, or null: not live, or no [failure]. */
@Composable
internal fun rememberLiveFailure(live: Boolean, failure: PlaybackFailure?, reason: PlayerFailureReason?): LiveFailure? {
    if (!live || failure == null) return null
    return LiveFailure(LivePreviewPolicy.failed(failure, reason), rememberRecordingConflict(failure))
}

/** The channel the message is about: its name without the provider's decoration, where its quality is stored, its logo. */
internal class FailedChannel(val name: ChannelDisplayName?, val logoUrl: String?)

/** [named] is the channel just gone to; without one, the engine's own metadata names it. */
@Composable
internal fun rememberFailedChannel(player: PlaybackEngine, named: DirectTuneChannelInfo?): FailedChannel {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val name = if (named != null) named.name else meta.title
    val logo = if (named != null) named.logoUrl else meta.logoUrl
    return remember(name, logo, named?.shown, meta.contentKey) {
        FailedChannel(named?.shown ?: name?.takeIf { it.isNotBlank() }?.let { ChannelDisplayName.of(it, meta.contentKey) }, logo)
    }
}

/**
 * Why a live channel shows no picture in full screen: the channel, one headline, one line with the reason and
 * what to do, all in one card in the middle. The engine's technical words stay in the error log. It fades in once and never moves. The keys are
 * [PlayerHud]'s; [zapKeys] are only named, in the lower end corner.
 */
@Composable
internal fun LiveFailureMessage(
    failure: LiveFailure,
    channel: FailedChannel,
    zapKeys: List<String>,
    buttonFocus: FocusRequester,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    FailurePage(
        corner = {
            if (zapKeys.isNotEmpty()) {
                MonoKeyHint(
                    zapKeys, stringResource(R.string.live_failure_change_channel),
                    Modifier.align(Alignment.BottomEnd).padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.tvSafeVertical),
                )
            }
        },
    ) {
        FailedLogo(channel.logoUrl)
        channel.name?.let {
            Spacer(Modifier.height(spacing.ml))
            MonoQuietChannelName(it.name, measuredQuality(it.qualityKey), label = it.label)
        }
        FailureText(
            stringResource(LiveFailurePolicy.headline(failure.note)),
            stringResource(LiveFailurePolicy.line(failure.note, failure.conflict != null)),
        )
        if (failure.button != FailureButton.NONE) FailureButtons(failure.conflict, buttonFocus, onRetry, onClose)
    }
}

/** The page every failure in full screen stands on: one card in the middle that fades in once and never moves. */
@Composable
internal fun FailurePage(corner: @Composable BoxScope.() -> Unit = {}, card: @Composable ColumnScope.() -> Unit) {
    val colors = MonoThemeTokens.colors
    val shown = remember { Animatable(0f) }
    val fade = ownTvTween<Float>(FADE_MS)
    LaunchedEffect(Unit) { shown.animateTo(1f, fade) }
    val page = remember(colors.background) { Brush.verticalGradient(listOf(colors.background, lerp(colors.background, Color.Black, 0.45f))) }
    Box(Modifier.fillMaxSize().graphicsLayer { alpha = shown.value }.background(page)) {
        MonoFailureCard(Modifier.align(Alignment.Center).failureCardWidth(least = FAILURE_CARD_MIN), card)
        corner()
    }
}

/** The headline and the line under it. */
@Composable
internal fun FailureText(headline: String, line: String) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Spacer(Modifier.height(spacing.xl))
    Line(headline, typography.title.copy(fontWeight = FontWeight.Normal), colors.onBackground)
    Spacer(Modifier.height(spacing.md))
    Line(line, typography.body, colors.onSurfaceMuted)
}

private const val FADE_MS = 180
private val LOGO_SIZE = 72.dp

/** The logo a little dimmed, with the warning on its lower end corner. */
@Composable
private fun FailedLogo(logoUrl: String?) {
    val colors = MonoThemeTokens.colors
    // Half the badge stands outside the logo, on both sides so the logo stays in the middle.
    Box(Modifier.padding(horizontal = FAILURE_MARK_SIZE / 2)) {
        ChannelLogoTile(
            logoUrl = logoUrl,
            modifier = Modifier.size(LOGO_SIZE).graphicsLayer { alpha = 0.7f },
            // The fade cuts at the tile's edge: room for a plate, which is a little larger than its logo.
            imageModifier = Modifier.fillMaxSize().padding(2.dp),
            fill = Color.Transparent,
            surface = colors.failureFill.compositeOver(colors.background),
        ) { OwnTVIcon(OwnTVIcon.LIVE_TV, colors.onSurfaceMuted, Modifier.size(48.dp)) }
        MonoFailureMark(Modifier.align(Alignment.BottomEnd).offset(x = FAILURE_MARK_SIZE / 3, y = FAILURE_MARK_SIZE / 3))
    }
}

/** Retry, or the two buttons of a recording that holds the only stream. */
@Composable
internal fun FailureButtons(conflict: RecordingConflict?, focus: FocusRequester, onRetry: () -> Unit, onClose: () -> Unit) {
    Spacer(Modifier.height(MonoThemeTokens.spacing.xl))
    if (conflict == null) {
        PillButton(stringResource(R.string.common_retry), onRetry, Modifier.focusRequester(focus))
        return
    }
    // The recording is kept unless the first button, which says so, is pressed.
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        PillButton(stringResource(R.string.player_keep_watching_stop_recording), { conflict.stopAndRetry() }, Modifier.focusRequester(focus))
        PillButton(stringResource(R.string.settings_close), onClose)
    }
}

@Composable
private fun Line(text: String, style: TextStyle, color: Color) = MonoText(
    text = text,
    style = style,
    color = color,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
    textAlign = TextAlign.Center,
)
