package tv.own.owntv.player

import android.content.Context
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.LivePreviewPolicies.MAX_VOLUME

@UnstableApi
internal class LiveSettingsAndAudio(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val connectivityNow: ConnectivityObserver,
    private val playbackPrefs: PlaybackPrefsStore,
    private val player: () -> ExoPlayer?,
    private val scope: () -> CoroutineScope,
    private val currentUrl: () -> String?,
    private val currentMeta: () -> MutableStateFlow<MediaMeta>,
    private val currentTune: () -> TuneState,
    private val engineId: () -> String,
    private val volume: () -> MutableStateFlow<Int>,
    private val videoQualityPick: () -> MutableStateFlow<Int?>,
    private val audioDelayMs: () -> MutableStateFlow<Int>,
    private val audioDelayRemembered: () -> MutableStateFlow<Boolean>,
    private val throughputTracker: () -> ThroughputTracker,
    private val httpStack: () -> LiveHttpStack,
    private val prefsKey: () -> String?,
    private val applyRememberedPrefs: (String, Boolean) -> Unit,
    private val onResetWatchdogsAndReleasePlayer: () -> Unit,
    private val onReplayAfterSettingChange: (
        url: String,
        wasMuted: Boolean,
        meta: MediaMeta,
        ua: String,
        preroll: Int?,
        headers: String?,
    ) -> Unit,
) {
    // Escape-hatch toggle (Settings → App → Diagnostics). When off, no live fps/bitrate
    // measuring runs on this engine — declared values only. Never affects the playback pipeline.
    @Volatile var measuredStatsEnabled = settingsRepo.measuredStreamStatsDefault
    /** Every setting this engine reads, as one process-wide snapshot — see [PlaybackSettings]. */
    private val playbackSettings = PlaybackSettings.of(settingsRepo)
    val settingsScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)

    // Live latency: target live-edge offset in seconds; null = engine default (Balanced). Applied
    // as a MediaItem.LiveConfiguration on the next channel open.
    @Volatile var liveBufferSecs: Int? = null
    // The per-playlist Live latency override the current tune was opened with; null = follow the global
    // value above. Wrapped because the override's own value may be null (Balanced) — see LiveBuffer.Override.
    @Volatile var liveBufferOverride: LiveBuffer.Override? = null
    // "Pre-buffer": global choice, plus the per-playlist override the current tune
    // was opened with (null = follow the global one). Both are read at [build] time — the load
    // control's durations are fixed when the player is constructed.
    @Volatile var livePrerollSecs: Int = LiveBuffer.PREROLL_OFF
    @Volatile var prerollOverrideSecs: Int? = null

    /** The buffering numbers the live [player] instance was actually constructed with. A LoadControl can't
     *  be changed afterwards, so this is what [play] compares against to decide on a rebuild. */
    @Volatile var builtLoadControl: LiveBuffer.LoadControlMs? = null

    /** Set by [onMemoryPressure]; from then on this engine builds with the low-RAM byte target. */
    @Volatile var memoryPressure = false
    /** Whether the current [player] was built with the low-RAM byte target. */
    @Volatile var builtLowRam = false

    /** Per-tile video ceiling; null = no cap, which is every case but Multiview. See [setMaxVideoHeight]. */
    @Volatile private var maxVideoHeight: Int? = null
    /** Settings → Maximum video quality and the phone's mobile-data limit (0 = none); see [VideoQuality]. */
    @Volatile private var qualityMaxHeight = 0
    @Volatile private var qualityMobileMaxHeight = 0

    /** Settings → background playback; picks the player's wake mode. */
    @Volatile var backgroundPlayback = true
    /** The setting, whether this engine may tunnel at all (a Multiview tile may not), and what the
     *  current player was built with. */
    @Volatile var tunneledSetting = false
    @Volatile private var tunnelingAllowed = true
    @Volatile var builtTunneled = false
    /** Whether this stream really plays tunneled: asked for at build, and Media3 agreed for these tracks
     *  (it declines silently when a track or renderer cannot tunnel). Main thread. */
    val tunneledNow: Boolean get() = builtTunneled && player()?.isTunnelingEnabled == true

    @JvmField var muted: Boolean = true
    // Volume-0 is NOT a reliable mute. When the TV/AVR declares AC3/E-AC3/DTS support, MediaCodecAudioRenderer
    // picks the passthrough "decoder" and the compressed 5.1 bitstream is forwarded to HDMI untouched —
    // AudioTrack.setVolume() has no effect on an IEC61937 stream, so those channels kept playing sound in a
    // "muted" preview while stereo AAC/MP3 channels muted correctly. So a muted preview also DESELECTS the
    // audio track type, which stops the renderer (and the passthrough sink) outright.
    // Exception: a stream with no video track at all (radio/audio-only) would then have nothing to render and
    // would stall the freeze watchdog — those keep the volume-0 path, which works for their PCM/stereo audio.
    var audioTrackDisabled = false

    // A/V sync: same rules as mpv's — each channel starts at the Settings value unless it has its
    // own remembered one; the clock outlives player rebuilds, so a retry keeps the offset.
    val audioDelayClock = AudioDelayClock()
    var baseAudioDelayMs = 0
    private var outputAudioDelayMs = 0 // extra for the current output (HDMI, Bluetooth, …); never shown in the HUD

    // Every field the settings collectors below write is declared ABOVE startCollectors(): a collector can run
    // during construction (the snapshot is hot), and an initializer placed after it would then reset the
    // stored value to its default.

    /** Mirrors Settings → Picture → Hardware decoding. Read at [build] time. */
    @Volatile var hwDecodingEnabled = true
    /** Settings → "Software decoding above 1080p"; off by default, as on the other engines. */
    @Volatile var softwareAbove1080p = false
    /** Settings → "Prefer SDR when a stream offers both". */
    @Volatile var preferSdr = false
    /** What the current player's decoder order was built with; [play] drops a player built otherwise. */
    @Volatile var builtHwDecoding = true

    /** Settings → Sound & subtitles → Preferred audio / subtitle language (ISO code, blank = no preference). */
    @Volatile var prefAudioLang: String = ""
    @Volatile var prefSubLang: String = ""

    /** Settings → Picture → Default zoom, applied to every new tune. */
    @Volatile var defaultZoom: ZoomMode = ZoomMode.FIT

    /** Settings → Sound & subtitles → Default volume, the level a newly tuned channel starts at. */
    @Volatile var defaultVolume: Int = 100

    /** The user's Auto / Stereo only / Surround choice. Read at [build] time. */
    @Volatile var surroundMode: SurroundMode = SurroundMode.AUTO

    /** May this engine bitstream Dolby/DTS. Read at [build] time. */
    @Volatile var passthroughAllowed = true

    /**
     * Notified when the audio watchdog has forced this session to stereo, with a message to show the
     * user. Set by whoever owns the UI; a null callback means the fallback still happens silently
     * (getting sound back matters more than announcing it).
     */
    var onAudioFallback: (() -> Unit)? = null

    /** The level a HUD mute took away, so unmute returns to it (as mpv does) rather than to a flat 100. */
    var preMuteVolume: Int? = null

    // --- Volume boost above 100%. Shared with the VOD ExoPlayer engine — see [VolumeBoost]. ---
    private val boost = VolumeBoost { LiveDiagnosticsLog.event(it) }

    fun startCollectors() {
        // Keep the escape-hatch flag current; turning it off stops any in-flight measuring immediately.
        playbackSettings.field { it.measuredStreamStats }.onEach { measuredStatsEnabled = it; if (!it) throughputTracker().setEnabled(false) }
            .launchIn(settingsScope)
        // Detailed playback logging is observed for the whole process in OwnTVApp — this engine is
        // a lazy singleton, so an observer here only started once the user opened Live TV.
        // Live latency no longer only sets a LiveConfiguration offset (which Media3 honours for HLS/DASH
        // and ignores for the raw MPEG-TS most Xtream live URLs are) — it now drives the LoadControl,
        // whose durations are fixed at construction. So a change while a channel is playing rebuilds,
        // exactly like the surround/hardware-decoding settings above.
        playbackSettings.field { it.liveBufferSeconds }.onEach {
            val changed = liveBufferSecs != it
            liveBufferSecs = it
            // A playlist override outranks the global value, so a global change cannot alter what this
            // tune is using — rebuilding for it would drop the picture to arrive at the same numbers.
            if (changed && liveBufferOverride == null) currentUrl()?.let { _ -> rebuildForSettingChange() }
        }.launchIn(settingsScope)
        playbackSettings.field { it.livePrerollSecs }.onEach {
            val changed = livePrerollSecs != it
            livePrerollSecs = it
            if (changed) currentUrl()?.let { _ -> rebuildForSettingChange() }
        }.launchIn(settingsScope)
        // Surround mode only takes effect on the next player build (the audio sink's capabilities are
        // fixed at construction), so a change while a channel is playing rebuilds it — same as mpv's
        // in-place reload. Changing the setting also clears the session latch, which is handled by
        // whoever wrote the setting; here we only need the new value and a rebuild.
        playbackSettings.field { it.surroundMode }.onEach { mode ->
            val changed = surroundMode != mode
            surroundMode = mode
            if (changed) currentUrl()?.let { rebuildForSettingChange() }
        }.launchIn(settingsScope)
        // Passthrough is a sink property too, fixed at build; night mode and levelling switch it off
        // (see [AudioDynamics.passthroughAllowed]), so any of the three can change it.
        playbackSettings.field { AudioDynamics.passthroughAllowed(it.audioPassthrough, it.nightMode, it.volumeLevelling) }.onEach { on ->
            val changed = passthroughAllowed != on
            passthroughAllowed = on
            if (changed) currentUrl()?.let { rebuildForSettingChange() }
        }.launchIn(settingsScope)
        // A track-selection limit, so it applies in place.
        playbackSettings.field { it.maxVideoHeight to it.mobileDataMaxVideoHeight }.onEach { (max, mobile) ->
            qualityMaxHeight = max; qualityMobileMaxHeight = mobile
            applyMaxVideoHeight()
        }.launchIn(settingsScope)
        // The mobile-data limit follows a Wi-Fi ⇄ mobile switch mid-play; with no limit set nothing
        // is watched.
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        playbackSettings.field { it.mobileDataMaxVideoHeight > 0 }
            .flatMapLatest { on -> if (on) connectivityNow.isMetered.drop(1) else emptyFlow() }
            .onEach { applyMaxVideoHeight() }
            .launchIn(settingsScope)
        // With background playback on, keep the CPU and Wi-Fi awake while playing, so a phone with
        // its screen off can still reconnect. Media3 holds the locks only while playing; applied in place.
        playbackSettings.field { it.backgroundPlayback }.onEach { on ->
            backgroundPlayback = on
            player()?.setWakeMode(if (on) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
        }.launchIn(settingsScope)
        // Fixed at build, like the sink: rebuild when the playing channel's answer changes.
        playbackSettings.field { it.tunneledPlayback }.onEach { on ->
            tunneledSetting = on
            if (player() != null && builtTunneled != wantTunneling()) currentUrl()?.let { rebuildForSettingChange() }
        }.launchIn(settingsScope)
        // "Hardware decoding = Off" used to reach mpv only, which left Live TV — whose default engine is
        // this one — on the hardware decoder the user was trying to avoid. Rebuild so the new selector
        // takes effect; the factory is fixed at construction.
        playbackSettings.field { it.softwareDecodeAbove1080p }.onEach { softwareAbove1080p = it }.launchIn(settingsScope)
        playbackSettings.field { it.preferSdr }.onEach { preferSdr = it }.launchIn(settingsScope)
        playbackSettings.field { it.hwDecoding }.onEach { on ->
            val changed = hwDecodingEnabled != on
            hwDecodingEnabled = on
            if (changed) currentUrl()?.let { rebuildForSettingChange() }
        }.launchIn(settingsScope)
        // "Preferred audio/subtitle language" reached mpv only (alang/slang). Live TV's default engine is
        // this one, so on every multi-language live channel the setting silently did nothing. Unlike the
        // options above these are track-selection parameters, so they apply in place — no rebuild.
        playbackSettings.field { it.preferredAudioLang }.onEach { lang ->
            if (prefAudioLang != lang) { prefAudioLang = lang; applyLanguagePrefs() }
        }.launchIn(settingsScope)
        playbackSettings.field { it.preferredSubLang }.onEach { lang ->
            if (prefSubLang != lang) { prefSubLang = lang; applyLanguagePrefs() }
        }.launchIn(settingsScope)
        // "Default zoom" was applied by mpv/VOD only (OwnTVPlayer), so a live channel promoted to
        // fullscreen always started at FIT however the user had set it. Applied per tune, same as there.
        playbackSettings.field { it.defaultZoom }.onEach { name ->
            defaultZoom = runCatching { ZoomMode.valueOf(name) }.getOrDefault(ZoomMode.FIT)
        }.launchIn(settingsScope)
        playbackSettings.field { it.defaultVolume }.onEach { defaultVolume = it }.launchIn(settingsScope)
        playbackSettings.field { it.audioDelayMs }.onEach { ms ->
            baseAudioDelayMs = ms
            if (!audioDelayRemembered().value) applyAudioDelay(ms)
        }.launchIn(settingsScope)
        playbackSettings.outputAudioDelayMs(context).onEach { ms ->
            outputAudioDelayMs = ms
            android.util.Log.i(LiveDiagnosticsLog.TAG, "output audio delay: $ms ms, engine total ${audioDelayMs().value + ms} ms")
            applyAudioDelay(audioDelayMs().value)
        }.launchIn(settingsScope)
    }

    fun cancelSettings() {
        // A released engine is never reused (LiveEnginePool drops it), and each Multiview tile is its
        // own engine — without this every closed tile left its settings collectors running for ever.
        settingsScope.cancel()
    }

    /**
     * The OS reported critical memory pressure. A built LoadControl cannot shrink, so the next tune
     * rebuilds the player with the low-RAM byte target (the same check that rebuilds on a changed
     * buffer setting); the channel playing now is left alone rather than cut. Lasts for the life of
     * this engine — a device that hit critical pressure once is likely to again.
     */
    fun onMemoryPressure() {
        if (memoryPressure) return
        memoryPressure = true
        LiveDiagnosticsLog.event("critical memory pressure — next tune rebuilds with the low-RAM buffer")
    }

    /** The live-edge depth this tune should use: the playlist's override if it set one, else the global
     *  Live latency setting. Null either way means Balanced — engine defaults, no target offset. */
    fun effectiveLiveBufferSecs(): Int? = liveBufferOverride?.secs ?: liveBufferSecs

    /** The pre-roll this tune should use — zero for a stream already caught unable to satisfy one
     *  ([LiveStreamQuirks.defeatsPreroll]), otherwise the per-playlist override or the global setting. */
    fun effectivePrerollSecs(): Int {
        val chosen = prerollOverrideSecs ?: livePrerollSecs
        if (chosen <= 0) return chosen
        return if (currentUrl()?.let { LiveStreamQuirks.defeatsPreroll(it) } == true) LiveBuffer.PREROLL_OFF else chosen
    }

    /** The pre-roll the current tune is waiting on, in seconds. A caller timing the open has to add this:
     *  a 10 s pre-buffer legitimately delays the first frame by ~10 s before anything is wrong. */
    val activePrerollSecs: Int get() = effectivePrerollSecs()

    /**
     * Push the preferred-language settings into the live player's track selector.
     *
     * Safe to call with no player (the values are re-applied from [play]). A blank preference is written
     * back as "no preference" so clearing the setting takes effect immediately instead of at the next
     * tune. Media3 normalises ISO 639-2 codes itself, so "eng" here matches a track tagged `en`.
     */
    fun applyLanguagePrefs() {
        val p = player() ?: return
        runCatching {
            p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguage(tv.own.owntv.core.player.TrackLanguages.forEngine(prefAudioLang).takeIf { it.isNotBlank() })
                .setPreferredTextLanguage(prefSubLang.takeIf { it.isNotBlank() })
                .build()
        }
    }

    /**
     * Rebuild the player so a changed audio configuration takes effect on the channel that is playing.
     *
     * A rebuild, not a reload: an ExoPlayer's audio sink capabilities are fixed when the renderers are
     * constructed, so re-preparing the same player would keep the sink that just failed. Live has no
     * position to preserve, so this is just "open the same channel again".
     */
    fun rebuildForSettingChange() {
        val url = currentUrl() ?: return
        val meta = currentMeta().value
        val stack = httpStack()
        val ua = stack.currentUa
        val wasMuted = muted
        val preroll = prerollOverrideSecs
        // Re-encoded rather than kept as a map so the reopened channel goes down exactly the same path
        // as a fresh tune (including the per-channel UA precedence).
        val headers = StreamHeaders.encode(stack.currentHeaders)
        onResetWatchdogsAndReleasePlayer()
        onReplayAfterSettingChange(url, wasMuted, meta, ua, preroll, headers)
    }

    /**
     * Cap the video this engine will select, or null for no cap.
     *
     * Multiview's real ceiling is the device's hardware decoders, not the provider: four 1080p tiles
     * ask more of cheap TV silicon than it has. Asking a tile for a lower HLS variant is one of only
     * two mitigations left open (the other is failing that tile honestly), so this exists to be
     * set per tile — harder on the tiles that do not have the sound.
     *
     * Applied immediately and re-applied after every player rebuild.
     */
    fun setMaxVideoHeight(height: Int?) {
        if (maxVideoHeight == height) return
        maxVideoHeight = height
        applyMaxVideoHeight()
    }

    /**
     * The video limit this engine applies: the lower of its own ([maxVideoHeight]) and the Settings one
     * (re-read for a metered connection on every call), plus a Quality-menu pick as an override —
     * one the engine's own limit does not forbid.
     */
    fun applyMaxVideoHeight() {
        val p = player() ?: return
        val height = VideoQuality.lower(
            maxVideoHeight,
            VideoQuality.cap(qualityMaxHeight, qualityMobileMaxHeight, connectivityNow.isMeteredNow()),
        )
        val pick = videoQualityPick().value?.takeIf { h -> maxVideoHeight.let { it == null || h <= it } }
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .apply {
                if (height == null) clearVideoSizeConstraints() else setMaxVideoSize(Int.MAX_VALUE, height)
                clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                pick?.let { VideoQuality.overrideFor(p.currentTracks, it) }?.let { addOverride(it) }
            }
            .build()
    }

    /** The Quality menu: [height] for this channel, or null for Auto (the Settings limit). */
    fun selectVideoQuality(height: Int?) {
        videoQualityPick().value = height
        applyMaxVideoHeight()
    }

    /** A pick made before this stream's tracks were known (a retry of the same channel) lands here. */
    fun ensureQualityPick(tracks: androidx.media3.common.Tracks) {
        val p = player() ?: return
        if (videoQualityPick().value == null) return
        if (p.trackSelectionParameters.overrides.keys.any { it.type == C.TRACK_TYPE_VIDEO }) return
        if (tracks.groups.none { it.type == C.TRACK_TYPE_VIDEO }) return
        applyMaxVideoHeight()
    }

    /** Multiview tiles never tunnel (several tunneled decoders at once is what cheap TVs fail at). */
    fun setTunnelingAllowed(allowed: Boolean) {
        tunnelingAllowed = allowed
    }

    fun wantTunneling(): Boolean =
        tunneledSetting && tunnelingAllowed && Tunneling.supported && !Tunneling.failedThisSession

    /**
     * The first decode / output failure, or no picture at all, while tunneled: switch it off for
     * good on this device (the row says why) and reopen the channel untunneled.
     */
    fun tunnelingFailed(reason: String) {
        Tunneling.failedThisSession = true
        android.util.Log.w(LiveDiagnosticsLog.TAG, "tunneled playback failed ($reason) — turned off on this device")
        LiveDiagnosticsLog.event("tunneled playback failed ($reason) — turned off on this device")
        settingsScope.launch { runCatching { settingsRepo.disableTunnelingAfterFailure() } }
        rebuildForSettingChange()
    }

    fun setMuted(m: Boolean) {
        // Kept: which engine is unmuted, and who changed it. Multiview's doubled sound was finally
        // named by exactly this line — an unmuted engine the tile pool had never built.
        if (muted != m) LiveDiagnosticsLog.event("setMuted engine=${engineId()} muted=$m")
        val unmuting = muted && !m
        muted = m
        if (m) volume().value = 0
        applyMute()
        if (unmuting) restoreVolumeAfterMute()
    }

    /**
     * Unmuted: the HUD's own pre-mute level if there is one, otherwise the level an unmuted tune of this
     * channel would have started at — Default volume, then the channel's remembered one. That is what a
     * preview promoted to full screen gets.
     */
    private fun restoreVolumeAfterMute() {
        val back = preMuteVolume
        preMuteVolume = null
        volume().value = 0
        adjustVolume(back ?: defaultVolume) // also re-aims the LoudnessEnhancer boost
        if (back == null) applyRememberedPrefs(prefsKey() ?: return, true)
    }

    /** Push [muted] onto the player: volume, plus the audio-track deselect that also silences a
     *  passthrough (AC3/E-AC3/DTS 5.1) bitstream. [force] re-sends the track parameters even when the
     *  desired state is unchanged — needed right after a (re)built player, whose parameters are fresh. */
    fun applyMute(force: Boolean = false) {
        val p = player() ?: return
        p.volume = if (muted) 0f else 1f
        val disable = muted && currentTune().hasVideoTrack
        if (!force && disable == audioTrackDisabled) return
        audioTrackDisabled = disable
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, disable)
            .build()
        applyVolumeBoost(volume().value) // re-binds the >100% effect after a player rebuild / mute change
    }

    fun adjustVolume(delta: Int) {
        // ExoPlayer itself can't amplify past unity (and a gain audio-processor broke the audio sink), so
        // 100–150% rides on the platform LoudnessEnhancer instead — same range as mpv, so a quiet channel
        // can be lifted without leaving Live TV.
        val v = (volume().value + delta).coerceIn(0, MAX_VOLUME)
        volume().value = v
        muted = v == 0
        if (v > 0) preMuteVolume = null // turned up by hand: that level is the one to come back to now
        applyMute() // re-enables/deselects the audio track when crossing 0 (passthrough-safe mute)
        player()?.volume = v.coerceAtMost(100) / 100f
        applyVolumeBoost(v)
    }

    /** [ms] is the delay the HUD shows; the audio clock gets it plus the current output's extra delay. */
    fun applyAudioDelay(ms: Int) {
        audioDelayMs().value = ms
        audioDelayClock.delayMs = ms + outputAudioDelayMs
    }

    // Tunneled, the decoder times the picture from the audio hardware itself, so the shifted clock
    // cannot move it — the nudge is hidden rather than left doing nothing.
    fun audioDelayAvailable() = !tunneledNow

    fun adjustAudioDelay(deltaMs: Int) {
        applyAudioDelay((audioDelayMs().value + deltaMs).coerceIn(-5_000, 5_000))
        // Remembering this channel already? The stored value follows the one on screen (as on mpv).
        if (audioDelayRemembered().value) {
            val key = prefsKey() ?: return
            val ms = audioDelayMs().value
            scope().launch { playbackPrefs.rememberAudioDelay(key, ms) }
        }
    }

    fun toggleRememberAudioDelay() {
        val key = prefsKey() ?: return
        val remember = !audioDelayRemembered().value
        audioDelayRemembered().value = remember
        val ms = if (remember) audioDelayMs().value else null
        if (!remember) applyAudioDelay(baseAudioDelayMs)
        scope().launch { playbackPrefs.rememberAudioDelay(key, ms) }
    }

    fun adjustVolumeByUser(delta: Int) {
        adjustVolume(delta)
        val key = prefsKey() ?: return
        val level = volume().value
        scope().launch { playbackPrefs.rememberVolume(key, level) }
    }

    /** Aim the boost effect at [percent]; also re-attaches after a player rebuild (new session id). */
    private fun applyVolumeBoost(percent: Int) {
        boost.apply(player()?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET, percent)
    }

    fun releaseLoudness() = boost.release()

    fun toggleMute() {
        if (!muted) preMuteVolume = volume().value
        setMuted(!muted)
    }
}
