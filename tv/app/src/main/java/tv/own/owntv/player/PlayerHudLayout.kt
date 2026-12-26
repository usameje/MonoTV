package tv.own.owntv.player

import tv.own.owntv.core.metadata.TitleNormalizer

/**
 * Strips raw IPTV provider prefixes (e.g. `TOP:`, `4K:`, `AR:`, `FHD:`, `UHD:`, `4K-AR:`, `RAW`)
 * using [TitleNormalizer.cleanTitle] plus an algorithmic guard for remaining uppercase provider
 * colon prefixes, without breaking legitimate movie/series titles (`Mission: Impossible`,
 * `2001: A Space Odyssey`, `TRON: LEGACY`).
 */
internal fun cleanHudTitle(raw: String?): String {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return trimmed
    var cleaned = TitleNormalizer.cleanTitle(null, trimmed).ifBlank { trimmed }
    cleaned = stripProviderColonPrefixes(cleaned)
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

private fun shouldStripColonPrefix(prefix: String, remainder: String): Boolean {
    if (prefix.length !in 2..16) return false
    if (remainder.count { it.isLetterOrDigit() } < 2) return false
    if (!prefix.all { it in 'A'..'Z' || it in '0'..'9' || it == '+' || it == '-' }) return false
    if (!prefix.any { it in 'A'..'Z' }) return false
    val hasProviderSymbol = prefix.any { it.isDigit() || it == '+' || it == '-' }
    if (hasProviderSymbol) return true
    val remainderHasLatin = remainder.any { it in 'A'..'Z' || it in 'a'..'z' }
    val remainderAllCapsLatin = remainderHasLatin && remainder.none { it in 'a'..'z' }
    return !remainderAllCapsLatin
}

/**
 * Plain monochrome technical spec items (e.g. "4K", "HDR10", "5.1"), deduplicated and without
 * engine prefix tags or legacy gold badge wrappers.
 */
internal fun formatTechSpecs(chips: List<String>, videoRes: String?, excludeBackend: String? = null): List<String> {
    val raw = chips.ifEmpty { listOfNotNull(videoRes) }
    val seen = LinkedHashSet<String>()
    raw.forEach { chip ->
        val cleaned = chip.trim()
        if (cleaned.isNotEmpty() && !cleaned.equals(excludeBackend, ignoreCase = true)) {
            seen.add(cleaned)
        }
    }
    return seen.toList()
}
