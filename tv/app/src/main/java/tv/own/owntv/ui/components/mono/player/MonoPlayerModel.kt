package tv.own.owntv.ui.components.mono.player

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable

/**
 * What [MonoPlayerControls] reads from and asks of whatever engine plays: Media3 for the trailer today,
 * MPV or ExoPlayer for films, series and Live once their player moves to these controls. No engine type
 * crosses this line; positions are read on demand, so the engine needs no Compose state of its own.
 */
@Stable
interface MonoPlayback {
    fun positionMs(): Long
    fun durationMs(): Long
    fun bufferedMs(): Long
    fun togglePlay()
    fun play()
    fun pause()
    fun seekTo(positionMs: Long)
}

/** One row of a picker: [label] ("1080p", "English"), and an optional [badge] at the row's end ("FHD"), a `MonoTechBadge`. */
@Immutable
data class MonoTrackOption(val id: String, val label: String, val badge: String? = null)

/** One picker's rows and the chosen row; for subtitles a null [selectedId] is Off. */
@Immutable
data class MonoTrackChoice(val options: List<MonoTrackOption>, val selectedId: String?)

/**
 * Which buttons a player shows. A button also needs something to choose: Subtitles needs a track,
 * Audio and Quality need two. The trailer turns on all four; a film adds more when the rewrite comes.
 */
@Immutable
data class MonoPlayerFeatures(
    val startOver: Boolean = false,
    val subtitles: Boolean = false,
    val audio: Boolean = false,
    val quality: Boolean = false,
    /** "Trailer language": the trailer's keys in other languages (shown only when there are two or more). */
    val language: Boolean = false,
    /** A last "Subtitle style" row in the Subtitles picker: the app's one stored subtitle look, applied live. */
    val subtitleStyle: Boolean = false,
)

/** The pickers' current rows; null for a picker the player has nothing for. */
@Immutable
data class MonoPlayerTracks(
    val subtitles: MonoTrackChoice? = null,
    val audio: MonoTrackChoice? = null,
    val quality: MonoTrackChoice? = null,
    val language: MonoTrackChoice? = null,
)

/** The host's answers to the controls. Subtitles pass null for Off. */
@Stable
class MonoPlayerCallbacks(
    val onStartOver: () -> Unit = {},
    val onSubtitle: (String?) -> Unit = {},
    val onAudio: (String) -> Unit = {},
    val onQuality: (String) -> Unit = {},
    val onLanguage: (String) -> Unit = {},
)

/** The tier a picture height is known by, named next to it in the Quality panel. */
enum class VideoTier { UHD_4K, QHD, FHD, HD, SD }

fun videoTier(height: Int): VideoTier = when {
    height >= 2160 -> VideoTier.UHD_4K
    height >= 1440 -> VideoTier.QHD
    height >= 1080 -> VideoTier.FHD
    height >= 720 -> VideoTier.HD
    else -> VideoTier.SD
}
