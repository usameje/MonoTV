package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.player.VodEngineStore
import tv.own.owntv.player.MpvTimings.CORE_RESET_SETTLE_MS
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.SURFACE_HANDOFF_MS

/**
 * Coordinates VOD engine fallbacks (mpv ↔ ExoPlayer) and the HUD manual VOD engine toggle for
 * [OwnTVPlayer], preserving single-connection ordering, MediaCodec settle delays, fresh surfaces,
 * subtitle carry-over, and per-item engine pins.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VodEngineSwitch(
    private val scope: CoroutineScope,
    private val vodEngineStore: VodEngineStore,
    private val settingsBinder: MpvSettingsBinder,
    private val trackManager: MpvTrackManager,
    private val position: StateFlow<Long>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val surfaceResetToken: MutableStateFlow<Int>,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val currentContentKey: () -> String?,
    private val loadGeneration: () -> Int,
    private val bumpLoadGeneration: () -> Unit,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val exoActive: () -> Boolean,
    private val setMpvFailureBeforeFallback: (PlaybackFailure?) -> Unit,
    private val attachedSurface: () -> Surface?,
    private val setPendingUrl: (String?) -> Unit,
    private val setForceSurfaceResetNextLoad: (Boolean) -> Unit,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val audioCodecSafeForExo: () -> Boolean,
    private val cancelErrorAndVideoChecks: () -> Unit,
    private val hardReset: () -> Unit,
    private val startExo: (url: String, pos: Long, surface: Surface?, sub: TrackOption?) -> Unit,
    private val deactivateExo: () -> Unit,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
        isArchive: Boolean,
    ) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
    private val stopWithStopClassification: MpvCore.(String) -> Unit,
    private val setMpvHasSurface: (Boolean) -> Unit,
    private val context: Context? = null,
    private val lastExoFailure: () -> MpvFallbackLog.ExoFailureContext? = { null },
) {
    /**
     * Terminal mpv failure on a VOD → retry the same item ONCE on ExoPlayer before surfacing an error
     * (some devices/streams play on ExoPlayer's MediaCodec path where mpv's can't — the Live TV screen
     * already works this way, just in the other direction). Returns true when the fallback was started,
     * in which case the caller must NOT surface its error.
     *
     * [mpvStuck] = mpv's core may be blocked in a stuck HTTP read (the hard-reset path): the instance is
     * destroyed to abort the connection instead of being politely stopped — an IPTV panel capping VOD at
     * one connection would otherwise refuse ExoPlayer's open while mpv still holds the slot.
     */
    fun fallbackToExoVod(mpvError: PlaybackFailure, mpvStuck: Boolean): Boolean {
        if (isLiveContent() || exoActive() || item().triedExoVodFallback) return false
        if (!settingsBinder.itemEngine.allowsHandover) {
            android.util.Log.w(OwnTVPlayer.TAG, "VOD failed on mpv but the engine setting is mpv-only — no fallback")
            return false
        }
        val url = currentUrl() ?: return false
        val localAudio = currentMetaSnapshot().isAudioItem
        if (attachedSurface() == null && !localAudio) return false
        if (!audioCodecSafeForExo()) {
            android.util.Log.w(OwnTVPlayer.TAG, "VOD failed on mpv but audio codec unsafe for ExoPlayer — no fallback")
            return false
        }
        item().triedExoVodFallback = true
        item().exoVodFallback = true
        setMpvFailureBeforeFallback(mpvError)
        android.util.Log.w(OwnTVPlayer.TAG, "VOD terminally failed on mpv ($mpvError) — falling back to ExoPlayer")
        // Resume where mpv got to only if the file actually opened; otherwise _position is stale from the
        // previous item — use the intended start position instead.
        val pos = if (load().fileLoaded && position.value > 0) position.value else load().pendingSeekMs
        bumpLoadGeneration() // supersede any mpv retry/watchdog work for this item
        val gen = loadGeneration()
        cancelErrorAndVideoChecks()
        load().expectingPlayback = false
        error.value = null
        buffering.value = true
        load().currentHwdec = null // keep the mpv decode guard inert while ExoPlayer owns playback
        if (mpvStuck) {
            hardReset()
            // The reset moves the generation on itself; the start below belongs to the one after it.
            // Checked against the one before, it always looked superseded and never ran — the film
            // stayed on its spinner with no error.
            val resetGen = loadGeneration()
            // hardReset() destroys mpv on its own thread and forces a fresh Surface; give the core a
            // moment to die (it holds the panel's connection slot), then arm the deferred Exo start and
            // request ANOTHER surface recreate. Grabbing `attachedSurface` here instead would race the
            // recreate hardReset() just triggered: the old surface is already abandoned but not yet
            // reported destroyed, so ExoPlayer configures onto a dead window and dies with
            // `nativeWindowConnect returned an error: Invalid argument (-22)` → "failed on both engines"
            // for an item that plays fine on retry. Routing through load.pendingExoStart guarantees the
            // surface startExo receives was created AFTER this point.
            scope.launch {
                delay(CORE_RESET_SETTLE_MS)
                if (resetGen != loadGeneration()) return@launch // superseded (user zapped/backed out meanwhile)
                if (localAudio) {
                    startExo(url, pos, null, null)
                    return@launch
                }
                setPendingUrl(url)
                load().pendingSeekMs = pos
                load().pendingExoSub = null
                load().pendingStartPaused = false
                load().pendingExoStart = true
                surfaceResetToken.value++
            }
        } else {
            // mpv is responsive (END_FILE / decode guard): stop it cleanly to free the connection +
            // decoder, then start ExoPlayer — same single-owner ordering as the image-sub handoff.
            mpvAsync {
                stopWithStopClassification("exo vod fallback")
                setPropertyString("vo", "null")
                runCatching { this.detachSurface() }; setMpvHasSurface(false)
                scope.launch {
                    delay(SURFACE_HANDOFF_MS) // let mpv's MediaCodec release — a busy decoder would fail Exo instantly
                    if (gen != loadGeneration()) return@launch // another item started meanwhile; it owns the surface
                    val s = attachedSurface().takeUnless { localAudio }
                    if (s == null && !localAudio) return@launch
                    startExo(url, pos, s, null)
                }
            }
        }
        return true
    }

    /** ExoPlayer-preferred mode: the item started on Exo and Exo failed — retry it on mpv (the reverse
     *  of [fallbackToExoVod]). mpv gets its full retry ladder; a terminal mpv failure after this shows
     *  the combined both-engines error via `vodErrorMessage`. */
    fun fallbackToMpvVod(exoError: PlaybackFailure) {
        if (!exoActive()) return
        val url = currentUrl() ?: return
        val failureContext = lastExoFailure()
        android.util.Log.w(OwnTVPlayer.TAG, "VOD terminally failed on ExoPlayer ($exoError) — falling back to mpv")
        MpvFallbackLog.recordVodAutoFallback(context, isArchive = item().archiveThisItem, failure = exoError, exoContext = failureContext)
        val pos = engineSwitchResumePos()
        item().exoFailureBeforeMpv = exoError
        item().exoPrimaryThisItem = false
        item().triedExoVodFallback = true // never bounce this item back to Exo
        // mpv starts on its OWN hardware rung and walks its own ladder from there (hardware → copy →
        // software). "ExoPlayer couldn't decode this in hardware" says nothing about mpv's hardware
        // path: the two negotiate MediaCodec differently, which is the whole reason both engines
        // exist. Carrying Exo's software verdict over would skip the rung most likely to work.
        item().forceSoftwareThisLoad = false
        item().triedCopyRescue = false
        deactivateExo()
        buffering.value = true
        loadUrl(url, currentMetaSnapshot(), false, pos, false, item().archiveThisItem)
    }

    /** HUD engine toggle for VOD: switch the CURRENT movie/episode between mpv and ExoPlayer at the same
     *  position, without touching the global "Movies & Series player" setting. Lets the user check which
     *  engine exposes the tracks/behavior they need (e.g. mpv-only subtitle or audio tracks after an
     *  ExoPlayer start, or the reverse). Not persisted — the next item follows the setting again. */
    fun toggleVodEngine() {
        if (isLiveContent()) return
        val url = currentUrl() ?: return
        // Both directions swap one MediaCodec session for another on TV-class silicon: the outgoing
        // decoder takes a moment to release, and the surface it rendered to stays dirty (Realtek
        // 0x80001000). So each direction waits a settle beat AND starts the incoming engine on a FRESH
        // surface — same recipe as the autoplay >1080p fix — otherwise the incoming engine hits
        // "decoder busy", errors, and (via the auto-fallback) bounces straight back.
        if (exoActive()) {
            // → mpv. Manual choice: clear the chain state so this doesn't read as "mpv after Exo failed"
            // (which would turn a later mpv failure into the combined error) and re-arm the auto-fallback.
            android.util.Log.i(OwnTVPlayer.TAG, "HUD engine toggle: ExoPlayer → mpv")
            MpvFallbackLog.record(
                context = null,
                scope = if (item().archiveThisItem) MpvFallbackLog.Scope.ARCHIVE else MpvFallbackLog.Scope.VOD,
                trigger = MpvFallbackLog.Trigger.MANUAL_TOGGLE,
                reason = MpvFallbackLog.Reason.USER_MANUAL_TOGGLE,
                ffmpegAvailable = FfmpegAudio.available,
                detail = "hud_toggle",
            )
            val pos = engineSwitchResumePos()
            // Carry the active subtitle across the switch: an external sub re-attaches + selects
            // after mpv reloads; an embedded pick re-selects by its ordinal among sub tracks.
            val selSub = trackManager.subTrackList.value.firstOrNull { it.selected }
            val extSel = selSub?.let { s -> trackManager.sessionExternalSubs.firstOrNull { it.title == s.label } }
            if (extSel != null) item().pendingExternalAdd = extSel
            else if (selSub != null) item().pendingSelectSubOrdinal = selSub.typeIndex.takeIf { it >= 0 }
            item().exoPrimaryThisItem = false
            item().exoFailureBeforeMpv = null
            deactivateExo() // releases Exo's codec
            item().triedExoVodFallback = false // re-arm the auto-fallback for the manual choice
            // The click is a per-item exception to the global setting, so it also re-opens the handover
            // an "only" mode would otherwise forbid — the user is switching engines by hand precisely
            // because the one the setting names is not working for this item.
            settingsBinder.itemEngine = tv.own.owntv.core.player.EnginePreference.MPV_FIRST
            buffering.value = true
            // Remember the choice for THIS item (like Live's compatibility mode remembers the channel).
            scope.launch { vodEngineStore.pin(currentContentKey() ?: url, tv.own.owntv.core.player.VodEnginePin.MPV) }
            scope.launch {
                delay(DECODER_RELEASE_MS) // let ExoPlayer's MediaCodec finish releasing before mpv claims the decoder
                if (currentUrl() != url) return@launch // superseded (user zapped/backed out meanwhile)
                setForceSurfaceResetNextLoad(true)
                loadUrl(url, currentMetaSnapshot(), false, pos, false, item().archiveThisItem)
            }
        } else {
            // → ExoPlayer. Marked primary so an Exo failure falls back to mpv instead of erroring as
            // "both engines failed"; same mpv-first single-connection ordering as the preferred-engine path.
            val localAudio = currentMetaSnapshot().isAudioItem
            if (attachedSurface() == null && !localAudio) return
            android.util.Log.i(OwnTVPlayer.TAG, "HUD engine toggle: mpv → ExoPlayer")
            // The same rule as the other direction: a catch-up archive has no Range support, so it restarts
            // at its beginning. Handed an offset, ExoPlayer waited on it with one input buffer queued until
            // its no-frame watchdog (12 s) restarted it at 0 — in software, on the TCL.
            val pos = if (item().archiveThisItem) 0L else if (load().fileLoaded && position.value > 0) position.value else load().pendingSeekMs
            // Carry the active subtitle across the switch: session externals are re-seeded into
            // ExoPlayer by startExo — an active external is selected there by label, an embedded pick
            // by its ordinal (via load.pendingExoSub).
            val selSub = trackManager.subTrackList.value.firstOrNull { it.selected }
            item().pendingExoExternalSelect = selSub?.let { s -> trackManager.sessionExternalSubs.firstOrNull { it.title == s.label } }
            val carrySub = if (item().pendingExoExternalSelect == null) selSub else null
            item().exoPrimaryThisItem = true
            item().exoVodFallback = true
            setMpvFailureBeforeFallback(null)
            item().triedExoVodFallback = false
            settingsBinder.itemEngine = tv.own.owntv.core.player.EnginePreference.EXO_FIRST // see the mpv branch above
            bumpLoadGeneration() // supersede mpv retry/watchdog work for this item
            val gen = loadGeneration()
            cancelErrorAndVideoChecks()
            load().expectingPlayback = false
            error.value = null
            buffering.value = true
            load().currentHwdec = null // keep the mpv decode guard inert while ExoPlayer owns playback
            load().pendingSeekMs = pos
            load().pendingStartPaused = false
            // Remember the choice for THIS item (like Live's compatibility mode remembers the channel).
            scope.launch { vodEngineStore.pin(currentContentKey() ?: url, tv.own.owntv.core.player.VodEnginePin.EXO) }
            mpvAsync {
                stopWithStopClassification("manual engine toggle")
                setPropertyString("vo", "null")
                runCatching { this.detachSurface() }; setMpvHasSurface(false)
                scope.launch {
                    delay(DECODER_RELEASE_MS) // let mpv's MediaCodec finish releasing before ExoPlayer claims the decoder
                    if (gen != loadGeneration()) return@launch // superseded meanwhile
                    if (localAudio) {
                        startExo(url, pos, null, carrySub)
                        return@launch
                    }
                    // Start Exo on a FRESH surface: attachSurface sees load.pendingExoStart and routes the
                    // recreated surface straight into startExo (mpv never touches it).
                    setPendingUrl(url)
                    load().pendingExoSub = carrySub
                    load().pendingExoStart = true
                    surfaceResetToken.value++
                }
            }
        }
    }

    /**
     * Where mpv should resume when an item is handed back to it (engine toggle or Exo fallback).
     *
     * Normally that's the current position. But a catch-up archive ([ItemState.archiveThisItem]) is served
     * by the panel as a plain stream with no Range support, so re-opening it at an offset fails outright:
     * the MOOV-AT-END watchdog aborts ("server lacks Range support") and the user gets a "failed on both
     * engines" error for a programme mpv had been playing happily seconds earlier. Restarting the archive
     * from the beginning actually plays — and for a "Watch from start" programme that's the intended
     * position anyway.
     */
    internal fun engineSwitchResumePos(): Long =
        if (item().archiveThisItem) 0L
        else if (position.value > 0) position.value
        else load().pendingSeekMs
}
