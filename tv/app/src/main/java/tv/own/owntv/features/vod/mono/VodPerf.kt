package tv.own.owntv.features.vod.mono

import android.os.SystemClock
import android.view.Choreographer
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import coil3.EventListener
import coil3.decode.DecodeResult
import coil3.decode.Decoder
import coil3.request.ImageRequest
import coil3.request.Options
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.live.LiveKey

/**
 * The Movies and Series pages' times for `adb logcat -s OwnTVPerf`: ids, counts and milliseconds, never a
 * name. Main thread only, except [read] and [Decodes]. Without the dev switch nothing is counted or logged.
 */
internal object VodPerf {
    private var pressedAt = 0L
    private var pageAt = 0L
    private var returning = false
    private var gridAsked: LiveKey? = null
    private var gridAskedAt = 0L

    // Work since the last focus line.
    private var cards = 0
    private var cardNs = 0L
    private var heroes = 0
    private var heroNs = 0L
    private var hubBuilds = 0

    private fun now() = SystemClock.elapsedRealtime()

    /** Notes when a key went down; passes every key on. */
    fun Modifier.vodKeyTimes(): Modifier = if (!CoreBuildInfo.devTools) this else onPreviewKeyEvent {
        if (it.type == KeyEventType.KeyDown) pressedAt = now()
        false
    }

    /** The page is composed afresh: opened from the tab bar, or back from Details ([back]). Returns when. */
    fun pageEntered(series: Boolean, back: Boolean): Long {
        pageAt = now()
        returning = back
        if (CoreBuildInfo.devTools) afterFrames(1) { page(series, "first_frame", 0) }
        return pageAt
    }

    /** Something of the page arrived: [stage], with [count] titles. */
    fun page(series: Boolean, stage: String, count: Int) =
        CorePerf.log { "vod_page series=$series stage=$stage count=$count ms=${now() - pageAt}" }

    /** A card took focus: from the key press to the second frame after it, with the work done until then. */
    fun focused(where: String, index: Int, id: Long) {
        if (!CoreBuildInfo.devTools) return
        val from = pressedAt
        if (returning) {
            returning = false
            CorePerf.log { "vod_return row=$where index=$index id=$id ms=${now() - pageAt}" }
        }
        afterFrames(2) {
            CorePerf.log {
                "vod_focus row=$where index=$index id=$id ms=${now() - from} cards=$cards cardUs=${cardNs / 1_000} " +
                    "heroes=$heroes heroUs=${heroNs / 1_000} hubBuilds=$hubBuilds"
            }
            cards = 0; cardNs = 0; heroes = 0; heroNs = 0; hubBuilds = 0
        }
    }

    fun tileFocused(key: String) = CorePerf.log { "vod_tile key=$key" }

    fun detailsAsked(id: Long) = CorePerf.log { "vod_details id=$id" }

    /** One poster card was composed (again); [facts] is what it works out on the main thread. */
    inline fun <R> card(facts: () -> R): R = timed(facts) { cards++; cardNs += it }

    /** The grid's hero text was worked out (again). */
    inline fun <R> hero(facts: () -> R): R = timed(facts) { heroes++; heroNs += it }

    /** The hub worked out the hero text of all its [titles] (again). */
    inline fun <R> hubBuild(titles: () -> Int, build: () -> R): R = timed(build) { ns ->
        hubBuilds++
        CorePerf.log { "vod_hub_build titles=${titles()} us=${ns / 1_000}" }
    }

    fun gridAsked(key: LiveKey) {
        gridAsked = key
        gridAskedAt = now()
    }

    /** The first cards of the grid asked for are composed. Counts once for each choice. */
    fun gridShown(key: LiveKey, rows: Int) {
        if (gridAsked != key) return
        gridAsked = null
        CorePerf.log { "vod_grid key=${tileKey(key)} rows=$rows ms=${now() - gridAskedAt}" }
    }

    private var loadingAt = 0L

    /** The grid's list starts or ends a read of its database, the first page or a later one. */
    fun gridReads(running: Boolean, titles: Int) {
        val from = loadingAt
        loadingAt = if (running) now() else 0L
        if (!running && from > 0L) CorePerf.log { "vod_grid_read titles=$titles ms=${now() - from}" }
    }

    fun tileKey(key: LiveKey): String = when (key) {
        is LiveKey.Folder -> key.id.toString()
        LiveKey.All -> "all"
        LiveKey.Favorites -> "favorites"
        else -> "other"
    }

    /** A read behind a row: [kind], its size and time. Any thread. */
    suspend inline fun <T> read(kind: String, block: () -> List<T>): List<T> {
        val from = SystemClock.elapsedRealtime()
        return block().also { CorePerf.log { "vod_read kind=$kind rows=${it.size} ms=${SystemClock.elapsedRealtime() - from}" } }
    }

    private inline fun <R> timed(work: () -> R, done: (Long) -> Unit): R {
        if (!CoreBuildInfo.devTools) return work()
        val from = System.nanoTime()
        return work().also { done(System.nanoTime() - from) }
    }

    private fun afterFrames(frames: Int, then: () -> Unit) {
        Choreographer.getInstance().postFrameCallback { if (frames > 1) afterFrames(frames - 1, then) else then() }
    }

    /** Every decoded picture's size and time. */
    class Decodes : EventListener() {
        private var from = 0L

        override fun decodeStart(request: ImageRequest, decoder: Decoder, options: Options) {
            from = SystemClock.elapsedRealtime()
        }

        override fun decodeEnd(request: ImageRequest, decoder: Decoder, options: Options, result: DecodeResult?) {
            val image = result?.image ?: return
            CorePerf.log { "image_decode w=${image.width} h=${image.height} ms=${SystemClock.elapsedRealtime() - from}" }
        }
    }
}
