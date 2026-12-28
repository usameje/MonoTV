package tv.own.owntv.core.logos

import tv.own.owntv.core.metadata.NameKey

/** A channel name folded for finding its logo. `tools/logos/build_index.py` holds the same rule: change both together. */
object LogoKeys {
    private val NUMBER_WORDS = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten")
        .withIndex().associate { (i, word) -> word to (i + 1).toString() }

    /** "BBC One" and "BBC 1" are one key; "Canal" and "Canal+" or "ITV" and "ITV +1" are not. */
    fun fold(name: String): String =
        NameKey.of(name.replace("+", " plus ").replace("&", " and ")).split(' ').joinToString("") { NUMBER_WORDS[it] ?: it }

    /** Whether a channel's name does not contradict the name behind its guide id: same numbers, same "plus", and one holds the other. */
    fun agree(a: String, b: String): Boolean =
        a.isNotEmpty() && b.isNotEmpty() && (a in b || b in a) && numbers(a) == numbers(b) && (PLUS in a) == (PLUS in b)

    private fun numbers(fold: String): List<String> = DIGITS.findAll(fold).map { it.value }.toList()

    private const val PLUS = "plus"
    private val DIGITS = Regex("\\p{Nd}+")
}
