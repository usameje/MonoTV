package tv.own.owntv.core.metadata

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Pauses TMDB lookups after TMDB refuses a key, so a bad or busy key is never retried in a loop.
 *
 * While a key is paused its lookups return null, which callers already treat as "offline": the cache and
 * provider data keep working and nothing is negative-cached. State lives in memory only, so every app
 * start gives each key one fresh try.
 *
 *  - **401 / 403 on the built-in key**: paused for [REJECTED_PAUSE_MS].
 *  - **401 / 403 on the user's own key**: that exact key text is remembered as rejected and skipped, so
 *    lookups fall back to the built-in key. Editing the key makes it a different text and so tries it again.
 *  - **429**: paused for 1 minute, doubling on each further 429 up to [MAX_RATE_PAUSE_MS]; any success resets it.
 */
class TmdbBackoff(private val now: () -> Long = System::currentTimeMillis) {
    enum class Source { BUILT_IN, OWN_KEY }

    private val lock = Any()
    private val pausedUntil = HashMap<Source, Long>()
    private val rateHits = HashMap<Source, Int>()
    private val _rejectedOwnKey = MutableStateFlow(String())

    /** The own-key text TMDB rejected, or "" — Settings compares it with the saved key to show "key rejected". */
    val rejectedOwnKey: StateFlow<String> = _rejectedOwnKey

    fun isPaused(source: Source): Boolean = synchronized(lock) { (pausedUntil[source] ?: 0L) > now() }

    fun isRejected(ownKey: String): Boolean = ownKey.isNotBlank() && ownKey == _rejectedOwnKey.value

    /** Call with the HTTP status of a failed call; other statuses (404, 5xx, no network) change nothing. */
    fun onFailure(source: Source, ownKey: String, code: Int) {
        synchronized(lock) {
            when (code) {
                401, 403 ->
                    if (source == Source.OWN_KEY) _rejectedOwnKey.value = ownKey
                    else pausedUntil[Source.BUILT_IN] = now() + REJECTED_PAUSE_MS
                429 -> {
                    val hits = (rateHits[source] ?: 0) + 1
                    rateHits[source] = hits
                    val pause = (RATE_PAUSE_MS shl (hits - 1).coerceAtMost(10)).coerceAtMost(MAX_RATE_PAUSE_MS)
                    pausedUntil[source] = now() + pause
                }
            }
        }
    }

    fun onSuccess(source: Source) {
        synchronized(lock) { rateHits.remove(source) }
    }

    companion object {
        const val REJECTED_PAUSE_MS = 6L * 60 * 60 * 1000
        const val RATE_PAUSE_MS = 60_000L
        const val MAX_RATE_PAUSE_MS = 15L * 60 * 1000
    }
}
