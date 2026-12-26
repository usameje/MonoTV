package tv.own.owntv.player

import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.metadata.TitleNormalizer

/**
 * Strips raw IPTV provider prefixes and trailing stream tags (e.g. `F:`, `TOP:`, `UK:`, `4K:`,
 * `AR:`, `FHD:`, `UHD:`, `4K-AR:`, `RAW`) using [TitleNormalizer.cleanTitle] plus guards for
 * remaining uppercase provider colon prefixes and trailing `RAW` markers, without breaking
 * legitimate movie/series titles (`Mission: Impossible`, `2001: A Space Odyssey`, `TRON: LEGACY`).
 */
internal fun cleanHudTitle(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return trimmed
    var cleaned = TitleNormalizer.cleanTitle(null, trimmed).ifBlank { trimmed }
    cleaned = stripProviderColonPrefixes(cleaned)
    cleaned = stripTrailingRawTag(cleaned)
    return cleaned.ifBlank { trimmed }
}

/**
 * Cleans Live TV channel display titles by combining [LiveNames.read] (raised/superscript tags,
 * pictographs, country pipes, quality suffixes) with provider colon-prefix (`F:`, `UK:`, `AR:`)
 * and trailing `RAW` stripping, while preserving real channel names and years.
 */
internal fun cleanLiveChannelTitle(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return trimmed
    var cleaned = LiveNames.read(trimmed).name.ifBlank { trimmed }
    cleaned = stripProviderColonPrefixes(cleaned)
    cleaned = stripTrailingRawTag(cleaned)
    return cleaned.ifBlank { trimmed }
}

/**
 * Cleans EPG programme titles by stripping IPTV provider prefixes (`F:`, `UK:`, `AR:`, `RAW:`) and
 * trailing `RAW` markers while preserving legitimate programme years (e.g. `The Royal Variety Performance 2026`).
 */
internal fun cleanEpgProgrammeTitle(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return trimmed
    var cleaned = stripProviderColonPrefixes(trimmed)
    cleaned = stripTrailingRawTag(cleaned)
    return cleaned.ifBlank { trimmed }
}

private fun stripProviderColonPrefixes(input: String): String {
    var current = input.trim()
    while (true) {
        val colonIdx = current.indexOf(':')
        if (colonIdx <= 0) break
        val prefix = current.substring(0, colonIdx).trim()
        val remainder = current.substring(colonIdx + 1).trim()
        if (!shouldStripColonPrefix(prefix, remainder)) break
        val stripped = TitleNormalizer.stripLeadingColonPrefixForRetry(current) ?: break
        if (stripped == current) break
        current = stripped
    }
    return current
}

private fun stripTrailingRawTag(input: String): String {
    var current = input.trimEnd()
    while (true) {
        val next = stripOneTrailingRawTag(current)
        if (next == current) break
        current = next
    }
    return current.ifBlank { input }
}

private fun stripOneTrailingRawTag(trimmed: String): String {
    val lastChar = trimmed.lastOrNull() ?: return trimmed
    val bracketed = lastChar == ']' || lastChar == ')'
    val tokenEnd = if (bracketed) trimmed.length - 1 else trimmed.length
    val tokenStart = tokenEnd - 3
    if (tokenStart < 2 || !isRawToken(trimmed, tokenStart, tokenEnd)) return trimmed
    var cut = tokenStart
    if (bracketed) {
        val open = if (lastChar == ']') '[' else '('
        if (cut == 0 || trimmed[cut - 1] != open) return trimmed
        cut--
    }
    val beforeToken = cut
    while (cut > 0 && (trimmed[cut - 1].isWhitespace() || isEpisodeTitleSeparator(trimmed[cut - 1]))) {
        cut--
    }
    if (!bracketed && cut == beforeToken) return trimmed
    val candidate = trimmed.substring(0, cut).trim()
    return if (candidate.count { it.isLetterOrDigit() } >= 2) candidate else trimmed
}

private fun isRawToken(text: String, start: Int, end: Int = text.length): Boolean =
    end - start == 3 &&
        text[start].uppercaseChar() == 'R' &&
        text[start + 1].uppercaseChar() == 'A' &&
        text[start + 2].uppercaseChar() == 'W'

private fun isSingleLetterProviderTag(prefix: String): Boolean =
    prefix.length == 1 && prefix[0] in 'A'..'Z'

private fun isTwoLetterProviderTag(prefix: String): Boolean =
    prefix.length == 2 &&
        prefix[0] in 'A'..'Z' &&
        prefix[1] in 'A'..'Z' &&
        !(prefix[0] == 'T' && prefix[1] == 'V')

private fun shouldStripColonPrefix(prefix: String, remainder: String): Boolean {
    if (prefix.length !in 1..16) return false
    if (remainder.count { it.isLetterOrDigit() } < 2) return false
    if (!prefix.all { it in 'A'..'Z' || it in '0'..'9' || it == '+' || it == '-' }) return false
    if (!prefix.any { it in 'A'..'Z' }) return false
    if (isSingleLetterProviderTag(prefix) || isTwoLetterProviderTag(prefix) || isRawToken(prefix, 0)) return true
    val hasProviderSymbol = prefix.any { it.isDigit() || it == '+' || it == '-' }
    if (hasProviderSymbol) return true
    val remainderHasLatin = remainder.any { it in 'A'..'Z' || it in 'a'..'z' }
    val remainderAllCapsLatin = remainderHasLatin && remainder.none { it in 'a'..'z' }
    return !remainderAllCapsLatin
}

/**
 * Strips redundant leading `<SeriesName>` and `SxxExx` / `SxEx` / `NxNN` / `Exx` / `EPxx` and
 * separator prefixes from an episode display title ONLY when a real non-empty episode title
 * remains; otherwise falls back safely to [cleanHudTitle].
 */
internal fun cleanEpisodeDisplayTitle(
    rawTitle: String?,
    seriesName: String?,
    season: Int?,
    episode: Int?,
): String {
    val base = cleanHudTitle(rawTitle)
    if (base.isEmpty()) return base
    if (season == null && episode == null && seriesName.isNullOrBlank()) return base

    val cleanSeries = cleanHudTitle(seriesName)
    var candidate = base
    repeat(3) {
        val afterSeries = stripLeadingSeriesName(candidate, cleanSeries)
        val afterCode = stripLeadingEpisodeCode(afterSeries)
        if (afterCode == candidate) return@repeat
        candidate = afterCode
    }
    candidate = candidate.trim()
    return if (candidate.any { it.isLetterOrDigit() }) candidate else base
}

private fun stripLeadingSeriesName(text: String, seriesName: String): String {
    if (seriesName.isEmpty() || text.length <= seriesName.length) return text
    if (!text.startsWith(seriesName, ignoreCase = true)) return text
    val boundary = text[seriesName.length]
    if (!boundary.isWhitespace() && !isEpisodeTitleSeparator(boundary)) return text
    return skipLeadingSeparators(text, seriesName.length)
}

private fun stripLeadingEpisodeCode(text: String): String {
    val n = text.length
    if (n < 2) return text
    var pos = matchSeasonEpisodeToken(text) ?: matchStandaloneEpisodeToken(text) ?: return text
    // Handle multi-episode ranges like S01E01-E02 or S01E01E02.
    while (pos < n) {
        val next = skipRangeConnector(text, pos)
        if (next < n && (text[next] == 'E' || text[next] == 'e')) {
            val digitsEnd = skipDigits(text, next + 1)
            if (digitsEnd > next + 1) {
                pos = digitsEnd
                continue
            }
        }
        break
    }
    if (pos >= n) return text.substring(n)
    val boundary = text[pos]
    if (!boundary.isWhitespace() && !isEpisodeTitleSeparator(boundary)) return text
    return skipLeadingSeparators(text, pos)
}

/** Matches `S01E01`, `S1 E9`, `S01.E03`, `S01-E02`, or `1x09` at index 0; returns end index. */
private fun matchSeasonEpisodeToken(text: String): Int? {
    val n = text.length
    val c0 = text[0]
    if (c0 == 'S' || c0 == 's') {
        val sEnd = skipDigits(text, 1)
        if (sEnd == 1 || sEnd >= n) return null
        var pos = sEnd
        while (pos < n && (text[pos].isWhitespace() || text[pos] == '.' || text[pos] == '-' || text[pos] == '_')) pos++
        if (pos >= n || (text[pos] != 'E' && text[pos] != 'e')) return null
        val eEnd = skipDigits(text, pos + 1)
        return if (eEnd > pos + 1) eEnd else null
    }
    if (c0.isDigit()) {
        val sEnd = skipDigits(text, 0)
        if (sEnd in 1..2 && sEnd < n && (text[sEnd] == 'x' || text[sEnd] == 'X')) {
            val eEnd = skipDigits(text, sEnd + 1)
            return if (eEnd > sEnd + 1) eEnd else null
        }
    }
    return null
}

/** Matches `E05`, `EP05`, `EP.05`, or `EP 05` at index 0; returns end index. */
private fun matchStandaloneEpisodeToken(text: String): Int? {
    val n = text.length
    if (text[0] != 'E' && text[0] != 'e') return null
    var pos = 1
    if (pos < n && (text[pos] == 'P' || text[pos] == 'p')) {
        pos++
        if (pos < n && (text[pos] == '.' || text[pos].isWhitespace())) pos++
    }
    val digitsEnd = skipDigits(text, pos)
    return if (digitsEnd > pos) digitsEnd else null
}

private fun skipRangeConnector(text: String, start: Int): Int {
    var pos = start
    while (pos < text.length && (text[pos] == '-' || text[pos] == '–' || text[pos] == '/' || text[pos] == '&')) pos++
    return pos
}

private fun skipDigits(text: String, start: Int): Int {
    var pos = start
    while (pos < text.length && text[pos].isDigit()) pos++
    return pos
}

private fun skipLeadingSeparators(text: String, start: Int): String {
    var pos = start
    while (pos < text.length && (text[pos].isWhitespace() || isEpisodeTitleSeparator(text[pos]))) pos++
    return text.substring(pos)
}

private fun isEpisodeTitleSeparator(ch: Char): Boolean =
    ch == '-' || ch == '–' || ch == '—' || ch == ':' || ch == '|' || ch == '·' || ch == '•' || ch == '.' || ch == '/' || ch == ','

/**
 * Deduplicated stream quality / frame-rate / tech badge items (e.g. "16:9", "FHD", "50 FPS",
 * "HDR10", "5.1") for rendering with [tv.own.owntv.ui.shared.components.MonoTechBadge], excluding
 * internal playback engine prefix tags.
 */
internal fun formatTechSpecs(
    chips: List<String>,
    videoRes: String?,
    fpsChip: String? = null,
    excludeBackend: String? = null,
): List<String> {
    val raw = chips.ifEmpty { listOfNotNull(videoRes) }
    val seen = LinkedHashSet<String>()
    raw.forEach { chip ->
        val cleaned = chip.trim()
        if (cleaned.isNotEmpty() && !cleaned.equals(excludeBackend, ignoreCase = true)) {
            seen.add(cleaned)
        }
    }
    val fps = fpsChip?.trim()?.takeIf { it.isNotEmpty() }
    if (fps != null && seen.none(::containsFpsToken)) {
        seen.add(fps)
    }
    return seen.toList()
}

private fun containsFpsToken(text: String): Boolean {
    for (i in 0..(text.length - 3)) {
        if (text[i].uppercaseChar() == 'F' &&
            text[i + 1].uppercaseChar() == 'P' &&
            text[i + 2].uppercaseChar() == 'S'
        ) {
            return true
        }
    }
    return false
}
