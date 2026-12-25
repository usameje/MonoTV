package tv.own.owntv.player

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.player.ItemPrefs
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.player.TrackLanguages
import tv.own.owntv.player.MpvCodecPolicy.BITMAP_SUB_CODECS
import tv.own.owntv.player.MpvTimings.EXO_SUB_DELAY_DEBOUNCE_MS
import tv.own.owntv.player.MpvTimings.ORIGINAL_LANGUAGE_WAIT_MS

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class MpvTrackManager(
    private val scope: CoroutineScope,
    private val prefsFor: suspend (String) -> ItemPrefs?,
    private val tracksFor: suspend (String) -> Pair<String?, String?>?,
    private val rememberAudioLangStore: suspend (String, String) -> Unit,
    private val rememberSubtitleLangStore: suspend (String, String) -> Unit,
    private val originalLanguageOf: suspend (String) -> String?,
    private val audioCount: MutableStateFlow<Int>,
    private val subCount: MutableStateFlow<Int>,
    private val audioDelayRemembered: MutableStateFlow<Boolean>,
    private val audioOnly: () -> Boolean,
    private val isInitialized: () -> Boolean,
    private val mpv: () -> MpvCore?,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val loadGeneration: () -> Int,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val exoActive: () -> Boolean,
    private val exoEngine: () -> ExoSubtitleEngine?,
    private val glUnsupported: () -> Boolean,
    private val preferSdr: () -> Boolean,
    private val qualityCap: () -> Int?,
    private val softwareAbove1080p: () -> Boolean,
    private val prefAudioLang: () -> String,
    private val applyAudioDelay: (Int) -> Unit,
    private val setZoomMode: (ZoomMode) -> Unit,
    private val setVolume: (Int) -> Unit,
    private val setCcSoftwareOverride: (Boolean) -> Unit,
    private val handoffToExo: (TrackOption) -> Unit,
    private val revertToMpv: (Int?) -> Unit,
    private val toastFailure: (PlaybackFailure) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
) {
    // --- Tracks ---
    // Track lists are queried once per loaded file (on mpv's event thread) and cached, so the HUD
    // never issues synchronous mpv reads from the UI thread (those block during network stalls → ANR).
    val audioTrackList = MutableStateFlow<List<TrackOption>>(emptyList())
    val subTrackList = MutableStateFlow<List<TrackOption>>(emptyList())

    // --- Video quality ---
    // mpv lists an HLS master's variants as video tracks only when FFmpeg probed their size, so the
    // Quality menu there is best-effort; on ExoPlayer (a handed-over film) it is the track selector's.
    private val _videoQualities = MutableStateFlow<List<Int>>(emptyList())
    val videoQualities: StateFlow<List<Int>> = _videoQualities.asStateFlow()
    private val _videoQualityPick = MutableStateFlow<Int?>(null)
    val videoQualityPick: StateFlow<Int?> = _videoQualityPick.asStateFlow()
    /** The file the pick was made on; a different one starts at Auto again. */
    @Volatile private var qualityPickUrl: String? = null
    /** mpv's video tracks of the loaded file, id to height — read on its event thread, kept on main. */
    @Volatile private var mpvVideoTracks: List<Pair<Int, Int>> = emptyList()

    private val _subDelayMs = MutableStateFlow(0)
    /** Subtitle-timing offset (ms) for the active subtitle. Positive = shown later. */
    val subDelayMs: StateFlow<Int> = _subDelayMs.asStateFlow()
    private var exoSubDelayJob: Job? = null
    /** Set by the subtitle layer: fired when the ACTIVE subtitle changes so its remembered
     *  timing can be applied. Identity: "path:&lt;file&gt;" external, "emb:&lt;ordinal&gt;:&lt;lang&gt;" embedded, null off. */
    var onActiveSubtitleChanged: ((identity: String?) -> Unit)? = null
    /** Set by the subtitle layer: fired after each USER timing change with the value to persist. */
    var onSubtitleDelayUserChange: ((offsetMs: Int) -> Unit)? = null
    /** Set by the subtitle layer; fired after a VOD file finishes loading so previously downloaded
     *  subtitles can be re-listed. Runs on the main thread. */
    var onVodFileLoaded: (() -> Unit)? = null

    // External subs attached during THIS item's playback (either engine). Re-seeded into the incoming
    // engine on a manual engine toggle so they stay listed and the active one stays active.
    val sessionExternalSubs = ArrayList<OwnTVPlayer.ExternalSub>()

    // --- Remembered audio / subtitle language (playback_prefs, v44) ---
    @Volatile var trackRecall: TrackRecall? = null

    fun onExoVideoQualities(heights: List<Int>) {
        if (exoActive()) _videoQualities.value = heights
    }

    fun onMpvVideoTracksLoaded(tracks: List<Pair<Int, Int>>) {
        mpvVideoTracks = tracks
        if (qualityPickUrl != currentUrl()) _videoQualityPick.value = null
        _videoQualities.value = VideoQuality.heights(tracks.map { it.second })
        mpvAsync { applyMpvVideoQuality() }
    }

    fun selectVideoQuality(height: Int?) {
        _videoQualityPick.value = height
        qualityPickUrl = currentUrl()
        if (exoActive()) { exoEngine()?.selectVideoQuality(height); return }
        if (isInitialized()) mpvAsync { applyMpvVideoQuality() }
    }

    /** mpv: select the variant the limit or the pick asks for (never while Audio Mode has video off). */
    fun MpvCore.applyMpvVideoQuality() {
        if (audioOnly()) return
        val pick = _videoQualityPick.value.takeIf { qualityPickUrl == currentUrl() }
        val sdr = load().sdrTrackIds.takeIf { preferSdr() }
        val id = VideoQuality.mpvTrackWithin(mpvVideoTracks, sdr, qualityCap(), pick) ?: return
        if (getPropertyInt("vid") != id) setPropertyInt("vid", id)
    }

    /** Synchronous mpv read — only call off the main thread. */
    fun queryVideoTracks(m: MpvCore): List<Pair<Int, Int>> {
        val count = m.getPropertyInt("track-list/count") ?: 0
        return (0 until count).mapNotNull { i ->
            if (m.getPropertyString("track-list/$i/type") != "video") return@mapNotNull null
            val id = m.getPropertyInt("track-list/$i/id") ?: return@mapNotNull null
            id to (m.getPropertyInt("track-list/$i/demux-h") ?: 0)
        }
    }

    /** See [OpenedFile.liveSizes]. Synchronous read. */
    fun queryLiveSizes(m: MpvCore): List<Pair<Int, Int>>? {
        val fixed = VideoQuality.mpvFixedLength(
            format = m.getPropertyString("file-format"),
            fileSize = m.getPropertyString("file-size")?.toLongOrNull(),
            seekable = m.getPropertyBoolean("seekable"),
            partiallySeekable = m.getPropertyBoolean("partially-seekable"),
        )
        if (fixed) return null
        return (0 until (m.getPropertyInt("track-list/count") ?: 0))
            .filter { m.getPropertyString("track-list/$it/type") == "video" }
            .map { (m.getPropertyInt("track-list/$it/demux-w") ?: 0) to (m.getPropertyInt("track-list/$it/demux-h") ?: 0) }
    }

    /** The `hls-bitrate` of each video track that has one (the HLS variant's BANDWIDTH). Synchronous read. */
    fun queryVideoBitrates(m: MpvCore): Map<Int, Long> {
        val count = m.getPropertyInt("track-list/count") ?: 0
        return buildMap {
            for (i in 0 until count) {
                if (m.getPropertyString("track-list/$i/type") != "video") continue
                val id = m.getPropertyInt("track-list/$i/id") ?: continue
                m.getPropertyString("track-list/$i/hls-bitrate")?.toLongOrNull()?.takeIf { it > 0 }?.let { put(id, it) }
            }
        }
    }

    fun audioTracks(): List<TrackOption> = audioTrackList.value
    fun textTracks(): List<TrackOption> = subTrackList.value

    /** Synchronous mpv read — only call off the main thread (mpv event thread / mpv-cmd worker). */
    fun queryTracks(type: String): List<TrackOption> {
        if (!isInitialized()) return emptyList()
        val m = mpv() ?: return emptyList()
        val count = m.getPropertyInt("track-list/count") ?: 0
        val out = ArrayList<TrackOption>()
        var typeIndex = 0
        for (i in 0 until count) {
            if (m.getPropertyString("track-list/$i/type") != type) continue
            val id = m.getPropertyInt("track-list/$i/id") ?: continue
            val title = m.getPropertyString("track-list/$i/title")
            val lang = m.getPropertyString("track-list/$i/lang")
            val codec = m.getPropertyString("track-list/$i/codec")
            val selected = m.getPropertyBoolean("track-list/$i/selected") ?: false
            // Image-based subtitle (PGS/VOBSUB/DVB): mpv's direct path can't draw it — on VOD, selecting
            // it hands playback to ExoPlayer. typeIndex lines the pick up with ExoPlayer's track order.
            val image = type == "sub" && codec?.lowercase() in BITMAP_SUB_CODECS
            out.add(
                TrackOption(
                    label = title.orEmpty(),
                    mpvId = id,
                    selected = selected,
                    image = image,
                    codec = codec,
                    lang = lang,
                    typeIndex = typeIndex,
                    labelKind = if (type == "sub") TrackLabelKind.SUBTITLE else TrackLabelKind.AUDIO,
                ),
            )
            typeIndex++
        }
        return out
    }

    /** The user picked an audio track in the HUD — applied, and remembered by language (v44). */
    fun selectAudio(mpvId: Int) {
        applyAudioTrack(mpvId)
        rememberAudioLang(audioTrackList.value.find { it.mpvId == mpvId }?.lang)
    }

    private fun applyAudioTrack(mpvId: Int) {
        if (exoActive()) exoEngine()?.selectAudio(mpvId) else if (isInitialized()) mpvAsync { setPropertyInt("aid", mpvId) }
        audioTrackList.value = audioTrackList.value.map { it.copy(selected = it.mpvId == mpvId) }
    }

    /** The user picked a subtitle in the HUD — applied, and remembered by language when it took (v44). */
    fun selectSubtitle(mpvId: Int) {
        val lang = subTrackList.value.find { it.mpvId == mpvId }?.lang
        if (applySubtitleTrack(mpvId)) rememberSubtitleLang(lang)
    }

    /** False when the track could not be shown (a bitmap subtitle on live), so nothing is remembered. */
    private fun applySubtitleTrack(mpvId: Int): Boolean {
        val track = subTrackList.value.find { it.mpvId == mpvId }
        // Engine-fallback playback: mpv already failed this item, so subtitle picks (text AND image —
        // ExoPlayer renders both natively) are applied on ExoPlayer instead of reverting to mpv.
        if (exoActive() && item().exoVodFallback) {
            track?.let { exoEngine()?.selectTextTrack(it.typeIndex, it.lang) }
            subTrackList.value = subTrackList.value.map { it.copy(selected = it.mpvId == mpvId) }
            notifyActiveSubtitle(track)
            return true
        }
        // Image subtitle on a VOD → hand playback to ExoPlayer (it draws bitmap subs on its own layer).
        if (track?.image == true) {
            if (!isLiveContent()) {
                handoffToExo(track)
            } else {
                // Live has no ExoPlayer handoff, so a bitmap subtitle cannot be drawn at all. Marking it
                // selected told the user it was on while nothing ever appeared on screen; say so instead
                // and leave whatever was selected before in place.
                toastFailure(PlaybackFailure.ImageFormat)
                return false
            }
            return true
        }
        // Text subtitle: mpv's direct path + app overlay. If we're mid-handoff, return to mpv first and
        // apply this sub once it reloads.
        if (exoActive()) { revertToMpv(mpvId); return true }
        if (isInitialized()) mpvAsync {
            setPropertyInt("sid", mpvId)
            setPropertyString("sub-visibility", "yes") // ensure subs aren't hidden
        }
        // CEA-608/708 CC: text only flows from the SOFTWARE decoder's side data, so decode in
        // software while this track is selected — but only where that's viable (≤1080p unless software
        // decoding above 1080p is allowed, GL works).
        val isCc = track?.codec?.lowercase()?.startsWith("eia") == true
        val currentHeightPx = load().currentHeightPx
        val ccHeightOk = currentHeightPx in 1..1080 || (softwareAbove1080p() && currentHeightPx > 0)
        if (isCc && !glUnsupported() && ccHeightOk) {
            setCcSoftwareOverride(true)
        } else {
            if (isCc) android.util.Log.w(OwnTVPlayer.TAG, "CC track selected but software decode not viable (height=${currentHeightPx}px, gl=${!glUnsupported()}) — captions may stay empty")
            setCcSoftwareOverride(false)
        }
        subTrackList.value = subTrackList.value.map { it.copy(selected = it.mpvId == mpvId) }
        notifyActiveSubtitle(track)
        return true
    }

    /** The user turned subtitles off in the HUD — applied, and remembered as "off" (v44). */
    fun disableSubtitles() {
        applySubtitlesOff()
        rememberSubtitleLang(PlaybackPrefsStore.SUBTITLES_OFF)
    }

    private fun applySubtitlesOff() {
        if (exoActive() && item().exoVodFallback) { // fallback playback stays on Exo — just turn its text off
            exoEngine()?.disableTextTracks()
            subTrackList.value = subTrackList.value.map { it.copy(selected = false) }
            notifyActiveSubtitle(null)
            return
        }
        if (exoActive()) { revertToMpv(null); return } // turning subs off ends the image-sub handoff
        setCcSoftwareOverride(false) // CC off → back to the configured (hardware) decode path
        if (isInitialized()) mpvAsync { setPropertyString("sid", "no") }
        subTrackList.value = subTrackList.value.map { it.copy(selected = false) }
        notifyActiveSubtitle(null)
    }

    /**
     * Re-attach previously downloaded subtitles WITHOUT changing the current selection (they show in
     * the Subtitles list; the user re-picks). No-op on ExoPlayer/live.
     */
    fun restoreExternalSubtitles(subs: List<OwnTVPlayer.ExternalSub>) {
        if (subs.isEmpty()) return
        subs.forEach { s -> if (sessionExternalSubs.none { it.path == s.path }) sessionExternalSubs.add(s) }
        if (exoActive()) {
            // Only when Exo owns playback as a VOD engine; during an image-sub handoff mpv re-lists
            // them itself after the handoff ends (its FILE_LOADED re-fires the restore hook).
            if (item().exoVodFallback) exoEngine()?.restoreExternalSubtitles(subs)
            return
        }
        if (!isInitialized()) return
        mpvAsync {
            val originalSid = getPropertyString("sid") ?: "no" // preserve the user's current choice
            // Skip files already in the track list (a toggle carry-over may have re-attached one first).
            val existing = subTrackList.value.map { it.label }.toSet()
            val toAdd = subs.filter { it.title !in existing }
            if (toAdd.isEmpty()) return@mpvAsync
            toAdd.forEach { command(arrayOf("sub-add", it.path, "auto", it.title, "")) }
            setPropertyString("sid", originalSid) // "auto" may have selected one — undo that
            val sid = getPropertyInt("sid") ?: -1
            val list = queryTracks("sub").map { it.copy(selected = it.mpvId == sid) }
            subTrackList.value = list
            subCount.value = list.size
        }
    }

    fun addExternalSubtitle(
        path: String,
        title: String,
        lang: String? = null,
        source: ExternalSubtitleSource = ExternalSubtitleSource.OPENSUBTITLES,
    ) {
        if (sessionExternalSubs.none { it.path == path }) sessionExternalSubs.add(OwnTVPlayer.ExternalSub(path, title, lang, source))
        if (exoActive()) {
            if (item().exoVodFallback) {
                // Exo owns VOD playback (engine fallback / preferred engine): side-load natively.
                exoEngine()?.addExternalSubtitle(path, title, lang, source)
                onActiveSubtitleChanged?.invoke("path:$path")
            } else {
                // Image-sub handoff: an external TEXT sub means the image sub is being replaced — return
                // to mpv and attach the sub once its file reloads (mirrors the item.pendingSelectSid path).
                item().pendingExternalAdd = OwnTVPlayer.ExternalSub(path, title, lang, source)
                revertToMpv(null)
            }
            return
        }
        if (!isInitialized()) return
        mpvAsync {
            // Already attached (e.g. re-applied after an engine toggle raced the replay restore): don't add a
            // duplicate row — just select the existing track.
            subTrackList.value.firstOrNull { it.label == title }?.let { existing ->
                setPropertyInt("sid", existing.mpvId)
                setPropertyString("sub-visibility", "yes")
                subTrackList.value = subTrackList.value.map { it.copy(selected = it.mpvId == existing.mpvId) }
                onActiveSubtitleChanged?.invoke("path:$path")
                return@mpvAsync
            }
            // Empty mpv lang so the HUD label is exactly [title] ("Bengali — OpenSubtitles") rather than
            // title + a duplicated language name from queryTracks' label().
            command(arrayOf("sub-add", path, "select", title, ""))
            setPropertyString("sub-visibility", "yes")
            // sub-add is synchronous, so track-list now includes the new sub — refresh the HUD list so it
            // shows (labelled and selected). Runs on the mpv-cmd worker, off the main thread (queryTracks' rule).
            // Mark "selected" from mpv's actual current sid so the Subtitles menu opens focused on the
            // just-added track (queryTracks' own selected flag can lag right after sub-add).
            val sid = getPropertyInt("sid") ?: -1
            val subs = queryTracks("sub").map { it.copy(selected = it.mpvId == sid) }
            subTrackList.value = subs
            subCount.value = subs.size
            onActiveSubtitleChanged?.invoke("path:$path")
        }
    }

    // --- Subtitle timing: offset for the ACTIVE subtitle. Positive = shown later. ---

    /** True when timing adjustment applies to the active subtitle on this engine: any text sub
     *  on mpv (`sub-delay`); side-loaded external subs only on ExoPlayer (shifted copy at load). */
    fun subtitleTimingAvailable(): Boolean {
        if (isLiveContent()) return false
        val sel = subTrackList.value.firstOrNull { it.selected } ?: return false
        if (sel.image) return false
        return if (exoActive()) sessionExternalSubs.any { it.title == sel.label } else true
    }

    fun adjustSubtitleDelay(deltaMs: Int) {
        setSubtitleDelay((_subDelayMs.value + deltaMs).coerceIn(-30_000, 30_000), byUser = true)
    }

    fun resetSubtitleDelay() = setSubtitleDelay(0, byUser = true)

    /** Apply a remembered offset (from the subtitle layer) without re-persisting it. */
    fun applySubtitleDelay(offsetMs: Int) = setSubtitleDelay(offsetMs, byUser = false)

    private fun setSubtitleDelay(ms: Int, byUser: Boolean) {
        _subDelayMs.value = ms
        if (exoActive()) {
            // Each Exo change re-prepares the stream (shifted-file side-load) — debounce so holding a
            // step button doesn't restart playback per 100 ms press.
            exoSubDelayJob?.cancel()
            exoSubDelayJob = scope.launch {
                delay(EXO_SUB_DELAY_DEBOUNCE_MS)
                val sel = subTrackList.value.firstOrNull { it.selected } ?: return@launch
                if (sessionExternalSubs.any { it.title == sel.label }) exoEngine()?.setSubtitleDelayMs(ms, sel.label)
            }
        } else if (isInitialized()) {
            mpvAsync { setPropertyDouble("sub-delay", ms / 1000.0) }
        }
        if (byUser) onSubtitleDelayUserChange?.invoke(ms)
    }

    /** Tell the subtitle layer which subtitle is active ("path:&lt;file&gt;" external, "emb:…" embedded,
     *  null off) so it can apply that subtitle's remembered timing. */
    fun notifyActiveSubtitle(track: TrackOption?) {
        val identity = track?.let { t ->
            sessionExternalSubs.firstOrNull { it.title == t.label }?.let { "path:${it.path}" }
                ?: "emb:${t.typeIndex}:${t.lang ?: ""}"
        }
        onActiveSubtitleChanged?.invoke(identity)
    }

    // --- Per-item zoom / volume the user asked us to remember (playback_prefs, DB v32) ---

    /**
     * Apply whatever the user last chose for THIS item, over the global defaults already in place.
     *
     * Only what was actually remembered is applied: an item with no zoom row keeps the default zoom,
     * one with no volume row keeps the volume carried over from the previous item (which is how the
     * player has always behaved inside a season). The read is a two-column lookup on a tiny table,
     * but it still can't block the load, so a late answer is discarded — [gen] pins it to this load.
     */
    fun applyRememberedPrefs(key: String) {
        val gen = loadGeneration() // loadUrl has already incremented it for this load by the time we run
        scope.launch {
            val row = prefsFor(key) ?: return@launch
            if (gen != loadGeneration()) return@launch // a newer item started while we were reading
            row.zoomMode?.let { name ->
                runCatching { ZoomMode.valueOf(name) }.getOrNull()?.let { setZoomMode(it) }
            }
            row.volumeBoost?.let { setVolume(it) }
            row.audioDelayMs?.let {
                applyAudioDelay(it)
                audioDelayRemembered.value = true
            }
        }
    }

    fun recallTracks(key: String) {
        val recall = TrackRecall(key)
        trackRecall = recall
        scope.launch {
            val remembered = tracksFor(key)
            // "Original language": the title's own language from TMDB, standing in for a remembered
            // one. Bounded, because a first play may ask TMDB; with no answer the stream's main track stays.
            val original = if (remembered?.first == null && prefAudioLang() == TrackLanguages.ORIGINAL) {
                withTimeoutOrNull(ORIGINAL_LANGUAGE_WAIT_MS) { runCatching { originalLanguageOf(key) }.getOrNull() }
            } else null
            if (trackRecall !== recall) return@launch // a newer load started while we were reading
            recall.load(audio = remembered?.first ?: original, sub = remembered?.second)
            applyRememberedTracks()
        }
    }

    /** Main thread only (ExoPlayer requires it). */
    fun applyRememberedTracks() {
        trackRecall?.apply(
            audioTracks = audioTrackList.value,
            subTracks = subTrackList.value,
            // A bitmap subtitle is only chosen where ExoPlayer already owns the item; on mpv it would
            // cost a handoff (VOD) or cannot be drawn at all (live).
            allowImage = exoActive() && item().exoVodFallback,
            selectAudio = ::applyAudioTrack,
            subtitlesOff = ::applySubtitlesOff,
            selectSubtitle = ::applySubtitleTrack,
        )
    }

    private fun rememberAudioLang(lang: String?) {
        val recall = trackRecall ?: return
        val picked = recall.picked(isAudio = true, lang) ?: return
        scope.launch { rememberAudioLangStore(recall.key, picked) }
    }

    private fun rememberSubtitleLang(lang: String?) {
        val recall = trackRecall ?: return
        val picked = recall.picked(isAudio = false, lang) ?: return
        scope.launch { rememberSubtitleLangStore(recall.key, picked) }
    }
}
