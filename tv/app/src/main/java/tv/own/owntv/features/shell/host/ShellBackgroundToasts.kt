package tv.own.owntv.features.shell.host

import android.content.Context
import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.work.WorkInfo
import androidx.work.WorkManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.koin.core.component.KoinComponent
import org.koin.core.component.inject
import tv.own.owntv.R
import tv.own.owntv.core.customize.LockedNotificationTitles
import tv.own.owntv.core.database.dao.DownloadDao
import tv.own.owntv.core.database.dao.RecordingDao
import tv.own.owntv.core.download.DownloadActivityTracker
import tv.own.owntv.core.epg.EpgSourceStore
import tv.own.owntv.core.files.FileCopyWorker
import tv.own.owntv.core.metadata.ImdbRatingsWorker
import tv.own.owntv.core.model.DownloadStatus
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.recording.RecordingActivityTracker
import tv.own.owntv.core.recording.RecordingProgress
import tv.own.owntv.core.setup.displayText
import tv.own.owntv.core.sports.RebuildState
import tv.own.owntv.core.sports.SportsActivityTracker
import tv.own.owntv.core.sync.EpgActivityTracker
import tv.own.owntv.core.sync.ImportFinalizer
import tv.own.owntv.core.sync.SyncActivityTracker
import tv.own.owntv.core.sync.SyncCounts
import tv.own.owntv.core.sync.SyncResult
import tv.own.owntv.core.sync.TrendingActivityTracker
import tv.own.owntv.core.sync.breakdownText
import tv.own.owntv.core.sync.work.CatalogSyncScheduler
import tv.own.owntv.core.util.classifySyncFailure
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * Work in the background tells its start and its end (or failure) in the app's toast, whatever page is open:
 * playlists, guides, Now Trending, sports, IMDb ratings, downloads and recordings. It only watches the jobs.
 * How far a job is stands on its own page.
 */
@Composable
internal fun ShellBackgroundToasts(state: ShellOverlayState) {
    val context = LocalContext.current.applicationContext
    val resources = rememberUpdatedState(LocalResources.current)
    val queue = remember(state) { BackgroundNewsQueue(state.toast, { state.playerMode == PlayerMode.FULLSCREEN }) }
    LaunchedEffect(queue) {
        launch { queue.run() }
        BackgroundWatch(context, { resources.value }, queue::add).start(this)
    }
}

private class BackgroundWatch(
    private val context: Context,
    private val resources: () -> Resources,
    private val say: (BackgroundNews) -> Unit,
) : KoinComponent {
    private val connectivity: ConnectivityObserver by inject()
    private val lockedTitles: LockedNotificationTitles by inject()

    fun start(scope: CoroutineScope) {
        scope.launch { playlists() }
        scope.launch { guides() }
        scope.launch { trending() }
        scope.launch { sports() }
        scope.launch { imdbRatings() }
        scope.launch { downloads() }
        scope.launch { recordings() }
    }

    private fun text(id: Int, vararg args: Any): String = resources().getString(id, *args)
    private fun names(list: List<String>) = shortList(list, text(R.string.sync_counts_separator))
    private fun withNames(id: Int, list: List<String>) =
        listOf(text(id), names(list)).filter { it.isNotBlank() }.joinToString(text(R.string.content_epg_bits_separator))

    private suspend fun playlists(): Unit = coroutineScope {
        val tracker: SyncActivityTracker by inject()
        val finalizer: ImportFinalizer by inject()
        val results = mutableListOf<SyncActivityTracker.CompletedSync>()
        launch {
            tracker.lastCompleted.filterNotNull().collect {
                results += it
                tracker.consumeCompleted(it.timestamp)
            }
        }
        val working = WorkManager.getInstance(context).getWorkInfosByTagFlow(CatalogSyncScheduler.TAG_CATALOG_SYNC)
            .map { all -> all.filter { it.state == WorkInfo.State.RUNNING }.mapNotNull { CatalogSyncScheduler.sourceIdOf(it.tags) }.toSet() }
        syncingUntilDone(tracker.active.map { active -> active.mapValues { it.value.sourceName } }, working).stretches(
            onStart = { say(BackgroundNews(Job.SYNC, text(R.string.sync_status_catalog, names(it.map { s -> s.second })), start = true)) },
            onEnd = {
                val ended = results.toList().also { results.clear() }
                // One word per playlist, its last one.
                val last = ended.associateBy { it.sourceId }.values
                last.filter { it.result is SyncResult.Failed }.forEach {
                    val reason = classifySyncFailure((it.result as SyncResult.Failed).message, connectivity.isOnlineNow()).displayText(resources())
                    say(BackgroundNews(Job.SYNC, text(R.string.sync_status_failed, it.sourceName, reason), ToastKind.ERROR))
                }
                last.filter { it.result is SyncResult.Success }.takeIf { it.isNotEmpty() }?.let { done ->
                    val changes = done.singleOrNull()?.let { changes(it.result as SyncResult.Success) }.orEmpty()
                    val who = names(done.map { it.sourceName })
                    // What the playlists hold now, as on their rows in Settings. Several: all of them together.
                    val held = done.map { finalizer.contentCounts(it.sourceId) }
                    val counts = SyncCounts(held.sumOf { it.channels }, held.sumOf { it.movies }, held.sumOf { it.series })
                    say(BackgroundNews(
                        Job.SYNC,
                        if (changes.isEmpty()) text(R.string.sync_status_complete, who) else text(R.string.sync_status_complete_with_changes, who, changes),
                        ToastKind.SUCCESS,
                        details = counts.breakdownText(resources()).westernDigits().split(text(R.string.sync_counts_separator)).filter { it.isNotBlank() },
                    ))
                }
                last.filter { it.result == SyncResult.Cancelled }.takeIf { it.isNotEmpty() }?.let { stopped ->
                    say(BackgroundNews(Job.SYNC, text(R.string.sync_status_cancelled, names(stopped.map { it.sourceName }))))
                }
            },
        )
    }

    private fun changes(result: SyncResult.Success): String = listOf(
        R.plurals.sync_categories_added to result.categoriesAdded,
        R.plurals.sync_categories_removed to result.categoriesRemoved,
    ).filter { it.second > 0 }
        .joinToString(text(R.string.sync_counts_separator)) { (id, n) -> count(id, n) }

    private suspend fun guides() {
        val tracker: EpgActivityTracker by inject()
        val store: EpgSourceStore by inject()
        tracker.active.map { active -> active.values.map { it.sourceId to it.sourceName }.toSet() }.stretches(
            onStart = { say(BackgroundNews(Job.GUIDE, text(R.string.sync_status_epg, names(it.map { s -> s.second })), start = true)) },
            onEnd = { ran ->
                // The job keeps its result with the guide source. A source removed meanwhile has nothing to say.
                val errors = store.getAll().associate { it.id to it.lastError }
                val (failed, updated) = ran.filter { it.first in errors }.partition { errors[it.first] != null }
                if (failed.isNotEmpty()) say(BackgroundNews(Job.GUIDE, text(R.string.sync_status_epg_failed, names(failed.map { it.second })), ToastKind.ERROR))
                if (updated.isNotEmpty()) say(BackgroundNews(Job.GUIDE, text(R.string.sync_status_epg_complete, names(updated.map { it.second })), ToastKind.SUCCESS))
            },
        )
    }

    private suspend fun trending(): Unit = coroutineScope {
        val tracker: TrendingActivityTracker by inject()
        var result: TrendingActivityTracker.CompletedBuild? = null
        launch {
            tracker.lastCompleted.filterNotNull().collect {
                result = it
                tracker.consumeCompleted(it.timestamp)
            }
        }
        // It follows a playlist's sync, whose end is said first.
        tracker.active.map { it.keys }.stretches(
            gatherMs = 2_500,
            onStart = { say(BackgroundNews(Job.TRENDING, text(R.string.sync_status_trending_rebuilding), start = true)) },
            onEnd = {
                result?.let { build ->
                    say(when {
                        build.preservedFailure -> BackgroundNews(Job.TRENDING, text(R.string.sync_status_trending_preserved), ToastKind.ERROR)
                        build.eligible -> BackgroundNews(Job.TRENDING, count(R.plurals.sync_status_trending_ready, build.itemCount), ToastKind.SUCCESS)
                        else -> BackgroundNews(Job.TRENDING, count(R.plurals.sync_status_trending_below_minimum, build.itemCount))
                    })
                }
                result = null
            },
        )
    }

    private fun count(id: Int, n: Int): String = resources().getQuantityString(id, n, n).westernDigits()

    private suspend fun sports() {
        val tracker: SportsActivityTracker by inject()
        tracker.rebuild.map { if (it is RebuildState.Running) setOf(Unit) else emptySet() }.stretches(
            onStart = { say(BackgroundNews(Job.SPORTS, text(R.string.sports_rebuilding), start = true)) },
            onEnd = {
                say(
                    if (tracker.rebuild.value == RebuildState.Failed) BackgroundNews(Job.SPORTS, text(R.string.sports_rebuild_failed), ToastKind.ERROR)
                    else BackgroundNews(Job.SPORTS, text(R.string.sports_rebuild_complete), ToastKind.SUCCESS),
                )
            },
        )
    }

    /** The weekly import and the one started from Settings. Its later tries, hours after a failed one, are quiet until one works. */
    private suspend fun imdbRatings() {
        var latest = emptyList<WorkInfo>()
        WorkManager.getInstance(context).getWorkInfosByTagFlow(ImdbRatingsWorker.WORK_NAME).onEach { latest = it }
            .map { all -> all.filter { it.state == WorkInfo.State.RUNNING }.map { it.id to (it.runAttemptCount > 1) }.toSet() }
            .stretches(
                onStart = { if (it.any { (_, again) -> !again }) say(BackgroundNews(Job.IMDB, text(R.string.settings_imdb_ratings_updating), start = true)) },
                onEnd = { ran ->
                    val again = ran.all { it.second }
                    val ids = ran.map { it.first }
                    val ended = latest.filter { it.id in ids }
                    // A periodic job goes back to waiting: with no failed try behind it, it worked.
                    val worked = ended.any { it.state == WorkInfo.State.SUCCEEDED || (it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount == 0) }
                    val failed = ended.any { it.state == WorkInfo.State.FAILED || (it.state == WorkInfo.State.ENQUEUED && it.runAttemptCount > 0) }
                    when {
                        worked -> say(BackgroundNews(Job.IMDB, text(R.string.settings_imdb_ratings_complete), ToastKind.SUCCESS))
                        failed && !again -> say(BackgroundNews(Job.IMDB, text(R.string.settings_imdb_ratings_failed), ToastKind.ERROR))
                    }
                },
            )
    }

    /** Downloads run one at a time, so a queue of episodes is one stretch: one start and one end. */
    private suspend fun downloads() {
        val tracker: DownloadActivityTracker by inject()
        val dao: DownloadDao by inject()
        val copies = WorkManager.getInstance(context).getWorkInfosByTagFlow(FileCopyWorker::class.java.name)
        suspend fun ended() = copies.first().filter { it.state.isFinished }.associate { it.id to it.state }
        var before = ended()
        suspend fun title(item: Pair<Long, String>) = item.second.takeUnless { lockedTitles.hidesDownload(item.first, anySession = false) }
        tracker.active.map { setOfNotNull(it?.let { d -> d.id to d.title }) }.stretches(
            onStart = {
                val title = title(it.last())
                say(BackgroundNews(Job.DOWNLOAD, if (title == null) text(R.string.sync_status_download_locked) else text(R.string.sync_status_download, title), start = true))
            },
            onEnd = { ran ->
                val done = mutableListOf<String?>()
                val failed = mutableListOf<String?>()
                // A row that was paused, or waits for its next try, says nothing.
                val (files, rows) = ran.partition { it.first < 0 }
                rows.forEach {
                    when (dao.getById(it.first)?.status) {
                        DownloadStatus.COMPLETED -> done += title(it)
                        DownloadStatus.FAILED -> failed += title(it)
                        else -> Unit
                    }
                }
                if (files.isNotEmpty()) {
                    // A file copied from a server has no row, only its work.
                    val now = ended()
                    val new = (now - before.keys).values
                    before = now
                    if (WorkInfo.State.FAILED in new) failed += files.map { it.second }
                    else if (WorkInfo.State.SUCCEEDED in new) done += files.map { it.second }
                }
                if (failed.isNotEmpty()) say(BackgroundNews(Job.DOWNLOAD, withNames(R.string.sync_status_download_failed, failed.filterNotNull()), ToastKind.ERROR))
                if (done.isNotEmpty()) say(BackgroundNews(Job.DOWNLOAD, withNames(R.string.sync_status_download_complete, done.filterNotNull()), ToastKind.SUCCESS))
            },
        )
    }

    /** Each recording speaks for itself, over a player too: it cannot be done again. */
    private suspend fun recordings(): Unit = coroutineScope {
        val tracker: RecordingActivityTracker by inject()
        val dao: RecordingDao by inject()
        val told = mutableSetOf<Long>()
        tracker.active.collect { active ->
            active.values.filter { told.add(it.id) }.forEach { recording ->
                val title = title(recording)
                say(BackgroundNews(
                    recording.id,
                    if (title == null) text(R.string.recording_pill_line_locked) else text(R.string.recording_pill_line, title),
                    start = true,
                    overVideo = true,
                    unlessSaid = listOf(text(R.string.recording_pill_line, recording.channelName)),
                ))
                launch {
                    var status: RecordingStatus?
                    do {
                        tracker.active.first { recording.id !in it }
                        delay(RECORDING_SETTLE_MS)
                        status = dao.getById(recording.id)?.status
                        // Still to go on: it was only cut off for a moment.
                    } while (recording.id in tracker.active.value)
                    val name = listOfNotNull(title(recording))
                    val kind = when (status) {
                        RecordingStatus.COMPLETED -> ToastKind.SUCCESS
                        RecordingStatus.FAILED -> ToastKind.ERROR
                        else -> null
                    }
                    if (kind != null) say(BackgroundNews(
                        recording.id,
                        withNames(if (kind == ToastKind.ERROR) R.string.recording_status_failed else R.string.recording_status_saved, name),
                        kind,
                        overVideo = true,
                        unlessSaid = if (kind == ToastKind.ERROR) emptyList() else listOf(text(R.string.recording_stopped_named, recording.channelName)),
                    ))
                    told -= recording.id
                }
            }
        }
    }

    private suspend fun title(recording: RecordingProgress) =
        recording.title.takeUnless { lockedTitles.hidesRecording(recording.id, anySession = false) }
}

private enum class Job { SYNC, GUIDE, TRENDING, SPORTS, IMDB, DOWNLOAD }

private const val RECORDING_SETTLE_MS = 1_500L
