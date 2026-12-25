package tv.own.owntv.player

// Snapshot of a non-live item taken when the app backgrounds (screensaver / Home), so it can be restored
// paused at its position on return — otherwise the stream is freed and Play does nothing until a reload.
/** A URL and a position are not enough to reopen an item: the request identity ([userAgent],
 *  [httpHeaders]) and, for an expiring-URL source, its [reconnectProvider] have to come back with it,
 *  or the restore 403s a movie that had just been playing. So do its licence ([drmConfig]), declared
 *  container, per-playlist engine and — for an episode — the whole [queue], or it came back with no
 *  next/previous and nothing to roll into at its end. */
internal data class BackgroundRestore(
    val url: String,
    val meta: MediaMeta,
    val positionMs: Long,
    val wasPlaying: Boolean,
    val userAgent: String?,
    val httpHeaders: String?,
    val reconnectProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider?,
    val isArchive: Boolean,
    val drmConfig: String?,
    val manifestType: String?,
    val vodEngineOverride: tv.own.owntv.core.player.EnginePreference?,
    val queue: List<PlaylistItem>,
    val queueIndex: Int,
    val queueUserAgent: String?,
)

/** What mpv said about a file it just opened, read on the event thread while that is still true. */
internal class OpenedFile(
    val audio: List<TrackOption>,
    val subs: List<TrackOption>,
    val video: List<Pair<Int, Int>>?,
    val paused: Boolean?,
    val height: Int?,
    val width: Int?,
    /** Each video track's HLS variant bandwidth (`hls-bitrate`), by id; empty when not HLS. */
    val videoBitrates: Map<Int, Long>,
    /** The size of each video track it offers, 0 where it does not say; null for a file of a fixed length. */
    val liveSizes: List<Pair<Int, Int>>?,
)

/**
 * The two groups of per-playback state in [OwnTVPlayer], split exactly as the player's own reset was
 * already split - because that split is load-bearing, not incidental.
 *
 * [LoadState] is cleared on **every** load, including a silent retry or a software-fallback reload of
 * the same item. [ItemState] is cleared only when a **genuinely new** item starts (`resetRetries`),
 * because a retry of the same film must keep what it has already tried: an item whose retry budget and
 * "already tried software / the other extension / the fallback UA" flags reset on each attempt would
 * retry forever.
 *
 * They exist for the same reason as `TuneState` next door. The reset used to be two hand-written lists
 * of three dozen assignments, and a field added later but not added to the right list bleeds into the
 * next film - or, worse, into the next retry, where a spent rung looks unspent. One assignment each
 * cannot be partially done.
 *
 * **Deliberately NOT here:** the item's identity (title, url, contentKey and friends, assigned
 * unconditionally on every load, so they cannot go stale), the StateFlows the HUD collects (they must
 * keep their identity and are reset by value in `loadUrl`), the collections with their own clear
 * (`sessionExternalSubs`), and everything the user's settings own. Absence from these classes is a
 * statement that a field legitimately outlives a load.
 *
 * Mutable `var`s, like `TuneState`: these are written from mpv's log thread and command worker as well as the
 * main thread, exactly as before, and the fields that were `@Volatile` keep that individually.
 */
internal data class LoadState(
    /** The video sizes a live stream offers; null until it opened, and for a file of a fixed length. */
    var liveSizes: List<Pair<Int, Int>>? = null,
    /** Set when mpv fires EVENT_FILE_LOADED; with [loadStartTime] it decides which stage of the
     *  VOD/archive load watchdog applies - open timeout at 10s, moov-at-end at 6s, decode at 7s. */
    var fileLoaded: Boolean = false,
    /** When [fileLoaded] became true (elapsedRealtime); the decoder's own wait starts here. */
    var fileLoadedAt: Long = 0L,
    /** The load generation [fileLoaded] became true in; a stop or a newer load moves on from it. */
    @field:Volatile var fileLoadedGeneration: Int = -1,
    /** When loadUrl started (elapsedRealtime, like every watchdog time here — an NTP correction right
     *  after boot must not fire or postpone one), for the watchdog stages above. */
    var loadStartTime: Long = 0L,
    /** Load this item paused (restoring a backgrounded VOD). */
    @field:Volatile var pendingStartPaused: Boolean = false,
    /** mpv took [pendingSeekMs] as its `start` option, so the file opens there and needs no seek after. */
    @field:Volatile var openedAtStart: Boolean = false,
    /** A VOD load that wants to start on ExoPlayer but arrived before the surface exists (first open):
     *  attachSurface flushes pendingUrl into startExo instead of mpv's startLoad. */
    @field:Volatile var pendingExoStart: Boolean = false,
    /** The image subtitle a deferred Exo start ([pendingExoStart]) must select once its surface arrives. */
    var pendingExoSub: TrackOption? = null,
    /** Last warn/error-level mpv log line (e.g. "ffmpeg: http: HTTP error 400"). Snapshotted into the
     *  error info when one surfaces, so the HUD can show the real cause. */
    @field:Volatile var lastMpvError: String? = null,
    /** Broken-timestamp detection. Touched from mpv's log thread. */
    @field:Volatile var brokenPtsHits: Int = 0,
    @field:Volatile var brokenPtsHandled: Boolean = false,
    var expectingPlayback: Boolean = false,
    /** elapsedRealtime when mpv last went paused on this load; 0 while playing. */
    @field:Volatile var pausedAtMs: Long = 0L,
    var pendingSeekMs: Long = 0L,
    /** Decode watchdog: if a >1080p video ends up on the software decoder, playback is aborted with a
     *  friendly error - CPU-decoding 4K on a TV chip stutters, overheats and OOM-kills the app (observed
     *  on a TCL G10). These arrive with mpv's events per loaded file. */
    @field:Volatile var currentHwdec: String? = null,
    /** For the error screen's media spec line. */
    @field:Volatile var currentVideoCodec: String? = null,
    @field:Volatile var currentHeightPx: Int = 0,
    @field:Volatile var currentWidthPx: Int = 0,
    /** The size the picture is meant to be shown at — the stored size with the stream's pixel shape
     *  applied (a wide film kept in a narrower frame). 0 until an engine reports it. */
    @field:Volatile var displayWidthPx: Int = 0,
    @field:Volatile var displayHeightPx: Int = 0,
    @field:Volatile var decodeGuardTripped: Boolean = false,
    /** When mpv first reported a video size for this load (elapsedRealtime); 0 = not yet. Timing log only. */
    @field:Volatile var firstVideoAt: Long = 0L,
    /** The live first-position timing line has been logged for this load. */
    @field:Volatile var firstPositionLogged: Boolean = false,
    /** The CH+/− press this item was tuned for (elapsedRealtime), claimed at load; null = not a zap. */
    val zapPressAt: Long? = null,
    /** The film cache has been re-sized from the measured bitrate (or needs none) — see maybeRefineFilmCache. */
    @field:Volatile var filmCacheRefined: Boolean = false,
    /** "Prefer SDR": the SDR video tracks of an HLS stream that also has HDR ones; null = no restriction. */
    @field:Volatile var sdrTrackIds: Set<Int>? = null,
)

internal data class ItemState(
    /** Silent auto-retry budget for a load that fails to start (cold-boot decoder-busy, a provider 5xx,
     *  the surface-timing race). Counts up across retries with backoff, then the error UI takes over. */
    @field:Volatile var autoRetries: Int = 0,
    /** Set when the user hits "Cancel" on the next-episode countdown card - suppresses the automatic
     *  end-of-file advance for the CURRENT item only. */
    var autoNextCancelled: Boolean = false,
    var liveStallReconnects: Int = 0,
    /** A stream that will not start on the extension it was asked for is retried once on the other one -
     *  `.ts` or `.m3u8` - before erroring. For live that covers the panel which only serves HLS; for a
     *  catch-up archive the opposite, a panel whose live edge remuxes to HLS while its timeshift server
     *  only ever has `.ts` on disk. */
    @field:Volatile var triedAltFormat: Boolean = false,
    /** This channel's early EOF has been checked once ([MpvLiveProbes.checkEarlyEof]). One shot, so a
     *  response that keeps ending early falls through to the open timeout instead of reloading forever. */
    @field:Volatile var eofChecked: Boolean = false,
    /** The catch-up `timeshift.php` query form - a SEPARATE alternate from the extension swap, for the
     *  panels that reject the path-style archive URL outright. Sharing one flag with [triedAltFormat]
     *  meant whichever alternate ran first consumed the other's turn. */
    @field:Volatile var triedCatchupPhpForm: Boolean = false,
    /** The URL the extension swap is derived from: the item's ORIGINAL url, not the live `currentUrl`.
     *  Once the `timeshift.php` alternate has loaded there is no extension left to swap. */
    @field:Volatile var altFormatBaseUrl: String? = null,
    /** FFmpeg error tolerance for this load - the retry rung for a stream mpv's strict demuxer defaults
     *  reject. [triedTolerantDemux] keeps it to a single attempt. */
    @field:Volatile var tolerantDemuxThisLoad: Boolean = false,
    @field:Volatile var triedTolerantDemux: Boolean = false,
    /** With no custom User-Agent, a failed load is retried once under the neutral FALLBACK_USER_AGENT -
     *  some panels sit behind a WAF that blocklists player identities by name. */
    @field:Volatile var triedUaFallback: Boolean = false,
    /** That retry is in flight: if it loads, the panel really was refusing the default identity, and the
     *  lesson is recorded panel-wide in `LiveStreamQuirks`. */
    @field:Volatile var uaFallbackPending: Boolean = false,
    /** T_OPEN first-strike: a hung open gets ONE silent hard-reset + reload of the same item before any
     *  error is shown. Covers auto-play advancing while the provider still holds the previous episode's
     *  connection slot. */
    var triedOpenReset: Boolean = false,
    /** The same one silent hard-reset + reload, for a load that froze on its first frame instead. */
    var triedFrozenReset: Boolean = false,
    /** Silent reloads from the current position a VOD that died mid-stream has used, and the position of
     *  the last one — the budget is Settings → Reconnect attempts, earned back by a minute of playback. */
    var midStreamReloads: Int = 0,
    var midStreamReloadAtMs: Long = 0L,
    @field:Volatile var triedExoVodFallback: Boolean = false,
    /** A text subtitle picked while an Exo handoff is active: applied after mpv reloads (FILE_LOADED). */
    @field:Volatile var pendingSelectSid: Int? = null,
    /** An external subtitle added while an Exo image-sub handoff was active: attached after mpv reloads. */
    @field:Volatile var pendingExternalAdd: OwnTVPlayer.ExternalSub? = null,
    /** Embedded sub to re-select after an Exo to mpv toggle reload (0-based ordinal among sub tracks). */
    @field:Volatile var pendingSelectSubOrdinal: Int? = null,
    /** The external sub a deferred Exo start must select (engine toggle with an external sub active). */
    @field:Volatile var pendingExoExternalSelect: OwnTVPlayer.ExternalSub? = null,
    /** ExoPlayer-preferred mode: the item STARTED on Exo, so an Exo failure falls back to mpv (the
     *  reverse chain); a later terminal mpv failure shows the combined error. */
    @field:Volatile var exoPrimaryThisItem: Boolean = false,
    @field:Volatile var exoFailureBeforeMpv: PlaybackFailure? = null,
    /** Engine-fallback state: a VOD that terminally failed on mpv is retried once on ExoPlayer. While
     *  this is set, Exo owns playback as a *player* (not an image-sub handoff). */
    @field:Volatile var exoVodFallback: Boolean = false,
    @field:Volatile var forceFullProbe: Boolean = false,
    /** This item is a catch-up / live-rewind ARCHIVE (timeshift) stream rather than a normal VOD file.
     *  Archives start mid-GOP and are served without Range support, which changes three things: they
     *  never start on the Exo-primary route, they resume from 0 across an engine switch, and a decode
     *  failure gets the software rescue. */
    @field:Volatile var archiveThisItem: Boolean = false,
    /** A stream the hardware decoder cannot start (weak TV decoders reject some otherwise-fine files) is
     *  retried ONCE in pure software, per item, before the error shows. Never changes the user setting. */
    @field:Volatile var forceSoftwareThisLoad: Boolean = false,
    /** The RESCUE rung between "direct hardware" and "software 1080p or less": hwdec=mediacodec-copy
     *  + vo=gpu - still hardware decoding, but frames are copied out and composited by GL. The default
     *  only for a catch-up archive, whose first frame froze the direct path; otherwise it exists
     *  for the 4K file the direct path cannot open at all. */
    @field:Volatile var forceCopyThisLoad: Boolean = false,
    @field:Volatile var triedCopyRescue: Boolean = false,
    /** CEA-608/708 CC text is decoder side data the hardware decoder never surfaces, so the synthetic CC
     *  track stays empty under hwdec. While a CC track is selected we decode in software. */
    @field:Volatile var ccSoftwareOverride: Boolean = false,
)
