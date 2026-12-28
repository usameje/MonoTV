package tv.own.owntv.core.download

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.player.WatchedRule
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Where a finished download starts playing, the same in both apps.
 */
class DownloadPlayback(
    private val progress: ProgressDao,
    private val settings: SettingsRepository,
) {
    /**
     * The position to start from, in milliseconds; 0 is the beginning. [useResumeSetting] is false on TV,
     * which has no "Resume playback" setting: a value stored by an older version must not count there.
     */
    suspend fun startPosition(
        profileId: Long, mediaType: MediaType, itemId: Long, useResumeSetting: Boolean,
    ): Long = withContext(Dispatchers.IO) {
        // A download has no resume question of its own: Ask resumes like Auto, Never starts at the top.
        val never = useResumeSetting && settings.resumeMode.first() == SettingsRepository.ResumeMode.NEVER
        val saved = if (never) null else progress.get(profileId, mediaType, itemId)
        resumePoint(saved?.positionMs, saved?.durationMs)
    }

    internal companion object {
        /** A title watched to its last few percent is finished: it plays from the start again. */
        fun resumePoint(positionMs: Long?, durationMs: Long?): Long {
            val position = positionMs ?: return 0L
            val duration = durationMs ?: 0L
            return if (WatchedRule.isWatched(position, duration)) 0L else position.coerceAtLeast(0L)
        }
    }
}
