package tv.own.owntv.core.metadata

/**
 * Provider-agnostic statistical detector for recurring leading colon prefixes (`NF:`, `AMZ:`, `VIP:`,
 * `XYZ:`, etc.) within a single playlist.
 *
 * Designed for a single streaming O(N) pass over raw VOD/series titles using simple char scanning
 * (no regex in the hot loop) and O(distinct candidate prefixes) memory.
 */
object ColonPrefixDetector {

    /** Minimum occurrences required on normal playlists before a candidate prefix is treated as noise. */
    const val MIN_COUNT = 15

    /** Playlists smaller than this never statistically strip unknown colon prefixes. */
    const val SMALL_MIN_TOTAL = 8

    /** Floor on small playlists (8..74 titles) alongside the 20% share rule. */
    const val SMALL_MIN_COUNT = 8

    /**
     * Real franchises/events that legitimately appear 15+ times with a colon in normal playlists.
     * Language codes such as `IT` are deliberately NOT excluded so Italian playlists with hundreds of
     * `IT:` titles strip it while normal playlists with 1–2 `IT: Chapter Two` entries keep it.
     */
    val EXCLUDED_PREFIXES = setOf(
        "UFC", "WWE", "AEW", "NBA", "NFL", "NHL", "MLB", "F1", "LEGO",
    )

    internal fun thresholdFor(totalTitles: Int): Int =
        if (totalTitles < SMALL_MIN_TOTAL) {
            Int.MAX_VALUE
        } else {
            minOf(MIN_COUNT, maxOf(SMALL_MIN_COUNT, (totalTitles + 4) / 5))
        }

    /** Streaming accumulator over one playlist's raw titles. */
    class Accumulator {
        private val counts = HashMap<String, Int>()
        var totalTitles: Int = 0
            private set

        fun add(rawTitle: String) {
            totalTitles++
            val candidate = extractCandidate(rawTitle) ?: return
            counts[candidate] = (counts[candidate] ?: 0) + 1
        }

        fun detect(): Set<String> {
            val threshold = thresholdFor(totalTitles)
            if (counts.isEmpty()) return emptySet()
            val out = HashSet<String>()
            for ((prefix, count) in counts) {
                if (count >= threshold) out.add(prefix)
            }
            return out
        }
    }

    fun detect(titles: Iterable<String>): Set<String> {
        val acc = Accumulator()
        for (title in titles) acc.add(title)
        return acc.detect()
    }

    /**
     * Extracts the first leading `TAG:` candidate not already handled by [TitleTags.isColonTag],
     * matching [TitleNormalizer]'s `COLON_TAG` grammar after peeling any leading pipe or known colon tags.
     */
    internal fun extractCandidate(rawTitle: String): String? {
        if (':' !in rawTitle) return null
        val raw = BarLookalikes.fold(rawTitle)
        var i = skipSpaces(raw, 0)
        while (i < raw.length) {
            val afterPipe = skipPipeTag(raw, i)
            if (afterPipe >= 0) {
                i = afterPipe
                continue
            }
            val tagEnd = readColonTagEnd(raw, i)
            if (tagEnd < 0) return null
            val tag = raw.substring(i, tagEnd)
            val parts = if ('-' in tag) tag.split('-') else listOf(tag)
            if (TitleTags.isColonTag(parts)) {
                i = skipColonAndSpaces(raw, tagEnd)
                continue
            }
            if (!hasAsciiLetter(tag)) return null
            if (tag in EXCLUDED_PREFIXES || parts.any { it in EXCLUDED_PREFIXES }) return null
            return tag
        }
        return null
    }

    private fun skipSpaces(s: String, start: Int): Int {
        var i = start
        while (i < s.length && s[i].isWhitespace()) i++
        return i
    }

    private fun isTagChar(c: Char): Boolean = c in 'A'..'Z' || c in '0'..'9' || c == '+'

    private fun hasAsciiLetter(s: String): Boolean {
        for (i in 0 until s.length) {
            if (s[i] in 'A'..'Z') return true
        }
        return false
    }

    private fun readTagEnd(s: String, start: Int): Int {
        var i = start
        var segments = 0
        while (segments < 3) {
            val segStart = i
            while (i < s.length && i - segStart < 8 && isTagChar(s[i])) i++
            if (i == segStart) return -1
            segments++
            if (i < s.length && s[i] == '-' && segments < 3) {
                i++
            } else {
                break
            }
        }
        return i
    }

    private fun skipPipeTag(s: String, start: Int): Int {
        var i = skipSpaces(s, start)
        if (i < s.length && s[i] == '|') {
            i = skipSpaces(s, i + 1)
        }
        val tagEnd = readTagEnd(s, i)
        if (tagEnd < 0) return -1
        val barPos = skipSpaces(s, tagEnd)
        if (barPos >= s.length || s[barPos] != '|') return -1
        return skipSpaces(s, barPos + 1)
    }

    private fun readColonTagEnd(s: String, start: Int): Int {
        val tagEnd = readTagEnd(s, start)
        if (tagEnd < 0) return -1
        val colonPos = skipSpaces(s, tagEnd)
        if (colonPos >= s.length || s[colonPos] != ':') return -1
        val afterColon = skipSpaces(s, colonPos + 1)
        return if (afterColon < s.length) tagEnd else -1
    }

    private fun skipColonAndSpaces(s: String, tagEnd: Int): Int {
        val colonPos = skipSpaces(s, tagEnd)
        return skipSpaces(s, colonPos + 1)
    }
}
