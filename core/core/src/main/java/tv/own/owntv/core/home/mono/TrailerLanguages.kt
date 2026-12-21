package tv.own.owntv.core.home.mono

import java.util.Locale

/** One YouTube trailer as TMDB lists it: its [key], its [language] (ISO 639-1, null = none) and its [tier]. */
data class TrailerCandidate(val key: String, val language: String?, val tier: Int)

/**
 * One stored trailer key. [tagged] is false for a key written before languages were stored (an old cache
 * row); [language] is null both for those and for a key TMDB gave no language (`key|`).
 */
data class StoredTrailer(val key: String, val language: String?, val tagged: Boolean)

/**
 * Trailer keys with their language, inside the existing `trailerKey` column: `key|lang` entries joined by
 * commas, `key|` when TMDB gave no language. A YouTube key holds neither `|` nor `,`, so an untagged entry
 * always means a row cached before this format, and [tv.own.owntv.core.metadata.TrailerKeys.split] reads
 * both as plain keys. No migration.
 *
 * Order: the metadata language, the title's original language, English, then the rest; inside each, the
 * official trailer, other trailers, teasers. The best key of every language is kept before any backup, so
 * the cap never drops a language.
 */
object TrailerLanguages {
    /** Keys of one language kept: the best and two backups for a video its owner blocked from embedding. */
    const val PER_LANGUAGE = 3

    /** At most this many keys in all. */
    const val MAX = 8

    private const val TAG = '|'
    private const val ENGLISH = "en"

    /** The trailer tiers TMDB's `type` and `official` fields give: official trailer, trailer, teaser. */
    fun tier(type: String?, official: Boolean): Int? = when (type) {
        "Trailer" -> if (official) 0 else 1
        "Teaser" -> 2
        else -> null
    }

    /** 0 the metadata language, 1 the original language, 2 English, 3 any other, 4 none. */
    fun languageRank(language: String?, mine: String?, original: String?): Int {
        val lang = normalize(language) ?: return 4
        return when (lang) {
            normalize(mine) -> 0
            normalize(original) -> 1
            ENGLISH -> 2
            else -> 3
        }
    }

    /** The stored value for [candidates], best first and capped; null when there is none. */
    fun encode(candidates: List<TrailerCandidate>, mine: String?, original: String?): String? {
        val clean = candidates.mapNotNull { c ->
            c.key.trim().takeIf { it.isNotEmpty() && TAG !in it && ',' !in it }?.let { c.copy(key = it, language = normalize(c.language)) }
        }.distinctBy { it.key }
        val ordered = clean.sortedWith(
            compareBy<TrailerCandidate>({ languageRank(it.language, mine, original) }, { it.language.orEmpty() }, { it.tier }),
        )
        return cap(ordered).takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.key}$TAG${it.language.orEmpty()}" }
    }

    /** Every stored entry in order; an old untagged value reads as untagged keys. */
    fun parse(stored: String?): List<StoredTrailer> =
        stored?.split(',').orEmpty().mapNotNull { raw ->
            val entry = raw.trim()
            val key = entry.substringBefore(TAG).trim().takeIf { it.isNotEmpty() } ?: return@mapNotNull null
            val tagged = TAG in entry
            StoredTrailer(key, if (tagged) normalize(entry.substringAfter(TAG)) else null, tagged)
        }

    /** True for a value cached before languages were stored: it has a key without a tag. */
    fun isLegacy(stored: String?): Boolean = parse(stored).any { !it.tagged }

    /** The same keys marked as having no known language, so [isLegacy] is false and they are not fetched again. */
    fun markUntaggedAsNoLanguage(stored: String?): String? =
        parse(stored).takeIf { it.isNotEmpty() }?.joinToString(",") { "${it.key}$TAG${it.language.orEmpty()}" }

    /** The languages the keys cover, in stored order. A key with no language is not one of them. */
    fun languages(stored: List<StoredTrailer>): List<String> = stored.mapNotNull { it.language }.distinct()

    private fun cap(ordered: List<TrailerCandidate>): List<TrailerCandidate> {
        val chosen = LinkedHashSet<TrailerCandidate>()
        // First the best key of each language, so a long list in one language cannot push another out.
        ordered.distinctBy { it.language }.take(MAX).forEach { chosen += it }
        val perLanguage = chosen.groupingBy { it.language }.eachCount().toMutableMap()
        for (c in ordered) {
            if (chosen.size >= MAX) break
            if (c in chosen) continue
            val n = perLanguage[c.language] ?: 0
            if (n >= PER_LANGUAGE) continue
            chosen += c
            perLanguage[c.language] = n + 1
        }
        return ordered.filter { it in chosen }
    }

    /** ISO 639-1 lower case; blank, `null` and `xx` (TMDB's "no language") are none. */
    private fun normalize(raw: String?): String? =
        raw?.trim()?.lowercase(Locale.ROOT)?.substringBefore('-')?.takeIf { it.isNotEmpty() && it != "null" && it != "xx" }
}
