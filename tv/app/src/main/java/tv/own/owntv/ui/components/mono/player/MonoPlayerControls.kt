package tv.own.owntv.ui.components.mono.player

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private const val HUD_HIDE_MS = 4_000L
private val PLAY_BUTTON = 56.dp
private val TOOL_BUTTON = 48.dp
private val ICON = 24.dp

/** The pickers the controls open, each a [MonoSidePanel][tv.own.owntv.ui.components.mono.MonoSidePanelHost]. */
internal enum class PlayerPanel { SUBTITLES, AUDIO, QUALITY, SUBTITLE_STYLE }

/**
 * The app's one set of player controls, for any engine ([MonoPlayback]) and any title: an optional eyebrow
 * and the title at the top; at the bottom the seek row, then the round play button (a spinner while
 * [loading]) and, at the bottom start, the tool buttons [features] turns on (Start over, Subtitles, Audio,
 * Quality), the focused one named under it. All over the fixed dark [VideoChrome.Scrim]. They fade after
 * [HUD_HIDE_MS] of playback without a key; the first key then only brings them back, except Left /
 * Right, which seek 10 s ([SeekScrubber]) and show the controls with the seek bar focused. On the bar,
 * Left / Right keep seeking (faster while held, the target time shown); on the button row they move
 * between buttons. While a picker is open, or the picture loads, they stay. Back is the host window's:
 * it calls [MonoPlayerHud.back] (hide, then leave). [overlay] draws over the video (a toast), told how
 * much of the bottom the controls take while they show, so it never covers them.
 */
@Composable
fun MonoPlayerControls(
    playback: MonoPlayback,
    playing: Boolean,
    loading: Boolean,
    eyebrow: String?,
    title: String?,
    features: MonoPlayerFeatures,
    tracks: MonoPlayerTracks,
    callbacks: MonoPlayerCallbacks,
    hud: MonoPlayerHud = remember { MonoPlayerHud() },
    overlay: @Composable (bottomClearance: Dp) -> Unit = {},
) {
    val focus = remember { PlayerFocus() }
    val scrubber = remember { SeekScrubber() }
    var keyStamp by remember { mutableIntStateOf(0) }
    var seekFocused by remember { mutableStateOf(false) }
    LaunchedEffect(keyStamp, playing, hud.panel) {
        hud.visible = true
        if (playing && hud.panel == null) {
            delay(HUD_HIDE_MS)
            hud.visible = false
        }
    }
    LaunchedEffect(scrubber.targetMs) {
        if (scrubber.targetMs == null) return@LaunchedEffect
        delay(SEEK_IDLE_COMMIT_MS)
        scrubber.commit()?.let(playback::seekTo)
    }
    LaunchedEffect(Unit) { runCatching { focus.play.requestFocus() } }
    val hudAlpha by animateFloatAsState(if (hud.visible) 1f else 0f)
    var controlsHeight by remember { mutableIntStateOf(0) }
    Box(
        Modifier.fillMaxSize()
            .onPreviewKeyEvent { e ->
                onSeekKey(e, scrubber, playback, seekKeysSeek = !hud.visible || seekFocused) {
                    if (!hud.visible) runCatching { focus.seek.requestFocus() }
                    keyStamp++
                } || onHudKey(e, hud.visible, playback::togglePlay) { keyStamp++ }
            }
            .trapAllFocusExit()
            .focusGroup(),
    ) {
        val scrim = VideoChrome.Scrim
        val spacing = MonoThemeTokens.spacing
        Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth().graphicsLayer { alpha = hudAlpha }
                .background(Brush.verticalGradient(listOf(scrim.copy(alpha = 0.85f), scrim.copy(alpha = 0f)))),
        ) {
            PlayerTitle(eyebrow, title, Modifier.padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.xxl))
        }
        Column(
            Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = hudAlpha }
                .background(Brush.verticalGradient(listOf(scrim.copy(alpha = 0f), scrim.copy(alpha = 0.9f))))
                .onSizeChanged { controlsHeight = it.height }
                .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.xxl, bottom = spacing.xl),
            verticalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            PlayerSeekRow(playback, scrubber.targetMs, Modifier.focusRequester(focus.seek)) { seekFocused = it }
            PlayerButtonRow(playing, loading, features, tracks, focus, playback::togglePlay, callbacks.onStartOver) { hud.panel = it }
        }
    }
    overlay(if (hud.visible) with(LocalDensity.current) { controlsHeight.toDp() } else 0.dp)
    PlayerPanels(hud.panel, tracks, features, callbacks, onPanel = { hud.panel = it }) { closed ->
        hud.panel = null
        runCatching { focus.of(closed).requestFocus() }
    }
}

/** One focus target per button, so a closed picker gives focus back to the button that opened it. */
internal class PlayerFocus {
    val play = FocusRequester()
    val seek = FocusRequester()
    val startOver = FocusRequester()
    val subtitles = FocusRequester()
    val audio = FocusRequester()
    val quality = FocusRequester()

    fun of(panel: PlayerPanel): FocusRequester = when (panel) {
        PlayerPanel.SUBTITLES, PlayerPanel.SUBTITLE_STYLE -> subtitles
        PlayerPanel.AUDIO -> audio
        PlayerPanel.QUALITY -> quality
    }
}

/** Whether a picker has something to choose: subtitles one track (Off is the other), audio and quality two. */
internal fun MonoPlayerFeatures.shows(panel: PlayerPanel, tracks: MonoPlayerTracks): Boolean = when (panel) {
    PlayerPanel.SUBTITLES -> subtitles && !tracks.subtitles?.options.isNullOrEmpty()
    PlayerPanel.AUDIO -> audio && (tracks.audio?.options?.size ?: 0) > 1
    PlayerPanel.QUALITY -> quality && (tracks.quality?.options?.size ?: 0) > 1
    PlayerPanel.SUBTITLE_STYLE -> subtitleStyle
}

@Composable
private fun PlayerButtonRow(
    playing: Boolean,
    loading: Boolean,
    features: MonoPlayerFeatures,
    tracks: MonoPlayerTracks,
    focus: PlayerFocus,
    togglePlay: () -> Unit,
    onStartOver: () -> Unit,
    onOpen: (PlayerPanel) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
        PlayerButton(
            if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, label = null, size = PLAY_BUTTON, loading = loading,
            onClick = togglePlay, modifier = Modifier.focusRequester(focus.play),
        )
        Spacer(Modifier.width(spacing.sm))
        if (features.startOver) {
            PlayerButton(OwnTVIcon.REFRESH, stringResource(R.string.common_start_over), onClick = onStartOver, modifier = Modifier.focusRequester(focus.startOver))
        }
        if (features.shows(PlayerPanel.SUBTITLES, tracks)) {
            PlayerButton(OwnTVIcon.SUBTITLE, stringResource(R.string.player_tool_subtitles), onClick = { onOpen(PlayerPanel.SUBTITLES) }, modifier = Modifier.focusRequester(focus.subtitles))
        }
        if (features.shows(PlayerPanel.AUDIO, tracks)) {
            PlayerButton(OwnTVIcon.AUDIO, stringResource(R.string.player_tool_audio), onClick = { onOpen(PlayerPanel.AUDIO) }, modifier = Modifier.focusRequester(focus.audio))
        }
        if (features.shows(PlayerPanel.QUALITY, tracks)) {
            PlayerButton(OwnTVIcon.QUALITY, stringResource(R.string.player_tool_quality), onClick = { onOpen(PlayerPanel.QUALITY) }, modifier = Modifier.focusRequester(focus.quality))
        }
    }
}

/**
 * A round icon-only button (circle, as icon-only buttons are): the hero's fill, solid in focus. Its
 * [label] shows under it only while focused, in a slot that is always there and never wider than the
 * button, so focus moving along the row moves nothing. [loading] swaps the icon for the stepped spinner.
 */
@Composable
private fun PlayerButton(
    icon: OwnTVIcon,
    label: String?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = TOOL_BUTTON,
    loading: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier.size(size).clip(CircleShape)
                .background(if (focused) colors.focusFill else colors.buttonFill)
                .clickable(interactionSource = interaction, indication = null, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            val ink = if (focused) colors.onFocus else VideoChrome.Ink
            if (loading) OwnTVSpinner(sizeDp = ICON.value.toInt(), color = ink) else OwnTVIcon(icon, ink, Modifier.size(ICON), filled = true)
        }
        if (label != null) {
            Spacer(Modifier.height(MonoThemeTokens.spacing.xs))
            val lineHeight = with(LocalDensity.current) { typography.meta.lineHeight.toDp() }
            Box(Modifier.width(size).height(lineHeight), contentAlignment = Alignment.TopCenter) {
                if (focused) {
                    MonoText(
                        label, modifier = Modifier.wrapContentWidth(unbounded = true),
                        style = typography.meta, color = VideoChrome.Ink, maxLines = 1, overflow = TextOverflow.Visible,
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerTitle(eyebrow: String?, title: String?, modifier: Modifier) {
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        if (!eyebrow.isNullOrBlank()) MonoText(eyebrow, style = typography.meta, color = VideoChrome.InkMuted, maxLines = 1)
        if (!title.isNullOrBlank()) {
            MonoText(title, style = typography.title, color = VideoChrome.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/**
 * Left / Right as physical keys (Left back, Right forward in every language) when they seek: controls
 * hidden or the bar focused. Key down moves the target ([onPress] shows the controls), key up plays it.
 */
private fun onSeekKey(e: KeyEvent, scrubber: SeekScrubber, playback: MonoPlayback, seekKeysSeek: Boolean, onPress: () -> Unit): Boolean {
    val forward = when (e.key) {
        Key.DirectionRight -> true
        Key.DirectionLeft -> false
        else -> return false
    }
    return when (e.type) {
        KeyEventType.KeyDown -> {
            if (!seekKeysSeek) return false
            scrubber.press(forward, e.nativeKeyEvent.repeatCount, e.nativeKeyEvent.eventTime, playback.positionMs(), playback.durationMs())
            onPress()
            true
        }
        KeyEventType.KeyUp -> {
            val target = scrubber.commit() ?: return false
            playback.seekTo(target)
            true
        }
        else -> false
    }
}

/** Any key shows the controls; while they are hidden it does only that (Back and play / pause excepted). */
private fun onHudKey(e: KeyEvent, hudVisible: Boolean, togglePlay: () -> Unit, onKey: () -> Unit): Boolean {
    if (e.type != KeyEventType.KeyDown || e.key == Key.Back) return false
    onKey()
    if (e.key == Key.MediaPlayPause || e.key == Key.MediaPlay || e.key == Key.MediaPause) {
        togglePlay()
        return true
    }
    return !hudVisible
}
