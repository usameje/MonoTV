package tv.own.owntv.core.metadata

/**
 * Pure algorithmic, dictionary-free Arabic fallback helpers for TMDB misses.
 *
 * IPTV providers routinely omit Arabic hamzas (`أ/إ/آ` -> `ا`) or confuse trailing `ة` with `ه`,
 * while TMDB's search index is sensitive to those characters. Used strictly on non-override
 * search misses in two stages:
 * 1. [anchorFallbackQuery]: drops orthographically ambiguous tokens and queries using only
 *    unambiguous anchor tokens (requiring at least one anchor with >= 3 Arabic letters).
 * 2. [orthographicFallbackQueries]: algorithmically inserts `أ` at ambiguous bare-alef positions
 *    and `ة` for trailing bare `ه` (plus an `إ` variant only for 1-word `^ا` / `^الا` queries).
 *
 * Returned TMDB hits MUST be scored against the full original query (via `NameKey` folding),
 * never against the reduced anchor query.
 */
internal object ArabicTitleFallback {

    private const val BARE_ALEF = '\u0627'
    private const val ALEF_HAMZA_ABOVE = '\u0623'
    private const val ALEF_HAMZA_BELOW = '\u0625'
    private const val LAM = '\u0644'
    private const val HEH = '\u0647'
    private const val TEH_MARBUTA = '\u0629'
    private const val TATWEEL = '\u0640'
    private const val WAW = '\u0648'
    private const val FEH = '\u0641'
    private const val BEH = '\u0628'
    private const val KAF = '\u0643'

    private data class TokenSpan(val start: Int, val end: Int, val text: String)

    fun anchorFallbackQuery(query: String): String? {
        if (!containsArabicLetter(query)) return null
        val tokens = extractArabicTokens(query)
        if (tokens.isEmpty()) return null

        val anchors = ArrayList<String>(tokens.size)
        var droppedAmbiguous = false
        for (span in tokens) {
            if (isAmbiguousToken(span.text)) {
                droppedAmbiguous = true
            } else {
                anchors += span.text
            }
        }
        if (!droppedAmbiguous || anchors.isEmpty()) return null
        if (anchors.none { letterIndices(it).size >= 3 }) return null

        val joined = buildString {
            for (i in anchors.indices) {
                if (i > 0) append(' ')
                append(anchors[i])
            }
        }
        return if (joined == query.trim()) null else joined
    }

    fun orthographicFallbackQueries(query: String): List<String> {
        if (!containsArabicLetter(query)) return emptyList()
        val tokens = extractArabicTokens(query)
        if (tokens.isEmpty()) return emptyList()

        val primary = rewriteQuery(query, tokens, alefReplacement = ALEF_HAMZA_ABOVE)
        if (primary == query) return emptyList()

        if (tokens.size == 1 && !hasAlnumOutside(query, tokens[0])) {
            val single = tokens[0].text
            val letters = letterIndices(single)
            val alefIdx = ambiguousAlefIndex(single, letters)
            if (alefIdx >= 0 && (alefIdx == letters[0] || (letters.size >= 4 && alefIdx == letters[2]))) {
                val below = rewriteQuery(query, tokens, alefReplacement = ALEF_HAMZA_BELOW)
                return listOf(primary, below).distinct()
            }
        }
        return listOf(primary)
    }

    private fun rewriteQuery(query: String, tokens: List<TokenSpan>, alefReplacement: Char): String {
        val out = StringBuilder(query.length)
        var cursor = 0
        for (span in tokens) {
            out.append(query, cursor, span.start)
            out.append(rewriteToken(span.text, alefReplacement))
            cursor = span.end
        }
        out.append(query, cursor, query.length)
        return out.toString()
    }

    private fun rewriteToken(token: String, alefReplacement: Char): String {
        val letters = letterIndices(token)
        val alefIdx = ambiguousAlefIndex(token, letters)
        val hehIdx = trailingBareHehIndex(token, letters)
        if (alefIdx < 0 && hehIdx < 0) return token
        val chars = token.toCharArray()
        if (alefIdx >= 0) chars[alefIdx] = alefReplacement
        if (hehIdx >= 0) chars[hehIdx] = TEH_MARBUTA
        return String(chars)
    }

    private fun isAmbiguousToken(token: String): Boolean {
        val letters = letterIndices(token)
        return ambiguousAlefIndex(token, letters) >= 0 || trailingBareHehIndex(token, letters) >= 0
    }

    private fun ambiguousAlefIndex(token: String, letters: IntArray): Int {
        val n = letters.size
        if (n >= 2 && token[letters[0]] == BARE_ALEF) {
            if (n >= 4 && token[letters[1]] == LAM) {
                return if (token[letters[2]] == BARE_ALEF) letters[2] else -1
            }
            return letters[0]
        }
        if (n >= 3 && isProclitic(token[letters[0]]) && token[letters[1]] == BARE_ALEF) {
            if (n >= 5 && token[letters[2]] == LAM) {
                return if (token[letters[3]] == BARE_ALEF) letters[3] else -1
            }
            return letters[1]
        }
        return -1
    }

    private fun trailingBareHehIndex(token: String, letters: IntArray): Int {
        val n = letters.size
        return if (n >= 3 && token[letters[n - 1]] == HEH) letters[n - 1] else -1
    }

    private fun extractArabicTokens(text: String): List<TokenSpan> {
        val spans = ArrayList<TokenSpan>()
        var i = 0
        while (i < text.length) {
            if (!isArabicWordChar(text[i])) {
                i++
                continue
            }
            val start = i
            while (i < text.length && isArabicWordChar(text[i])) i++
            val token = text.substring(start, i)
            if (containsArabicLetter(token)) spans += TokenSpan(start, i, token)
        }
        return spans
    }

    private fun hasAlnumOutside(text: String, span: TokenSpan): Boolean {
        for (i in 0 until span.start) if (text[i].isLetterOrDigit()) return true
        for (i in span.end until text.length) if (text[i].isLetterOrDigit()) return true
        return false
    }

    private fun letterIndices(token: String): IntArray {
        val buf = IntArray(token.length)
        var count = 0
        for (i in token.indices) {
            if (isArabicLetter(token[i])) buf[count++] = i
        }
        return if (count == buf.size) buf else buf.copyOf(count)
    }

    private fun isProclitic(c: Char): Boolean =
        c == WAW || c == FEH || c == BEH || c == LAM || c == KAF

    private fun containsArabicLetter(text: String): Boolean {
        for (c in text) if (isArabicLetter(c)) return true
        return false
    }

    private fun isArabicLetter(c: Char): Boolean =
        c in '\u0621'..'\u064A' || c == '\u0671'

    private fun isArabicWordChar(c: Char): Boolean =
        isArabicLetter(c) || c in '\u064B'..'\u065F' || c == '\u0670' || c == TATWEEL
}
