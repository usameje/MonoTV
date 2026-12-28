package tv.own.owntv.core.logos

import tv.own.owntv.core.live.LiveLabels
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.metadata.NameKey

/** A channel name folded for finding its logo. `tools/logos/build_index.py` holds the same rule: change both together. */
object LogoKeys {
    private val NUMBER_WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
        .withIndex().associate { (i, word) -> word to (i + 1).toString() }

    private val TIMESHIFT = Regex("""\s\+\s?\d{1,2}\s?h?$""", RegexOption.IGNORE_CASE)

    /** "ITV 1" for "ITV 1 +1", the same channel an hour later; null for any other name ("Canal+ 1" too). */
    fun withoutTimeshift(name: String): String? = name.trim().let { all -> TIMESHIFT.find(all)?.let { all.substring(0, it.range.first).trim() } }

    private val EVENT = Regex("""\s*\d{0,2}\s*[\[(](?:[^\])]*\s)?(?:events?|ppv)(?:\s[^\])]*)?[])]$""", RegexOption.IGNORE_CASE)

    /** "beIN" for "beIN 2 (EVENT ONLY)", where the number only counts the provider's event links; null for any other name. */
    fun withoutEvent(name: String): String? = name.trim().let { all -> EVENT.find(all)?.let { all.substring(0, it.range.first).trim() } }

    /** "beIN SPORTS 1" for "GOLD: beIN SPORTS 1": a provider's own label in front; null for a name without one. */
    fun withoutLabel(name: String): String? = LiveLabels.withoutFront(name.trim())

    /** [name], then what is left of it without what a provider or an hour's delay adds: the first with a logo counts. */
    fun namesOf(name: String): List<String> {
        val bare = listOfNotNull(name, withoutLabel(name))
        return bare + bare.mapNotNull { withoutTimeshift(it) ?: withoutEvent(it) }
    }

    /** How else [name] can be written: without a note at its end ("(Fibra)", "LQ"), and with or without "TV" or "Channel". */
    fun looseNamesOf(name: String): List<String> {
        val bare = withoutLabel(name) ?: name
        val plain = generateSequence(bare) { long -> long.replace(NOTE, "").takeIf { it != long && it.isNotBlank() } }.last()
            .let { if (it == bare) it else LiveNames.read(it).name }
        val kind = KIND.find(plain)
        val other = if (kind != null) listOf(plain.substring(0, kind.range.first)) else listOf("$plain TV", "$plain Channel")
        return (listOf(plain) + other).filter { it != bare && fold(it).length >= SHORTEST }
    }

    private val NOTE = Regex("""\s*(?:\([^)]*\)|\[[^\]]*]|\*[^*]*\*|(?<=\s)LQ)\s*$""")
    private val KIND = Regex("""\s+(?:TV|Channel)$""", RegexOption.IGNORE_CASE)
    private const val SHORTEST = 3

    /** "BBC One" and "BBC 1" are one key; "Canal" and "Canal+" or "ITV" and "ITV +1" are not. */
    fun fold(name: String): String =
        NameKey.of(name.replace("+", " plus ").replace("&", " and ")).split(' ').joinToString("") { NUMBER_WORDS[it] ?: it }
}
