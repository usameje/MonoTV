package tv.own.owntv.core.metadata

/**
 * Restores standard Arabic hamza spelling on high-frequency unambiguous title words that IPTV
 * providers routinely write without hamza (e.g. `الخروج الى البئر` → `الخروج إلى البئر`).
 *
 * Used strictly as a TMDB search retry fallback on misses because TMDB's search index is
 * hamza-sensitive. Preserves all spacing and punctuation verbatim and returns `null` when no
 * token changes so queries that already carry hamzas (or have no matching words) incur zero
 * extra network requests.
 */
internal object ArabicTitleFallback {

    private const val AL_PREFIX = "\u0627\u0644"

    private const val STANDALONE_SPEC =
        "الى:إلى|او:أو|اذا:إذا|اين:أين|انا:أنا|انت:أنت|انتم:أنتم|امام:أمام|اكثر:أكثر|اقل:أقل|" +
            "اجمل:أجمل|اقوى:أقوى|اعظم:أعظم|اسوأ:أسوأ|ابدا:أبدا"

    private const val NOUN_ADJECTIVE_SPEC =
        "اخير:أخير|اخيرة:أخيرة|اول:أول|اولى:أولى|اخر:آخر|اخرى:أخرى|ايام:أيام|ارض:أرض|" +
            "اهل:أهل|ابناء:أبناء|اسرار:أسرار|احلام:أحلام|الوان:ألوان|ابطال:أبطال|اشباح:أشباح|" +
            "اصحاب:أصحاب|اصدقاء:أصدقاء|اولاد:أولاد|افراح:أفراح|اخوات:أخوات|اخوة:إخوة|" +
            "اب:أب|ام:أم|اخ:أخ|اخت:أخت|امل:أمل|الم:ألم|اسد:أسد|امير:أمير|اميرة:أميرة|" +
            "انسان:إنسان|احمد:أحمد|ادم:آدم"

    private val STANDALONE_WORDS: Map<String, String> = parsePairs(STANDALONE_SPEC)
    private val NOUN_ADJECTIVE_WORDS: Map<String, String> = parsePairs(NOUN_ADJECTIVE_SPEC)

    fun hamzaFallbackQuery(query: String): String? {
        if (!containsArabicLetter(query)) return null
        val out = StringBuilder(query.length)
        var changed = false
        var i = 0
        while (i < query.length) {
            if (!isArabicWordChar(query[i])) {
                out.append(query[i])
                i++
                continue
            }
            val start = i
            while (i < query.length && isArabicWordChar(query[i])) i++
            val token = query.substring(start, i)
            val replacement = replaceToken(token)
            if (replacement != null) {
                out.append(replacement)
                changed = true
            } else {
                out.append(token)
            }
        }
        return if (changed) out.toString() else null
    }

    private fun replaceToken(token: String): String? {
        STANDALONE_WORDS[token]?.let { return it }
        NOUN_ADJECTIVE_WORDS[token]?.let { return it }
        if (token.length > 2 && token.startsWith(AL_PREFIX)) {
            NOUN_ADJECTIVE_WORDS[token.substring(2)]?.let { return AL_PREFIX + it }
        }
        return null
    }

    private fun containsArabicLetter(text: String): Boolean {
        for (c in text) {
            if (c in '\u0621'..'\u064A' || c == '\u0671') return true
        }
        return false
    }

    private fun isArabicWordChar(c: Char): Boolean =
        c in '\u0621'..'\u064A' || c in '\u064B'..'\u065F' || c == '\u0670' || c == '\u0671'

    private fun parsePairs(spec: String): Map<String, String> {
        val entries = spec.split('|')
        val map = HashMap<String, String>(entries.size * 2)
        for (entry in entries) {
            val sep = entry.indexOf(':')
            if (sep > 0) map[entry.substring(0, sep)] = entry.substring(sep + 1)
        }
        return map
    }
}
