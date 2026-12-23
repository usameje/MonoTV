package tv.own.owntv.core.trending

import android.content.Context
import androidx.work.WorkManager
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.metadata.MetadataConfig
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.sync.SyncContentTypes
import tv.own.owntv.core.sync.local.LocalAutoSyncAuth
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.sync.work.TrendingRefreshWorker

/**
 * Watches TMDB access configuration process-wide and enqueues background Trending rebuilds whenever
 * TMDB becomes available (`enabled`: false -> true) or the active key / self-host server changes
 * while enabled. Covers TV saves, mobile saves, local sync, and backup restores from one place.
 */
class TrendingConfigObserver(
    context: Context,
    private val settings: SettingsRepository,
    private val sourceDao: SourceDao,
    private val scheduler: CatalogSyncScheduler,
    private val schedule: TrendingScheduleStore,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val started = AtomicBoolean(false)

    /** Start observing once per main process. */
    fun start() {
        if (!started.compareAndSet(false, true)) return
        scope.launch {
            observeTriggers(settings.metadataConfigFlow) { enqueueAll(eligibleSourceIds()) }
        }
        // A playlist that is not synced every day still gets the new day's list.
        scope.launch {
            delay(DUE_CHECK_START_MS)
            while (true) {
                runCatching {
                    if (settings.metadataConfig().enabled) {
                        val now = System.currentTimeMillis()
                        enqueueAll(eligibleSourceIds().filter { isDue(schedule.schedule(it), now) })
                    }
                }.onFailure { if (it is CancellationException) throw it }
                delay(DUE_CHECK_INTERVAL_MS)
            }
        }
    }

    private suspend fun enqueueAll(ids: List<Long>) = enqueueSequentially(
        sourceIds = ids,
        enqueue = { id -> scheduler.enqueueTrendingRefresh(id, force = false) },
        awaitFirstFinished = ::awaitFirstFinished,
    )

    private suspend fun eligibleSourceIds(): List<Long> =
        sourceDao.getAllOnce()
            .filter { source ->
                if (source.lastSyncAt == null) return@filter false
                val enabled = SyncContentTypes.enabledFor(source)
                if (!enabled.movies && !enabled.series) return@filter false
                sourceDao.profileIdsForSource(source.id).any { pid ->
                    HomeRow.TRENDING !in settings.homeConfig(pid).first().hidden
                }
            }
            .map { it.id }

    private suspend fun awaitFirstFinished(sourceId: Long) {
        WorkManager.getInstance(appContext)
            .getWorkInfosForUniqueWorkFlow(TrendingRefreshWorker.workName(sourceId))
            .first { infos -> infos.isNotEmpty() && infos.all { it.state.isFinished } }
    }

    internal data class TriggerState(
        val enabled: Boolean,
        val tier: MetadataConfig.Tier,
        val fingerprint: String,
    )

    companion object {
        /** Leaves the start of the app to the screens. */
        private const val DUE_CHECK_START_MS = 30_000L
        private const val DUE_CHECK_INTERVAL_MS = 3L * 60 * 60 * 1000

        /** Without a schedule nothing was ever fetched: the first sync asks for that. */
        internal fun isDue(schedule: TrendingScheduleStore.Schedule?, now: Long): Boolean =
            schedule != null && now >= schedule.dueAt

        internal const val DEBOUNCE_MS = 2_000L
        internal const val FIRST_SOURCE_WAIT_TIMEOUT_MS = 3L * 60 * 1000

        internal fun triggerStateOf(config: MetadataConfig): TriggerState {
            val material = ByteArrayOutputStream().apply {
                write(config.tier.name.toByteArray(Charsets.UTF_8))
                write(0)
                write(config.tmdbApiKey.trim().toByteArray(Charsets.UTF_8))
            }.toByteArray()
            return TriggerState(
                enabled = config.enabled,
                tier = config.tier,
                fingerprint = LocalAutoSyncAuth.sha256(material),
            )
        }

        internal fun shouldTriggerTrendingRefresh(previous: TriggerState, current: TriggerState): Boolean =
            current.enabled && (
                !previous.enabled ||
                    previous.tier != current.tier ||
                    previous.fingerprint != current.fingerprint
                )

        @OptIn(FlowPreview::class)
        internal suspend fun observeTriggers(
            configs: Flow<MetadataConfig>,
            debounceMs: Long = DEBOUNCE_MS,
            onTrigger: suspend (TriggerState) -> Unit,
        ) {
            var initialized = false
            var previous: TriggerState? = null
            configs
                .map(::triggerStateOf)
                .distinctUntilChanged()
                .debounce { if (!initialized) 0L else debounceMs }
                .collectLatest { current ->
                    val prev = previous
                    previous = current
                    if (!initialized) {
                        initialized = true
                        return@collectLatest
                    }
                    if (prev != null && shouldTriggerTrendingRefresh(prev, current)) {
                        onTrigger(current)
                    }
                }
        }

        internal suspend fun enqueueSequentially(
            sourceIds: List<Long>,
            enqueue: (Long) -> Unit,
            awaitFirstFinished: suspend (Long) -> Unit,
            firstWaitTimeoutMs: Long = FIRST_SOURCE_WAIT_TIMEOUT_MS,
        ) {
            if (sourceIds.isEmpty()) return
            val firstId = sourceIds.first()
            enqueue(firstId)
            if (sourceIds.size == 1) return
            try {
                withTimeoutOrNull(firstWaitTimeoutMs) { awaitFirstFinished(firstId) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Throwable) {
                // Continue with remaining sources if WorkManager observation fails.
            }
            sourceIds.drop(1).forEach(enqueue)
        }
    }
}
