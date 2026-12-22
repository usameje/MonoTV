package tv.own.owntv.core.home.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/**
 * Saves the picture size the player really decodes for a film or an episode, from whichever engine plays
 * it: the player's one size flow is fed by mpv and by ExoPlayer alike. Per playback only the largest size
 * seen counts, so an adaptive stream's first low rung never replaces a real 4K; it is written at once
 * when it beats what is stored, and written even if smaller than an older measurement only after it has
 * held for [STABLE_MS] of the same playback. Zero sizes are ignored, and live items are [LiveQualityRecorder]'s.
 */
class VideoResolutionRecorder(private val store: VideoResolutionStore) {
    // Main: the player sets its content key and clears the old size in one call on the main thread, so a
    // size read here always belongs to the key read with it.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** Starts watching one player: [sizes] its decoded size, [contentKey] what it is playing now. */
    fun attach(sizes: StateFlow<Pair<Int, Int>?>, contentKey: () -> String?) {
        scope.launch {
            var session: VideoContentKey? = null
            var best: Pair<Int, Int>? = null
            var stable: Job? = null
            sizes.collect { size ->
                val key = filmKey(contentKey())
                if (key != session) {
                    session = key
                    best = null
                    stable?.cancel()
                }
                if (key == null || size == null || size.first <= 0 || size.second <= 0) return@collect
                if (best?.let { area(size) <= area(it) } == true) return@collect
                best = size
                launch(Dispatchers.IO) { store.recordPlayback(key, size.first, size.second, allowLower = false) }
                stable?.cancel()
                stable = launch {
                    delay(STABLE_MS)
                    if (filmKey(contentKey()) != key) return@launch
                    launch(Dispatchers.IO) { store.recordPlayback(key, size.first, size.second, allowLower = true) }
                }
            }
        }
    }

    private fun filmKey(contentKey: String?) = VideoContentKey.parse(contentKey)?.takeIf { it.contentType != VideoContentKey.LIVE }

    private fun area(size: Pair<Int, Int>): Long = size.first.toLong() * size.second

    private companion object {
        /** How long a playback's largest size must hold before it may replace a larger older one. */
        const val STABLE_MS = 60_000L
    }
}
