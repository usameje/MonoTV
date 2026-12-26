package tv.own.owntv.player

import dev.jdtech.mpv.MPVLib
import kotlinx.coroutines.CompletableDeferred
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.player.MpvFailurePolicy.BROKEN_PTS_RX
import tv.own.owntv.player.MpvFailurePolicy.COPY_PROBE_NOISE_RX
import tv.own.owntv.player.MpvFailurePolicy.FAILURE_RX
import tv.own.owntv.player.MpvFailurePolicy.GENERIC_FAIL_RX
import tv.own.owntv.player.MpvFailurePolicy.VIDEO_CHAIN_FAILED_RX
import tv.own.owntv.player.MpvFailurePolicy.endFileReasonName

internal class MpvCoreObservers(
    private val session: MpvCoreSession,
    private val trackManager: MpvTrackManager,
    private val watchdogs: MpvWatchdogs,
    private val mpvLiveProbes: MpvLiveProbes,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val videoChainFailed: () -> CompletableDeferred<Unit>,
    private val isLiveContent: () -> Boolean,
    private val loadGeneration: () -> Int,
    private val exoActive: () -> Boolean,
    private val onMain: (() -> Unit) -> Unit,
    private val onSubTextCleared: () -> Unit,
    private val onPropertyLong: (String, Long) -> Unit,
    private val onPropertyBoolean: (String, Boolean) -> Unit,
    private val onPropertyString: (String, String) -> Unit,
    private val onPropertyDouble: (String, Double) -> Unit,
    private val onFileLoaded: (Int, OpenedFile) -> Unit,
    private val onEndFile: (Int) -> Unit,
    private val onPlaybackRestart: () -> Unit = {},
) : MPVLib.EventObserver {
    // Captures mpv's own error output (msg-level=warn, set even in release) so the real failure reason is
    // available to show the user. Keeps error/fatal lines, plus warn lines that look like an actual failure
    // (HTTP codes, "failed", "unrecognized", etc.) — ignoring benign per-frame warnings.
    /** mpv's log thread only. */
    private val logRepeats = LogRepeats()
    val logObserver: MPVLib.LogObserver = object : MPVLib.LogObserver {
        override fun logMessage(prefix: String, level: Int, text: String) {
            val t = text.trim()
            if (t.isEmpty()) return
            if (t.contains("MediaBrowser Client=", ignoreCase = true)) return
            if (isLiveContent() && BROKEN_PTS_RX.containsMatchIn(t)) watchdogs.noteBrokenTimestamp()
            if (isLiveContent()) LiveStreamQuirks.eofReconnectOffset(t)?.let(mpvLiveProbes::noteEofReconnect)
            // A broken-timestamp warning says "invalid", but it is a per-frame symptom, not a failure: kept, it
            // was a diagnostics write on nearly every frame of such a feed and became the load's error reason.
            val keep = level <= 20 /* error/fatal */ ||
                (level <= 30 /* warn */ && FAILURE_RX.containsMatchIn(t) && !BROKEN_PTS_RX.containsMatchIn(t))
            if (!keep) return
            val safe = HttpClient.redactUrl("${prefix.trim().trimEnd(':')}: $t")
            // The rolling diagnostic file follows a live stream across the ExoPlayer -> mpv fallback.
            // mpv can include the full stream URL here, so sanitize before storing or displaying it.
            for (line in logRepeats.next("level=$level $safe")) LiveDiagnosticsLog.event("mpv $line")
            // No picture is coming on this load: run the decode check now rather than at its 4 s mark.
            // Only once this load's file is open — a late line from the previous load must not cut the
            // next one's wait short before its decoder has even been chosen.
            if (load().fileLoaded && VIDEO_CHAIN_FAILED_RX.containsMatchIn(t)) videoChainFailed().complete(Unit)
            // "Failed to open / loading failed" is the CONSEQUENCE — don't let it overwrite a more specific
            // cause already captured for this load (e.g. "HTTP error 400", an SSL error, a codec message).
            if (load().lastMpvError != null && GENERIC_FAIL_RX.containsMatchIn(t)) return
            // Recorded as the load's cause it would make a healthy copy-path start read as a decoder failure.
            if (item().forceCopyThisLoad && COPY_PROBE_NOISE_RX.containsMatchIn(t)) return
            load().lastMpvError = safe
        }
    }

    override fun eventProperty(property: String) = onMain {
        // A string property went unavailable/null. For sub-text that means "no line on screen now".
        if (property == "sub-text") onSubTextCleared()
    }

    override fun eventProperty(property: String, value: Long) = onMain { onPropertyLong(property, value) }
    override fun eventProperty(property: String, value: Boolean) = onMain { onPropertyBoolean(property, value) }
    override fun eventProperty(property: String, value: String) = onMain { onPropertyString(property, value) }
    override fun eventProperty(property: String, value: Double) = onMain { onPropertyDouble(property, value) }

    private var endFileReason = -1

    override fun endFile(reason: Int, error: Int) {
        endFileReason = reason
        android.util.Log.i(OwnTVPlayer.TAG, "END_FILE reason=${endFileReasonName(reason)} error=$error live=${isLiveContent()}")
    }

    /**
     * START_FILE, FILE_LOADED and END_FILE, each with the playlist entry it belongs to. Only the entry the
     * latest loadfile created counts: an event for an older one is that file's late echo.
     *
     * Note: published `libmpv:2026.12.0` emits `endFile(reason, error)` + `event(MPV_EVENT_END_FILE)`
     * instead of `fileEvent(...)`, while unit tests call `fileEvent(...)` directly.
     */
    internal fun fileEvent(source: Any, eventId: Int, entry: Long, reason: Int, error: Int) {
        if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) {
            android.util.Log.i(OwnTVPlayer.TAG, "END_FILE entry=$entry reason=${endFileReasonName(reason)} error=$error live=${isLiveContent()}")
        }
        // A fast open can deliver START_FILE before the command has returned its entry id.
        val generation = synchronized(session.entryLock) {
            if (source !== session.mpv?.eventSource || entry <= 0) return
            if (entry != session.activeEntry || session.entryGeneration != loadGeneration()) {
                if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) session.consumePendingStopEndFile()
                return
            }
            if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) session.activeEntry = 0
            session.entryGeneration
        }
        if (eventId == MPVLib.MpvEvent.MPV_EVENT_END_FILE) {
            if (reason == MPVLib.MpvEndFileReason.STOP) {
                session.consumePendingStopEndFile()
                return
            }
            session.markActiveFile(false)
            onMain { onEndFile(generation) }
        } else if (eventId == MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED) {
            dispatchEvent(eventId, generation)
        }
    }

    override fun event(eventId: Int) = dispatchEvent(eventId, loadGeneration())

    private fun dispatchEvent(eventId: Int, generation: Int) {
        when (eventId) {
            MPVLib.MpvEvent.MPV_EVENT_FILE_LOADED -> {
                // Stale FILE_LOADED from mpv's own stop() during a handoff to Exo, not a real load.
                if (exoActive()) return
                // Observation only — do NOT clear the counter here. Each app-issued loadfile/stop credits
                // exactly one cleanup END_FILE, and that END_FILE can legitimately arrive *after* the new
                // file's FILE_LOADED. The old `getAndSet(0)` threw those credits away, so the late END_FILE
                // was misread as a playback failure and triggered a spurious retry/hard reset. Credits are
                // consumed only by consumePendingStopEndFile(), one event each; the increment side is
                // bounded so an unmatched credit can't accumulate.
                val pendingStops = session.pendingStopEndFiles.peek()
                if (pendingStops > 0) {
                    android.util.Log.i(
                        OwnTVPlayer.TAG,
                        "FILE_LOADED with pendingStopEndFiles=$pendingStops generation=${loadGeneration()} " +
                            "live=${isLiveContent()}; awaiting their END_FILEs",
                    )
                }
                // mpv's own state, beside the credits mpv's command thread hands out against it.
                session.markActiveFile(true)
                val gen = generation
                val m = session.mpv
                val opened = OpenedFile(
                    audio = trackManager.queryTracks("audio"),
                    subs = trackManager.queryTracks("sub"),
                    video = m?.let { trackManager.queryVideoTracks(it) },
                    paused = m?.getPropertyBoolean("pause"),
                    height = m?.getPropertyInt("height"),
                    width = m?.getPropertyInt("width"),
                    videoBitrates = m?.let { trackManager.queryVideoBitrates(it) }.orEmpty(),
                    liveSizes = if (isLiveContent()) m?.let { trackManager.queryLiveSizes(it) } else null,
                )
                onMain { onFileLoaded(gen, opened) }
            }
            MPVLib.MpvEvent.MPV_EVENT_PLAYBACK_RESTART -> {
                if (!exoActive()) onMain { onPlaybackRestart() }
            }
            MPVLib.MpvEvent.MPV_EVENT_END_FILE -> {
                val reason = endFileReason.also { endFileReason = -1 }
                if (session.consumePendingStopEndFile()) return
                if (reason == MPVLib.MpvEndFileReason.STOP) {
                    android.util.Log.i(OwnTVPlayer.TAG, "END_FILE STOP with no credit left — app-caused, not a failure")
                    return
                }
                session.markActiveFile(false)
                onMain { onEndFile(generation) }
            }
        }
    }
}
