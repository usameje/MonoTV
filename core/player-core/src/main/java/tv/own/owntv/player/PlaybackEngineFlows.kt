package tv.own.owntv.player

import androidx.media3.common.text.Cue
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/**
 * Synchronous, scope-free [StateFlow] projection over a single upstream [StateFlow].
 * [value] is always computed live from [upstream] without coroutine lag or leaked background jobs.
 */
@OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
internal class DerivedStateFlow<T, R>(
    private val upstream: StateFlow<T>,
    private val transform: (T) -> R,
) : StateFlow<R> {
    override val value: R get() = transform(upstream.value)
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        var hasLast = false
        var last: Any? = null
        upstream.collect { raw ->
            val mapped = transform(raw)
            if (!hasLast || mapped != last) {
                hasLast = true
                last = mapped
                collector.emit(mapped)
            }
        }
    }
}

/**
 * Synchronous, scope-free [StateFlow] projection over multiple upstream [StateFlow]s.
 * [value] is computed directly from the upstreams' current values; [collect] emits distinct updates.
 */
@OptIn(kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi::class)
internal class CombinedStateFlow<R>(
    private val compute: () -> R,
    private val upstream: Flow<R>,
) : StateFlow<R> {
    override val value: R get() = compute()
    override val replayCache: List<R> get() = listOf(value)

    override suspend fun collect(collector: FlowCollector<R>): Nothing {
        var hasLast = false
        var last: Any? = null
        upstream.collect { current ->
            if (!hasLast || current != last) {
                hasLast = true
                last = current
                collector.emit(current)
            }
        }
        awaitCancellation()
    }
}

internal fun liveSubtitleOutput(
    subtitleOn: StateFlow<Boolean>,
    cues: StateFlow<List<Cue>>,
): StateFlow<SubtitleOutput> = CombinedStateFlow(
    compute = { if (subtitleOn.value) SubtitleOutput.Cues(cues.value) else SubtitleOutput.None },
    upstream = combine(subtitleOn, cues) { on, list ->
        if (on) SubtitleOutput.Cues(list) else SubtitleOutput.None
    },
)

internal fun ownTvSubtitleOutput(
    exoActive: StateFlow<Boolean>,
    exoSubtitleOn: StateFlow<Boolean>,
    exoCues: StateFlow<List<Cue>>,
    subText: StateFlow<String?>,
): StateFlow<SubtitleOutput> = CombinedStateFlow(
    compute = { resolveOwnTvSubtitleOutput(exoActive.value, exoSubtitleOn.value, exoCues.value, subText.value) },
    upstream = combine(exoActive, exoSubtitleOn, exoCues, subText, ::resolveOwnTvSubtitleOutput),
)

internal fun resolveOwnTvSubtitleOutput(
    exoActive: Boolean,
    exoSubtitleOn: Boolean,
    exoCues: List<Cue>,
    subText: String?,
): SubtitleOutput = when {
    exoActive && exoSubtitleOn -> SubtitleOutput.Cues(exoCues)
    exoActive -> SubtitleOutput.None
    subText != null -> SubtitleOutput.Text(subText)
    else -> SubtitleOutput.None
}

internal fun ownTvPlaybackState(
    error: StateFlow<PlaybackFailure?>,
    active: StateFlow<Boolean>,
    buffering: StateFlow<Boolean>,
    playbackStarted: StateFlow<Boolean>,
    exoActive: StateFlow<Boolean>,
): StateFlow<PlaybackState> = CombinedStateFlow(
    compute = {
        resolveOwnTvPlaybackState(error.value, active.value, buffering.value, playbackStarted.value, exoActive.value)
    },
    upstream = combine(error, active, buffering, playbackStarted, exoActive, ::resolveOwnTvPlaybackState),
)

internal fun resolveOwnTvPlaybackState(
    error: PlaybackFailure?,
    active: Boolean,
    buffering: Boolean,
    playbackStarted: Boolean,
    exoActive: Boolean,
): PlaybackState = when {
    error != null -> PlaybackState.ERROR
    !active -> PlaybackState.IDLE
    buffering -> PlaybackState.LOADING
    playbackStarted || exoActive -> PlaybackState.PLAYING
    else -> PlaybackState.LOADING
}
