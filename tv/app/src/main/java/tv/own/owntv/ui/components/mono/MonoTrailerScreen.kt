package tv.own.owntv.ui.components.mono

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

/** The trailer's default and highest picture: the best stream up to 1080p, whatever the bandwidth guess. */
internal const val TRAILER_DEFAULT_MAX_HEIGHT = 1080
private const val HUD_HIDE_MS = 4_000L
private const val SEEK_STEP_MS = 10_000L
private const val POSITION_TICK_MS = 500L

/**
 * One trailer playback: which key of the stored value plays (it may hold several, best first, see
 * [TrailerKeys]), the streams NewPipeExtractor listed for it, and the chosen quality cap.
 */
@Stable
private class TrailerSession(val keys: List<String>) {
    var keyIndex by mutableIntStateOf(0)
    var streams by mutableStateOf<TrailerStreams?>(null)
    var maxHeight by mutableIntStateOf(TRAILER_DEFAULT_MAX_HEIGHT)

    /** Where the next source starts: the position kept across a quality change. */
    var startAtMs = 0L

    /** The cap before the viewer's last Quality choice, until the chosen picture plays; null when none waits. */
    var fallbackHeight by mutableStateOf<Int?>(null)
        private set

    /** Bumped to start the same picture again (after a fallback whose stream equals the one before). */
    var attempt by mutableIntStateOf(0)
        private set

    /** The viewer chose [height]: play it from [positionMs], keeping the current cap to fall back to. */
    fun chooseQuality(height: Int, positionMs: Long) {
        if (height == maxHeight) return
        fallbackHeight = maxHeight
        startAtMs = positionMs
        maxHeight = height
    }

    /** The chosen picture plays: nothing to fall back to any more. */
    fun onReady() {
        fallbackHeight = null
    }

    /**
     * The source failed at [positionMs]. A newly chosen quality goes back to the one before, there (true);
     * any other failure skips to the next key as before (false).
     */
    fun onSourceError(positionMs: Long): Boolean {
        val back = fallbackHeight ?: run { skipKey(); return false }
        fallbackHeight = null
        startAtMs = positionMs
        maxHeight = back
        attempt++
        return true
    }

    /** Reads the keys from [keyIndex] on until one has playable streams; false when none has. */
    suspend fun load(): Boolean {
        while (keyIndex <= keys.lastIndex) {
            val found = YouTubeStreamResolver.streams(keys[keyIndex])
            if (found != null && selectTrailerForHeight(found, maxHeight) != null) {
                streams = found
                return true
            }
            keyIndex++
        }
        return false
    }

    /** The playing key failed: drop its cached streams and go on with the next key from its start. */
    fun skipKey() {
        keys.getOrNull(keyIndex)?.let(YouTubeStreamResolver::evict)
        startAtMs = 0L
        keyIndex++
        streams = null
    }
}

/**
 * The trailer, full screen in the app's own Media3 player: streams from [YouTubeStreamResolver]
 * (NewPipeExtractor, the same source as the hero's background trailer), the best picture up to 1080p,
 * a Quality choice, and Mono controls that hide while it plays. Back calls [onExit]. When no key of
 * [videoKey] can be played, [onFailed] runs instead (the caller says so and closes); there is no embed.
 */
@Composable
fun MonoTrailerScreen(videoKey: String, title: String?, onFailed: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    val session = remember(videoKey) { TrailerSession(TrailerKeys.split(videoKey).ifEmpty { listOf(videoKey) }) }
    val latestFailed by rememberUpdatedState(onFailed)
    val latestExit by rememberUpdatedState(onExit)
    val playerView = remember { inflateTrailerView(context) }
    val player = remember { buildFullTrailerPlayer(context) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    val toast = rememberInAppToast()

    LaunchedEffect(session.streams == null) {
        if (session.streams == null && !session.load()) latestFailed()
    }
    val trailer = remember(session.streams, session.maxHeight) { session.streams?.let { selectTrailerForHeight(it, session.maxHeight) } }
    LaunchedEffect(trailer, session.attempt) {
        val source = trailer?.let(::buildTrailerMediaSource) ?: return@LaunchedEffect
        player.setMediaSource(source, session.startAtMs)
        player.prepare()
        player.playWhenReady = true
    }
    val qualities = session.streams?.let(::trailerQualities).orEmpty()
    val fallbackNotice = session.fallbackHeight?.let { playingHeight(qualities, it) }?.let {
        stringResource(R.string.trailer_quality_fallback, stringResource(R.string.settings_video_quality_lines, it).westernDigits())
    }
    BindTrailerPlayer(
        player, playerView,
        onError = { if (session.onSourceError(player.currentPosition.coerceAtLeast(0L))) fallbackNotice?.let(toast::show) },
        onState = { state ->
            buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
            if (state == Player.STATE_READY) session.onReady()
            if (state == Player.STATE_ENDED) latestExit()
        },
    ) { playing = it }
    PauseWhenStopped(player)

    // Its own window over everything, video unclipped (see the hero trailer): the HUD is drawn over it.
    OwnTVPopup(onDismissRequest = onExit, stageLayout = true, stageScaled = false) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            playerView?.let { view -> AndroidView(factory = { view }, modifier = Modifier.fillMaxSize()) }
            TrailerHud(
                title = title,
                player = player,
                playing = playing,
                loading = session.streams == null || buffering,
                qualities = qualities,
                maxHeight = session.maxHeight,
                onQuality = { height -> session.chooseQuality(height, player.currentPosition.coerceAtLeast(0L)) },
            )
            InAppToast(toast)
        }
    }
}

/** Puts [player] on [playerView] for as long as it is shown, reports its state, and releases it after. */
@Composable
private fun BindTrailerPlayer(
    player: ExoPlayer,
    playerView: PlayerView?,
    onError: () -> Unit,
    onState: (Int) -> Unit,
    onPlaying: (Boolean) -> Unit,
) {
    val latestError by rememberUpdatedState(onError)
    val latestState by rememberUpdatedState(onState)
    val latestPlaying by rememberUpdatedState(onPlaying)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) = latestState(playbackState)

            override fun onPlayerError(error: PlaybackException) = latestError()

            override fun onIsPlayingChanged(isPlaying: Boolean) = latestPlaying(isPlaying)
        }
        player.addListener(listener)
        playerView?.player = player
        onDispose {
            player.removeListener(listener)
            playerView?.player = null
            runCatching { player.stop() }
            runCatching { player.release() }
        }
    }
}

@Composable
private fun PauseWhenStopped(player: ExoPlayer) {
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner, player) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) player.pause()
        }
        owner.lifecycle.addObserver(observer)
        onDispose { owner.lifecycle.removeObserver(observer) }
    }
}

/** The picture actually playing for a cap: the best offered at or under it, else the lowest one. */
private fun playingHeight(qualities: List<Int>, maxHeight: Int): Int? =
    qualities.firstOrNull { it <= maxHeight } ?: qualities.lastOrNull()

/**
 * The controls: title at the top, then at the bottom the seek bar with its times, and play / pause with
 * the Quality pill under it, each over the fixed dark [VideoChrome.Scrim]. They fade after [HUD_HIDE_MS] of
 * playback without a key; the first key then only brings them back. While the picture loads (streams being
 * listed, or the player buffering) the play button turns into a spinner and the controls stay up.
 */
@Composable
private fun TrailerHud(
    title: String?,
    player: ExoPlayer,
    playing: Boolean,
    loading: Boolean,
    qualities: List<Int>,
    maxHeight: Int,
    onQuality: (Int) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val playFocus = remember { FocusRequester() }
    val qualityFocus = remember { FocusRequester() }
    var keyStamp by remember { mutableIntStateOf(0) }
    var hudVisible by remember { mutableStateOf(true) }
    var qualityOpen by remember { mutableStateOf(false) }
    LaunchedEffect(keyStamp, playing, qualityOpen) {
        hudVisible = true
        if (playing && !qualityOpen) {
            delay(HUD_HIDE_MS)
            hudVisible = false
        }
    }
    LaunchedEffect(Unit) { runCatching { playFocus.requestFocus() } }
    val hudAlpha by animateFloatAsState(if (hudVisible) 1f else 0f)
    val togglePlay = { if (player.isPlaying) player.pause() else player.play() }
    Box(
        Modifier.fillMaxSize()
            .onPreviewKeyEvent { e -> onHudKey(e, hudVisible, togglePlay) { keyStamp++ } }
            .trapAllFocusExit()
            .focusGroup(),
    ) {
        val scrim = VideoChrome.Scrim
        Box(
            Modifier.align(Alignment.TopStart).fillMaxWidth().graphicsLayer { alpha = hudAlpha }
                .background(Brush.verticalGradient(listOf(scrim.copy(alpha = 0.85f), scrim.copy(alpha = 0f)))),
        ) {
            TrailerTitle(title, Modifier.padding(horizontal = spacing.tvSafeHorizontal, vertical = spacing.xxl))
        }
        TrailerControls(
            player, playing, loading, playingHeight(qualities, maxHeight).takeIf { qualities.size > 1 },
            playFocus, qualityFocus, togglePlay, onOpenQuality = { qualityOpen = true },
            modifier = Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = hudAlpha }
                .background(Brush.verticalGradient(listOf(scrim.copy(alpha = 0f), scrim.copy(alpha = 0.9f)))),
        )
    }
    if (qualityOpen) {
        TrailerQualityPanel(qualities, playingHeight(qualities, maxHeight)) { chosen ->
            qualityOpen = false
            chosen?.let(onQuality)
            runCatching { qualityFocus.requestFocus() }
        }
    }
}

/** The bottom of the HUD: the seek row, then play / pause and (when there is a choice) the Quality pill. */
@Composable
private fun TrailerControls(
    player: ExoPlayer,
    playing: Boolean,
    loading: Boolean,
    playingHeight: Int?,
    playFocus: FocusRequester,
    qualityFocus: FocusRequester,
    togglePlay: () -> Unit,
    onOpenQuality: () -> Unit,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier.padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.xxl, bottom = spacing.xxl),
        verticalArrangement = Arrangement.spacedBy(spacing.lg),
    ) {
        TrailerSeekRow(player)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            TrailerIconButton(if (playing) OwnTVIcon.PAUSE else OwnTVIcon.PLAY, loading, togglePlay, Modifier.focusRequester(playFocus))
            Spacer(Modifier.weight(1f))
            if (playingHeight != null) {
                PillButton(
                    text = stringResource(R.string.player_tool_quality) + stringResource(R.string.content_epg_bits_separator) +
                        stringResource(R.string.settings_video_quality_lines, playingHeight).westernDigits(),
                    onClick = onOpenQuality,
                    modifier = Modifier.focusRequester(qualityFocus),
                    translucent = true,
                )
            }
        }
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

@Composable
private fun TrailerTitle(title: String?, modifier: Modifier) {
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        MonoText(stringResource(R.string.home_trending_trailer), style = typography.meta, color = VideoChrome.InkMuted, maxLines = 1)
        if (!title.isNullOrBlank()) {
            MonoText(title, style = typography.title, color = VideoChrome.Ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Elapsed time, the bar and the length, left to right in every language like media time itself. */
@Composable
private fun TrailerSeekRow(player: ExoPlayer) {
    val spacing = MonoThemeTokens.spacing
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(player) {
        while (true) {
            positionMs = player.currentPosition.coerceAtLeast(0L)
            durationMs = player.duration.takeIf { it > 0L } ?: 0L
            bufferedMs = player.bufferedPosition.coerceAtLeast(0L)
            delay(POSITION_TICK_MS)
        }
    }
    val seek = { step: Long ->
        val target = (player.currentPosition + step).coerceIn(0L, (durationMs - 1_000L).coerceAtLeast(0L))
        player.seekTo(target)
        positionMs = target
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            TrailerTime(formatTimestamp(positionMs))
            TrailerSeekBar(positionMs, durationMs, bufferedMs, seek, Modifier.weight(1f))
            TrailerTime(formatTimestamp(durationMs))
        }
    }
}

@Composable
private fun TrailerTime(text: String) {
    MonoText(text.westernDigits(), style = MonoThemeTokens.typography.meta, color = VideoChrome.Ink, maxLines = 1)
}

/** The track: buffered ahead in a soft tint, played in the accent; focused it thickens and ◀ ▶ seek 10 s. */
@Composable
private fun TrailerSeekBar(positionMs: Long, durationMs: Long, bufferedMs: Long, onSeek: (Long) -> Unit, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val played = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs).coerceIn(played, 1f) else played
    Box(
        modifier.height(24.dp)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { onSeek(-SEEK_STEP_MS); true }
                    Key.DirectionRight -> { onSeek(SEEK_STEP_MS); true }
                    else -> false
                }
            }
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = Modifier.fillMaxWidth().height(if (focused) 8.dp else 4.dp).clip(CircleShape)
        Box(track.background(VideoChrome.Ink.copy(alpha = if (focused) 0.35f else 0.22f))) {
            Box(Modifier.fillMaxWidth(buffered).fillMaxHeight().background(VideoChrome.Ink.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxWidth(played).fillMaxHeight().background(if (focused) colors.focusFill else colors.accent))
        }
    }
}

/**
 * A round icon-only button (`shapes`: circle for icon-only buttons): the hero's fill, solid in focus.
 * [loading] swaps the icon for the app's stepped spinner, in the icon's colour and size.
 */
@Composable
private fun TrailerIconButton(icon: OwnTVIcon, loading: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier.size(56.dp).clip(CircleShape)
            .background(if (focused) colors.focusFill else colors.buttonFill)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (focused) colors.onFocus else VideoChrome.Ink
        if (loading) OwnTVSpinner(sizeDp = 24, color = ink) else OwnTVIcon(icon, ink, Modifier.size(24.dp), filled = true)
    }
}

/** The Quality side panel: every height the trailer offers, the playing one checked. Null on Back. */
@Composable
private fun TrailerQualityPanel(qualities: List<Int>, current: Int?, onDone: (Int?) -> Unit) {
    val focusCurrent = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.player_tool_quality),
        onBack = { onDone(null) },
        initialFocus = focusCurrent,
    ) {
        qualities.forEach { height ->
            MonoSidePanelItem(
                text = stringResource(R.string.settings_video_quality_lines, height).westernDigits(),
                onClick = { onDone(height) },
                checked = height == current,
                modifier = if (height == current) Modifier.focusRequester(focusCurrent) else Modifier,
            )
        }
    }
}

private fun inflateTrailerView(context: Context): PlayerView? = runCatching {
    (LayoutInflater.from(context).inflate(R.layout.trailer_player_view, null, false) as PlayerView).apply {
        useController = false
        isFocusable = false
        isFocusableInTouchMode = false
    }
}.getOrNull()

/** The default load control (tens of seconds buffered), not the hero's short pre-buffer: this plays to the end. */
private fun buildFullTrailerPlayer(context: Context): ExoPlayer {
    val audio = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build()
    return ExoPlayer.Builder(context)
        .setBandwidthMeter(DefaultBandwidthMeter.getSingletonInstance(context))
        .setAudioAttributes(audio, /* handleAudioFocus = */ true)
        .build()
}
