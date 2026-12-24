package tv.own.owntv.ui.components.mono

/**
 * Plain state machine behind [FirstScreenGate].
 *
 * Time is passed in by callers so the rules can be unit tested without Compose or coroutines.
 * The gate opens once, stays open, and never closes again for the same page instance.
 */
class FirstScreenGateController(
    private val settleDelayMs: Long = SETTLE_DELAY_MS,
    private val maxWaitMs: Long = MAX_WAIT_MS,
) {
    /** Called when a transition can change the next open time; the UI wakes its loop on it. */
    var onChanged: (() -> Unit)? = null

    private val pendingPictures = HashSet<Long>()
    private var nextPictureToken = 0L
    private var shownAtMs: Long? = null
    private var settleStartedAtMs: Long? = null
    private var dataReady = false
    private var opened = false

    val isOpened: Boolean get() = opened
    val pendingCount: Int get() = pendingPictures.size

    /** Marks an already-opened page (remembered for this profile and playlist) without waiting again. */
    internal fun markOpened() {
        openNow()
    }

    /** Starts the hard wait limit. Later calls are ignored. */
    fun onShown(nowMs: Long) {
        if (shownAtMs == null) shownAtMs = nowMs
    }

    fun setDataReady(ready: Boolean) {
        if (opened || dataReady == ready) return
        dataReady = ready
        settleStartedAtMs = null
        onChanged?.invoke()
    }

    /**
     * Registers a picture or logo that is still loading. The returned token must be passed to
     * [finishPicture] once it succeeds, finally fails, or leaves composition.
     * After the gate is open this is a no-op returning [NO_PICTURE_TOKEN].
     */
    fun beginPicture(): Long {
        if (opened) return NO_PICTURE_TOKEN
        val token = nextPictureToken++
        pendingPictures.add(token)
        val wasSettling = settleStartedAtMs != null
        settleStartedAtMs = null
        if (wasSettling) onChanged?.invoke()
        return token
    }

    fun finishPicture(token: Long) {
        if (token == NO_PICTURE_TOKEN) return
        if (!pendingPictures.remove(token)) return
        settleStartedAtMs = null
        if (dataReady && pendingPictures.isEmpty()) onChanged?.invoke()
    }

    /**
     * Evaluates the current state at [nowMs]. Returns true once the gate opens.
     * The settle delay starts when data is ready and no picture is pending, and restarts if
     * another picture registers before the delay ends.
     */
    fun evaluate(nowMs: Long): Boolean {
        if (opened) return true
        val shownAt = shownAtMs ?: return false
        if (nowMs - shownAt >= maxWaitMs) {
            openNow()
            return true
        }
        if (!dataReady || pendingPictures.isNotEmpty()) {
            settleStartedAtMs = null
            return false
        }
        val settleStart = settleStartedAtMs ?: nowMs.also { settleStartedAtMs = it }
        if (nowMs - settleStart >= settleDelayMs) {
            openNow()
            return true
        }
        return false
    }

    /** How long to wait before the next [evaluate], or null when an event must wake it instead. */
    fun nextDelayMs(nowMs: Long): Long? {
        if (opened) return null
        val shownAt = shownAtMs ?: return null
        val maxRemaining = (shownAt + maxWaitMs - nowMs).coerceAtLeast(0L)
        if (!dataReady || pendingPictures.isNotEmpty()) return maxRemaining
        val settleStart = settleStartedAtMs ?: return 0L
        val settleRemaining = (settleStart + settleDelayMs - nowMs).coerceAtLeast(0L)
        return minOf(maxRemaining, settleRemaining)
    }

    private fun openNow() {
        opened = true
        pendingPictures.clear()
        settleStartedAtMs = null
    }

    companion object {
        const val SETTLE_DELAY_MS = 100L
        const val MAX_WAIT_MS = 4_000L
        const val NO_PICTURE_TOKEN = -1L
    }
}

/**
 * Remembers which pages already opened for the active profile and playlist, so returning from
 * Details or the player or switching tabs does not show the skeleton again.
 */
class FirstScreenGateMemory {
    private var activeScope: Any? = null
    private val opened = HashSet<Any>()

    fun isOpened(scope: Any?, page: Any): Boolean = scope == activeScope && page in opened

    fun markOpened(scope: Any?, page: Any) {
        if (scope != activeScope) {
            activeScope = scope
            opened.clear()
        }
        opened.add(page)
    }

    fun reset() {
        activeScope = null
        opened.clear()
    }
}

/**
 * A picture's pending ticket. Registration runs only when committed to composition (never for
 * abandoned compositions), and duplicate or early [done] calls are safe.
 */
internal class FirstScreenGatePicture(
    private val controller: FirstScreenGateController,
) {
    private var token = FirstScreenGateController.NO_PICTURE_TOKEN
    private var finished = false

    fun begin() {
        if (finished || token != FirstScreenGateController.NO_PICTURE_TOKEN) return
        token = controller.beginPicture()
    }

    fun done() {
        finished = true
        val current = token
        if (current != FirstScreenGateController.NO_PICTURE_TOKEN) {
            token = FirstScreenGateController.NO_PICTURE_TOKEN
            controller.finishPicture(current)
        }
    }
}
