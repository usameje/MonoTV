package tv.own.owntv.core.live

import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.SourceType
import java.util.concurrent.ConcurrentHashMap

/** How long a provider's answer for one channel is kept, before it may be asked again. */
const val SHORT_GUIDE_KEPT_MS = 5 * 60_000L

/** Whether this kind of playlist has a short guide to ask for the channel [remoteId]. */
internal fun hasShortGuide(type: SourceType?, remoteId: String?): Boolean =
    remoteId != null && (type == SourceType.XTREAM || type == SourceType.STALKER)

/**
 * What [ask] answers; null when the request failed. A request nobody waits for any more is neither: it goes on
 * as the cancellation it is, so it is never remembered as "nothing".
 */
internal suspend fun <T> askedOrNull(ask: suspend () -> List<T>): List<T>? =
    try { ask() } catch (e: CancellationException) { throw e } catch (_: Exception) { null }

/** The providers' short guides as far as they were asked for, by channel. */
internal class ShortGuides {
    private class Answer(val at: Long, val rows: List<EpgProgrammeEntity>, val failed: Boolean)

    private val answers = ConcurrentHashMap<Long, Answer>()

    /** Null [rows]: the request failed. That is kept too, so a provider in trouble is not asked at every look. */
    fun keep(channelId: Long, rows: List<EpgProgrammeEntity>?, nowMs: Long) {
        answers[channelId] = Answer(nowMs, rows.orEmpty(), failed = rows == null)
    }

    /** The guide offset of one channel, or of all, moved: what was kept is on the old clock. */
    fun forget(channelId: Long) { answers.remove(channelId) }
    fun forgetAll() = answers.clear()

    /** What was kept and is not too old; null when the provider may be asked. */
    fun fresh(channelId: Long, nowMs: Long): List<EpgProgrammeEntity>? = answer(channelId, nowMs)?.rows

    /** What the last answer, however old, says is on at [nowMs]. */
    fun airing(channelId: Long, nowMs: Long): EpgProgrammeEntity? =
        answers[channelId]?.rows?.firstOrNull { nowMs in it.startMs until it.stopMs }

    /** The provider did answer, with nothing to show from [nowMs] on. */
    fun saidNothing(channelId: Long, nowMs: Long): Boolean = answer(channelId, nowMs)
        ?.let { answer -> !answer.failed && answer.rows.none { it.stopMs > nowMs && GuidePlausibility.believable(it) } } == true

    private fun answer(channelId: Long, nowMs: Long) = answers[channelId]?.takeIf { nowMs - it.at < SHORT_GUIDE_KEPT_MS }
}
