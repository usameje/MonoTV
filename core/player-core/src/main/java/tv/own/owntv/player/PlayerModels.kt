package tv.own.owntv.player

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.files.LocalFile

/**
 * A selectable audio/subtitle track. [mpvId] is the mpv track id used for `aid`/`sid` (when ExoPlayer
 * owns playback its tracks reuse this field as an opaque ordinal). [image] flags an image-based subtitle
 * (PGS/VOBSUB/DVB) — selecting one on a VOD hands playback to ExoPlayer to render it. [typeIndex] is the
 * track's 0-based position among tracks of its own type, used to line a picked sub up with ExoPlayer's. */
enum class TrackLabelKind { AUDIO, SUBTITLE }

enum class ExternalSubtitleSource { LOCAL, OPENSUBTITLES }

@Immutable
data class TrackOption(
    /** Raw engine/provider label. It is an identity, not translated in the player engine. */
    val label: String,
    val mpvId: Int,
    val selected: Boolean,
    val image: Boolean = false,
    val codec: String? = null,
    val lang: String? = null,
    val typeIndex: Int = -1,
    val labelKind: TrackLabelKind = TrackLabelKind.AUDIO,
)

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
    val localSubtitles: List<OwnTVPlayer.ExternalSub> = emptyList(),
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
    val resolveLocalSubtitles: (suspend () -> List<OwnTVPlayer.ExternalSub>)? = null,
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
