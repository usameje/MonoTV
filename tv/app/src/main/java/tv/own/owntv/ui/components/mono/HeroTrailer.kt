package tv.own.owntv.ui.components.mono

import android.content.Context
import android.view.LayoutInflater
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.metadata.TrailerKeys

/** How long the focused hero holds its still backdrop before the inline trailer starts. */
private const val HERO_TRAILER_DELAY_MS = 3_000L

/**
 * Native Media3 ExoPlayer inline Hero trailer backed by [YouTubeStreamResolver].
 *
 * Lazily waits [HERO_TRAILER_DELAY_MS] while [armed] and the lifecycle is resumed, resolves the
 * first playable stream from [videoKey], and renders inside a non-focusable `TextureView`
 * [PlayerView]. Keeps the still backdrop covering the view via [onVideoVisibleChanged] until
 * ExoPlayer fires `onRenderedFirstFrame`, then falls back silently on end, error, focus exit,
 * slide change, or lifecycle pause/stop.
 */
@Composable
fun HeroTrailer(
    videoKey: String,
    armed: Boolean,
    resetToken: Int = 0,
    onVideoVisibleChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val keys = remember(videoKey) { TrailerKeys.split(videoKey) }
    val latestOnVisible by rememberUpdatedState(onVideoVisibleChanged)
    var attemptIndex by remember(videoKey, resetToken, armed) { mutableIntStateOf(0) }
    var resolved by remember(videoKey, resetToken, armed) { mutableStateOf<ResolvedTrailer?>(null) }
    var finished by remember(videoKey, resetToken, armed) { mutableStateOf(false) }
    val lifecycleResumed = rememberIsLifecycleResumed {
        resolved = null
        latestOnVisible(false)
    }

    val active = armed && lifecycleResumed && !finished && keys.isNotEmpty()
    LaunchedEffect(active, videoKey, resetToken, attemptIndex) {
        if (!active) {
            resolved = null
            latestOnVisible(false)
            return@LaunchedEffect
        }
        if (attemptIndex == 0) delay(HERO_TRAILER_DELAY_MS)
        if (attemptIndex > keys.lastIndex) {
            resolved = null
            finished = true
            latestOnVisible(false)
            return@LaunchedEffect
        }
        val candidate = YouTubeStreamResolver.resolve(keys[attemptIndex])
        if (candidate != null) resolved = candidate else attemptIndex += 1
    }

    val activeTrailer = resolved.takeIf { active } ?: return
    HeroTrailerPlayer(
        trailer = activeTrailer,
        onFirstFrame = { latestOnVisible(true) },
        onEnded = {
            latestOnVisible(false)
            resolved = null
            finished = true
        },
        onError = {
            YouTubeStreamResolver.evict(activeTrailer.videoId)
            latestOnVisible(false)
            resolved = null
            attemptIndex += 1
        },
        onTeardown = { latestOnVisible(false) },
        modifier = modifier,
    )
}

@Composable
private fun rememberIsLifecycleResumed(onPausedOrStopped: () -> Unit): Boolean {
    val lifecycleOwner = LocalLifecycleOwner.current
    val latestOnPaused by rememberUpdatedState(onPausedOrStopped)
    var resumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> resumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    resumed = false
                    latestOnPaused()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            latestOnPaused()
        }
    }
    return resumed
}

@Composable
private fun HeroTrailerPlayer(
    trailer: ResolvedTrailer,
    onFirstFrame: () -> Unit,
    onEnded: () -> Unit,
    onError: () -> Unit,
    onTeardown: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val latestFirstFrame by rememberUpdatedState(onFirstFrame)
    val latestEnded by rememberUpdatedState(onEnded)
    val latestError by rememberUpdatedState(onError)
    val latestTeardown by rememberUpdatedState(onTeardown)
    val playerView = remember(trailer) { inflateTrailerPlayerView(context) } ?: return
    val exoPlayer = remember(trailer) { buildTrailerPlayer(context, trailer) } ?: return

    DisposableEffect(trailer) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                latestFirstFrame()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) latestEnded()
            }

            override fun onPlayerError(error: PlaybackException) {
                latestError()
            }
        }
        exoPlayer.addListener(listener)
        playerView.player = exoPlayer
        exoPlayer.prepare()
        onDispose {
            latestTeardown()
            exoPlayer.removeListener(listener)
            playerView.player = null
            runCatching { exoPlayer.stop() }
            runCatching { exoPlayer.release() }
        }
    }
    AndroidView(factory = { playerView }, modifier = modifier)
}

private fun inflateTrailerPlayerView(context: Context): PlayerView? = runCatching {
    val view = LayoutInflater.from(context)
        .inflate(R.layout.hero_trailer_player_view, null, false) as PlayerView
    view.apply {
        useController = false
        isFocusable = false
        isFocusableInTouchMode = false
        descendantFocusability = android.view.ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
}.getOrNull()

private fun buildTrailerPlayer(context: Context, trailer: ResolvedTrailer): ExoPlayer? = runCatching {
    val dataSourceFactory = OkHttpDataSource.Factory(YouTubeStreamResolver.trailerHttpClient)
    val mediaSource = buildTrailerMediaSource(dataSourceFactory, trailer)
    ExoPlayer.Builder(context).build().apply {
        volume = 1f
        repeatMode = Player.REPEAT_MODE_OFF
        playWhenReady = true
        setMediaSource(mediaSource)
    }
}.getOrNull()

private fun buildTrailerMediaSource(
    dataSourceFactory: OkHttpDataSource.Factory,
    trailer: ResolvedTrailer,
): MediaSource {
    val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
    val videoSource = progressiveFactory.createMediaSource(MediaItem.fromUri(trailer.videoUrl))
    val audioUrl = trailer.audioUrl ?: return videoSource
    val audioSource = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUrl))
    return MergingMediaSource(true, videoSource, audioSource)
}
