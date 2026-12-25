package tv.own.owntv.player

import androidx.compose.runtime.Immutable
import androidx.media3.common.text.Cue
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.stalker.ReconnectUrlProvider

/**
 * A selectable audio/subtitle track. [id] is the engine track id (mpv `aid`/`sid`, or ExoPlayer
 * opaque ordinal). [image] flags an image-based subtitle (PGS/VOBSUB/DVB) — selecting one on a VOD
 * hands playback to ExoPlayer to render it. [typeIndex] is the track's 0-based position among tracks
 * of its own type, used to line a picked sub up with ExoPlayer's.
 */
enum class TrackLabelKind { AUDIO, SUBTITLE }

enum class ExternalSubtitleSource { LOCAL, OPENSUBTITLES }

enum class PlaybackState { IDLE, LOADING, PLAYING, ERROR }

sealed interface SubtitleOutput {
    data object None : SubtitleOutput
    data class Text(val line: String) : SubtitleOutput
    data class Cues(val cues: List<Cue>) : SubtitleOutput
}

/** One external subtitle to (re)attach — see [PlaybackEngine.restoreExternalSubtitles]. */
@Immutable
data class ExternalSub(
    val path: String,
    /** Stable/raw engine label used for matching; presentation adds the localized source label. */
    val title: String,
    val lang: String?,
    val source: ExternalSubtitleSource = ExternalSubtitleSource.OPENSUBTITLES,
)

@Immutable
data class PlaybackRequest(
    val url: String,
    val meta: MediaMeta = MediaMeta(),
    val isLive: Boolean = false,
    val isArchive: Boolean = false,
    val startPositionMs: Long = 0L,
    val startPaused: Boolean = false,
    val muted: Boolean = false,
    val userAgent: String? = null,
    val httpHeaders: String? = null,
    val drmConfig: String? = null,
    val manifestType: String? = null,
    val directSource: String? = null,
    val reconnectProvider: ReconnectUrlProvider? = null,
    val livePrerollSecsOverride: Int? = null,
    val liveBufferOverride: LiveBuffer.Override? = null,
    val backendOverride: EnginePreference? = null,
)

interface SubtitleHooks {
    fun onVodFileLoaded()
    fun onActiveSubtitleChanged(identity: String?)
    fun onSubtitleDelayUserChange(offsetMs: Int)
}

@Immutable
data class TrackOption(
    /** Raw engine/provider label. It is an identity, not translated in the player engine. */
    val label: String,
    val id: Int,
    val selected: Boolean,
    val image: Boolean = false,
    val codec: String? = null,
    val lang: String? = null,
    val typeIndex: Int = -1,
    val labelKind: TrackLabelKind = TrackLabelKind.AUDIO,
) {
    @Deprecated("Use id", ReplaceWith("id"))
    val mpvId: Int get() = id
}

enum class MediaKind { VIDEO, AUDIO }

/** Metadata shown in the player HUD (breadcrumb path, year, channel logo). */
@Immutable
data class MediaMeta(
    val title: String? = null,
    val subtitle: String? = null,
    val year: String? = null,
    val logoUrl: String? = null,
    /** Stable per-item identity for the VOD engine pin (see
     *  [tv.own.owntv.core.player.enginePinKey]). Null falls back to the stream URL, which is what
     *  every pin used to be keyed on and is still correct for M3U/Xtream. */
    val contentKey: String? = null,
    /** Optional semantic season/episode numbers; localized at the UI boundary. */
    val seasonNumber: Int? = null,
    val episodeNumber: Int? = null,
    /** Semantic live-rewind start; formatted by the current HUD locale, never in the ViewModel. */
    val rewindStartMs: Long? = null,
    /** v44 — what the remembered audio/subtitle language is keyed on: the SERIES for an episode,
     *  so every episode starts on the tracks last picked in that show. Null = [contentKey]. */
    val trackKey: String? = null,
    /** The film's or show's title art (TMDB logo), drawn in place of its name; null = the name as text.
     *  Arrives after the load starts — see [OwnTVPlayer.setTitleLogo]. */
    val titleLogoUrl: String? = null,
    /** A catch-up programme's length from the guide. A raw TS archive has none of its own, and both
     *  engines guess one from the bitrate (a 285 min programme read 1045 min), so this one wins. */
    val programmeLengthMs: Long? = null,
    val kind: MediaKind = MediaKind.VIDEO,
    val localFile: LocalFile? = null,
    val localProfileId: Long? = null,
    val audioLyricsFile: String? = null,
    val audioCoverFile: String? = null,
    /** A server file's [audioLyricsFile] or [audioCoverFile] copied to this device, as a path; null for a device file. */
    val fetchSidecar: (suspend (String) -> String?)? = null,
    val localSubtitles: List<ExternalSub> = emptyList(),
    /** An episode's wide pictures for the next-episode card, best first (its still, then the show's backdrop). */
    val pictureUrls: List<String> = emptyList(),
) {
    /** What title art is keyed on: the show for an episode, so one logo covers the whole queue. */
    internal val artKey: String? get() = trackKey ?: contentKey
    internal val isAudioItem: Boolean get() = kind == MediaKind.AUDIO
}

/** An item in a play queue (e.g. a season's episodes), for prev/next.
 *  [resolveUrl] mints the playable URL right before this item loads (Stalker episodes: a per-episode
 *  `create_link` — the stored [url] is the season cmd shared by the whole queue, and each play needs
 *  a fresh short-lived link). Null (M3U/Xtream) = load [url] directly, exactly as before. */
@Immutable
data class PlaylistItem(
    val url: String,
    val meta: MediaMeta = MediaMeta(),
    val resolveUrl: (suspend () -> String)? = null,
    /** Per-item HTTP headers (M3U `#EXTVLCOPT`/`#EXTHTTP`/`#KODIPROP`), stored `Key: Value` per line.
     *  Applied to whichever engine loads this item; null = the source's own UA/headers only. */
    val httpHeaders: String? = null,
    /** Widevine/ClearKey licence details; non-null pins this item to ExoPlayer. */
    val drmConfig: String? = null,
    /** The container this item declares for itself (v43), as
     *  [tv.own.owntv.core.player.ManifestType.key]; null = infer from the URL. */
    val manifestType: String? = null,
    /** Copies external subtitle documents just before the queued local file is loaded. */
    val resolveLocalSubtitles: (suspend () -> List<ExternalSub>)? = null,
)

/** Whether prev/next are available in the current queue. */
@Immutable
data class NavState(val hasPrev: Boolean, val hasNext: Boolean)

/**
 * Video scaling modes exposed in the player's zoom menu. [forcedAspect] is the picture shape (w/h) a
 * Force mode shows the video at, letterboxed to fit; null for the modes that follow the video's own
 * shape. Force 20:9 is for wide films stored squeezed into a 16:9 frame, which no zoom can undo.
 */
enum class ZoomMode(@param:androidx.annotation.StringRes val labelRes: Int, val forcedAspect: Float? = null) {
    FIT(tv.own.owntv.core.R.string.player_zoom_fit_screen), FILL(tv.own.owntv.core.R.string.player_zoom_fill_crop), STRETCH(tv.own.owntv.core.R.string.player_zoom_stretch),
    ORIGINAL(tv.own.owntv.core.R.string.player_zoom_original),
    FORCE_16_9(tv.own.owntv.core.R.string.player_zoom_force_16_9, 16f / 9f),
    FORCE_4_3(tv.own.owntv.core.R.string.player_zoom_force_4_3, 4f / 3f),
    FORCE_20_9(tv.own.owntv.core.R.string.player_zoom_force_20_9, 20f / 9f),
}
