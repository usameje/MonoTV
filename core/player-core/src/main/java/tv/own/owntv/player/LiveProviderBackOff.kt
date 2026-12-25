package tv.own.owntv.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.player.LivePreviewPolicies.HTTP_TOO_MANY_REQUESTS
import tv.own.owntv.player.LivePreviewPolicies.MAX_PROVIDER_BACKOFFS
import tv.own.owntv.player.LivePreviewPolicies.MIN_PROVIDER_SENTENCE
import tv.own.owntv.player.LivePreviewPolicies.SESSION_RELEASE_MS
import tv.own.owntv.player.LivePreviewPolicies.httpStatusOf

@UnstableApi
internal class LiveProviderBackOff(
    private val context: Context,
    private val player: () -> ExoPlayer?,
    private val mainHandler: () -> Handler,
    private val currentUrl: () -> String?,
    private val currentTune: () -> TuneState,
    private val state: () -> MutableStateFlow<LivePreviewEngine.State>,
    private val isPlaying: () -> MutableStateFlow<Boolean>,
    private val buffering: () -> MutableStateFlow<Boolean>,
    private val error: () -> MutableStateFlow<PlaybackFailure?>,
    private val errorInfo: () -> MutableStateFlow<ErrorInfo?>,
    private val providerBackOff: () -> MutableStateFlow<ProviderBackOff?>,
    private val onCancelOpenWatchdog: () -> Unit,
    private val onShowReopening: () -> Unit,
    private val onReopenLater: (ExoPlayer, String, String?, Long) -> Unit,
    private val onReopen: (ExoPlayer, String, String?) -> Unit,
) {
    /**
     * The panel refused us because its one allowed session is still held — almost always by mpv, which
     * this engine just took over from.
     *
     * The stream is fine and the URL is right; we are simply the second client. The socket the other
     * engine held has to finish closing and the panel has to notice, which takes longer than the handoff
     * delay, so the answer is to wait and ask again once rather than to fail the channel or bounce it
     * back to mpv (which would hand the session straight back and make the toggle useless).
     */
    fun noteSessionLimit(uri: String) {
        val url = currentUrl() ?: return
        LiveStreamQuirks.rememberSessionLimit(url)
        val tune = currentTune()
        if (tune.sessionLimitSeen) return // one log line per load is enough; the retry is already armed
        tune.sessionLimitSeen = true
        LiveDiagnosticsLog.event(
            "provider refused with HTTP 458 (account session still in use) uri=${HttpClient.redactUrl(uri)}",
        )
        PlaybackErrorLog.event(
            context, "ExoPlayer", live = true,
            reason = PlayerFailureReason.ONE_SESSION_PROVIDER,
            detail = "HTTP 458 while the previous engine's session was still open — waiting and retrying once",
        )
    }

    /**
     * Give the previous engine's session time to actually die, then try the same channel once more.
     * Only for [noteSessionLimit] — a retry helps nothing when the URL or the stream is the problem.
     */
    fun retryAfterSessionRelease() {
        val p = player() ?: return
        val url = currentUrl() ?: return
        currentTune().sessionLimitRetryDone = true
        onShowReopening()
        LiveDiagnosticsLog.event("waiting ${SESSION_RELEASE_MS}ms for the provider to free the account session, then retrying")
        onReopenLater(p, url, null, SESSION_RELEASE_MS)
    }

    /**
     * The panel refused this tune with `429` **and told us when to come back** (`Retry-After: 13`).
     *
     * That is not a verdict on the channel: it is the account still holding the stream the user just left,
     * counted down in seconds. Nothing about the request is wrong, so nothing about it changes — same
     * engine, same format, same URL, same identity, same headers. The channel keeps its spinner, shows the
     * panel's own words with a live countdown, and re-asks the instant the panel said to; a further 429
     * simply restarts the countdown with the newer value. Pressing Retry twice by hand — which is what the
     * user had to do — is exactly this, done manually and with worse timing.
     *
     * Bounded by [MAX_PROVIDER_BACKOFFS] so a panel whose slot never frees still ends on the honest error
     * screen instead of re-asking for the rest of the evening.
     */
    fun maybeBackOffForProvider(error: PlaybackException): Boolean {
        if (httpStatusOf(error) != HTTP_TOO_MANY_REQUESTS) return false
        val tune = currentTune()
        val secs = tune.providerRetryAfterSecs ?: return false // no deadline named → nothing to wait for
        val url = currentUrl() ?: return false
        if (player() == null) return false
        if (tune.providerBackOffs >= MAX_PROVIDER_BACKOFFS) {
            LiveDiagnosticsLog.event("provider still refusing after ${tune.providerBackOffs} waits — letting the failure through")
            return false
        }
        tune.providerBackOffs++
        tune.providerRetryAfterSecs = null // the next refusal brings its own deadline
        isPlaying().value = false
        error().value = null; errorInfo().value = null
        state().value = LivePreviewEngine.State.LOADING; buffering().value = true
        // The open watchdog is still polling this load's empty buffer; left standing, its "pre-buffer
        // unreachable" branch would reopen the stream in the middle of the countdown.
        onCancelOpenWatchdog()
        mainHandler().removeCallbacks(backOffTick)
        providerBackOff().value = ProviderBackOff(HTTP_TOO_MANY_REQUESTS, providerBackOffMessage(url), secs)
        LiveDiagnosticsLog.event(
            "provider asked for ${secs}s (HTTP $HTTP_TOO_MANY_REQUESTS Retry-After) — waiting, then retrying the " +
                "same URL on the same engine (${tune.providerBackOffs}/$MAX_PROVIDER_BACKOFFS)",
        )
        // Once per tune: the user-visible log should say the channel was queued, not spam a line a second.
        if (tune.providerBackOffs == 1) {
            PlaybackErrorLog.event(
                context, "ExoPlayer", live = true,
                reason = PlayerFailureReason.ONE_SESSION_PROVIDER,
                detail = "HTTP $HTTP_TOO_MANY_REQUESTS with Retry-After ${secs}s — waiting it out and retrying automatically",
            )
        }
        mainHandler().postDelayed(backOffTick, 1_000L)
        return true
    }

    /** The panel's own explanation of the refusal, shortened to its first sentence — the countdown line
     *  has to stay readable across a room, and "Channel limit has been reached." already says it. */
    private fun providerBackOffMessage(url: String): String? {
        val full = LiveStreamQuirks.providerMessage(url, HTTP_TOO_MANY_REQUESTS) ?: return null
        val end = full.indexOf(". ")
        return if (end >= MIN_PROVIDER_SENTENCE) full.substring(0, end + 1) else full
    }

    /** One tick of the visible countdown; the last one performs the retry. */
    private val backOffTick = object : Runnable {
        override fun run() {
            val pending = providerBackOff().value ?: return
            val left = pending.secondsLeft - 1
            if (left > 0) {
                providerBackOff().value = pending.copy(secondsLeft = left)
                mainHandler().postDelayed(this, 1_000L)
                return
            }
            providerBackOff().value = null
            retryAfterProviderBackOff()
        }
    }

    /** Re-ask for the channel the panel deferred. Deliberately identical to the load that was refused. */
    private fun retryAfterProviderBackOff() {
        if (currentTune().gaveUp) return // the channel was given up during the wait
        val p = player() ?: return
        val url = currentUrl() ?: return
        LiveDiagnosticsLog.event("provider back-off elapsed — retrying the same URL on the same engine")
        onReopen(p, url, null)
    }

    /** Drop a pending provider wait — a new tune, a stop, a release or the user zapping away supersedes it. */
    fun cancelProviderBackOff() {
        mainHandler().removeCallbacks(backOffTick)
        providerBackOff().value = null
        currentTune().providerRetryAfterSecs = null
    }
}
