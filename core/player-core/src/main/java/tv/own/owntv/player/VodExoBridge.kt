package tv.own.owntv.player

import android.graphics.Bitmap
import androidx.media3.common.text.Cue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import tv.own.owntv.player.MpvFailurePolicy.reachedEnd

/**
 * Mirrors [ExoSubtitleEngine] callbacks and heartbeat position ticks into [OwnTVPlayer]'s public
 * playback StateFlows, track lists, and end-of-item / error routing.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VodExoBridge(
    private val scope: CoroutineScope,
    private val isPlaying: MutableStateFlow<Boolean>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val position: MutableStateFlow<Long>,
    private val duration: MutableStateFlow<Long>,
    private val bufferedMs: MutableStateFlow<Long>,
    private val currentMeta: StateFlow<MediaMeta>,
    private val videoRes: MutableStateFlow<String?>,
    private val videoFps: MutableStateFlow<Float?>,
    private val audioCount: MutableStateFlow<Int>,
    private val subCount: MutableStateFlow<Int>,
    private val audioOnly: StateFlow<Boolean>,
    private val audioOnlyMedia: MutableStateFlow<Boolean>,
    private val audioTrackList: MutableStateFlow<List<TrackOption>>,
    private val subTrackList: MutableStateFlow<List<TrackOption>>,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val isLiveContent: () -> Boolean,
    private val loadGeneration: () -> Int,
    private val exoActive: () -> Boolean,
    private val itemEngineAllowsHandover: () -> Boolean,
    private val mpvFailureBeforeFallback: () -> PlaybackFailure?,
    private val activeLocalFile: () -> String?,
    private val markLocalExoStarted: () -> Unit,
    private val setLastVideoHeightPx: (Int) -> Unit,
    private val resetConsecutiveHardResets: () -> Unit,
    private val updateAspect: () -> Unit,
    private val resolutionLabel: (Int, Int) -> String?,
    private val updateStreamChips: () -> Unit,
    private val setFreezeFrame: (Bitmap?) -> Unit,
    private val onVodFileLoaded: () -> Unit,
    private val applyRememberedTracks: () -> Unit,
    private val onExoVideoQualities: (List<Int>) -> Unit,
    private val emitPositionDuration: () -> Unit,
    private val deactivateExo: () -> Unit,
    private val fallbackToMpvVod: (PlaybackFailure) -> Unit,
    private val revertToMpv: (PlaybackFailure) -> Unit,
    private val advanceAfterNaturalEnd: () -> Unit,
    private val heartbeat: Flow<Long> = PlayerHeartbeat.beat,
) : ExoSubtitleEngine.Callbacks {
    private var exoTickJob: Job? = null

    private val _exoCues = MutableStateFlow<List<Cue>>(emptyList())
    /** Bitmap/text subtitle cues from the ExoPlayer handoff — drawn by the SubtitleView overlay. */
    val exoCues: StateFlow<List<Cue>> = _exoCues.asStateFlow()

    private val _exoActiveState = MutableStateFlow(false)
    /** True while ExoPlayer (not mpv) owns playback for an image-subtitle VOD. The UI mounts the SubtitleView overlay ONLY while this is true,
     *  so during normal mpv playback nothing is composited over the video SurfaceView — otherwise the
     *  SurfaceView loses its hardware-overlay / direct scan-out path and 4K stutters to a slideshow. */
    val exoActiveState: StateFlow<Boolean> = _exoActiveState.asStateFlow()

    private val _exoSubtitleOn = MutableStateFlow(false)
    /**
     * Whether ExoPlayer has a subtitle track selected while it owns playback. The UI mounts the
     * subtitle view only while this AND [exoActiveState] are true: a film handed to ExoPlayer with
     * subtitles off used to keep an empty view over the SurfaceView for its whole length, which can
     * knock the surface off direct scan-out on Realtek 4K. Set from ExoPlayer's own track selection, so
     * every way a track gets turned on or off is covered.
     */
    val exoSubtitleOn: StateFlow<Boolean> = _exoSubtitleOn.asStateFlow()

    fun markActive() {
        _exoActiveState.value = true // mount the SubtitleView overlay now (only while Exo owns playback)
    }

    /**
     * Publish ExoPlayer's position/duration on the shared cosmetic beat. Was its own 500 ms loop; the
     * readout it feeds is a clock face on a television, where 1 Hz is indistinguishable and the extra
     * wake-up is not (see [PlayerHeartbeat]).
     *
     * **It keeps running while the HUD is hidden, deliberately.** It looks cosmetic and is not: the
     * resume position written by `saveProgressNow` and the end-of-file check in [onExoEnded] both read
     * [position], and a film is watched with the HUD hidden almost the whole time. Suspending this
     * would silently save resume points from wherever the HUD was last open. Only the genuinely
     * cosmetic readers — the stream-info overlay and the chip refresh — are gated on visibility.
     */
    fun startExoTick() {
        exoTickJob?.cancel()
        exoTickJob = scope.launch {
            heartbeat.collect {
                if (!exoActive()) return@collect
                emitPositionDuration()
            }
        }
    }

    fun stopExoTick() {
        exoTickJob?.cancel()
    }

    fun resetOnDeactivate() {
        _exoActiveState.value = false // unmount the SubtitleView overlay → SurfaceView regains direct scan-out
        _exoSubtitleOn.value = false
        exoTickJob?.cancel()
        _exoCues.value = emptyList()
    }

    override fun onSubtitleSelected(selected: Boolean) { _exoSubtitleOn.value = selected }
    override fun onPlayingChanged(playing: Boolean) { isPlaying.value = playing }
    override fun onBuffering(buffering: Boolean) { this.buffering.value = buffering }
    override fun onVideoSize(width: Int, height: Int, pixelRatio: Float) {
        val currentLoad = load()
        currentLoad.currentWidthPx = width; currentLoad.currentHeightPx = height
        // Fit's shape (see [displayAspect]); a missing or nonsense ratio means square pixels.
        currentLoad.displayWidthPx = Math.round(width * (pixelRatio.takeIf { it > 0f && it.isFinite() } ?: 1f))
        currentLoad.displayHeightPx = height
        if (height > 0) resetConsecutiveHardResets() // successful decode — reset thrash guard
        // Remember heaviness like the mpv path does, so the NEXT load (autoplay/toggle back to mpv)
        // knows a >1080p decoder session just ran on this surface and recreates it first.
        if (height > 0) setLastVideoHeightPx(height)
        updateAspect()
        videoRes.value = resolutionLabel(height, width)
        updateStreamChips() // onVideoFps may never fire; don't wait on it for resolution/measured fps
        // A measured fps needs a rendered-frame window, so retry once one can have elapsed. Waiting on
        // the shared beat rather than a timer of its own: while Exo is active that beat is already
        // running for the position readout, so this costs no wake-up at all. Two beats, not
        // one — the first may arrive immediately from the replay cache.
        val gen = loadGeneration()
        scope.launch {
            heartbeat.drop(1).first()
            if (gen == loadGeneration() && exoActive()) updateStreamChips()
        }
    }
    override fun onPositionDuration(positionMs: Long, durationMs: Long, bufferedMs: Long) {
        if (activeLocalFile() != null && isPlaying.value && positionMs > 0) markLocalExoStarted()
        position.value = positionMs
        if (durationMs > 0 && currentMeta.value.programmeLengthMs == null) duration.value = durationMs
        this.bufferedMs.value = bufferedMs
    }
    override fun onFirstFrame() {
        buffering.value = false; setFreezeFrame(null)
        // Exo owns this VOD as an engine (fallback/preferred): re-list previously downloaded subs,
        // same as mpv's FILE_LOADED hook. Re-fires after each side-load re-prepare, but the
        // restore path no-ops when there's nothing new to attach.
        if (item().exoVodFallback && !isLiveContent()) onVodFileLoaded()
    }
    override fun onCues(cues: List<Cue>) { _exoCues.value = cues }
    override fun onAudioTracks(tracks: List<TrackOption>) {
        audioTrackList.value = tracks
        audioCount.value = tracks.size
        applyRememberedTracks()
    }
    override fun onTextTracks(tracks: List<TrackOption>) {
        // Only when Exo owns playback as a VOD ENGINE: mpv never probed the file, so its subtitle
        // list is empty — without this the HUD sub menu shows nothing (image subs included, which
        // ExoPlayer renders natively). During the image-sub handoff mpv's own list stays.
        if (!item().exoVodFallback) return
        subTrackList.value = tracks
        subCount.value = tracks.size
        applyRememberedTracks()
    }
    override fun onVideoFps(fps: Float) { videoFps.value = fps; updateStreamChips() }
    override fun onVideoQualities(heights: List<Int>) = onExoVideoQualities(heights)
    // ExoPlayer knows this straight from the track list, so a music-only VOD played on the Exo engine
    // (preferred-for-VOD, or an mpv fallback) is labelled as fast as one played on mpv.
    override fun onAudioOnlyMedia(audioOnly: Boolean) { if (!this.audioOnly.value) audioOnlyMedia.value = audioOnly }
    override fun onError(failure: PlaybackFailure) {
        // Image-sub handoff → give playback back to mpv. Engine chains: Exo-as-primary falls back to
        // mpv; Exo-as-fallback means mpv already failed this item, so reloading it there would just
        // loop — surface the combined both-engines error.
        val currentItem = item()
        when {
            // "Only ExoPlayer": the user ruled mpv out, so a terminal Exo failure is the answer —
            // surface it as the single-engine error it is rather than the both-engines one.
            currentItem.exoVodFallback && currentItem.exoPrimaryThisItem && !itemEngineAllowsHandover() ->
                scope.launch { failExoOnly(failure) }
            currentItem.exoVodFallback && currentItem.exoPrimaryThisItem -> scope.launch { fallbackToMpvVod(failure) }
            currentItem.exoVodFallback -> scope.launch { failBothEngines(failure) }
            else -> scope.launch { revertToMpv(failure) }
        }
    }
    override fun onEnded() { scope.launch { onExoEnded() } }

    /** "Only ExoPlayer" and ExoPlayer gave up: mpv is not allowed a turn, so this is the final word.
     *  Reported as ExoPlayer's own error — telling the user both engines failed would be a lie, and it
     *  would hide the fact that the engine setting is what stopped the second attempt. */
    private fun failExoOnly(exoError: PlaybackFailure) {
        android.util.Log.w(OwnTVPlayer.TAG, "VOD failed on ExoPlayer ($exoError) and the engine setting is ExoPlayer-only")
        deactivateExo()
        isPlaying.value = false
        buffering.value = false
        error.value = exoError
    }

    /** The engine fallback ALSO failed: stop ExoPlayer and surface one combined error. */
    private fun failBothEngines(exoError: PlaybackFailure) {
        val mpvFailureBeforeFallback = mpvFailureBeforeFallback()
        android.util.Log.w(OwnTVPlayer.TAG, "VOD failed on BOTH engines — mpv: '$mpvFailureBeforeFallback' / exo: '$exoError'")
        deactivateExo()
        isPlaying.value = false
        buffering.value = false
        error.value = PlaybackFailure.BothEnginesMpvFirst(exoError)
    }

    /** ExoPlayer reached end-of-file while it owned VOD playback: mirror mpv's END_FILE auto-play-next
     *  (advance the episode queue, or signal the series VM at the end of a season). */
    private fun onExoEnded() {
        if (!exoActive() || isLiveContent()) return
        if (reachedEnd(duration.value, position.value)) advanceAfterNaturalEnd()
    }
}
