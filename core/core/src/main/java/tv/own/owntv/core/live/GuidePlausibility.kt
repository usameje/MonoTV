package tv.own.owntv.core.live

import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.parser.XtEpgEntry

/**
 * Whether a programme of a provider's guide can be believed. Guides carry fillers ("No information"), one
 * entry stretched over a whole day, and two feeds that contradict each other; showing nothing is better
 * than showing those.
 */
object GuidePlausibility {
    private const val MINUTE_MS = 60_000L

    const val MIN_LENGTH_MS = MINUTE_MS

    /** A long day of sport is believed, a loop over the night is not. */
    const val MAX_LENGTH_MS = 8 * 60 * MINUTE_MS

    /** Feeds are a little off at the edges: this much of an overlap is no contradiction. */
    private const val OVERLAP_MS = 10 * MINUTE_MS

    private val FILLERS = setOf(
        "no information", "no info", "no epg", "no data", "no programme", "no program", "no title",
        "to be announced", "tba", "n a", "programme information unavailable",
        "لا توجد معلومات", "لا يوجد برنامج",
    )

    /** The words of [text] in lower case with one space between: read for every programme, so without a regular expression. */
    private fun key(text: String): String {
        val out = StringBuilder(text.length)
        for (c in text.lowercase()) {
            if (c.isLetter() || LiveNames.isNumber(c)) out.append(c) else if (out.isNotEmpty() && out.last() != ' ') out.append(' ')
        }
        return out.trimEnd().toString()
    }

    /** The programme by itself: a believable length and a title that says something. */
    fun believable(title: String, startMs: Long, stopMs: Long): Boolean =
        stopMs - startMs in MIN_LENGTH_MS..MAX_LENGTH_MS && saysSomething(title)

    /** [title] names a programme: not empty, not only symbols, and no filler. */
    fun saysSomething(title: String): Boolean = key(title).let { it.isNotEmpty() && it !in FILLERS }

    fun believable(programme: EpgProgrammeEntity): Boolean = believable(programme.title, programme.startMs, programme.stopMs)

    /** [believable] as what is on now on a channel shown as [channelName], whose own name says nothing. */
    fun believableNow(title: String, startMs: Long, stopMs: Long, nowMs: Long, channelName: String): Boolean =
        nowMs in startMs until stopMs && believable(title, startMs, stopMs) && key(title) != key(channelName)

    /**
     * What is on at [nowMs] among one channel's [rows], or null when the guide cannot be believed: nothing
     * there, nothing plausible, or two different programmes at once.
     */
    fun onNow(rows: List<EpgProgrammeEntity>, nowMs: Long, channelName: String): EpgProgrammeEntity? {
        val current = rows.filter { nowMs in it.startMs until it.stopMs }.sortedBy { it.startMs }
        val latest = current.lastOrNull() ?: return null
        val contradicted = current.any { key(it.title) != key(latest.title) && it.stopMs - latest.startMs > OVERLAP_MS }
        return latest.takeIf { !contradicted && believableNow(it.title, it.startMs, it.stopMs, nowMs, channelName) }
    }
}

/** These entries without a "now" that cannot be believed; what follows stays. */
fun EpgNowNext.believable(nowMs: Long, channelName: String): EpgNowNext {
    val current: XtEpgEntry = now ?: return this
    return if (GuidePlausibility.believableNow(current.title, current.startMs, current.stopMs, nowMs, channelName)) this
    else copy(now = null, nowDetails = null)
}
