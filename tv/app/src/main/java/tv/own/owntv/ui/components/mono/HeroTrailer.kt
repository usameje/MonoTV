package tv.own.owntv.ui.components.mono

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.PlayerConstants
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.YouTubePlayer
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.listeners.AbstractYouTubePlayerListener
import com.pierfrancescosoffritti.androidyoutubeplayer.core.player.views.YouTubePlayerView
import kotlinx.coroutines.delay
import tv.own.owntv.core.metadata.TrailerKeys

/**
 * How long the focused hero shows its still before the trailer starts, matching Prime Video's beat.
 */
private const val HERO_TRAILER_DELAY_MS = 3_000L

/**
 * The hero's inline trailer. Created lazily: while [armed] is false nothing is built; once it holds,
 * the [YouTubePlayerView] is created only after [HERO_TRAILER_DELAY_MS] and plays with sound, once,
 * no loop. Any change of [armed] or [videoKey] — focus leaving the hero, a slide turning, the app
 * pausing, Details opening — tears it down at once, which also stops its audio. When the trailer ends
 * or no key can play, it falls back to the still backdrop: no dialog, no loop.
 *
 * The WebView is never focusable (the pattern [tv.own.owntv.ui.components.TrailerPlayerScreen] proved
 * for the fullscreen player), so it can never steal the D-pad from the hero's buttons.
 */
@Composable
fun HeroTrailer(videoKey: String, armed: Boolean, resetToken: Int = 0, modifier: Modifier = Modifier) {
    var started by remember(videoKey) { mutableStateOf(false) }
    LaunchedEffect(armed, videoKey, resetToken) {
        if (!armed) {
            started = false
            return@LaunchedEffect
        }
        delay(HERO_TRAILER_DELAY_MS)
        if (armed) started = true
    }
    DisposableEffect(videoKey) {
        onDispose { started = false }
    }
    if (started) HeroTrailerView(videoKey, modifier)
}

@Composable
private fun HeroTrailerView(videoKey: String, modifier: Modifier) {
    val context = LocalContext.current
    // The stored value may hold several keys, best first: a blocked one moves on to the next.
    val keys = remember(videoKey) { TrailerKeys.split(videoKey) }
    var keyIndex by remember(videoKey) { mutableIntStateOf(0) }
    var finished by remember(videoKey) { mutableStateOf(false) }
    var player by remember { mutableStateOf<YouTubePlayer?>(null) }
    // Some no-name boxes ship without a usable System WebView — treat construction failure like a
    // playback error and leave the still backdrop.
    val playerView = remember(videoKey) {
        runCatching {
            YouTubePlayerView(context).apply {
                enableAutomaticInitialization = false
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                )
                // Pure video surface: the hero's Compose buttons own all D-pad focus.
                isFocusable = false
                descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
            }
        }.getOrNull()
    }
    if (playerView == null || finished) return
    DisposableEffect(Unit) {
        val listener = object : AbstractYouTubePlayerListener() {
            override fun onReady(youTubePlayer: YouTubePlayer) {
                player = youTubePlayer
                youTubePlayer.loadVideo(keys[keyIndex], 0f)
            }

            override fun onError(youTubePlayer: YouTubePlayer, error: PlayerConstants.PlayerError) {
                if (keyIndex < keys.lastIndex) {
                    keyIndex++
                    youTubePlayer.loadVideo(keys[keyIndex], 0f)
                } else {
                    finished = true // no key plays: the still backdrop comes back
                }
            }

            override fun onStateChange(youTubePlayer: YouTubePlayer, state: PlayerConstants.PlayerState) {
                if (state == PlayerConstants.PlayerState.ENDED) finished = true
            }
        }
        runCatching { playerView.initialize(listener) }
        onDispose {
            // Silence first, then release the WebView: this runs on every teardown of the view.
            player = null
            runCatching { playerView.release() }
        }
    }
    AndroidView(factory = { playerView ?: View(context) }, modifier = modifier)
}
