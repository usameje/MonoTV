package tv.own.owntv.core.live

/** An entry whose name looks like a divider, with what decides whether it really is one. */
data class HeadingCandidate(
    val id: Long,
    /** Null for an entry filed under no category; it is never a heading. */
    val categoryId: Long?,
    /** The provider's own name, never a cleaned one. */
    val name: String,
    /** Something says this is a real channel: a guide, an archive, or the user's own hand on it. */
    val isChannel: Boolean,
)

/** A divider entry shown as a section title; an empty [title] is a plain line. */
data class ChannelHeading(val title: String, val categoryId: Long)

/**
 * Playlists carry divider rows ("##### NORTH SPORTS #####") among their channels. These rules tell them
 * apart by their shape alone, for any provider, and stay strict: whatever is not clearly a divider is a
 * channel.
 */
object ChannelHeadings {
    /** The symbols a divider is drawn with. Not `|`: providers write country tags with it. */
    const val SYMBOLS = "#=*_~+•●■◆★►◄─━═▬-"

    /** Symbols nobody starts a channel name with five times over. */
    private const val STRONG = "#=─━═▬"

    private const val MIN_FRAME = 3
    private const val MIN_STRONG_FRAME = 4
    private const val MIN_STRONG_START = 5
    private const val MIN_LINE = 5
    private const val MAX_TITLE = 40

    /** In a shorter category only a [stronglyFramed] entry is a heading: one lost channel would hurt more there. */
    const val MIN_CATEGORY_SIZE = 8

    /** The title when [name] has the shape of a divider, "" for a plain line, null for anything else. */
    fun titleOf(name: String): String? {
        val text = ProviderTags.withoutCountryPrefix(name.trim()).trim()
        val symbol = text.firstOrNull()?.takeIf { it in SYMBOLS } ?: return null
        val start = run(text.indices, text, symbol)
        if (start.next == null) return if (start.count >= MIN_LINE) "" else null
        val end = run(text.indices.reversed(), text, mirrored(symbol))
        val framed = start.count >= MIN_FRAME && end.count >= MIN_FRAME
        val strongStart = symbol in STRONG && start.count >= MIN_STRONG_START
        if (!framed && !strongStart) return null
        val title = text.substring(start.next, (end.next ?: return null) + 1).trim()
        return title.takeIf { t -> t.length <= MAX_TITLE && t.any(Char::isLetterOrDigit) }
    }

    /** [name] stands between four or more of the same strong symbol on both sides; no channel is named like that. */
    private fun stronglyFramed(name: String): Boolean {
        val text = ProviderTags.withoutCountryPrefix(name.trim()).trim()
        val symbol = text.firstOrNull()?.takeIf { it in STRONG } ?: return false
        val start = run(text.indices, text, symbol)
        return start.next != null && start.count >= MIN_STRONG_FRAME && run(text.indices.reversed(), text, symbol).count >= MIN_STRONG_FRAME
    }

    /** A title cleaned like every other live name; a plain line stays one. */
    private fun shown(title: String): String = if (title.isEmpty()) "" else LiveNames.read(title).name

    /** How often [symbol] stands at that end of [text], spaces between ignored, and where the rest begins. */
    private fun run(indices: IntProgression, text: String, symbol: Char): Run {
        var count = 0
        for (i in indices) {
            val c = text[i]
            if (c == symbol) count++ else if (!c.isWhitespace()) return Run(count, i)
        }
        return Run(count, null)
    }

    private class Run(val count: Int, val next: Int?)

    private fun mirrored(symbol: Char): Char = when (symbol) {
        '►' -> '◄'
        '◄' -> '►'
        else -> symbol
    }

    /**
     * The headings among [candidates], by id. [categorySizes] is how many entries each category holds.
     * Where at least half of a category has the shape, the provider decorates its channels' names that
     * way, so all of them are channels.
     */
    fun select(candidates: List<HeadingCandidate>, categorySizes: Map<Long, Int>): Map<Long, ChannelHeading> {
        val found = HashMap<Long, ChannelHeading>()
        for ((categoryId, entries) in candidates.groupBy { it.categoryId }) {
            val size = categoryId?.let(categorySizes::get) ?: continue
            val shaped = entries.mapNotNull { entry -> titleOf(entry.name)?.let { entry to it } }
            if (shaped.size * 2 >= size) continue
            for ((entry, title) in shaped) {
                if (entry.isChannel || (size < MIN_CATEGORY_SIZE && !stronglyFramed(entry.name))) continue
                found[entry.id] = ChannelHeading(shown(title), categoryId)
            }
        }
        return found
    }
}
