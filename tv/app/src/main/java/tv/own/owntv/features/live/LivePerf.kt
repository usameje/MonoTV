package tv.own.owntv.features.live

import android.os.SystemClock
import tv.own.owntv.core.CorePerf
import tv.own.owntv.core.live.LiveKey

/** The Live page's times for `adb logcat -s OwnTVPerf`: ids, counts and milliseconds, never a name. Main thread only. */
internal object LivePerf {
    private var chosen: LiveKey? = null
    private var chosenAt = 0L
    private var previewId = 0L
    private var previewAt = 0L

    private fun now() = SystemClock.elapsedRealtime()

    fun categoryChosen(key: LiveKey) {
        chosen = key
        chosenAt = now()
    }

    /** The first rows of [key] are drawn. Counts once for each choice. */
    fun rowsShown(key: LiveKey, rows: Int) {
        if (chosen != key) return
        chosen = null
        CorePerf.log { "live_category key=${idOf(key)} rows=$rows ms=${now() - chosenAt}" }
    }

    /** From the key press to the frame after the next row took focus. */
    fun focusStep(row: Int, pressedAt: Long) = CorePerf.log { "live_focus_step row=$row ms=${now() - pressedAt}" }

    fun pressed(): Long = now()

    fun previewAsked(channelId: Long) {
        previewId = channelId
        previewAt = now()
    }

    /** The lock and profile checks said yes and the engine was asked. */
    fun previewAllowed(channelId: Long) {
        if (channelId == previewId) CorePerf.log { "live_preview channel=$channelId checksMs=${now() - previewAt}" }
    }

    /** The engine plays. */
    fun previewPlaying() {
        if (previewId == 0L) return
        CorePerf.log { "live_preview_playing channel=$previewId ms=${now() - previewAt}" }
        previewId = 0L
    }

    private fun idOf(key: LiveKey): String = when (key) {
        is LiveKey.Folder -> key.id.toString()
        is LiveKey.Custom -> "custom"
        LiveKey.All -> "all"
        LiveKey.Favorites -> "favorites"
        LiveKey.History -> "history"
        LiveKey.Catchup -> "catchup"
    }
}
