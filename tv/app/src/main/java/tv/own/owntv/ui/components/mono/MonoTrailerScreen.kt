package tv.own.owntv.ui.components.mono

import android.content.Context
import android.content.res.Resources
import android.util.Log
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.LayoutInflater
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.text.Cue
import androidx.media3.common.text.CueGroup
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.upstream.DefaultBandwidthMeter
import androidx.media3.ui.PlayerView
import java.util.Locale
import tv.own.owntv.R
import tv.own.owntv.core.metadata.TrailerKeys
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.player.Media3Playback
import tv.own.owntv.ui.components.mono.player.MonoPlayerCallbacks
import tv.own.owntv.ui.components.mono.player.MonoPlayerControls
import tv.own.owntv.ui.components.mono.player.MonoPlayerHud
import tv.own.owntv.ui.components.mono.player.MonoPlayerFeatures
import tv.own.owntv.ui.components.mono.player.MonoPlayerTracks
import tv.own.owntv.ui.components.mono.player.MonoTrackChoice
import tv.own.owntv.ui.components.mono.player.MonoTrackOption
import tv.own.owntv.ui.components.mono.player.VideoTier
import tv.own.owntv.ui.components.mono.player.videoTier
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.player.StyledSubtitleView
import tv.own.owntv.ui.shared.format.westernDigits

/** The trailer's default picture: the best stream up to 1080p, whatever the bandwidth guess. */
internal const val TRAILER_DEFAULT_MAX_HEIGHT = 1080

private const val TRAILER_LOG_TAG = "MonoTrailer"

/** What plays: the picture cap, the audio track and the caption. */
private data class TrailerChoice(val maxHeight: Int, val audioTrackId: String?, val caption: CaptionCandidate?)

/** The choice to go back to when the new one fails before it plays; [notify] is false for the start-up caption. */
private data class TrailerFallback(val choice: TrailerChoice, val notify: Boolean)

/**
 * One trailer playback: which key of the stored value plays (it may hold several, best first, see
 * [TrailerKeys]), the streams NewPipeExtractor listed for it, and the viewer's quality, audio and caption.
 * A choice that fails before its picture plays goes back to the one before, at the same position.
 */
@Stable
private class TrailerSession(
    val keys: List<String>,
    /** The highest picture this screen can show (1080, 1440 or 2160). */
    val ceiling: Int,
    private val prefs: TrailerCaptionPrefs,
    private val appLanguage: String,
) {
    var keyIndex by mutableIntStateOf(0)
    var streams by mutableStateOf<TrailerStreams?>(null)
    var maxHeight by mutableIntStateOf(TRAILER_DEFAULT_MAX_HEIGHT)
    var audioTrackId by mutableStateOf<String?>(null)
    var caption by mutableStateOf<CaptionCandidate?>(null)

    /** Where the next source starts: the position kept across a change. */
    var startAtMs = 0L

    var fallback by mutableStateOf<TrailerFallback?>(null)
        private set

    /** Bumped to start the same source again (after a fallback whose streams equal the ones before). */
    var attempt by mutableIntStateOf(0)
        private set

    private fun current() = TrailerChoice(maxHeight, audioTrackId, caption)

    private fun change(positionMs: Long, apply: () -> Unit) {
        if (fallback == null) fallback = TrailerFallback(current(), notify = true)
        startAtMs = positionMs
        apply()
    }

    fun chooseQuality(height: Int, positionMs: Long) {
        if (height != maxHeight) change(positionMs) { maxHeight = height }
    }

    fun chooseAudio(trackId: String, positionMs: Long) {
        if (trackId != audioTrackId) change(positionMs) { audioTrackId = trackId }
    }

    /** A caption or Off, remembered for every later trailer. */
    fun chooseCaption(chosen: CaptionCandidate?, positionMs: Long) {
        prefs.write(chosen?.let { CaptionPreference.Language(it.languageTag) } ?: CaptionPreference.Off)
        if (chosen != caption) change(positionMs) { caption = chosen }
    }

    /** The chosen picture plays: nothing to fall back to any more. */
    fun onReady() {
        fallback = null
    }

    /**
     * The source failed at [positionMs]. A new choice goes back to the one before, there, and is returned
     * (with what it went back to); any other failure skips to the next key as before (null).
     */
    fun onSourceError(positionMs: Long): Pair<TrailerChoice, TrailerFallback>? {
        val back = fallback ?: run { skipKey(); return null }
        val failed = current()
        fallback = null
        startAtMs = positionMs
        maxHeight = back.choice.maxHeight
        audioTrackId = back.choice.audioTrackId
        caption = back.choice.caption
        attempt++
        return failed to back
    }

    /** Reads the keys from [keyIndex] on until one has playable streams; false when none has. */
    suspend fun load(): Boolean {
        while (keyIndex <= keys.lastIndex) {
            val found = YouTubeStreamResolver.streams(keys[keyIndex])
            if (found != null && selectTrailerForHeight(found, maxHeight, ceiling = ceiling) != null) {
                audioTrackId = defaultAudioTrackId(found)
                caption = pickCaption(found.captions, prefs.read(), appLanguage)
                // A caption that will not load must not cost the trailer: it falls back to none, quietly.
                if (caption != null) fallback = TrailerFallback(current().copy(caption = null), notify = false)
                streams = found
                return true
            }
            if (found != null) Log.w(TRAILER_LOG_TAG, "trailer key ${keys[keyIndex]}: no playable stream")
            keyIndex++
        }
        return false
    }

    /** The playing key failed: drop its cached streams and go on with the next key from its start. */
    fun skipKey() {
        keys.getOrNull(keyIndex)?.let {
            Log.w(TRAILER_LOG_TAG, "trailer key $it failed to play (${keyIndex + 1} of ${keys.size})")
            YouTubeStreamResolver.evict(it)
        }
        startAtMs = 0L
        keyIndex++
        streams = null
        fallback = null
    }
}

/**
 * The trailer, full screen in the app's own Media3 player: streams from [YouTubeStreamResolver]
 * (NewPipeExtractor, the same source as the hero's background trailer), the best picture up to 1080p by
 * default (up to the screen's own height when chosen), YouTube's captions and audio tracks, and the app's
 * shared [MonoPlayerControls] with the trailer's buttons. Back, one step a press: a side panel closes
 * (its own window), shown controls hide, then [onExit] ([MonoPlayerHud.back]). When no key of [videoKey]
 * can be played, [onFailed] runs instead (the caller says so and closes); there is no embed.
 */
@Composable
fun MonoTrailerScreen(videoKey: String, title: String?, onFailed: () -> Unit, onExit: () -> Unit) {
    val context = LocalContext.current
    // The language the app's text is shown in (the in-app choice, which LocalResources carries).
    val res = LocalResources.current
    val appLocale = res.configuration.locales[0]
    val session = remember(videoKey) {
        TrailerSession(
            keys = TrailerKeys.split(videoKey).ifEmpty { listOf(videoKey) },
            ceiling = displayCeiling(context),
            prefs = TrailerCaptionPrefs(context),
            appLanguage = appLocale.language,
        )
    }
    val latestFailed by rememberUpdatedState(onFailed)
    val latestExit by rememberUpdatedState(onExit)
    val playerView = remember { inflateTrailerView(context) }
    val player = remember { buildFullTrailerPlayer(context) }
    val playback = remember(player) { Media3Playback(player) }
    var playing by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(true) }
    var cues by remember { mutableStateOf<List<Cue>>(emptyList()) }
    val toast = rememberInAppToast()

    TrailerSources(session, player) { latestFailed() }
    val qualities = session.streams?.let { offeredQualities(trailerQualities(it, session.ceiling)) }.orEmpty()
    val tracks = remember(session.streams, session.maxHeight, session.audioTrackId, session.caption, qualities, res, appLocale) {
        trailerTracks(session, qualities, res, appLocale)
    }
    BindTrailerPlayer(
        player, playerView,
        onError = {
            val (failed, back) = session.onSourceError(player.currentPosition.coerceAtLeast(0L)) ?: return@BindTrailerPlayer
            if (back.notify) fallbackNotice(res, qualities, failed, back)?.let { toast.show(it, kind = ToastKind.ERROR) }
        },
        onCues = { cues = it },
        onState = { state ->
            buffering = state == Player.STATE_BUFFERING || state == Player.STATE_IDLE
            if (state == Player.STATE_READY) session.onReady()
            if (state == Player.STATE_ENDED) latestExit()
        },
    ) { playing = it }
    PauseWhenStopped(player)

    val hud = remember { MonoPlayerHud() }
    TrailerStage(playerView, cues, onBack = { hud.back(latestExit) }) {
        MonoPlayerControls(
            playback = playback,
            playing = playing,
            loading = session.streams == null || buffering,
            eyebrow = stringResource(R.string.home_trending_trailer),
            title = title,
            features = TRAILER_FEATURES,
            tracks = tracks,
            callbacks = trailerCallbacks(session, player),
            hud = hud,
        ) { clearance -> MonoToast(toast, bottomClearance = clearance) }
    }
}

/**
 * Its own window over everything, video unclipped (see the hero trailer), the captions in the app's one
 * subtitle renderer and look (Settings → Subtitle appearance, so trailers match films), then [controls].
 */
@Composable
private fun TrailerStage(playerView: PlayerView?, cues: List<Cue>, onBack: () -> Unit, controls: @Composable () -> Unit) {
    // Back reaches the player only here (the window's dismiss request), so one press is one step.
    OwnTVPopup(onDismissRequest = onBack, stageLayout = true, stageScaled = false) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            playerView?.let { view -> AndroidView(factory = { view }, modifier = Modifier.fillMaxSize()) }
            StyledSubtitleView(cues = cues, modifier = Modifier.fillMaxSize())
            controls()
        }
    }
}

/**
 * Lists the streams (each key in turn; [onNoKey] when none plays), then puts the chosen picture, audio
 * and caption on [player] from the session's start position whenever one of them changes.
 */
@Composable
private fun TrailerSources(session: TrailerSession, player: ExoPlayer, onNoKey: () -> Unit) {
    LaunchedEffect(session.streams == null) {
        if (session.streams == null && !session.load()) onNoKey()
    }
    val trailer = remember(session.streams, session.maxHeight, session.audioTrackId) {
        session.streams?.let { selectTrailerForHeight(it, session.maxHeight, session.audioTrackId, session.ceiling) }
    }
    LaunchedEffect(trailer, session.caption, session.attempt) {
        val source = trailer?.let { buildTrailerMediaSource(it, session.caption) } ?: return@LaunchedEffect
        player.setMediaSource(source, session.startAtMs)
        player.prepare()
        player.playWhenReady = true
    }
}

/** The trailer's buttons: Start over, Subtitles (with Subtitle style), Audio and Quality (each only when there is a choice). */
private val TRAILER_FEATURES = MonoPlayerFeatures(startOver = true, subtitles = true, audio = true, quality = true, subtitleStyle = true)

/** The lowest picture the Quality panel offers. */
internal const val TRAILER_MIN_OFFERED_HEIGHT = 480

/** The heights the Quality panel offers: 480p and up; a trailer with nothing that high keeps its best one. */
internal fun offeredQualities(qualities: List<Int>): List<Int> =
    qualities.filter { it >= TRAILER_MIN_OFFERED_HEIGHT }.ifEmpty { qualities.take(1) }

private fun trailerCallbacks(session: TrailerSession, player: ExoPlayer): MonoPlayerCallbacks {
    fun position() = player.currentPosition.coerceAtLeast(0L)
    return MonoPlayerCallbacks(
        onStartOver = { player.seekTo(0L); player.play() },
        onSubtitle = { id -> session.chooseCaption(session.streams?.captions?.firstOrNull { captionId(it) == id }, position()) },
        onAudio = { id -> session.chooseAudio(id, position()) },
        onQuality = { id -> id.toIntOrNull()?.let { session.chooseQuality(it, position()) } },
    )
}

/** The toast for a choice that did not play: the quality gone back to, or that the last choice failed. */
private fun fallbackNotice(res: Resources, qualities: List<Int>, failed: TrailerChoice, back: TrailerFallback): String? =
    if (failed.maxHeight != back.choice.maxHeight) {
        playingHeight(qualities, back.choice.maxHeight)?.let { h ->
            res.getString(R.string.trailer_quality_fallback, res.getString(R.string.settings_video_quality_lines, h)).westernDigits()
        }
    } else {
        res.getString(R.string.trailer_choice_fallback)
    }

/** The pickers' rows, named in the app's language: caption and audio languages, heights with their tier. */
private fun trailerTracks(session: TrailerSession, qualities: List<Int>, res: Resources, appLocale: Locale): MonoPlayerTracks {
    val streams = session.streams ?: return MonoPlayerTracks()
    val captions = streams.captions.map { c ->
        val name = languageName(c.languageTag, appLocale) ?: c.languageTag
        MonoTrackOption(captionId(c), if (c.autoGenerated) res.getString(R.string.trailer_caption_auto, name) else name)
    }
    val audio = trailerAudioTracks(streams).mapIndexed { i, t ->
        val name = t.language?.let { languageName(it, appLocale) } ?: t.name
            ?: res.getString(R.string.player_audio_track_number, i + 1).westernDigits()
        MonoTrackOption(t.id, if (t.original) res.getString(R.string.trailer_audio_original, name) else name)
    }
    // Every height with its tier as the app's badge, SD included (spec §2: the picker names every choice).
    val quality = qualities.map { h ->
        MonoTrackOption(h.toString(), res.getString(R.string.settings_video_quality_lines, h).westernDigits(), res.getString(videoTier(h).labelRes()))
    }
    return MonoPlayerTracks(
        subtitles = MonoTrackChoice(captions, session.caption?.let(::captionId)),
        audio = MonoTrackChoice(audio, session.audioTrackId),
        quality = MonoTrackChoice(quality, playingHeight(qualities, session.maxHeight)?.toString()),
    )
}

private fun VideoTier.labelRes(): Int = when (this) {
    VideoTier.UHD_4K -> R.string.player_tier_4k
    VideoTier.QHD -> R.string.player_tier_qhd
    VideoTier.FHD -> R.string.player_tier_fhd
    VideoTier.HD -> R.string.player_tier_hd
    VideoTier.SD -> R.string.player_tier_sd
}

/** A language tag's name in the app's language ("de" -> "Deutsch" in German, "German" in English). */
private fun languageName(tag: String, appLocale: Locale): String? =
    Locale.forLanguageTag(tag).getDisplayName(appLocale).takeIf { it.isNotBlank() && it != tag }
        ?.replaceFirstChar { it.titlecase(appLocale) }

/** The highest picture worth offering on this screen: 2160 on a 4K mode, 1440 on QHD, else 1080. */
private fun displayCeiling(context: Context): Int {
    val display = context.getSystemService(DisplayManager::class.java)?.getDisplay(Display.DEFAULT_DISPLAY)
    val height = display?.mode?.let { minOf(it.physicalHeight, it.physicalWidth) } ?: 0
    return when {
        height >= MAX_TRAILER_HEIGHT_UHD -> MAX_TRAILER_HEIGHT_UHD
        height >= 1440 -> 1440
        else -> TRAILER_DEFAULT_MAX_HEIGHT
    }
}

/** Puts [player] on [playerView] for as long as it is shown, reports its state, and releases it after. */
@Composable
private fun BindTrailerPlayer(
    player: ExoPlayer,
    playerView: PlayerView?,
    onError: () -> Unit,
    onState: (Int) -> Unit,
    onCues: (List<Cue>) -> Unit,
    onPlaying: (Boolean) -> Unit,
) {
    val latestError by rememberUpdatedState(onError)
    val latestState by rememberUpdatedState(onState)
    val latestPlaying by rememberUpdatedState(onPlaying)
    val latestCues by rememberUpdatedState(onCues)
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) = latestState(playbackState)

            override fun onPlayerError(error: PlaybackException) {
                Log.w(TRAILER_LOG_TAG, "trailer playback failed: ${error.errorCodeName}: ${error.cause?.javaClass?.simpleName}")
                latestError()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) = latestPlaying(isPlaying)

            override fun onCues(cueGroup: CueGroup) = latestCues(cueGroup.cues)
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

private fun inflateTrailerView(context: Context): PlayerView? = runCatching {
    (LayoutInflater.from(context).inflate(R.layout.trailer_player_view, null, false) as PlayerView).apply {
        useController = false
        // Captions are drawn by the app's own styled renderer over the video, not by the view's.
        subtitleView?.visibility = android.view.View.GONE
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
