package tv.own.owntv.core.logos

import tv.own.owntv.core.metadata.NameKey

/** A channel name folded for finding its logo. `tools/logos/build_index.py` holds the same rule: change both together. */
object LogoKeys {
    private val NUMBER_WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
        .withIndex().associate { (i, word) -> word to (i + 1).toString() }

    private val TIMESHIFT = Regex("""\s\+\s?\d{1,2}\s?h?$""", RegexOption.IGNORE_CASE)

    /** "ITV 1" for "ITV 1 +1", the same channel an hour later; null for any other name ("Canal+ 1" too). */
    fun withoutTimeshift(name: String): String? = name.trim().let { all -> TIMESHIFT.find(all)?.let { all.substring(0, it.range.first).trim() } }

    /** "BBC One" and "BBC 1" are one key; "Canal" and "Canal+" or "ITV" and "ITV +1" are not. */
    fun fold(name: String): String =
        NameKey.of(name.replace("+", " plus ").replace("&", " and ")).split(' ').joinToString("") { NUMBER_WORDS[it] ?: it }
}
