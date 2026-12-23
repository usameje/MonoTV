package tv.own.owntv.core.metadata

/**
 * Cleans messy IPTV VOD titles into a searchable query + an extracted year. Providers ship
 * titles like `EN| The Movie Name (2021) [HD] (MULTI-SUB)` — prefixes, quality tags, country flags and
 * embedded years all confuse a TMDB search. This strips the noise; the shared matcher then searches TMDB.
 * [parse] also reports what the tags said (language, dubbed or subtitled), so nobody reads them twice.
 *
 * The tag lists live in [TitleTags]. Display text stays as the provider wrote it (Arabic and Latin
 * alike); folding for comparison is [NameKey]'s job and never shows.
 *
 * Pure and stateless so it's trivially unit-testable.
 */
object TitleNormalizer {

    data class Normalized(val query: String, val year: Int?)

    /** Everything the tags of a raw title say. [audioKind] is `DUBBED`, `SUBTITLED` or null (unknown). */
    data class Parsed(
        val title: String,
        val year: Int?,
        val language: String?,
        val audioKind: String?,
        val subtitleLang: String?,
    )

    // Leading provider/language tag between pipes or ending in a colon: "EN|", "|EN|", "4K|", "AR-ST:",
    // "4K-OSN+:". Hyphenated compounds hold up to three parts. Applied repeatedly to peel stacked tags.
    private const val TAG = "[A-Z0-9+]{1,8}(?:-[A-Z0-9+]{1,8}){0,2}"
    private val PIPE_TAG = Regex("""^\s*\|?\s*($TAG)\s*\|\s*""")
    private val COLON_TAG = Regex("""^\s*($TAG)\s*:\s*""")

    // A language code joined to the title by an underscore or dash: "EN_Movie", "DE-Matrix". Never IT/NO/UK….
    private val JOINED_CODE = Regex("""^\s*(${TitleTags.UNAMBIGUOUS_PATTERN})\s*[_-](?=[\p{L}\p{N}])""")

    // Leading provider/quality prefix that ends at a " - " separator, e.g. "4K-OSN+ - Title",
    // "VIP - 4K - Title", "OSN - Title". The captured prefix is all uppercase/digits/+/-, so a normal
    // Title-Case title ("Gangs of London", "Mission: Impossible") is never matched. To avoid eating a
    // genuinely upper-case multi-word title ("MAD MAX - Fury Road"), we only strip when the prefix looks
    // provider-ish: it contains a digit or '+', OR it is a single token (see [stripDashPrefix]).
    private val DASH_PREFIX = Regex("""^\s*([0-9A-Z][0-9A-Z+\-]*(?:\s+[0-9A-Z+\-]+)*)\s+-\s+""")

    // A language code in brackets or between pipes anywhere: "[FR]", "(EN)", "|AR|". The ambiguous codes
    // (IT, NO, UK…) count only in capitals.
    private val EXPLICIT_LANGUAGE = Regex("""(?i)[|\[({]\s*(${TitleTags.LANGUAGE_CODES})\s*[|\])}]""")

    // Bracketed / parenthesised tags: [HD], (MULTI-SUB), {1080p}.
    private val BRACKET_TAG = Regex("""[\[{(][^\[\]{}()]*[\]})]""")

    // A year only counts in this shape: "(2021)" or "[1999]" — the last such group wins — or a bare
    // 19xx/20xx at the very end ("Dune Part Two 2024", "Dune.Part.Two.2024.1080p…").
    private val PAREN_YEAR = Regex("""[\[(]\s*((?:19|20)\d{2})\s*[\])]""")
    private val BARE_YEAR = Regex("""^(.*?\S)[\s\-–—:,]+((?:19|20)\d{2})$""")

    // The newest year a bare trailing number may be: next to the current year, announced titles still
    // count. "Blade Runner 2049" is a title, not a release year. Read at parse time, so no yearly edit.
    private fun latestBareYear(): Int = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR) + 2

    // Trailing season/episode tail on a series name: "Breaking Bad S05", "Loki Season 2",
    // "Dark Staffel 1", "Casa Temporada 3 E04". The bare "s" form must sit directly against the
    // number (S05) so possessives ("Ocean's 8") and plural words are never eaten.
    private val SEASON_EPISODE_TAIL = Regex(
        "(?i)[\\s\\-–—:._]*(?:(?:season|saison|temporada|staffel)\\s*\\d{1,2}|s\\d{1,2})" +
            "(?:\\s*(?:e|ep|episode|x)\\s*\\d{1,4})?\\s*$"
    )

    // Trailing upper-case cinema-recording tag after a dash ("Tum Mere Ho - CAM", "Film - HDTS"): a bare
    // "CAM" is not a noise word because it is a real word ("Cam", "Cam Girl"), so only the
    // dash-separated, upper-case form at the very end is treated as a tag.
    private val TRAILING_RELEASE_TAG = Regex("""\s+[-–—]\s+(?:CAM|TS|HDTS|TC|PRE-?DVD)$""")

    // Trailing junk separators/flags left after stripping.
    private val EMOJI_FLAG = Regex("""[🇦-🇿]""")
    private val MULTI_SPACE = Regex("""\s{2,}""")
    private val EDGE_JUNK = Regex("""^[\s\-–—|:._]+|[\s\-–—|:._]+$""")
    private val RELEASE_STYLE = Regex("""^[^\s.]{2,}(?:\.[^\s.]+){2,}$""")

    private val DASHES = charArrayOf('-', '–', '—')

    private enum class ScriptBucket { LATIN, NON_LATIN }

    private data class ScriptSegment(val bucket: ScriptBucket, val text: String, val letters: Int)

    private data class ScriptCandidate(val text: String, val letters: Int)

    /** The cleaned title everything shares: the stored `canonicalTitle` when there is one, else the rules above. */
    fun cleanTitle(storedCanonical: String?, raw: String): String =
        storedCanonical?.takeIf { it.isNotBlank() } ?: normalize(raw).query.ifBlank { raw }

    fun normalize(
        raw: String,
        providerYear: Int? = null,
        extraColonTags: Set<String> = emptySet(),
    ): Normalized = parse(raw, providerYear, extraColonTags).let { Normalized(it.title, it.year) }

    /**
     * Strips one or more leading uppercase colon tags (`VIP:`, `4K-OSN+:`, etc.) matching [COLON_TAG]
     * for a TMDB fallback search when a rare prefix survived statistical stripping. Returns null if no
     * leading tag matches or if the trimmed remainder has fewer than 2 alphanumeric characters.
     */
    fun stripLeadingColonPrefixForRetry(query: String): String? {
        if (':' !in query) return null
        var s = query
        var stripped = false
        while (true) {
            val match = COLON_TAG.find(s) ?: break
            s = s.substring(match.value.length)
            stripped = true
        }
        if (!stripped) return null
        val remainder = s.trim()
        var alnum = 0
        for (c in remainder) {
            if (c.isLetterOrDigit() && ++alnum >= 2) return remainder
        }
        return null
    }

    /**
     * Splits a bilingual / mixed-script query (containing both Latin and non-Latin letters) into at
     * most two cleaned script-consistent fallback candidates ordered Latin-first, then non-Latin.
     * Single-script queries or queries where either script has fewer than 2 letters return emptyList().
     */
    fun splitMixedScriptFallbackQueries(query: String): List<String> {
        val original = query.trim()
        if (original.isEmpty()) return emptyList()

        val segments = partitionByScript(original)
        val latinCandidate = bestScriptCandidate(segments, ScriptBucket.LATIN, original)
        val nonLatinCandidate = bestScriptCandidate(segments, ScriptBucket.NON_LATIN, original)
        if (latinCandidate == null || nonLatinCandidate == null) return emptyList()
        return listOf(latinCandidate, nonLatinCandidate).distinct()
    }

    /**
     * Stage-1 Arabic TMDB fallback query containing only unambiguous anchor tokens, or `null`
     * when no ambiguous token was dropped or no anchor token has at least 3 Arabic letters.
     */
    fun arabicAnchorFallbackQuery(query: String): String? =
        ArabicTitleFallback.anchorFallbackQuery(query)

    /**
     * Stage-2 Arabic TMDB fallback queries built via algorithmic bare-alef / trailing-heh
     * substitution (with no hardcoded word lists); empty when unchanged or non-Arabic.
     */
    fun arabicOrthographicFallbackQueries(query: String): List<String> =
        ArabicTitleFallback.orthographicFallbackQueries(query)

    private fun partitionByScript(text: String): List<ScriptSegment> {
        val segments = mutableListOf<ScriptSegment>()
        val leadingNeutrals = StringBuilder()
        val currentText = StringBuilder()
        var currentBucket: ScriptBucket? = null
        var currentLetters = 0

        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            val bucket = letterScriptBucket(cp)
            when {
                bucket == null -> (if (currentBucket == null) leadingNeutrals else currentText).appendCodePoint(cp)
                currentBucket == null -> {
                    currentBucket = bucket
                    currentText.append(leadingNeutrals)
                    leadingNeutrals.setLength(0)
                    currentText.appendCodePoint(cp)
                    currentLetters = 1
                }
                bucket == currentBucket -> {
                    currentText.appendCodePoint(cp)
                    currentLetters++
                }
                else -> {
                    segments += ScriptSegment(currentBucket, currentText.toString(), currentLetters)
                    currentBucket = bucket
                    currentText.setLength(0)
                    currentText.appendCodePoint(cp)
                    currentLetters = 1
                }
            }
        }
        if (currentBucket != null) {
            segments += ScriptSegment(currentBucket, currentText.toString(), currentLetters)
        }
        return segments
    }

    private fun bestScriptCandidate(
        segments: List<ScriptSegment>,
        bucket: ScriptBucket,
        original: String,
    ): String? = segments.asSequence()
        .filter { it.bucket == bucket && it.letters >= 2 }
        .mapNotNull { seg ->
            val cleaned = cleanScriptSegment(seg.text)
            if (cleaned.isNotEmpty() && cleaned != original) ScriptCandidate(cleaned, seg.letters) else null
        }
        .maxByOrNull { it.letters }
        ?.text

    private fun isScriptBoundarySeparator(ch: Char): Boolean = ch.isWhitespace() || when (ch) {
        '-', '–', '—', ':', '/', '|', '•', ',', '(', ')', '[', ']', '{', '}' -> true
        else -> false
    }

    private fun cleanScriptSegment(raw: String): String {
        val trimmed = raw.trim(::isScriptBoundarySeparator)
        if (trimmed.isEmpty()) return trimmed
        val out = StringBuilder(trimmed.length)
        var lastSpace = false
        for (ch in trimmed) {
            if (ch.isWhitespace()) {
                if (!lastSpace) {
                    out.append(' ')
                    lastSpace = true
                }
            } else {
                out.append(ch)
                lastSpace = false
            }
        }
        return out.toString()
    }

    private fun letterScriptBucket(codePoint: Int): ScriptBucket? {
        if (!Character.isLetter(codePoint)) return null
        return when (Character.UnicodeScript.of(codePoint)) {
            Character.UnicodeScript.LATIN -> ScriptBucket.LATIN
            Character.UnicodeScript.COMMON,
            Character.UnicodeScript.INHERITED,
            Character.UnicodeScript.UNKNOWN,
            -> null
            else -> ScriptBucket.NON_LATIN
        }
    }

    private class Found {
        var language: String? = null
        var audioKind: String? = null
        var subtitleLang: String? = null

        fun language(code: String?) { if (language == null && code != null) language = code }

        fun tag(word: String) {
            val t = TitleTags.audioTagOf(word) ?: return
            if (audioKind == null && t.kind != null) {
                audioKind = t.kind
                subtitleLang = t.subtitleLang
            }
            language(t.language)
        }
    }

    fun parse(
        providedTitle: String,
        providerYear: Int? = null,
        extraColonTags: Set<String> = emptySet(),
    ): Parsed {
        if (providedTitle.isBlank()) return Parsed("", null, null, null, null)
        val raw = BarLookalikes.fold(providedTitle)
        val found = Found()
        // "Dune.Part.Two.2024.1080p" is a release name: its dots are spaces. "Dr. No" is a title.
        val releaseStyle = '.' in raw && RELEASE_STYLE.matches(raw.trim())
        var s = if (releaseStyle) raw.replace('.', ' ') else raw

        // 1. Strip leading provider/language tags repeatedly: pipe/colon tags first ("EN| 4K| Movie"),
        //    then provider prefixes that end at a " - " separator ("4K-OSN+ - Gangs of London").
        var prev: String
        do { prev = s; s = stripLeadingTags(s, found, extraColonTags) } while (s != prev)

        // 2. A language code in brackets or between pipes: "[FR] Film", "Film (EN)".
        if (s.any { it == '|' || it == '[' || it == '(' || it == '{' }) {
            s = s.replace(EXPLICIT_LANGUAGE) { m ->
                val code = m.groupValues[1]
                if (code.uppercase() in TitleTags.AMBIGUOUS_CODES && code != code.uppercase()) {
                    m.value
                } else {
                    found.language(code.uppercase())
                    " "
                }
            }
        }

        // 3. The year: the last "(YYYY)" / "[YYYY]" group, and only that group.
        var parenYear: Int? = null
        var parenYearText: String? = null
        if (s.any { it == '(' || it == '[' }) {
            PAREN_YEAR.findAll(s).lastOrNull()?.let { m ->
                val y = m.groupValues[1].toInt()
                parenYear = y
                parenYearText = m.groupValues[1]
                s = s.substring(0, m.range.first) + " " + s.substring(m.range.last + 1)
            }
        }

        // 4. Remove bracketed tags (reading what they say first), noise markers and flags.
        if (s.any { it == '[' || it == '{' || it == '(' }) {
            s = s.replace(BRACKET_TAG) { m -> found.tag(m.value.substring(1, m.value.length - 1)); " " }
        }
        if (mayHaveNoise(s)) s = s.replace(TitleTags.NOISE) { m -> found.tag(m.value); " " }
        if (s.any(Char::isSurrogate)) s = s.replace(EMOJI_FLAG, " ")

        // 5. Peel trailing season/episode tails and language tags (repeatedly — "Show S01 FR"),
        //    but never down to an empty query (a title that IS just "S01E01" stays as-is).
        val beforeTails = s
        do { prev = s; s = peelTail(s, found) } while (s != prev)
        if (s.isBlank()) s = beforeTails

        // 6. Collapse separators/whitespace and trim edge junk.
        s = tidy(s)

        // 7. A bare number at the end is a year only when the title keeps another word, the provider did not
        //    give a different year, and it is not a future number ("Blade Runner 2049").
        var year = parenYear
        if (year == null) {
            val m = BARE_YEAR.find(s)
            val y = m?.groupValues?.get(2)?.toInt()
            if (m != null && y != null && y <= latestBareYear() &&
                m.groupValues[1].any(Char::isLetterOrDigit) &&
                (providerYear == null || providerYear == y || releaseStyle)
            ) {
                year = y
                s = tidy(m.groupValues[1])
            }
        }

        // A title that was only "(2019)" keeps the number as its title.
        if (s.isBlank() && parenYearText != null) {
            s = parenYearText
            year = null
        }
        return Parsed(s, year, found.language, found.audioKind, found.subtitleLang)
    }

    private fun tidy(text: String): String = text.replace('_', ' ')
        .replace(MULTI_SPACE, " ")
        .replace(EDGE_JUNK, "")
        .trim()

    private fun mayHaveNoise(s: String): Boolean = TitleTags.NOISE_FRAGMENTS.any { s.contains(it, ignoreCase = true) }

    private fun stripLeadingTags(input: String, found: Found, extraColonTags: Set<String>): String {
        var s = input
        if ('|' in s) {
            PIPE_TAG.find(s)?.let { m ->
                val parts = m.groupValues[1].split('-')
                found.language(parts.firstOrNull(TitleTags::isLanguage))
                return s.substring(m.value.length)
            }
        }
        if (':' in s) {
            COLON_TAG.find(s)?.let { m ->
                val fullTag = m.groupValues[1]
                val parts = fullTag.split('-')
                val matchesKnown = TitleTags.isColonTag(parts)
                val matchesExtra = extraColonTags.isNotEmpty() && (fullTag in extraColonTags || parts.any { it in extraColonTags })
                if (matchesKnown || matchesExtra) {
                    found.language(
                        parts.firstOrNull { it in TitleTags.UNAMBIGUOUS_CODES }
                            ?: if (matchesExtra) parts.firstOrNull { it in extraColonTags && TitleTags.isLanguage(it) } else null,
                    )
                    return s.substring(m.value.length)
                }
            }
        }
        if (s.indexOfAny(DASHES) >= 0 || '_' in s) {
            s = stripDashPrefix(s, found)
            JOINED_CODE.find(s)?.let { m ->
                found.language(m.groupValues[1])
                return s.substring(m.value.length)
            }
        }
        return s
    }

    private fun peelTail(input: String, found: Found): String {
        var s = input.trimEnd()
        if (s.isEmpty()) return s
        if (s.last().isDigit()) s = s.replace(SEASON_EPISODE_TAIL, "")
        if (s.isNotEmpty() && s.last().isUpperCase()) {
            TitleTags.TAIL_UPPER.find(s)?.let { m ->
                val word = m.value.trim()
                found.language(TitleTags.languageOfWord(word))
                found.tag(word)
                s = s.substring(0, m.range.first)
            }
        }
        if (s.isNotEmpty() && s.last().isLetter()) {
            TitleTags.TAIL_WORDS.find(s)?.let { m ->
                found.tag(m.value)
                s = s.substring(0, m.range.first)
            }
        }
        return stripReleaseTag(s)
    }

    /**
     * The release-tag pattern needs a dash, and most titles have none. This runs for every
     * title a sync writes (through the catalogue parser), and every regex call is a trip into ICU, so
     * the cheap scan decides first.
     */
    private fun stripReleaseTag(s: String): String =
        if (s.indexOfAny(DASHES) < 0) s else s.replace(TRAILING_RELEASE_TAG, "")

    /**
     * Strip one leading "PROVIDER - " prefix when it looks provider-ish. Only strips if the matched prefix
     * contains a digit or '+' (e.g. "4K-OSN+", "1080P VIP") or is a single token (e.g. "OSN", "EN") — so a
     * genuine upper-case multi-word title like "MAD MAX - Fury Road" is preserved. A single token that is also
     * a word ("IT - Welcome to Derry", "US - Part One") stays.
     */
    private fun stripDashPrefix(s: String, found: Found): String {
        val m = DASH_PREFIX.find(s) ?: return s
        val prefix = m.groupValues[1].trim()
        val single = !prefix.contains(' ')
        val provider = (prefix.any(Char::isLetter) && prefix.any { it.isDigit() || it == '+' }) || prefix.contains('+') ||
            (single && prefix.any(Char::isLetter) && TitleTags.isDashPrefixToken(prefix))
        if (!provider) return s
        found.language(prefix.split('-').firstOrNull { it in TitleTags.UNAMBIGUOUS_CODES })
        return s.substring(m.value.length)
    }
}
