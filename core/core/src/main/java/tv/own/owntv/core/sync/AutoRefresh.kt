package tv.own.owntv.core.sync

import android.os.SystemClock
import android.util.Log
import androidx.work.ExistingWorkPolicy
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.database.dao.EpgDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.epg.GuideSourceFilter
import tv.own.owntv.core.model.isRetired
import tv.own.owntv.core.repository.SourceRepository
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.core.settings.PlaylistAutoRefresh
import tv.own.owntv.core.settings.PlaylistRefresh
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.sync.work.EpgSyncScheduler

/**
 * The playlist and guide "Auto refresh" settings, for both apps. It used to live in the TV app's
 * shell, so the phone stored the setting and never acted on it.
 *
 * - `includeStartup = true` (cold start): runs once per process, refreshes STARTUP sources
 *   unconditionally and interval sources whose data is at least as old as their threshold. Never
 *   time-throttled, so STARTUP always fires on a real cold start.
 * - `includeStartup = false` (app back in the foreground): skips STARTUP sources and refreshes
 *   interval sources past their threshold. Throttled to once per [RESUME_THROTTLE_MS].
 *
 * Opening the guide adds one more look ([guideOpened]), by the same settings.
 *
 * Enqueues use [ExistingWorkPolicy.KEEP], so a source already syncing or queued is left alone.
 * Manual re-syncs use REPLACE at their own call sites. A job enqueued here carries
 * [REASON], and the workers hold such a job back while something is playing ([tv.own.owntv.core.live.WatchSession]).
 *
 * A guide left out by its playlist's "Use the provider's guide" is not refreshed ([GuideSourceFilter]).
 *
 * A singleton, so the once-per-process rule holds even when the Activity is rebuilt.
 */
class AutoRefresh(
    private val settings: SettingsRepository,
    private val sourceRepository: SourceRepository,
    private val profileDao: ProfileDao,
    private val catalogSyncScheduler: CatalogSyncScheduler,
    private val epgSyncScheduler: EpgSyncScheduler,
    private val epgSourceStore: EpgSourceStore,
    private val epgDao: EpgDao,
    private val importFinalizer: ImportFinalizer,
    private val vodResort: M3uVodResort,
    private val guideFilter: GuideSourceFilter,
) {
    private var coldStartCheckDone = false
    private var lastResumeCheckAtElapsed = 0L

    /** The guide feeds [guideOpened] has refreshed in this process. */
    private val refreshedForGuide = HashSet<Long>()

    suspend fun check(includeStartup: Boolean) {
        synchronized(this) {
            if (includeStartup) {
                if (coldStartCheckDone) return
                coldStartCheckDone = true
            } else {
                val now = SystemClock.elapsedRealtime()
                if (now - lastResumeCheckAtElapsed < RESUME_THROTTLE_MS) return
                lastResumeCheckAtElapsed = now
            }
        }
        val nowMs = System.currentTimeMillis()
        val pid = profileDao.resolveExistingProfileId(settings.activeProfileId.first()) ?: return
        // --- Playlist sources ---
        val playlistModes = settings.playlistAutoRefresh.first()
        if (playlistModes.isNotEmpty()) {
            sourceRepository.observeSources(pid).first().filterNot { it.type.isRetired }.forEach { source ->
                val mode = playlistModes[source.id] ?: PlaylistRefresh.OFF
                if (shouldRefresh(mode, source.lastSyncAt, nowMs, includeStartup)) {
                    val counts = importFinalizer.contentCounts(source.id)
                    Log.d(TAG, "checkAutoRefresh playlist sourceId=${source.id} mode=$mode — enqueuing")
                    catalogSyncScheduler.enqueueSync(
                        source.id,
                        reason = REASON,
                        contentTypes = SyncContentTypes.enabledOf(source),
                        baseItemCount = counts.channels + counts.movies + counts.series,
                        policy = ExistingWorkPolicy.KEEP,
                    )
                }
            }
        }
        // --- EPG sources ---
        val epgModes = settings.epgAutoRefresh.first()
        dueGuides(shownFeeds(), epgModes, nowMs, includeStartup).forEach { enqueueEpg(it.id, EpgRefresh.of(epgModes, it.id)) }
        if (includeStartup) {
            refillGuideEmptiedByMigration()
            vodResort.runOnce()
        }
    }

    /**
     * The guide is on screen: a feed whose stored guide has ended is refreshed now, when its setting is due anyway
     * ([shouldRefreshForGuide]). The look at the app's start may be days ago on a TV that only sleeps. Once per
     * feed and process, so a feed that has nothing newer is not loaded at every visit.
     */
    suspend fun guideOpened() {
        val nowMs = System.currentTimeMillis()
        val modes = settings.epgAutoRefresh.first()
        for (src in shownFeeds()) {
            val mode = EpgRefresh.of(modes, src.id)
            if (!shouldRefreshForGuide(mode, src.lastSyncAt, nowMs) { epgDao.hasGuideAfter(src.id, nowMs) }) continue
            if (synchronized(this) { refreshedForGuide.add(src.id) }) enqueueEpg(src.id, mode)
        }
    }

    internal suspend fun shownFeeds(): List<EpgSource> = guideFilter.hidden().let { hidden -> epgSourceStore.getAll().filter { it.id !in hidden } }

    private suspend fun enqueueEpg(sourceId: Long, mode: EpgRefresh) {
        val base = epgDao.countForSources(listOf(sourceId))
        Log.d(TAG, "checkAutoRefresh epg sourceId=$sourceId mode=$mode — enqueuing")
        epgSyncScheduler.enqueueSync(sourceId, reason = REASON, baseProgrammes = base, policy = ExistingWorkPolicy.KEEP)
    }

    /**
     * Refill a guide that `MIGRATION_8_9` emptied.
     *
     * That migration deletes every `epg_programmes` row and nothing schedules a re-fetch, so an
     * upgrading user's Guide is simply blank until they think to re-sync EPG by hand. Runs **once per
     * install** (so it also catches users who passed through 8→9 in an earlier version) and only for
     * sources that had previously synced successfully but now hold zero programmes — that is the
     * exact signature of the wipe.
     *
     * EPG is opt-in by design, and this respects that: adding an EPG source *is* the opt-in, and a
     * source the user has never synced is left alone rather than silently downloaded. The enqueue is
     * an ordinary [EpgSyncScheduler] job, so it shows the standard EPG-syncing pill.
     *
     * The one-shot flag is read first and the DB is touched only when it is unset, so this adds no
     * work to a normal cold start.
     */
    private suspend fun refillGuideEmptiedByMigration() {
        if (settings.epgRefillChecked.first()) return
        runCatching {
            val sources = shownFeeds().filter { (it.lastSyncAt ?: 0L) > 0L }
            for (src in sources) {
                if (epgDao.countForSources(listOf(src.id)) > 0) continue
                Log.i(TAG, "epgRefill sourceId=${src.id} — synced before but guide is empty, re-fetching")
                epgSyncScheduler.enqueueSync(
                    src.id,
                    reason = "migration_refill",
                    baseProgrammes = 0,
                    policy = ExistingWorkPolicy.KEEP,
                )
            }
        }.onFailure { Log.w(TAG, "epgRefill check failed", it) }
        // Marked regardless: a failed check must not retry on every launch forever, and a failed
        // *sync* is already retried by the scheduler's own policy.
        settings.markEpgRefillChecked()
    }

    /**
     * Whether a playlist source should auto-refresh now. OFF never; STARTUP only on cold start
     * ([includeStartup]); interval modes when `now - lastSyncAt >= threshold` (a null lastSyncAt — never
     * successfully synced — counts as infinitely stale so recovery happens).
     */
    private fun shouldRefresh(
        refresh: PlaylistRefresh,
        lastSyncAt: Long?,
        now: Long,
        includeStartup: Boolean,
    ): Boolean = when (refresh.mode) {
        PlaylistAutoRefresh.OFF -> false
        PlaylistAutoRefresh.STARTUP -> includeStartup
        else -> (now - (lastSyncAt ?: 0L)) >= (refresh.thresholdMs ?: Long.MAX_VALUE)
    }

    companion object {
        private const val TAG = "OwnTVHome"
        /** The work reason the sync workers recognise as automatic, and hold back during playback. */
        const val REASON = "auto_refresh"
        /** Minimum gap between resume-triggered checks (rotation, rapid background/foreground). */
        private const val RESUME_THROTTLE_MS = 60_000L
    }
}

/** The guide feeds of [sources] to refresh now, by what was chosen for each ([stored]) or the default. */
internal fun dueGuides(sources: List<EpgSource>, stored: Map<Long, EpgRefresh>, now: Long, includeStartup: Boolean): List<EpgSource> =
    sources.filter { shouldRefreshEpg(EpgRefresh.of(stored, it.id), it.lastSyncAt, now, includeStartup) }

/** EPG equivalent of [AutoRefresh.shouldRefresh]. */
internal fun shouldRefreshEpg(
    refresh: EpgRefresh,
    lastSyncAt: Long?,
    now: Long,
    includeStartup: Boolean,
): Boolean = when (refresh.mode) {
    EpgAutoRefresh.OFF -> false
    EpgAutoRefresh.STARTUP -> includeStartup
    // MANUAL's threshold is its day count; every other mode carries its own. Identical shape to
    // [AutoRefresh.shouldRefresh], which is the point of the parity.
    else -> (now - (lastSyncAt ?: 0L)) >= (refresh.thresholdMs ?: Long.MAX_VALUE)
}

/** Opening the guide refreshes a feed only when its own setting is due and its stored guide has ended. */
internal suspend fun shouldRefreshForGuide(refresh: EpgRefresh, lastSyncAt: Long?, now: Long, guideGoesOn: suspend () -> Boolean): Boolean =
    shouldRefreshEpg(refresh, lastSyncAt, now, includeStartup = false) && !guideGoesOn()
