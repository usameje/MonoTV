package tv.own.owntv.player

import android.content.Context
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.player.TrackLanguages
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.core.theme.AppFontFamily
import tv.own.owntv.player.MpvCodecPolicy.HWDEC_CODECS
import tv.own.owntv.player.MpvFailurePolicy.STREAM_RECONNECT_OPTIONS

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MpvSettingsBinder(
    private val context: Context,
    private val settings: SettingsRepository,
    private val connectivity: ConnectivityObserver,
    private val vodEngineStore: VodEngineStore,
    private val scope: CoroutineScope,
    private val directRender: MutableStateFlow<Boolean>,
    private val audioDelayMs: MutableStateFlow<Int>,
    private val seekStepMs: MutableStateFlow<Long>,
    private val isInitialized: () -> Boolean,
    private val isLiveContent: () -> Boolean,
    private val surfaceAttached: () -> Boolean,
    private val lowSpecDevice: () -> Boolean,
    private val playerBudget: () -> PlayerBudget?,
    private val cacheTrimmed: () -> Boolean,
    private val item: () -> ItemState,
    private val exoActive: () -> Boolean,
    private val exoEngine: () -> ExoSubtitleEngine?,
    private val setUsedTrimmedProbe: (Boolean) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
    private val reloadCurrentInPlace: () -> Unit,
    private val rebuildExoInPlace: () -> Unit,
    private val applyMpvVideoQuality: MpvCore.() -> Unit,
    private val resumeLiveOnNetworkBack: () -> Unit,
) {
    companion object {
        // mpv's stock subtitle values, restored verbatim for every option of the custom look
        // that is left on "Default" — or whenever the master toggle is off.
        const val MPV_DEFAULT_SUB_COLOR = "#FFFFFFFF"
        const val MPV_DEFAULT_SUB_BACK_COLOR = "#00000000"
        const val MPV_DEFAULT_SUB_SCALE = 1.0
        const val MPV_DEFAULT_SUB_FONT = "sans-serif"
    }

    /** Night mode and levelling on mpv: the newest `af` value from the settings. Kept even before mpv exists, and applied
     *  right after every init, so a setting that finishes loading while mpv starts is never lost. */
    @Volatile var mpvAudioFilter = AudioDynamics.mpvFilter(AudioDynamics.nightMode, AudioDynamics.levelling)

    /** The `audio-channels` this mpv instance was last given; a write re-inits audio, so only a change is written. */
    @Volatile var appliedAudioChannels: String? = null

    // Video Player Settings — cached so ensureInit can apply them as mpv options, and the observers
    // below apply changes live to a running player.
    var hwDecoding = true
    // Settings → Picture: software decoding allowed above 1080p. Off keeps the ≤1080p ceiling
    // that [enforceDecodeGuard], the software rescue rung and the CC override all apply.
    @Volatile var softwareAbove1080p = false
    @Volatile var preferSdr = false

    // Escape-hatch toggle: when off, no live fps/bitrate measuring runs at all (declared values only).
    var measuredStreamStats = settings.measuredStreamStatsDefault
    // Live latency: mpv's live buffer seconds (see [MpvLiveBuffer]); null = keep the device budget
    // default (Balanced). Applied per-load in applyProbeProfile (live only, so VOD is never affected).
    @Volatile var liveBufferSecs: Int? = null
    // "Pre-buffer": the global choice, plus the per-playlist override the current item
    // was opened with (null = follow the global one). Live only; applied per-load in applyProbeProfile.
    @Volatile var livePrerollSecs: Int = 0
    @Volatile var prerollOverrideSecs: Int? = null
    fun effectivePrerollSecs(): Int = prerollOverrideSecs ?: livePrerollSecs
    /** This playlist's Live latency override, or null to follow the global setting. Wrapped because the
     *  override's own value may be null (Balanced) — see [LiveBuffer.Override]. */
    @Volatile var liveBufferOverride: LiveBuffer.Override? = null
    fun effectiveLiveBufferSecs(): Int? = liveBufferOverride?.secs ?: liveBufferSecs
    // The global "Movies & Series player" setting: which engine an item starts on and whether the other
    // may rescue it. Default ExoPlayer-first — see SettingsRepository.vodEnginePreference.
    @Volatile var vodEngine = EnginePreference.EXO_FIRST
    // The global "Live TV player" setting (default ExoPlayer-first) — governs Live TV catch-up/archive too.
    @Volatile var liveEngine = EnginePreference.EXO_FIRST
    /** The current load's playlist-level [vodEngine] override (v44); set by every [play]/[playEpisodes]. */
    @Volatile var vodEngineOverride: EnginePreference? = null
    // The preference in force for the item currently loaded, after a per-item pin and the HUD toggle
    // have had their say. Read by the two auto-fallback paths, which is why it is resolved once at load
    // time rather than recomputed from the setting: the setting can change mid-film, and an item that
    // started under the old one must keep the fallback rules it started with.
    @Volatile var itemEngine = EnginePreference.EXO_FIRST
    // Per-item engine pins from the gear toggle (VOD counterpart of Live's compatibility mode) —
    // eagerly mirrored so loadUrl can consult them synchronously.
    @Volatile var vodPinnedMpv: Set<String> = emptySet()
    @Volatile var vodPinnedExo: Set<String> = emptySet()
    // The Settings limits (0 = none). Declared before init: its collector may run during construction.
    @Volatile var qualityMaxHeight = 0
    @Volatile var qualityMobileMaxHeight = 0
    var surroundMode = SurroundMode.AUTO // see SettingsRepository.surroundMode
    var autoPlayNext = true
    // Subtitle appearance. While subStyleOn is false NOTHING here is pushed to mpv, so its own
    // defaults (and any ASS styling a file carries) stay exactly as they are today — and each option
    // left on its own "Default" value is likewise never pushed.
    var subStyleOn = false
    var subScale = SubtitleStyle.SCALE_DEFAULT.toDouble()
    var subFont: AppFontFamily? = null
    var subColorHex = SubtitleStyle.COLOR_DEFAULT
    var subPosition = SubtitleStyle.Position.DEFAULT
    var subBgOpacity = SubtitleStyle.OPACITY_DEFAULT
    var audioDelaySec = 0.0
    /** The same offset for the ExoPlayer film engine, which has no `audio-delay` of its own. */
    val exoAudioDelay = AudioDelayClock()
    var baseAudioDelayMs = 0 // the Settings audio-delay; each new file resets the in-player nudge to it
    var outputAudioDelayMs = 0 // extra for the current output (HDMI, Bluetooth, …); never shown in the HUD
    var prefAudioLang = ""
    var prefSubLang = ""
    var defaultZoom = ZoomMode.FIT

    /** Settings → the volume a newly picked item starts at, before any per-item override. */
    var defaultVolume = 100

    /** Settings → Picture → Auto frame rate, films and series. mpv doesn't act on it (the Compose
     *  surface does), but the ExoPlayer handoff engine has its own frame-rate mechanism that must
     *  follow the same switch. */
    var autoFrameRateFilms = false

    /** The same for Live TV. */
    var autoFrameRateLive = false

    /** Every setting this engine reads, as one process-wide snapshot — see [PlaybackSettings]. */
    val playbackSettings = PlaybackSettings.of(settings)

    /** Hardware decoding effectively in use right now — the global setting, minus a per-item override
     *  forced on after the hardware decoder failed to start a stream. */
    fun hwDecodingActive(): Boolean = hwDecoding && !item().forceSoftwareThisLoad && !item().ccSoftwareOverride

    fun targetHwdec(): String = MpvCodecPolicy.targetHwdec(hwDecodingActive(), item().forceCopyThisLoad)
    fun targetVo(): String = MpvCodecPolicy.targetVo(hwDecodingActive(), item().forceCopyThisLoad)

    /** Direct decoder-to-surface output. Non-direct = software decode only (hwdec off / per-item rescue),
     *  which the direct surface can't display, so it goes through the GL renderer. */
    fun useDirect(): Boolean = targetVo() == "mediacodec_embed"

    /** The Settings limit right now (the mobile-data one only on a metered connection). */
    fun qualityCap(): Int? =
        VideoQuality.cap(qualityMaxHeight, qualityMobileMaxHeight, connectivity.isMeteredNow())

    /** Apply vo/hwdec for the current render path (also safe live — mpv reinits decoder/output). */
    fun MpvCore.applyRenderConfig() {
        setPropertyString("hwdec", targetHwdec())
        if (surfaceAttached()) setPropertyString("vo", targetVo())
        directRender.value = targetVo() == "mediacodec_embed"
        applyDeinterlace()
        // Software rescue rung on a TV-class CPU: 1080p H.264 in software on four A53 cores often isn't
        // real time. Skipping the loop filter on non-reference frames and FFmpeg's "fast" shortcuts trade
        // a little sharpness for frames that arrive. Never on the direct path, where they do nothing, and
        // never on a CPU that can afford the full decode.
        val lightDecode = item().forceSoftwareThisLoad && lowSpecDevice()
        setPropertyString("vd-lavc-skiploopfilter", if (lightDecode) "nonref" else "default")
        setPropertyString("vd-lavc-fast", if (lightDecode) "yes" else "no")
    }

    /**
     * Deinterlacing follows the render path, not a setting. No video filter runs on
     * the direct decoder-to-surface output — the TV's own processing deinterlaces there — so it is only
     * ever asked for while mpv renders the picture itself: hardware decoding off, the copy rung, or a
     * software rescue.
     *
     * `auto` filters only frames flagged as interlaced, so progressive video on a slow CPU's software
     * rung pays nothing. It is read back because an older libmpv does not know the value; then it stays
     * off (the previous default) rather than filtering every progressive frame.
     */
    fun MpvCore.applyDeinterlace() {
        if (useDirect()) {
            setPropertyString("deinterlace", "no")
            return
        }
        runCatching { setPropertyString("deinterlace", "auto") }
        if (runCatching { getPropertyString("deinterlace") }.getOrNull() != "auto") {
            setPropertyString("deinterlace", "no")
            android.util.Log.i(OwnTVPlayer.TAG, "deinterlace=auto unsupported by this libmpv; left off")
        }
    }

    /** mpv `audio-channels`: multichannel allowed → the layouts the current output's PCM really takes
     *  ([MpvAudioChannels]); Stereo only → force stereo. If a sink claims support but actually
     *  mis-plays multichannel PCM (the "2× speed, no sound") or goes silent, the failsafe latches
     *  [AudioOutputPolicy] and every engine forces stereo for the rest of the session. Always decoded
     *  PCM, so the audio clock stays alive. */
    fun audioChannelsValue(): String =
        if (AudioOutputPolicy.allowsMultichannel(surroundMode)) {
            MpvAudioChannels.listFor(MpvAudioChannels.outputPcmChannelCounts(context))
        } else {
            "stereo"
        }

    /** Follow the output (a soundbar switched on mid-session moves the route) — see [audioChannelsValue]. */
    fun MpvCore.applyAudioChannels() {
        val value = audioChannelsValue()
        if (value == appliedAudioChannels) return
        setPropertyString("audio-channels", value)
        appliedAudioChannels = value
        android.util.Log.i(OwnTVPlayer.TAG, "audio-channels=$value")
    }

    /** True when this load may use multichannel — the mode allows it and the session isn't latched. */
    fun multichannelAllowed(): Boolean = AudioOutputPolicy.allowsMultichannel(surroundMode)

    /**
     * Trim FFmpeg's stream probe for **live** sources so channels start faster (the default ~5 MB / 5 s
     * probe adds ~1 s of black before the first frame). VOD keeps the full probe so HDR colorspace and
     * all tracks are detected. If a trimmed live load returns no audio, [ItemState.forceFullProbe] re-probes fully.
     */
    fun MpvCore.applyProbeProfile(url: String) {
        applyAudioChannels()
        val live = isLiveContent()
        val film = playbackSettings.value?.takeIf { !live }
        val o = MpvLoadOptions.of(
            MpvLoadOptions.Input(
                url = url,
                live = live,
                knownHlsHost = LiveStreamQuirks.isKnownHls(url),
                prerollSecs = effectivePrerollSecs(),
                liveBufferSecs = effectiveLiveBufferSecs(),
                filmBufferSecs = film?.vodBufferSecs ?: 0,
                filmNetworkTimeoutSecs = film?.vodNetworkTimeoutSecs ?: 0,
                budget = playerBudget(),
                cacheTrimmed = cacheTrimmed(),
                brokenTimestamps = LiveStreamQuirks.hasBrokenTimestamps(url),
                directRender = useDirect(),
                hardwareDecode = targetHwdec() != "no",
                archive = item().archiveThisItem,
                forceFullProbe = item().forceFullProbe,
                // Error tolerance: this load's retry rung, or a stream already caught needing it this session.
                tolerant = item().tolerantDemuxThisLoad || LiveStreamQuirks.needsTolerantDemux(url),
            ),
        )
        o.options.forEach { (name, value) -> setPropertyString(name, value) }
        o.bufferLog?.let { android.util.Log.i(OwnTVPlayer.TAG, it) }
        setUsedTrimmedProbe(o.trimmed)
        LiveDiagnosticsLog.event(o.diagnostic)
    }

    /** Sets [mpvAudioFilter] as mpv's `af` and reads it back: mpv drops a filter it cannot build (only a
     *  warning in its log), so the logged value is the proof that night mode / levelling really run. */
    fun applyMpvAudioFilter() = mpvAsync {
        setPropertyString("af", mpvAudioFilter)
        android.util.Log.i(OwnTVPlayer.TAG, "audio filters: ${getPropertyString("af").orEmpty().ifEmpty { "none" }}")
    }

    /** Expose bundled UI fonts to libass/fontconfig without shipping duplicate assets. */
    fun prepareSubtitleFontsDir(): java.io.File? = runCatching {
        val dir = java.io.File(context.cacheDir, "subtitle-fonts").apply { mkdirs() }
        AppFontFamily.entries.forEach { font ->
            val resource = SubtitleFontAssets.resourceOf(font)
            if (resource == 0) return@forEach
            val target = java.io.File(dir, "${font.name.lowercase(Locale.US)}.ttf")
            if (!target.isFile) {
                context.resources.openRawResource(resource).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
        }
        dir
    }.onFailure {
        android.util.Log.w(OwnTVPlayer.TAG, "Could not prepare subtitle fonts: ${it.message}")
    }.getOrNull()

    fun MpvCore.applyInitOptions(budget: PlayerBudget, audioItem: Boolean, subtitleFontsDir: java.io.File?) {
        subtitleFontsDir?.let { setOptionString("sub-fonts-dir", it.absolutePath) }
        // An audio item can start the core before any SurfaceView exists, and the direct video
        // output cannot initialise without a native window, so audio starts on no video output.
        setOptionString("vo", if (audioItem) "null" else if (useDirect()) "mediacodec_embed" else "gpu")
        setOptionString("gpu-context", "android")
        // The current item's decoder, not merely "direct or not": a core rebuilt by a hard reset keeps the
        // item state, and an item on the copy rung (same path, so no reconfig runs) would otherwise
        // decode in software, which drops frames at 1080p on a TV CPU.
        setOptionString("hwdec", targetHwdec())
        setOptionString("hwdec-codecs", HWDEC_CODECS)
        setOptionString("ao", "audiotrack")
        // Surround sound (opt-in, default off): decode Dolby/DTS to MULTICHANNEL LPCM (5.1/7.1) over HDMI. The
        // AudioTrack stays a normal PCM track, so getTimestamp() keeps mpv's audio clock alive and the
        // zero-copy mediacodec_embed 4K-HDR video path renders smoothly. The layouts are the ones the
        // output's PCM reports ([MpvAudioChannels]), re-read on every load. Off → a plain stereo downmix.
        // (We never bitstream/spdif: on Realtek the passthrough AudioTrack reports no clock, which
        // stalls the direct VO into a ~2fps slideshow on Dolby/DTS content.)
        appliedAudioChannels = audioChannelsValue().also {
            setOptionString("audio-channels", it)
            android.util.Log.i(OwnTVPlayer.TAG, "audio-channels=$it")
        }
        // Compatibility for multichannel: some HALs choke on Float / 44.1 kHz 5.1 PCM (mis-sized buffer
        // → 2× drain). Pin the universally-safe 16-bit/48 kHz output whenever multichannel is
        // allowed — that is AUTO (the default) as well as Surround, not only "when surround is on". On
        // 44.1 kHz films and music this costs a resample pass; kept on purpose, because AUTO is where
        // a sink that over-claims 5.1 does its damage.
        val sur = multichannelAllowed()
        if (sur) setOptionString("audio-format", "s16") // unset = mpv's automatic choice
        setOptionString("audio-samplerate", if (sur) "48000" else "0")
        setOptionString("force-window", "no")
        setOptionString("idle", "yes")
        setOptionString("ytdl", "no") // IPTV URLs are direct; skip the youtube-dl hook
        // Keep mpv master's newer defaults from changing IPTV behaviour (OwnTV_libmpv UPDATING.md):
        // - many panels serve HTTPS with self-signed or expired certificates, which 0.41 played;
        // - HLS variants / MPEG-TS programs stay one flat track list, which the Quality menu reads;
        // - the libcurl backend ignores FFmpeg's reconnect options (STREAM_RECONNECT_OPTIONS) and
        //   never retries a live stream. This build has no libcurl; the option is a no-op there.
        setOptionString("flatten-editions", "yes")
        setOptionString("curl-enabled", "no")
        // Closed captions (CEA-608/708): US premium channels (HBO/Showtime/Cinemax) and many movies carry
        // captions embedded in the video stream rather than as a subtitle track. mpv (FFmpeg) decodes them
        // into a selectable subtitle track — ExoPlayer doesn't surface undeclared CC, so this is the path
        // that actually shows them. Harmless when there are none (no track is created).
        setOptionString("sub-create-cc-track", "yes")
        // Allow volume boost above 100% for quiet streams. The HUD's 150 % reaches mpv as ≈146.8
        // (VolumeCurve's cube root), so this ceiling is never the limit; mpv soft-limits.
        setOptionString("volume-max", "150")
        // A/V sync on hardware decode: a few movies (high bitrate / 50–60 fps) decode just behind
        // real time, so the picture drifts slightly behind the audio. mpv's default framedrop is "vo",
        // which is a no-op with the direct mediacodec surface (the decoder presents its own frames) — so
        // nothing drops the late frames. "decoder+vo" lets mpv skip decoding late frames at the
        // MediaCodec stage to catch the picture back up to the audio clock. It only drops when actually
        // behind, so content that decodes in time is untouched.
        setOptionString("framedrop", "decoder+vo")
        // Quiet logcat in release; debug builds keep decoder/video-out logs for diagnosing
        // hwdec behavior on real TVs (which decoder engaged, why fallbacks happened).
        setOptionString("msg-level", if (tv.own.owntv.core.CoreBuildInfo.debug) "all=warn,vd=v,vo=v" else "all=warn")
        // Demuxer cache sized to the device (a fixed 256MiB OOM-killed real TVs — see PlayerBudget).
        setOptionString("cache", "yes")
        setOptionString("demuxer-max-bytes", budget.demuxerMaxBytes)
        setOptionString("demuxer-max-back-bytes", budget.demuxerBackBytes)
        setOptionString("demuxer-readahead-secs", budget.readaheadSecs)
        setOptionString("cache-secs", budget.cacheSecs)
        if (budget.lowSpec) {
            // GL diet for TV-class GPUs (e.g. PowerVR BXE on budget 4K panels): mpv's default
            // render path tone-maps 4K HDR in rgba16f with quality scalers — that alone drops
            // a TCL G10 to half-speed video. "fast" = bilinear scalers, no dither/deband.
            setOptionString("profile", "fast")
            setOptionString("fbo-format", "rgba8") // 4K rgba16f intermediates are ~64MB each
            setOptionString("tone-mapping", "clip") // cheapest HDR→SDR
        }
        setOptionString("network-timeout", "60")
        // Strict IPTV panels briefly answer 5xx (e.g. 509 connection-limit right after a channel
        // switch, while the old session still counts). Let FFmpeg retry those itself instead of
        // EOF-ing the stream — the demuxer cache rides over the gap with no visible interruption.
        setOptionString("stream-lavf-o", STREAM_RECONNECT_OPTIONS)
        setOptionString("user-agent", HttpClient.DEFAULT_USER_AGENT)
        setOptionString("sub-scale-with-window", "yes")
        // Subtitle appearance — applied at init so the very first subtitle of the session
        // already looks right. Each option is skipped entirely while it (or the master toggle)
        // is on "Default", leaving mpv's own value in place.
        if (subStyleOn) {
            if (SubtitleStyle.hasScale(subScale.toFloat())) setOptionString("sub-scale", subScale.toString())
            subFont?.let { setOptionString("sub-font", it.mpvFamilyName) }
            if (SubtitleStyle.hasColor(subColorHex)) setOptionString("sub-color", SubtitleStyle.mpvColor(subColorHex))
            if (SubtitleStyle.hasOpacity(subBgOpacity)) setOptionString("sub-back-color", SubtitleStyle.mpvBackColor(subBgOpacity))
            if (subPosition != SubtitleStyle.Position.DEFAULT) {
                setOptionString("sub-pos", SubtitleStyle.mpvSubPos(subPosition).toString())
                setOptionString("sub-align-x", SubtitleStyle.mpvAlignX(subPosition))
            }
            if (subStyleOverridesAss()) setOptionString("sub-ass-override", "force")
        }
        setOptionString("audio-delay", audioDelaySec.toString())
        // On mpv, night mode and volume levelling as FFmpeg filters (AudioDynamics.mpvFilter).
        setOptionString("af", mpvAudioFilter)
        mpvLanguageList(TrackLanguages.forEngine(prefAudioLang)).takeIf { it.isNotBlank() }?.let { setOptionString("alang", it) }
        if (prefSubLang.isNotBlank()) setOptionString("slang", mpvLanguageList(prefSubLang))
        setOptionString("subs-with-matching-audio", if (prefSubLang.isBlank()) "no" else "yes")
        // HDR passthrough: signal the source colorspace (incl. HDR10/HLG) to the display surface.
        setOptionString("target-colorspace-hint", "yes")
    }

    /**
     * True when the user's picks can only be honoured by discarding a file's own ASS styling —
     * mpv's default "yes" already lets [sub-color] through for plain SRT, but ASS wins otherwise.
     * A file left entirely on "Default" options keeps its authored styling untouched.
     */
    fun subStyleOverridesAss(): Boolean = subStyleOn && (
        subFont != null ||
        SubtitleStyle.hasColor(subColorHex) ||
            SubtitleStyle.hasOpacity(subBgOpacity) ||
            subPosition != SubtitleStyle.Position.DEFAULT
        )

    /**
     * Push the custom subtitle look onto the running mpv instance. Every option resolves to
     * mpv's own value when it's on "Default" (or the master toggle is off). Must run on the mpv
     * thread (call inside [mpvAsync]).
     *
     * Writing the defaults back is not optional: these properties persist on the instance, so
     * restoring them explicitly is the only thing that makes turning an option back to "Default"
     * take effect on a file that is already playing.
     */
    fun MpvCore.applySubtitleStyle() {
        val on = subStyleOn
        setPropertyDouble(
            "sub-scale",
            if (on && SubtitleStyle.hasScale(subScale.toFloat())) subScale else MPV_DEFAULT_SUB_SCALE,
        )
        setPropertyString("sub-font", if (on) subFont?.mpvFamilyName ?: MPV_DEFAULT_SUB_FONT else MPV_DEFAULT_SUB_FONT)
        setPropertyString(
            "sub-color",
            if (on && SubtitleStyle.hasColor(subColorHex)) SubtitleStyle.mpvColor(subColorHex) else MPV_DEFAULT_SUB_COLOR,
        )
        setPropertyString(
            "sub-back-color",
            if (on && SubtitleStyle.hasOpacity(subBgOpacity)) SubtitleStyle.mpvBackColor(subBgOpacity) else MPV_DEFAULT_SUB_BACK_COLOR,
        )
        val position = if (on) subPosition else SubtitleStyle.Position.DEFAULT
        setPropertyInt("sub-pos", SubtitleStyle.mpvSubPos(position))
        // Horizontal alignment is a newer mpv option than the rest — never let a build without it
        // take down the whole style update.
        runCatching { setPropertyString("sub-align-x", SubtitleStyle.mpvAlignX(position)) }
        setPropertyString("sub-ass-override", if (subStyleOverridesAss()) "force" else "yes")
    }

    /** [ms] is the delay the HUD shows; the engines get it plus the current output's extra delay. */
    fun applyAudioDelay(ms: Int) {
        audioDelayMs.value = ms
        val total = ms + outputAudioDelayMs
        audioDelaySec = total / 1000.0
        exoAudioDelay.delayMs = total
        if (isInitialized()) mpvAsync { setPropertyDouble("audio-delay", audioDelaySec) }
    }

    fun startCollectors() {
        playbackSettings.field { it.hwDecoding }.onEach { on ->
            hwDecoding = on
            if (isInitialized()) mpvAsync { applyRenderConfig() }
        }.launchIn(scope)
        playbackSettings.field { it.softwareDecodeAbove1080p }.onEach { on ->
            softwareAbove1080p = on
            exoEngine()?.softwareAbove1080p = on
        }.launchIn(scope)
        playbackSettings.field { it.preferSdr }.onEach { on ->
            preferSdr = on
            exoEngine()?.preferSdr = on
        }.launchIn(scope)
        playbackSettings.field { it.surroundMode }.onEach { mode ->
            val changed = surroundMode != mode
            surroundMode = mode
            // Touching the setting is the user asking the audio output for another chance.
            if (changed) AudioOutputPolicy.clearLatch()
            exoEngine()?.surroundMode = mode // read at ExoPlayer's build — the rebuild below picks it up
            // A reload re-inits the audio chain so the new channel layout takes effect on the playing stream.
            if (isInitialized()) {
                mpvAsync {
                    val sur = multichannelAllowed() // AUTO or Surround; see the surround pin in ensureInit
                    applyAudioChannels()
                    // Only ever pin, never "unpin": mpv's audio-format cannot be put back to automatic at
                    // runtime (it rejects both "" and "no"), and a 16-bit pin left on a stereo stream is
                    // exactly what stereo output uses anyway.
                    if (sur) setPropertyString("audio-format", "s16")
                    setPropertyString("audio-samplerate", if (sur) "48000" else "0")
                }
                reloadCurrentInPlace()
            }
        }.launchIn(scope)
        // mpv applies it to the file playing now; a handed-over film on its next start.
        playbackSettings.field { it.maxVideoHeight to it.mobileDataMaxVideoHeight }.onEach { (max, mobile) ->
            qualityMaxHeight = max; qualityMobileMaxHeight = mobile
            if (isInitialized() && !exoActive()) mpvAsync { applyMpvVideoQuality() }
        }.launchIn(scope)
        // The mobile-data limit follows a Wi-Fi ⇄ mobile switch mid-play, on either engine.
        @OptIn(ExperimentalCoroutinesApi::class)
        playbackSettings.field { it.mobileDataMaxVideoHeight > 0 }
            .flatMapLatest { on -> if (on) connectivity.isMetered.drop(1) else emptyFlow() }
            .onEach {
                if (exoActive()) exoEngine()?.qualityCap = qualityCap()
                else if (isInitialized()) mpvAsync { applyMpvVideoQuality() }
            }
            .launchIn(scope)
        // A live channel parked on "No internet" or "Lost connection" comes back by itself when the
        // network does, as it does on ExoPlayer — it used to wait for Retry.
        connectivity.isOnline.onEach { online -> if (online) resumeLiveOnNetworkBack() }.launchIn(scope)
        // Night mode and levelling on mpv — live, on the file playing now (the filter chain is rebuilt in place).
        playbackSettings.field { AudioDynamics.mpvFilter(it.nightMode, it.volumeLevelling) }.onEach { af ->
            mpvAudioFilter = af
            if (isInitialized()) applyMpvAudioFilter()
        }.launchIn(scope)
        playbackSettings.field { AudioDynamics.passthroughAllowed(it.audioPassthrough, it.nightMode, it.volumeLevelling) }.onEach { on ->
            val engine = exoEngine() ?: return@onEach
            if (engine.passthroughAllowed == on) return@onEach
            engine.passthroughAllowed = on
            if (exoActive()) rebuildExoInPlace()
        }.launchIn(scope)
        playbackSettings.field { it.autoPlayNext }.onEach { autoPlayNext = it }.launchIn(scope)
        // Applies from the next VOD / archive load.
        playbackSettings.field { it.vodEnginePreference }.onEach { vodEngine = it }.launchIn(scope)
        playbackSettings.field { it.liveEnginePreference }.onEach { liveEngine = it }.launchIn(scope)
        playbackSettings.field { it.measuredStreamStats }.onEach { on ->
            measuredStreamStats = on
            if (!on) exoEngine()?.setBitrateTrackingEnabled(false) // turning it off stops any in-flight measuring now
        }.launchIn(scope)
        playbackSettings.field { it.livePrerollSecs }.onEach { livePrerollSecs = it } // applies from the next live open
            .launchIn(scope)
        playbackSettings.field { it.liveBufferSeconds }.onEach {
            liveBufferSecs = it
            // Re-apply live to a playing live channel; VOD is untouched. Next-open covers the rest.
            // A playlist override outranks the global value, so a global change is not this tune's to apply.
            val budget = playerBudget()
            if (isInitialized() && isLiveContent() && liveBufferOverride == null && budget != null) {
                val live = MpvLiveBuffer.resolve(effectiveLiveBufferSecs(), effectivePrerollSecs(), budget)
                mpvAsync {
                    setPropertyString("demuxer-readahead-secs", live.readahead)
                    setPropertyString("cache-secs", live.cache)
                }
            }
        }.launchIn(scope)
        vodEngineStore.mpvUrls.onEach { vodPinnedMpv = it }.launchIn(scope)
        vodEngineStore.exoUrls.onEach { vodPinnedExo = it }.launchIn(scope)
        // Subtitle appearance. Moving anything back to "Default" — or turning the master toggle
        // OFF — has to actively restore mpv's own value: the properties were already set on the
        // running instance, so simply skipping the write would leave the last custom look on screen
        // until the next channel/file load.
        playbackSettings.field { it.subtitleStyleEnabled }.onEach { on ->
            subStyleOn = on
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.subtitleScaleMpv }.onEach { s ->
            subScale = s.toDouble()
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.subtitleFont }.onEach { font ->
            subFont = font
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.subtitleColor }.onEach { hex ->
            subColorHex = hex
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.subtitlePosition }.onEach { position ->
            subPosition = position
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.subtitleBgOpacity }.onEach { pct ->
            subBgOpacity = pct
            if (isInitialized()) mpvAsync { applySubtitleStyle() }
        }.launchIn(scope)
        playbackSettings.field { it.audioDelayMs }.onEach { ms ->
            baseAudioDelayMs = ms // the Settings default each new file resets to
            applyAudioDelay(ms)
        }.launchIn(scope)
        playbackSettings.outputAudioDelayMs(context).onEach { ms ->
            outputAudioDelayMs = ms
            android.util.Log.i(OwnTVPlayer.TAG, "output audio delay: $ms ms, engine total ${audioDelayMs.value + ms} ms")
            applyAudioDelay(audioDelayMs.value)
        }.launchIn(scope)
        // Clearing a preferred language has to be written through too. The property is already set on the
        // running core, so skipping the write on a blank value left the old preference in force — turning
        // "Preferred audio language" back to none did nothing until the app restarted. Empty is mpv's own
        // "no preference", which is exactly what a cleared setting means.
        playbackSettings.field { it.preferredAudioLang }.onEach { lang ->
            prefAudioLang = lang
            if (isInitialized()) mpvAsync { setPropertyString("alang", mpvLanguageList(TrackLanguages.forEngine(lang))) }
        }.launchIn(scope)
        playbackSettings.field { it.preferredSubLang }.onEach { lang ->
            prefSubLang = lang
            if (isInitialized()) mpvAsync {
                setPropertyString("slang", mpvLanguageList(lang))
                setPropertyString("subs-with-matching-audio", if (lang.isBlank()) "no" else "yes")
            }
        }.launchIn(scope)
        playbackSettings.field { it.defaultZoom }.onEach { name ->
            defaultZoom = runCatching { ZoomMode.valueOf(name) }.getOrDefault(ZoomMode.FIT)
        }.launchIn(scope)
        playbackSettings.field { it.defaultVolume }.onEach { defaultVolume = it }.launchIn(scope)
        playbackSettings.field { it.seekStepSec }.onEach { seekStepMs.value = it * 1000L }.launchIn(scope)
        // Auto frame rate drives the display-mode switch from the Compose surface; ExoPlayer has a
        // SECOND mechanism (Surface.setFrameRate) that must follow the same switch, so the value is
        // tracked here and handed to the handoff engine in [startExo].
        playbackSettings.field { it.autoFrameRateFilms }.onEach { autoFrameRateFilms = it }.launchIn(scope)
        playbackSettings.field { it.autoFrameRateLive }.onEach { autoFrameRateLive = it }.launchIn(scope)
        // Subtitle overlay is fed by OBSERVING "sub-text" (see eventProperty) — not polling. The old
        // 250 ms getPropertyString poll logged a "property unavailable" error 4×/sec whenever no line
        // was on screen, flooding logcat and burning a cross-thread call the whole time.
    }
}
