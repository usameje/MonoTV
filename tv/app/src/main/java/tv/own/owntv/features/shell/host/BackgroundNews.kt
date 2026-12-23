package tv.own.owntv.features.shell.host

import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind

/**
 * One message about work in the background.
 *
 * @param job what the message is about: once its end is known, a start still waiting its turn is not said.
 * @param overVideo said over a full-screen player too. Failures always are.
 * @param details a smaller second line, such as how much a sync brought.
 * @param unlessSaid texts that already told the user this, such as the answer to the remote's Record key.
 */
internal class BackgroundNews(
    val job: Any,
    val text: String,
    val kind: ToastKind = ToastKind.INFO,
    val start: Boolean = false,
    val overVideo: Boolean = false,
    val unlessSaid: List<String> = emptyList(),
    val details: List<String> = emptyList(),
)

/** Says [BackgroundNews] in the app's toast one after another, and never over a message that is showing. */
internal class BackgroundNewsQueue(
    private val toast: InAppToastState,
    private val videoCoversScreen: () -> Boolean,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val waiting = ArrayDeque<Pair<Long, BackgroundNews>>()
    private val wake = Channel<Unit>(Channel.CONFLATED)

    /** When each text was last on screen, whoever sent it. */
    private val said = LinkedHashMap<String, Long>()

    /** From the main thread. */
    fun add(news: BackgroundNews) {
        if (!news.start) waiting.removeAll { (_, it) -> it.start && it.job == news.job }
        waiting += clock() to news
        wake.trySend(Unit)
    }

    suspend fun run() = coroutineScope {
        launch {
            snapshotFlow { toast.shown }.collect { message ->
                if (message != null) {
                    said.values.removeAll { clock() - it > REPEAT_MS }
                    said[message.text] = clock()
                }
            }
        }
        while (true) {
            while (waiting.isEmpty()) wake.receive()
            snapshotFlow { toast.shown }.first { it == null }
            val (since, news) = waiting.removeFirstOrNull() ?: continue
            // Piled up while the app was not on screen: only what went wrong is still news.
            if (news.kind != ToastKind.ERROR && clock() - since > OLD_MS) continue
            // Good news about a job is not worth a film, and is old by the time the player closes.
            if (videoCoversScreen() && !news.overVideo && news.kind != ToastKind.ERROR) continue
            if ((news.unlessSaid + news.text).any { text -> said[text]?.let { clock() - it <= REPEAT_MS } == true }) continue
            toast.show(news.text, kind = news.kind, details = news.details)
            withTimeoutOrNull(APPEAR_MS) { snapshotFlow { toast.shown }.first { it != null } }
        }
    }

    private companion object {
        const val REPEAT_MS = 15_000L
        const val OLD_MS = 60_000L
        const val APPEAR_MS = 1_000L
    }
}

/**
 * Turns what runs now into one start and one end per stretch of work: jobs that begin together, or follow each
 * other within [settleMs], are one stretch. [onStart] gets the jobs seen in the first [gatherMs], and is skipped
 * when they are over by then; [onEnd] gets every job of the stretch. Never returns.
 */
internal suspend fun <T> Flow<Set<T>>.stretches(
    gatherMs: Long = 1_000,
    settleMs: Long = 2_000,
    onStart: suspend (List<T>) -> Unit,
    onEnd: suspend (List<T>) -> Unit,
): Unit = coroutineScope {
    val running = stateIn(this)
    while (true) {
        val seen = LinkedHashSet(running.first { it.isNotEmpty() })
        val gathering = launch { running.collect { seen += it } }
        delay(gatherMs)
        if (running.value.isNotEmpty()) onStart(seen.toList())
        do {
            running.first { it.isEmpty() }
        } while (withTimeoutOrNull(settleMs) { running.first { it.isNotEmpty() } } != null)
        gathering.cancel()
        onEnd(seen.toList())
    }
}

/**
 * The playlists that sync now, as id and name. One whose own job is over stays until its work in the background
 * ([working], ids) has ended too: that is when its row in Settings stops counting.
 */
internal fun syncingUntilDone(active: Flow<Map<Long, String>>, working: Flow<Set<Long>>): Flow<Set<Pair<Long, String>>> =
    combine(active, working) { now, work -> now to work }
        .runningFold(emptyMap<Long, String>()) { before, (now, work) -> before.filterKeys { it in work } + now }
        .map { all -> all.map { it.toPair() }.toSet() }

/** "A", "A, B" or "A, B +3": the toast has two lines. */
internal fun shortList(names: List<String>, separator: String): String {
    val distinct = names.distinct()
    val shown = distinct.take(MAX_NAMES).joinToString(separator)
    return if (distinct.size > MAX_NAMES) "$shown +${distinct.size - MAX_NAMES}" else shown
}

private const val MAX_NAMES = 2
