package tv.own.owntv.player

import kotlinx.coroutines.flow.MutableStateFlow
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.settings.LiveBuffer

// Snapshot of the live channel taken when the app backgrounds (screensaver / Home), so it can be restored
// on return — otherwise onStop frees the stream and a paused live channel never resumes (even on Play).
/**
 * A URL alone is not a channel. The tune carries a User-Agent, per-channel request headers and the
 * playlist's pre-buffer override, and a channel that needs a Referer or a custom UA to open needs
 * them on the way back too — restoring with the URL only 403s a channel that had just been playing.
 * The values are the ones the tune came in with (see `tunedUserAgent`), so the restore goes down
 * exactly the same path as a fresh tune, including the per-channel UA precedence. HUD Retry replays
 * the same value, so a field added to [LivePreviewEngine.play] is added here once and both paths carry it.
 */
internal data class TunedRequest(
    val url: String,
    val muted: Boolean,
    val meta: MediaMeta,
    val userAgent: String?,
    val prerollSecs: Int?,
    val liveBufferOverride: LiveBuffer.Override?,
    val httpHeaders: String?,
    val drmConfig: String?,
    val manifestType: String?,
    val directSource: String?,
)

/**
 * Everything about **one tune** that must be forgotten when the next channel starts.
 *
 * This exists because the alternative had already been written by hand: a 40-line prologue in
 * [LivePreviewEngine.play] clearing three dozen separate fields, where a field added later and not
 * added to that list would silently bleed from one channel into the next — a stale error, a stale
 * resolution badge, a retry budget the new channel had not spent. Grouping them means the reset is a
 * single assignment (`tune = TuneState()`) and cannot be partially forgotten.
 *
 * **Membership is the whole design.** A field belongs here if a NEW channel must not see the previous
 * channel's value. Fields that legitimately survive a tune stay in the engine, where being absent from
 * this class documents that they are deliberate: the request identity (`tunedUserAgent` and friends,
 * re-assigned unconditionally on every tune), `lastTunedUrl` (whose whole job is to be compared with
 * the *next* url), the learned per-provider quirks (session-scoped by design), the StateFlows the UI
 * collects (they must keep their identity, so they are reset by value in [LivePreviewEngine.play]),
 * and the helper objects with their own reset (`throughputTracker`, `fpsSample`, `audioWatchdog`).
 *
 * Mutable `var`s rather than an immutable snapshot, deliberately: these are written from the playback
 * thread, the frame-release thread and the main thread as they always were, and copy-on-write would
 * turn every one of those writes into a lost-update race. The six that were `@Volatile` before keep
 * that guarantee individually.
 */
/** One selectable audio / text track, as the Media3 track group plus the index inside it. */
internal data class AudioSel(val id: Int, val group: androidx.media3.common.TrackGroup, val trackIndex: Int)
internal data class TextSel(val id: Int, val group: androidx.media3.common.TrackGroup, val trackIndex: Int)

internal data class TuneState(
    /** What this load says about the provider refusing its segments. */
    val segments: SegmentRefusals = SegmentRefusals(),
    /** The provider answered at all. */
    @field:Volatile var answered: Boolean = false,
    /** The answer was refused by us ([SharedClips]): nothing more is asked for this tune. */
    @field:Volatile var notSent: Boolean = false,
    /** The answer was a file with a length, shared or not: its picture size is not the channel's. */
    @field:Volatile var fixedLength: Boolean = false,
    /** What the stream offers, kept over a reconnect. */
    var videoTracks: androidx.media3.common.Tracks? = null,
    /** The hung player of this channel was replaced once; a second time is the end. */
    var hangRecovered: Boolean = false,
    /** The error on screen is the answer: no other format and no other player can change it. */
    var terminal: Boolean = false,
    /** The tracks line last written, so only a change is. */
    var tracksLogged: String? = null,
    var healthPolls: Int = 0,
    /** Set just before our own stop()/release() touches the player, so the STATE_IDLE that follows is
     *  recognized as a clean, self-caused cancellation rather than an unexpected mid-live drop. */
    var stoppingIntentionally: Boolean = false,
    /** Programmatic codec/audio errors (more reliable than logcat for ExoPlayer, and survives the
     *  Android 14+ own-logcat lockdown). `MediaCodec.CodecException.diagnosticInfo` carries the exact
     *  code (e.g. 0x80001000); AudioSink errors name the audio failure. Preferred when present. */
    @field:Volatile var lastCodecError: String? = null,
    /** e.g. "OMX.realtek.video.decoder", for the spec line. */
    @field:Volatile var lastVideoDecoder: String? = null,
    /** Whether that decoder is hardware, per `DecoderNames` — null until one initialises, or when the
     *  name can't be classified. NOT the same thing as the Hardware decoding setting: renderer decoder
     *  fallback can quietly land a channel on software while the setting still reads on. */
    @field:Volatile var lastVideoDecoderHardware: Boolean? = null,
    var hasPlayed: Boolean = false,
    var retryCount: Int = 0,
    /** Errors after the first frame that say the stream's *content* is unplayable here (see
     *  [LivePreviewEngine.isContentFailure]); reset by sustained playback. */
    var contentFailures: Int = 0,
    /** Set once [contentFailures] reaches its limit: reconnecting cannot help, the other engine might. */
    var contentBroken: Boolean = false,
    /** When the current run of reconnects began (0 = none); see [LivePreviewEngine]'s RECONNECT_GIVE_UP_MS. */
    var failingSinceMs: Long = 0L,
    /** Decoder rebuilds started on this load — see [LivePreviewEngine.rebuildDecoderAndRetry]. */
    var decoderRebuilds: Int = 0,
    /** Frozen-picture detections on this tune — see [FrozenPictureLadder]; reset by sustained playback. */
    var frozenHits: Int = 0,
    /** A single failed prepare() fires both onPlayerError AND the STATE_IDLE that follows it — without
     *  this guard each one called reconnect() independently and burned two [retryCount] slots for one
     *  real failure. Set true while a reconnect's delayed re-prepare is scheduled/running; cleared right
     *  before that prepare() call so the NEXT genuine failure is free to trigger its own reconnect. */
    var reconnectPending: Boolean = false,
    /** Set true once [retryCount] is exhausted and the terminal error has been surfaced; stops the stall
     *  watchdog re-arming and stops error/IDLE calling reconnect() again until a fresh play()/retry(). */
    var gaveUp: Boolean = false,
    // --- pre-roll that the stream can't satisfy ---
    var flapWindowStartMs: Long = 0L,
    var flapCount: Int = 0,
    var flapWindowStartPos: Long = 0L,
    /** A no-pre-roll reopen is queued; ignore further flapping until it lands. */
    var prerollRetunePending: Boolean = false,
    /** The top-level request ended at an HLS manifest even though the submitted URL looked like raw TS. */
    @field:Volatile var responseWasHls: Boolean = false,
    var forceHlsForCurrentLoad: Boolean = false,
    var redirectedHlsRetryDone: Boolean = false,
    /** This load went to the HLS parser only because the panel was learned as redirecting `.ts` to a
     *  manifest — nothing about this channel said HLS (bug 8). */
    var hlsFromHostLesson: Boolean = false,
    /** The learned HLS route failed to parse this channel, so this tune opens it as plain TS. The panel is
     *  marked mixed only if that then shows a picture ([LiveStreamQuirks.firstFrameProvesMixed]). */
    var hlsLessonIgnored: Boolean = false,
    /** The top-level request ended at a DASH manifest even though nothing about the submitted URL said
     *  so — the only signal available for a stream that declares no `manifest_type` (v43). */
    @field:Volatile var responseWasDash: Boolean = false,
    var forceDashForCurrentLoad: Boolean = false,
    var redirectedDashRetryDone: Boolean = false,
    /** The last rung — the panel's own address — has been spent for this tune (v43). */
    var directSourceRetryDone: Boolean = false,
    /** The playlist shape is logged once per prepare (and again whenever we back off). */
    var playlistLogged: Boolean = false,
    /** This load was refused because the account's one session is still held (HTTP 458), and whether the
     *  single wait-and-retry that answers it has already been spent. */
    var sessionLimitSeen: Boolean = false,
    var sessionLimitRetryDone: Boolean = false,
    /** Whether this load has already spent its one retry under `HttpClient.FALLBACK_USER_AGENT`. */
    var uaRetryDone: Boolean = false,
    /** Whether this load has already tried the channel's `.ts`⇄`.m3u8` sibling. */
    var altFormatRetryDone: Boolean = false,
    /** Automatic 429 waits already spent on this tune. */
    var providerBackOffs: Int = 0,
    /** Seconds asked for by the most recent `Retry-After` on this tune. Written by the response
     *  interceptor, because response headers never reach the player's error callback. */
    @field:Volatile var providerRetryAfterSecs: Int? = null,
    // Audio/text tracks enumerated from the active stream (multi-language live, or a VOD file via M3U).
    var audioTrackList: List<TrackOption> = emptyList(),
    var audioSelections: List<AudioSel> = emptyList(),
    var textTrackList: List<TrackOption> = emptyList(),
    var textSelections: List<TextSel> = emptyList(),
    var noVideoTriggered: Boolean = false,
    var readySinceMs: Long = 0L,
    var hasAudioTrack: Boolean = false,
    /** Assumed true until this stream's own track list says otherwise — an audio-only channel is the
     *  exception, and assuming "no video" would arm the no-picture watchdog against every stream. */
    var hasVideoTrack: Boolean = true,
    var lastFrameCount: Int = 0,
    /** Latched true once ANY rendered frame has been seen this load. Frame-based freeze detection only
     *  fires AFTER this — so if the per-frame hook silently failed to register (or a stream renders no
     *  video at all), healthy playback never false-triggers a reconnect; the position check covers it. */
    var everRendered: Boolean = false,
    /** Media3's own first-frame callback — the only frame signal a tunneled decoder gives. */
    var firstFrameRendered: Boolean = false,
    var lastProgressPos: Long = -1L,
    /** `SystemClock.elapsedRealtime()` of the last forward position move. */
    var lastProgressWallMs: Long = 0L,
    var frozenChecks: Int = 0,
    /** elapsedRealtime of the pause the user (or the media session) asked for; 0 while not paused. */
    var pausedAtMs: Long = 0L,
    /** elapsedRealtime of the last play() call. Its first frame is timed by [FirstFrameGate]. */
    @field:Volatile var playStartedMs: Long = 0L,
)

/** Mutable backing flows shared across [LivePreviewEngine] and its internal collaborators. */
@androidx.media3.common.util.UnstableApi
internal class LiveEngineFlows {
    val videoQualities = MutableStateFlow<List<Int>>(emptyList())
    val videoQualityPick = MutableStateFlow<Int?>(null)
    val state = MutableStateFlow(LivePreviewEngine.State.IDLE)
    val videoAspect = MutableStateFlow<Float?>(null)
    val videoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    val streamChips = MutableStateFlow<List<String>>(emptyList())
    val isPlaying = MutableStateFlow(false)
    val buffering = MutableStateFlow(false)
    val error = MutableStateFlow<PlaybackFailure?>(null)
    val errorInfo = MutableStateFlow<ErrorInfo?>(null)
    val videoRes = MutableStateFlow<String?>(null)
    val volume = MutableStateFlow(100)
    val audioDelayMs = MutableStateFlow(0)
    val audioDelayTunneled = MutableStateFlow(false)
    val audioDelayRemembered = MutableStateFlow(false)
    val zoomMode = MutableStateFlow(ZoomMode.FIT)
    val audioCount = MutableStateFlow(0)
    val subCount = MutableStateFlow(0)
    val cues = MutableStateFlow<List<androidx.media3.common.text.Cue>>(emptyList())
    val subtitleOn = MutableStateFlow(false)
    val audioUnsupported = MutableStateFlow(false)
    val audioRuns = MutableStateFlow(false)
    val noVideoDetected = MutableStateFlow(false)
    val stalledSinceMs = MutableStateFlow<Long?>(null)
    val providerBackOff = MutableStateFlow<ProviderBackOff?>(null)
    val smoothnessHint = MutableStateFlow(false)
    val audioOnly = MutableStateFlow(false)
    val audioOnlyMedia = MutableStateFlow(false)
    val pictureAt = MutableStateFlow<Long?>(null)
    val surfaceGeneration = MutableStateFlow(0)
    val currentMeta = MutableStateFlow(MediaMeta())
    val segmentsRefused = MutableStateFlow(false)
    val videoFps = MutableStateFlow<Float?>(null)
    val livePicture = MutableStateFlow<LivePicture?>(null)
}

/** Per-engine session state shared across [LiveTuneSession], [LiveExoObservers], and [LiveRecoveryLadder]. */
internal class LiveSessionState {
    /** Everything this tune must forget when the next channel starts — see [TuneState]. One assignment
     *  in [LiveTuneSession.play] resets the lot, which is what stops a field being left out of the reset by accident. */
    @Volatile var tune = TuneState()
    /** URL the preview is currently on (null when stopped) — lets the VM skip a redundant reload. */
    @Volatile var currentUrl: String? = null
    var activeRoute = StreamRoute.PROGRESSIVE
    val activeIsHls: Boolean get() = activeRoute == StreamRoute.HLS
    /** The tuned channel carries a User-Agent the user configured (per-source or per-channel). An explicit
     *  setting is a decision, so it is never swapped out for the fallback identity below. */
    var uaIsCustom = false
    /** The URL of the previous tune, so [LiveTuneSession.play] can tell a genuine zap from the same channel re-opening
     *  (retry, decoder rebuild, background restore) and keep that channel's volume boost. */
    var lastTunedUrl: String? = null
    /**
     * The identity the current channel was tuned with, exactly as the caller supplied it, so recovery
     * (HUD Retry, background restore) replays the same request instead of re-opening with the URL alone.
     *
     * Kept RAW on purpose. Handing the resolved `currentUa` back would read as a user-configured
     * per-channel UA ([uaIsCustom]) and silently disable the fallback-User-Agent retry rung.
     */
    @Volatile var tunedUserAgent: String? = null
    @Volatile var tunedPrerollSecs: Int? = null
    @Volatile var tunedLiveBufferOverride: LiveBuffer.Override? = null
    @Volatile var tunedHttpHeaders: String? = null
    /** This channel's DRM licence details, decoded once per tune; null for a plain stream. */
    @Volatile var currentDrm: tv.own.owntv.core.drm.DrmConfig? = null
    @Volatile var tunedDrmConfig: String? = null
    /** The container this channel DECLARED, decoded once per tune (v43); null = infer from the URL. */
    @Volatile var currentManifestType: tv.own.owntv.core.player.ManifestType? = null
    @Volatile var tunedManifestType: String? = null
    /** The panel's own URL for this channel, kept for the last-resort rung only (v43). */
    @Volatile var tunedDirectSource: String? = null
    @Volatile var backgroundRestore: TunedRequest? = null
}

@androidx.media3.common.util.UnstableApi
internal fun LivePreviewEngine.State.toPlaybackState(): PlaybackState = when (this) {
    LivePreviewEngine.State.IDLE -> PlaybackState.IDLE
    LivePreviewEngine.State.LOADING -> PlaybackState.LOADING
    LivePreviewEngine.State.PLAYING -> PlaybackState.PLAYING
    LivePreviewEngine.State.ERROR -> PlaybackState.ERROR
}
