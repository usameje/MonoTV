package tv.own.owntv.player

import android.os.Handler
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.player.LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS

@UnstableApi
internal class LiveTrackControls(
    private val playbackPrefs: PlaybackPrefsStore,
    private val player: () -> ExoPlayer?,
    private val surface: () -> Surface?,
    private val mainHandler: () -> Handler,
    private val scope: () -> CoroutineScope,
    private val currentUrl: () -> String?,
    private val lastTunedUrl: () -> String?,
    private val currentMeta: () -> MutableStateFlow<MediaMeta>,
    private val currentTune: () -> TuneState,
    private val audioOnly: () -> MutableStateFlow<Boolean>,
    private val audioOnlyMedia: () -> MutableStateFlow<Boolean>,
    private val zoomMode: () -> MutableStateFlow<ZoomMode>,
    private val volume: () -> MutableStateFlow<Int>,
    private val audioDelayRemembered: () -> MutableStateFlow<Boolean>,
    private val audioCount: () -> MutableStateFlow<Int>,
    private val subCount: () -> MutableStateFlow<Int>,
    private val cues: () -> MutableStateFlow<List<androidx.media3.common.text.Cue>>,
    private val subtitleOn: () -> MutableStateFlow<Boolean>,
    private val audioUnsupported: () -> MutableStateFlow<Boolean>,
    private val videoQualities: () -> MutableStateFlow<List<Int>>,
    private val audioWatchdog: () -> AudioWatchdog,
    private val isMuted: () -> Boolean,
    private val builtTunneled: () -> Boolean,
    private val prefSubLang: () -> String,
    private val adjustVolume: (Int) -> Unit,
    private val applyAudioDelay: (Int) -> Unit,
    private val applyMute: () -> Unit,
    private val ensureQualityPick: (androidx.media3.common.Tracks) -> Unit,
) {
    /** With [audioUnsupported]: the device has a decoder for the sound, only its advertised limits are exceeded. */
    var audioBeyondLimitsOnly: Boolean = false
        private set

    private val audioOnlyConfirmation = Runnable {
        val tune = currentTune()
        if (currentUrl() != null && tune.hasAudioTrack && !tune.hasVideoTrack && !audioOnly().value &&
            player()?.playbackState == Player.STATE_READY
        ) {
            audioOnlyMedia().value = true
        }
    }

    fun cancelAudioOnlyConfirmation() {
        mainHandler().removeCallbacks(audioOnlyConfirmation)
    }

    fun enterAudioOnly() {
        if (audioOnly().value) return
        audioOnly().value = true
        player()?.clearVideoSurface() // audio keeps playing without a surface; [surface] kept for return
        setVideoTrackDisabled(true)
    }

    fun exitAudioOnly() {
        if (!audioOnly().value) return
        audioOnly().value = false
        // Surface before track, always: leaving Audio Mode runs while the fullscreen SurfaceView is
        // still unmounted, and re-enabling video with no surface can make MediaCodec initialize on a
        // placeholder. When a surface is already attached we bind it first and re-enable immediately;
        // otherwise [onSurfaceAttached] re-enables video once [LiveExoLifecycle.setSurface] binds it.
        val s = surface() ?: return
        player()?.setVideoSurface(s)
        setVideoTrackDisabled(false)
    }

    /** Deferred half of [exitAudioOnly]: once a real surface is bound, re-enable video if not audio-only. */
    fun onSurfaceAttached() {
        if (!audioOnly().value) setVideoTrackDisabled(false)
    }

    /**
     * Dropping the surface alone only stops the *drawing*: ExoPlayer keeps decoding every video frame into
     * a dummy buffer, so Audio Mode still burns the decoder, the CPU and the bandwidth it was meant to save.
     * Disabling the track releases the decoder outright and skips the video samples.
     */
    fun setVideoTrackDisabled(disabled: Boolean) {
        val p = player() ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, disabled)
            .build()
    }

    fun setZoomMode(mode: ZoomMode) { zoomMode().value = mode } // ExoPreviewSurface observes this + videoAspect/Size and sizes the surface (see Modifier.videoZoom)

    // --- Per-item zoom / volume the user asked us to remember (playback_prefs, DB v32) ---

    /** Apply this channel's remembered zoom/volume over the defaults just set by the tune. The read
     *  can't hold up the tune, so a late answer is dropped if the user has already zapped away.
     *  [volumeOnly] is the unmute of a muted tune, which has had its zoom and delay all along. */
    fun applyRememberedPrefs(key: String, volumeOnly: Boolean = false) {
        val tunedUrl = lastTunedUrl()
        scope().launch {
            val row = playbackPrefs.prefsFor(key) ?: return@launch
            if (tunedUrl != lastTunedUrl()) return@launch
            if (volumeOnly) {
                if (!isMuted()) row.volumeBoost?.let { adjustVolume(it - volume().value) }
                return@launch
            }
            row.zoomMode?.let { name ->
                runCatching { ZoomMode.valueOf(name) }.getOrNull()?.let { zoomMode().value = it }
            }
            // Never un-mute the browse preview pane by restoring a level the user set in fullscreen.
            if (!isMuted()) row.volumeBoost?.let { adjustVolume(it - volume().value) }
            row.audioDelayMs?.let {
                applyAudioDelay(it)
                audioDelayRemembered().value = true
            }
        }
    }

    fun setZoomModeByUser(mode: ZoomMode) {
        setZoomMode(mode)
        val key = prefsKey() ?: return
        scope().launch { playbackPrefs.rememberZoom(key, mode.name) }
    }

    /** What a zoom, volume or audio delay chosen here is remembered under: the item's own key, else the
     *  address it plays from — never a saved copy's loopback address, which is new every time. */
    fun prefsKey(): String? =
        currentMeta().value.contentKey ?: lastTunedUrl()?.takeUnless { tv.own.owntv.core.timeshift.TimeshiftServer.isLocal(it) }

    // --- Remembered audio / subtitle language (playback_prefs, v44). Same rules as
    // OwnTVPlayer: each half applied once per tune, when the database answer and that track list are
    // both in; a pick by the user closes that half and is remembered by its language.

    private var trackRecall: TrackRecall? = null

    fun recallTracks(key: String) {
        val recall = TrackRecall(key)
        trackRecall = recall
        scope().launch {
            val remembered = playbackPrefs.tracksFor(key)
            if (trackRecall !== recall) return@launch
            recall.load(audio = remembered?.first, sub = remembered?.second)
            applyRememberedTracks()
        }
    }

    private fun applyRememberedTracks() {
        val tune = currentTune()
        trackRecall?.apply(
            audioTracks = tune.audioTrackList,
            subTracks = tune.textTrackList,
            allowImage = true,
            selectAudio = ::applyAudioTrack,
            subtitlesOff = ::applySubtitlesOff,
            selectSubtitle = ::applySubtitleTrack,
        )
    }

    private fun rememberTrack(audio: Boolean, lang: String?) {
        val recall = trackRecall ?: return
        val picked = recall.picked(isAudio = audio, lang) ?: return
        val key = recall.key
        scope().launch {
            if (audio) playbackPrefs.rememberAudioLang(key, picked) else playbackPrefs.rememberSubtitleLang(key, picked)
        }
    }

    fun selectAudio(id: Int) {
        applyAudioTrack(id)
        rememberTrack(audio = true, lang = currentTune().audioTrackList.firstOrNull { it.id == id }?.lang)
    }

    private fun applyAudioTrack(id: Int) {
        val p = player() ?: return
        val tune = currentTune()
        val sel = tune.audioSelections.firstOrNull { it.id == id } ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(sel.group, listOf(sel.trackIndex)))
            .build()
        tune.audioTrackList = tune.audioTrackList.map { it.copy(selected = it.id == id) }
        // Same defect, same fix as the VOD engine: a bitstreamed Dolby/DTS track re-selected in place
        // leaves the TV's decoder producing broken sound, with nothing in the sink reporting a fault.
        // Re-priming from the current position rebuilds the output once, the way tuning in does.
        //
        // Guarded on seekability, which VOD does not need: plenty of channels are unseekable streams
        // where a seek is not a cheap in-buffer re-prime but a full reconnect — the very thing the
        // reconnect watchdog exists to avoid. On those the plain override stands, exactly as before,
        // so this can only ever improve a channel and never destabilise one.
        if (audioWatchdog().passthrough && p.isCurrentMediaItemSeekable) {
            LiveDiagnosticsLog.event("passthrough audio: re-priming the output after the track change")
            runCatching { p.seekTo(p.currentPosition) }
        }
    }

    fun selectSubtitle(id: Int) {
        applySubtitleTrack(id)
        rememberTrack(audio = false, lang = currentTune().textTrackList.firstOrNull { it.id == id }?.lang)
    }

    private fun applySubtitleTrack(id: Int) {
        val p = player() ?: return
        val tune = currentTune()
        val sel = tune.textSelections.firstOrNull { it.id == id } ?: return
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setOverrideForType(androidx.media3.common.TrackSelectionOverride(sel.group, listOf(sel.trackIndex)))
            .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, false)
            .build()
        subtitleOn().value = true // mount the SubtitleView overlay
        tune.textTrackList = tune.textTrackList.map { it.copy(selected = it.id == id) }
    }

    fun disableSubtitles() {
        applySubtitlesOff()
        rememberTrack(audio = false, lang = PlaybackPrefsStore.SUBTITLES_OFF)
    }

    private fun applySubtitlesOff() {
        player()?.let {
            it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(androidx.media3.common.C.TRACK_TYPE_TEXT, true).build()
        }
        subtitleOn().value = false
        cues().value = emptyList()
        currentTune().textTrackList = currentTune().textTrackList.map { it.copy(selected = false) }
    }

    fun audioTracks(): List<TrackOption> = currentTune().audioTrackList
    fun textTracks(): List<TrackOption> = currentTune().textTrackList

    /** Build the audio + subtitle track lists from the active stream so the HUD menus can switch language /
     *  subtitles (multi-track live channels, or a VOD file imported via M3U). Mirrors [ExoSubtitleEngine]. */
    fun rebuildTracks(tracks: androidx.media3.common.Tracks) {
        val tune = currentTune()
        videoQualities().value = VideoQuality.heightsOf(tracks)
        ensureQualityPick(tracks)
        if (builtTunneled()) LiveDiagnosticsLog.event("tunneled playback requested, active=${player()?.isTunnelingEnabled == true}")
        // A preferred subtitle language makes Media3 select a matching text track on its own. The cue
        // overlay is mounted only while [subtitleOn], so without this the track would be decoded and never
        // drawn — and the HUD would report "off" while a track really is selected. Only ever turns the
        // overlay ON, and only for users who set the preference, so nobody else's live TV changes.
        if (prefSubLang().isNotBlank() && !subtitleOn().value) {
            val autoSelected = tracks.groups.any { g ->
                g.type == androidx.media3.common.C.TRACK_TYPE_TEXT && (0 until g.length).any { g.isTrackSelected(it) }
            }
            if (autoSelected) subtitleOn().value = true
        }
        val audio = ArrayList<TrackOption>(); val aSel = ArrayList<AudioSel>(); var aId = 0
        val text = ArrayList<TrackOption>(); val tSel = ArrayList<TextSel>(); var tId = 0
        for (group in tracks.groups) {
            when (group.type) {
                androidx.media3.common.C.TRACK_TYPE_AUDIO -> for (i in 0 until group.length) {
                    val f = group.getTrackFormat(i)
                    val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }
                    audio.add(
                        TrackOption(
                            label = f.label.orEmpty(),
                            id = aId,
                            selected = group.isTrackSelected(i),
                            lang = lang,
                            typeIndex = aId,
                            labelKind = TrackLabelKind.AUDIO,
                        ),
                    )
                    aSel.add(AudioSel(aId, group.mediaTrackGroup, i)); aId++
                }
                androidx.media3.common.C.TRACK_TYPE_TEXT -> for (i in 0 until group.length) {
                    val f = group.getTrackFormat(i)
                    val lang = f.language?.takeIf { it.isNotBlank() && it != "und" }
                    text.add(
                        TrackOption(
                            label = f.label.orEmpty(),
                            id = tId,
                            selected = subtitleOn().value && group.isTrackSelected(i),
                            lang = lang,
                            typeIndex = tId,
                            labelKind = TrackLabelKind.SUBTITLE,
                        ),
                    )
                    tSel.add(TextSel(tId, group.mediaTrackGroup, i)); tId++
                }
            }
        }
        // Audio-only (radio) streams must keep their audio renderer even when muted — deselecting it would
        // leave nothing to render and the progress watchdog would read that as a dead feed.
        tune.hasVideoTrack = tracks.groups.any { it.type == androidx.media3.common.C.TRACK_TYPE_VIDEO }
        tune.hasAudioTrack = audio.isNotEmpty()
        // A radio channel in a TV playlist is the commonest audio-only case of all. Say so on screen —
        // Audio Mode excepted, where the app is the one that turned the picture off.
        updateAudioOnlyClassification()
        applyMute()
        tune.audioTrackList = audio; tune.audioSelections = aSel; audioCount().value = audio.size
        tune.textTrackList = text; tune.textSelections = tSel; subCount().value = text.size
        applyRememberedTracks()
        if (tv.own.owntv.core.CoreBuildInfo.debug) {
            val line = "tracks: audio=${audio.size} text=${text.size}"
            if (line != tune.tracksLogged && audio.size + text.size > 0) {
                tune.tracksLogged = line
                LiveDiagnosticsLog.event(line)
            }
        }
        // Audio exists but ExoPlayer can decode none of it → the VM will route this stream to mpv.
        audioUnsupported().value = audio.isNotEmpty() &&
            !ExoAudioGate.anyPlayableAudio(tracks, exceedingCounts = FfmpegAudio.switchedOn)
        audioBeyondLimitsOnly = audioUnsupported().value && ExoAudioGate.anyPlayableAudio(tracks, exceedingCounts = true)
    }

    /**
     * Track discovery is incremental for some providers: audio can be announced before video.
     * Confirm a stable, playing audio-only stream instead of flashing the radio badge on every tune.
     */
    fun updateAudioOnlyClassification() {
        val tune = currentTune()
        mainHandler().removeCallbacks(audioOnlyConfirmation)
        audioOnlyMedia().value = false
        if (tune.hasAudioTrack && !tune.hasVideoTrack && !audioOnly().value &&
            player()?.playbackState == Player.STATE_READY
        ) {
            mainHandler().postDelayed(audioOnlyConfirmation, AUDIO_ONLY_CONFIRM_MS)
        }
    }
}
