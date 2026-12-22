package tv.own.owntv.core.live

import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

/**
 * A live channel's, category's or heading's name as a screen shows it, and what was taken off it: the
 * [countries] in front, the quality and codec [tags] in their order. [qualityRank] is the picture quality
 * the tags promise (0 unknown, 1 SD, 2 HD, 3 FHD, 4 4K).
 */
data class LiveName(val name: String, val countries: List<String>, val tags: List<String>, val qualityRank: Int)

/**
 * The one cleaning of live names, for any provider. Only for showing: what is stored, searched and matched
 * with a guide stays the provider's.
 *
 * "8K" is never a quality here. Channels in real 8K practically do not exist, and providers use it as a
 * brand, so as a tag it comes off and says nothing; inside a name it is a word like any other.
 */
object LiveNames {
    private const val CACHE_MAX = 8_192
    private val cache = ConcurrentHashMap<String, LiveName>()

    fun read(raw: String): LiveName {
        cache[raw]?.let { return it }
        if (cache.size > CACHE_MAX) cache.clear()
        return parse(raw).also { cache[raw] = it }
    }

    private fun parse(raw: String): LiveName {
        val text = RaisedLetters.mark(Pictographs.clean(raw.replace(INVISIBLE, "")))
        val countries = mutableListOf<String>()
        val front = mutableListOf<String>()
        val afterFront = takeFront(trimEdges(text), countries, front)
        val end = mutableListOf<String>()
        // "8K RAW": with nothing but tags before it, RAW is one more of them.
        val bare = if (front.isNotEmpty() && afterFront.equals(RAW, ignoreCase = true)) "".also { end += RAW } else takeEnd(afterFront, end)
        val inside = RAISED.findAll(bare).map { it.groupValues[1] }.toList()
        val name = tidy(bare.replace(RAISED, " "))
        val rank = rankOf(end).takeIf { it > 0 } ?: rankOf(front + inside + words(text))
        val tags = (front + inside + end).map(::spelled).distinct()
        if (name.any(Char::isLetterOrDigit)) return LiveName(name, countries.distinct(), tags - BRAND, rank)
        // Nothing but tags. A brand is then the name; else the tags are, and a name of pure decoration stays.
        if (BRAND in tags) return LiveName(BRAND, countries.distinct(), tags - BRAND, rank)
        val rest = tidy(afterFront.replace(RAISED, " $1 ")).ifEmpty { front.joinToString(" ") }
        return if (rest.any(Char::isLetterOrDigit)) LiveName(rest, countries.distinct(), emptyList(), rank)
        else LiveName(raw.trim(), emptyList(), emptyList(), rank)
    }

    /** Country prefixes and tags in front come in any order: "8K: DE| North", "DE| 8K: North". */
    private fun takeFront(from: String, countries: MutableList<String>, tags: MutableList<String>): String {
        var text = from
        while (text.isNotEmpty()) {
            val tag = FRONT_TAG.find(text) ?: LOOSE_FRONT_TAG.find(text)
            val match = tag ?: COUNTRY.find(text)?.takeIf(::isCountry) ?: break
            val found = match.groupValues.drop(1).first { it.isNotEmpty() }.uppercase()
            if (tag != null) tags += found else countries += found
            text = trimStart(text.substring(match.range.last + 1))
        }
        return text
    }

    private fun takeEnd(from: String, tags: MutableList<String>): String {
        var text = from
        while (true) {
            val match = END_TAG.find(text) ?: break
            tags.add(0, match.groupValues.drop(1).first { it.isNotEmpty() }.uppercase())
            text = trimEnd(text.substring(0, match.range.first))
        }
        return text
    }

    /** A colon also ends plain labels ("TV:", "VIP:"), so it counts only after a real country code. */
    private fun isCountry(match: MatchResult): Boolean {
        val needsCode = match.groupValues[COLON_GROUP].ifEmpty { match.groupValues[BRAND_GROUP] }
        return needsCode.isEmpty() || needsCode in COUNTRIES
    }

    private fun words(text: String): List<String> = text.uppercase().split(NOT_WORD)

    private fun rankOf(tags: List<String>): Int = tags.maxOfOrNull { RANKS[it] ?: 0 } ?: 0

    /** One spelling for each tag, so that "H.265" and "H265" are no difference. */
    private fun spelled(tag: String): String = tag.replace(".", "").replace(SPACES, " ").trim()

    private fun tidy(text: String): String = trimEdges(text.replace(EMPTY_BRACKETS, " ").replace(SPACES, " "))
    private fun trimEdges(text: String): String = trimEnd(trimStart(text))
    private fun trimStart(text: String): String = text.trimStart { it.isWhitespace() || it in SEPARATORS }
    private fun trimEnd(text: String): String = text.trimEnd { it.isWhitespace() || it in SEPARATORS }

    private const val BRAND = "8K"
    private const val RAW = "RAW"
    private const val SEPARATORS = "|/\\:-–—·•»«›‹"

    /** Direction marks, soft hyphens and zero-width spaces: they would split a tag or hold an edge. */
    private val INVISIBLE = Regex("[\\x{00AD}\\x{200B}\\x{200E}\\x{200F}\\x{202A}-\\x{202E}\\x{2060}\\x{2066}-\\x{2069}\\x{FEFF}]")
    private val SPACES = Regex("""\s+""")
    private val NOT_WORD = Regex("""[^\p{L}\p{N}]+""")
    private val EMPTY_BRACKETS = Regex("""\(\s*\)|\[\s*]""")
    private val RAISED = Regex("${RaisedLetters.OPEN}([^${RaisedLetters.CLOSE}]*)${RaisedLetters.CLOSE}")

    /** Tags that never begin a real name, so in front they need no separator. "4K Nature" is a name. */
    private const val LOOSE = "8K|UHD|FHD|QHD|SD|HEVC|H\\.?26[45]|(?:3840|2160|1080|720|576|480)P|1080I"
    private const val TAGS = "$LOOSE|4K|HD|HDR(?:10)?|[56]0\\s?FPS"

    /** "8K: North", "4K | North", "HD - North", "[FHD] North", and anything raised. */
    private val FRONT_TAG = Regex(
        "^(?:${RaisedLetters.OPEN}([^${RaisedLetters.CLOSE}]*)${RaisedLetters.CLOSE}" +
            "|[\\[(]\\s*($TAGS|RAW)\\s*[\\])]|($TAGS|RAW)(?=\\s*[:|]|\\s+[/·–—-]\\s))",
        RegexOption.IGNORE_CASE,
    )
    private val LOOSE_FRONT_TAG = Regex("^($LOOSE)(?=\\s.*\\p{L})", RegexOption.IGNORE_CASE)

    /** "RAW" is a word in real names, so without brackets it counts only right after another tag. */
    private val END_TAG = Regex(
        "(?:${RaisedLetters.OPEN}([^${RaisedLetters.CLOSE}]*)${RaisedLetters.CLOSE}" +
            "|(?<![\\p{L}\\p{N}])[\\[(]?($TAGS)[\\])]?|[\\[(](RAW)[\\])]" +
            "|(?<=(?<![\\p{L}\\p{N}])(?:[48]K|[UFQ]?HD|SD|HEVC|[0-9]{3,4}P|${RaisedLetters.CLOSE})[\\s|/:·-]{1,3})(RAW))\\s*$",
        RegexOption.IGNORE_CASE,
    )

    private const val COLON_GROUP = 6
    private const val BRAND_GROUP = 7
    private val COUNTRY = Regex(
        """^(?:([A-Z]{2,3}|[A-Za-z]{2})\s*\||([A-Z]{4})\||\|([A-Za-z]{2,4})\s*\||\[([A-Za-z]{2,4})]|\(([A-Za-z]{2,4})\)""" +
            """|([A-Z]{2}):|([A-Z]{2})(?=\s+8K(?![\p{L}\p{N}])))""",
    )
    private val COUNTRIES: Set<String> = java.util.Locale.getISOCountries().toSet() + "UK" - "TV"

    private val RANKS = mapOf(
        "4K" to 4, "UHD" to 4, "2160P" to 4, "3840P" to 4,
        "FHD" to 3, "1080P" to 3, "HD" to 2, "720P" to 2, "SD" to 1,
    )
}

/** Pictographs, arrows and triangles come off, but a ball or a circle inside a word is its letter O. */
internal object Pictographs {
    private const val ROUND = "\\x{26BD}\\x{26BE}\\x{26AA}\\x{26AB}\\x{25CB}\\x{25CF}\\x{25C9}\\x{25CE}\\x{25EF}\\x{2B55}\\x{23FA}" +
        "\\x{1F3C0}\\x{1F3D0}\\x{1F3BE}\\x{1F3B1}\\x{1F3C8}\\x{1F3C9}\\x{1F94E}\\x{1F30D}-\\x{1F310}\\x{1F315}\\x{1F518}\\x{1F534}\\x{1F535}\\x{1F7E0}-\\x{1F7E4}"
    private const val MARKS = "\\x{FE0E}\\x{FE0F}\\x{20E3}\\x{200D}"
    private const val ANY = "\\x{2190}-\\x{21FF}\\x{2300}-\\x{23FF}\\x{2500}-\\x{27BF}\\x{27F0}-\\x{27FF}\\x{2900}-\\x{297F}" +
        "\\x{2B00}-\\x{2BFF}\\x{1F000}-\\x{1FAFF}\\x{E0020}-\\x{E007F}\\x{FE0E}\\x{FE0F}\\x{20E3}"

    private val ROUND_IN_WORD = Regex("(?<=(\\p{L}))(?:[$ROUND][$MARKS]*)+(?=(\\p{L}))")
    private val RUN = Regex("[$ANY][$ANY\\x{200D}]*")
    private val ONE_ROUND = Regex("[$ROUND][$MARKS]*")
    private val TAG_WORD = Regex("(?:[48]K|[UFQ]?HD|SD|HEVC|RAW)", RegexOption.IGNORE_CASE)

    fun clean(raw: String): String {
        if (raw.none { it >= FIRST }) return raw
        val lettered = ROUND_IN_WORD.replace(raw) { match ->
            val o = letterO(raw, match.range.first, match.range.last + 1) ?: return@replace match.value
            ONE_ROUND.replace(match.value, o)
        }
        return RUN.replace(lettered, " ")
    }

    /** The letter O in the script and case of its neighbours; null where a tag begins or ends, or for a script without one. */
    private fun letterO(text: String, start: Int, end: Int): String? {
        val before = text[start - 1]
        val after = text[end]
        if (RaisedLetters.isRaised(before) || RaisedLetters.isRaised(after)) return null
        if (TAG_WORD.matches(text.substring(end).takeWhile(Char::isLetterOrDigit))) return null
        if (TAG_WORD.matches(text.substring(0, start).takeLastWhile(Char::isLetterOrDigit))) return null
        val capital = when (Character.UnicodeScript.of(before.code)) {
            Character.UnicodeScript.LATIN -> 'O'
            Character.UnicodeScript.CYRILLIC -> '\u041E'
            Character.UnicodeScript.GREEK -> '\u039F'
            else -> return null
        }
        return (if (before.isUpperCase() && after.isUpperCase()) capital else capital.lowercaseChar()).toString()
    }

    private const val FIRST = '\u2010'
}

/** Raised (and lowered) letters and digits: providers write their tags with them. */
internal object RaisedLetters {
    const val OPEN = "\uE000"
    const val CLOSE = "\uE001"

    /** Tags a provider may write half raised: a plain "F" before a raised "HD" is "FHD", not a name's letter. */
    private val WHOLE = Regex("[48]K|[UFQ]?HD|SD|HEVC|RAW|HDR(?:10)?|H\\.?26[45]|[0-9]{3,4}[PI]|[56]0FPS")
    private const val LONGEST = 6

    /** Every kind Unicode has, also those added late: "V" (U+2C7D), "C", "F" and "Q" (U+A7F2 to U+A7F4). */
    fun isRaised(c: Char): Boolean =
        c in '\u02B0'..'\u02B8' || c in '\u02E0'..'\u02E4' || c in '\u1D2C'..'\u1D6A' || c == '\u1D78' ||
            c in '\u1D9B'..'\u1DBF' || c in '\u2070'..'\u209C' || c == '\u00B9' || c == '\u00B2' || c == '\u00B3' ||
            c == '\u2C7C' || c == '\u2C7D' || c in '\uA7F2'..'\uA7F4' || c == '\uA7F8' || c == '\uA7F9' ||
            c in '\uAB5C'..'\uAB5F'

    /** [text] with every raised run, and the plain letters that belong to its tag, between [OPEN] and [CLOSE]. */
    fun mark(text: String): String {
        if (text.none(::isRaised)) return text
        val out = StringBuilder()
        var i = 0
        while (i < text.length) {
            if (!isRaised(text[i])) { out.append(text[i++]); continue }
            val start = i
            while (i < text.length && isRaised(text[i])) i++
            var end = i
            while (end < text.length && text[end].isLetterOrDigit()) end++
            val whole = plainHeads(out).firstNotNullOfOrNull { head ->
                listOf(end, i).firstOrNull { WHOLE.matches(folded(head + text.substring(start, it))) }?.let { head to it }
            }
            val (head, stop) = whole ?: ("" to i)
            out.setLength(out.length - head.length)
            out.append(' ').append(OPEN).append(folded(head + text.substring(start, stop))).append(CLOSE).append(' ')
            i = stop
        }
        return out.toString()
    }

    /**
     * The plain letters and digits right before a raised run that could begin its tag, longest first, ending
     * with none. A tag starts a word, or where letters and digits meet: "Golf" and a raised "HD" are no "FHD".
     */
    private fun plainHeads(out: CharSequence): List<String> {
        val word = out.takeLastWhile { it.isLetterOrDigit() || it == '.' }.toString()
        return (0..word.length).map { word.drop(it) }.filter { head ->
            val previous = word.getOrNull(word.length - head.length - 1)
            head.length <= LONGEST && (head.isEmpty() || previous == null || previous.isDigit() != head[0].isDigit())
        }
    }

    private fun folded(s: String): String = Normalizer.normalize(s, Normalizer.Form.NFKC).uppercase()
}
