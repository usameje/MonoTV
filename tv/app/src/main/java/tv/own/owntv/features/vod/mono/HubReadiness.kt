package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update

/** The parts of a Movies or Series Level 1 hub that must finish before its first screen opens. */
internal enum class HubPart { HIGHLIGHTS, SLIDES, TMDB, FAVORITES, CONTINUE }

/** Normalized (profile, playlist) identity shared by hub readiness and first-screen gate memory. */
internal data class HubScope(val profileId: Long?, val playlistId: Long) {
    companion object {
        /** Any non-positive playlist id stands for "All playlists". */
        fun normalizePlaylist(id: Long): Long = if (id > 0L) id else -1L

        fun of(profileId: Long?, playlistId: Long): HubScope =
            HubScope(profileId, normalizePlaylist(playlistId))
    }
}

/**
 * Tracks one hub's per-epoch load readiness and scope-reset barrier.
 *
 * Epoch 0 means "not loaded yet": [awaitReset] returns immediately, [markDone] / [markReset] /
 * [onEpoch] ignore it, and [ready] stays false until a real epoch (> 0) finishes every [HubPart].
 */
internal class HubReadiness {
    private val currentEpoch = MutableStateFlow(0L)
    private val resetEpoch = MutableStateFlow(0L)
    private val doneByPart = MutableStateFlow<Map<HubPart, Long>>(emptyMap())

    /** True once every [HubPart] has finished for the active epoch (> 0); false again on a newer epoch. */
    val ready: Flow<Boolean> = combine(currentEpoch, doneByPart) { epoch, done ->
        epoch > 0L && HubPart.entries.all { (done[it] ?: 0L) >= epoch }
    }.distinctUntilChanged()

    /** Advances to [epoch]; a newer epoch immediately closes [ready] until every part finishes it. */
    fun onEpoch(epoch: Long) {
        if (epoch <= 0L) return
        currentEpoch.update { if (epoch > it) epoch else it }
    }

    /** Releases loaders waiting for [epoch]'s scope reset to finish. */
    fun markReset(epoch: Long) {
        if (epoch <= 0L) return
        resetEpoch.update { if (epoch > it) epoch else it }
    }

    /** Suspends until [markReset] has run for at least [epoch]; returns immediately for epoch 0. */
    suspend fun awaitReset(epoch: Long) {
        if (epoch <= 0L) return
        resetEpoch.first { it >= epoch }
    }

    /** Records [part] finished for [epoch]; epoch 0 and epochs older than already recorded are ignored. */
    fun markDone(part: HubPart, epoch: Long) {
        if (epoch <= 0L) return
        doneByPart.update { current ->
            val previous = current[part] ?: 0L
            if (epoch <= previous) current else current + (part to epoch)
        }
    }
}
