package tv.own.owntv.core.metadata

/**
 * The upright bars providers write instead of the plain "|" after a tag ("DE│ North"), told apart from it
 * by no eye. Each becomes "|" here, before any rule for names runs, so a rule knows only the one.
 *
 * One character for one: a place in the folded text is the same place in the text it came from. Real
 * letters and signs that look like a bar (the Chinese stroke, the Hindi full stop, "l" and "I") stay.
 */
object BarLookalikes {
    /** Box drawing, full and half width, the click letter, the ornaments, the broken bar and the divides sign. */
    internal const val ALL = "│┃｜ǀ❘❙❚¦∣⏐￨︱║╎╏┆┇┊┋╽╿"

    /** [text] with every look-alike as "|"; the same object when it has none, as nearly every name. */
    fun fold(text: String): String {
        if (text.none(::isLookalike)) return text
        val out = StringBuilder(text.length)
        for (c in text) out.append(if (isLookalike(c)) '|' else c)
        return out.toString()
    }

    private fun isLookalike(c: Char): Boolean = c >= FIRST && c in ALL

    /** The lowest of [ALL]: plain names never reach the search. */
    private const val FIRST = '¦'
}
