package tv.own.owntv.ui.components.mono

import android.content.Context
import android.net.Uri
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
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.metadata.TrailerKeys

/** Debounce before hitting YouTube so rapid Left/Right browsing skips resolution. */
private const val HERO_TRAILER_DEBOUNCE_MS = 350L

/** Total dwell time on the slide before audio + video cross-reveal over the still backdrop. */
private const val HERO_TRAILER_DWELL_MS = 3_000L

/** LoadControl buffer targets tuned for 3s dwell pre-buffering without exhausting Fire TV RAM. */
private const val HERO_MIN_BUFFER_MS = 15_000
private const val HERO_MAX_BUFFER_MS = 30_000
private const val HERO_BUFFER_FOR_PLAYBACK_MS = 2_500
private const val HERO_BUFFER_AFTER_REBUFFER_MS = 4_000

/** Bounded Range chunk size (2 MB) that completes before YouTube's googlevideo.com throttle kicks in. */
internal const val YOUTUBE_CHUNK_SIZE_BYTES = 2L * 1024L * 1024L
private const val HTTP_RANGE_NOT_SATISFIABLE = 416

/**
 * Native Media3 ExoPlayer inline Hero trailer backed by [YouTubeStreamResolver].
 *
 * Pipelines stream resolution (after [HERO_TRAILER_DEBOUNCE_MS]) and silent ExoPlayer pre-buffering
 * (`playWhenReady = false`, `volume = 0f`) in parallel with the [HERO_TRAILER_DWELL_MS] slide hold.
 * Audio + video start crisply as soon as both the 3s dwell elapses and the player is ready with a
 * verified audio track, cross-revealing via [onVideoVisibleChanged] on `onRenderedFirstFrame`.
 */
@Composable
fun HeroTrailer(
    videoKey: String,
    armed: Boolean,
    resetToken: Int = 0,
    onVideoVisibleChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val bandwidthMeter = remember(context) { DefaultBandwidthMeter.getSingletonInstance(context) }
    val keys = remember(videoKey) { TrailerKeys.split(videoKey) }
    val latestOnVisible by rememberUpdatedState(onVideoVisibleChanged)
    var attemptIndex by remember(videoKey, resetToken, armed) { mutableIntStateOf(0) }
    var resolved by remember(videoKey, resetToken, armed) { mutableStateOf<ResolvedTrailer?>(null) }
    var finished by remember(videoKey, resetToken, armed) { mutableStateOf(false) }
    var dwellElapsed by remember(videoKey, resetToken, armed) { mutableStateOf(false) }
    val lifecycleResumed = rememberIsLifecycleResumed {
        resolved = null
        dwellElapsed = false
        latestOnVisible(false)
    }

    val active = armed && lifecycleResumed && !finished && keys.isNotEmpty()
    LaunchedEffect(active, videoKey, resetToken) {
        dwellElapsed = false
        if (!active) {
            latestOnVisible(false)
            return@LaunchedEffect
        }
        delay(HERO_TRAILER_DWELL_MS)
        dwellElapsed = true
    }
    LaunchedEffect(active, videoKey, resetToken, attemptIndex) {
        if (!active) {
            resolved = null
            latestOnVisible(false)
            return@LaunchedEffect
        }
        if (attemptIndex == 0) delay(HERO_TRAILER_DEBOUNCE_MS)
        if (attemptIndex > keys.lastIndex) {
            resolved = null
            finished = true
            latestOnVisible(false)
            return@LaunchedEffect
        }
        val candidate = YouTubeStreamResolver.resolve(
            videoId = keys[attemptIndex],
            estimatedBitrateBps = bandwidthMeter.bitrateEstimate,
        )
        if (candidate != null) resolved = candidate else attemptIndex += 1
    }

    val activeTrailer = resolved.takeIf { active } ?: return
    HeroTrailerPlayer(
        trailer = activeTrailer,
        playbackAllowed = dwellElapsed && active,
        onFirstFrame = { latestOnVisible(true) },
        onEnded = { latestOnVisible(false); resolved = null; finished = true },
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
    playbackAllowed: Boolean,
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
    var playerReady by remember(trailer) { mutableStateOf(false) }
    var playbackStarted by remember(trailer) { mutableStateOf(false) }
    var firstFrameRendered by remember(trailer) { mutableStateOf(false) }

    LaunchedEffect(exoPlayer, playbackAllowed, playerReady) {
        if (!playbackAllowed) {
            exoPlayer.volume = 0f
            exoPlayer.playWhenReady = false
        } else if (playerReady && !playbackStarted) {
            playbackStarted = true
            exoPlayer.volume = 1f
            exoPlayer.playWhenReady = true
            if (firstFrameRendered) latestFirstFrame()
        }
    }
    DisposableEffect(trailer) {
        val listener = createTrailerListener(
            exoPlayer = exoPlayer,
            onFirstFrame = {
                firstFrameRendered = true
                if (playbackStarted) latestFirstFrame()
            },
            onReady = { playerReady = true },
            onEnded = { latestEnded() },
            onError = { latestError() },
        )
        exoPlayer.addListener(listener)
        playerView.player = exoPlayer
        exoPlayer.prepare()
        onDispose {
            latestTeardown()
            releaseTrailerPlayer(exoPlayer, playerView, listener)
        }
    }
    AndroidView(factory = { playerView }, modifier = modifier)
}

private fun createTrailerListener(
    exoPlayer: ExoPlayer,
    onFirstFrame: () -> Unit,
    onReady: () -> Unit,
    onEnded: () -> Unit,
    onError: () -> Unit,
): Player.Listener = object : Player.Listener {
    override fun onRenderedFirstFrame() = onFirstFrame()

    override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
            Player.STATE_READY -> if (hasSelectedAudioTrack(exoPlayer.currentTracks)) onReady() else onError()
            Player.STATE_ENDED -> onEnded()
            else -> Unit
        }
    }

    override fun onPlayerError(error: PlaybackException) = onError()
}

private fun releaseTrailerPlayer(
    exoPlayer: ExoPlayer,
    playerView: PlayerView,
    listener: Player.Listener,
) {
    exoPlayer.removeListener(listener)
    playerView.player = null
    runCatching { exoPlayer.volume = 0f }
    runCatching { exoPlayer.playWhenReady = false }
    runCatching { exoPlayer.stop() }
    runCatching { exoPlayer.release() }
}

private fun hasSelectedAudioTrack(tracks: Tracks): Boolean =
    tracks.groups.any { it.type == C.TRACK_TYPE_AUDIO && it.isSelected }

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

private fun buildTrailerLoadControl(): DefaultLoadControl =
    DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            /* minBufferMs = */ HERO_MIN_BUFFER_MS,
            /* maxBufferMs = */ HERO_MAX_BUFFER_MS,
            /* bufferForPlaybackMs = */ HERO_BUFFER_FOR_PLAYBACK_MS,
            /* bufferForPlaybackAfterRebufferMs = */ HERO_BUFFER_AFTER_REBUFFER_MS,
        )
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

private fun buildTrailerPlayer(context: Context, trailer: ResolvedTrailer): ExoPlayer? = runCatching {
    val bandwidthMeter = DefaultBandwidthMeter.getSingletonInstance(context)
    val upstreamFactory = OkHttpDataSource.Factory(YouTubeStreamResolver.trailerHttpClient)
    val dataSourceFactory = ChunkedYouTubeDataSource.Factory(upstreamFactory)
    val mediaSource = buildTrailerMediaSource(dataSourceFactory, trailer) ?: return null
    val audioAttributes = AudioAttributes.Builder()
        .setUsage(C.USAGE_MEDIA)
        .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
        .build()
    ExoPlayer.Builder(context)
        .setBandwidthMeter(bandwidthMeter)
        .setLoadControl(buildTrailerLoadControl())
        .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
        .build()
        .apply {
            trackSelectionParameters = trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .build()
            volume = 0f
            repeatMode = Player.REPEAT_MODE_OFF
            playWhenReady = false
            setMediaSource(mediaSource)
        }
}.getOrNull()

private fun buildTrailerMediaSource(
    dataSourceFactory: DataSource.Factory,
    trailer: ResolvedTrailer,
): MediaSource? {
    val progressiveFactory = ProgressiveMediaSource.Factory(dataSourceFactory)
    val videoSource = progressiveFactory.createMediaSource(MediaItem.fromUri(trailer.videoUrl))
    val audioUrl = trailer.audioUrl?.takeIf { it.isNotBlank() }
    if (audioUrl == null) {
        return if (trailer.isMuxed) videoSource else null
    }
    val audioSource = progressiveFactory.createMediaSource(MediaItem.fromUri(audioUrl))
    return MergingMediaSource(true, true, videoSource, audioSource)
}

internal fun isGoogleVideoHost(host: String?): Boolean {
    val normalized = host?.lowercase().orEmpty()
    return normalized == "googlevideo.com" || normalized.endsWith(".googlevideo.com")
}

internal fun computeNextChunkLength(
    position: Long,
    remainingRequestLength: Long,
    totalResourceLength: Long,
    chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
): Long {
    var target = chunkSizeBytes
    if (remainingRequestLength != C.LENGTH_UNSET.toLong()) {
        if (remainingRequestLength <= 0L) return 0L
        target = minOf(target, remainingRequestLength)
    }
    if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
        val remainingInResource = totalResourceLength - position
        if (remainingInResource <= 0L) return 0L
        target = minOf(target, remainingInResource)
    }
    return target
}

internal fun parseContentRangeTotalLength(contentRangeHeader: String?): Long {
    if (contentRangeHeader.isNullOrBlank()) return C.LENGTH_UNSET.toLong()
    val slash = contentRangeHeader.lastIndexOf('/')
    if (slash < 0 || slash == contentRangeHeader.lastIndex) return C.LENGTH_UNSET.toLong()
    val total = contentRangeHeader.substring(slash + 1).trim().toLongOrNull() ?: return C.LENGTH_UNSET.toLong()
    return if (total > 0L) total else C.LENGTH_UNSET.toLong()
}

/**
 * Splits YouTube `googlevideo.com` progressive reads into bounded HTTP Range chunks so each
 * request completes before YouTube's per-request throttle kicks in (NewPipe / SmartTube pattern).
 */
private class ChunkedYouTubeDataSource(
    private val upstream: DataSource,
    private val chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
) : DataSource {

    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSizeBytes: Long = YOUTUBE_CHUNK_SIZE_BYTES,
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource =
            ChunkedYouTubeDataSource(upstreamFactory.createDataSource(), chunkSizeBytes)
    }

    private var baseDataSpec: DataSpec? = null
    private var currentPosition = 0L
    private var remainingRequestLength = C.LENGTH_UNSET.toLong()
    private var totalResourceLength = C.LENGTH_UNSET.toLong()
    private var lastChunkRequested = 0L
    private var lastChunkOpened = 0L
    private var chunking = false
    private var upstreamOpened = false

    override fun addTransferListener(transferListener: TransferListener) {
        upstream.addTransferListener(transferListener)
    }

    override fun open(dataSpec: DataSpec): Long {
        baseDataSpec = dataSpec
        currentPosition = dataSpec.position
        remainingRequestLength = dataSpec.length
        totalResourceLength = C.LENGTH_UNSET.toLong()
        chunking = isGoogleVideoHost(dataSpec.uri.host)
        if (!chunking) {
            val opened = upstream.open(dataSpec)
            upstreamOpened = true
            return opened
        }
        val opened = openNextChunk()
        if (opened <= 0L) return 0L
        val contentRange = upstream.responseHeaders.entries
            .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
            ?.value?.firstOrNull()
        totalResourceLength = parseContentRangeTotalLength(contentRange)
        if (totalResourceLength == C.LENGTH_UNSET.toLong() && opened > lastChunkRequested) {
            chunking = false
            return opened
        }
        return resolveOpenedLength(dataSpec, opened)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (!chunking) return upstream.read(buffer, offset, length)
        while (true) {
            val bytesRead = upstream.read(buffer, offset, length)
            if (bytesRead != C.RESULT_END_OF_INPUT) {
                currentPosition += bytesRead
                if (remainingRequestLength != C.LENGTH_UNSET.toLong()) remainingRequestLength -= bytesRead
                return bytesRead
            }
            if (lastChunkOpened != C.LENGTH_UNSET.toLong() && lastChunkOpened < lastChunkRequested) {
                return C.RESULT_END_OF_INPUT
            }
            closeUpstreamSilently()
            if (openNextChunkSafely() <= 0L) return C.RESULT_END_OF_INPUT
        }
    }

    override fun getUri(): Uri? = upstream.uri ?: baseDataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        closeUpstreamSilently()
        baseDataSpec = null
        chunking = false
    }

    private fun resolveOpenedLength(dataSpec: DataSpec, opened: Long): Long {
        if (totalResourceLength != C.LENGTH_UNSET.toLong()) {
            val remainingInResource = (totalResourceLength - dataSpec.position).coerceAtLeast(0L)
            return if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
                minOf(dataSpec.length, remainingInResource)
            } else {
                remainingInResource
            }
        }
        return if (opened < lastChunkRequested) opened else dataSpec.length
    }

    private fun openNextChunk(): Long {
        val base = baseDataSpec ?: return 0L
        val nextLen = computeNextChunkLength(
            position = currentPosition,
            remainingRequestLength = remainingRequestLength,
            totalResourceLength = totalResourceLength,
            chunkSizeBytes = chunkSizeBytes,
        )
        if (nextLen <= 0L) return 0L
        val chunkSpec = base.buildUpon().setPosition(currentPosition).setLength(nextLen).build()
        lastChunkRequested = nextLen
        val opened = upstream.open(chunkSpec)
        upstreamOpened = true
        lastChunkOpened = opened
        return opened
    }

    private fun openNextChunkSafely(): Long = try {
        openNextChunk()
    } catch (e: HttpDataSource.InvalidResponseCodeException) {
        if (e.responseCode == HTTP_RANGE_NOT_SATISFIABLE) 0L else throw e
    } catch (e: DataSourceException) {
        if (e.reason == DataSourceException.POSITION_OUT_OF_RANGE) 0L else throw e
    }

    private fun closeUpstreamSilently() {
        if (!upstreamOpened) return
        try {
            upstream.close()
        } finally {
            upstreamOpened = false
        }
    }
}
