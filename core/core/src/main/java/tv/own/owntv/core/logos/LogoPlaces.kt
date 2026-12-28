package tv.own.owntv.core.logos

import tv.own.owntv.core.live.LiveName

/**
 * One way to read a channel's name: what is left of it without the words that say it is from [countries]. [wide]: they
 * are a whole region ("AFR| "), or the Arab countries where the category names the one that is meant.
 */
data class LogoPlace(val name: String, val countries: Set<String>, val wide: Boolean = false)

/**
 * Where a channel can be from, the surest first. Providers write it in many ways: a code in front of the name
 * ("TR| ", "TR- "), a label ("GHA: "), the country's name ("EGYPT DMC", "TLC CANADA"), or only the category's name
 * ("تركيا", "AFR| SOMALIA", "Hindi"). Each is only a guess, so a logo counts when the rest of the name is a channel there.
 */
class LogoPlaces(private val index: LogoIndex) {
    /** What a category's name says: the [code] in front ([wide] as in [LogoPlace]), the countries [named] in it, and the [language] it names. */
    data class Category(val code: Set<String>, val named: Set<String>, val language: Set<String>, val wide: Boolean)

    fun ofCategory(name: LiveName): Category {
        val words = wordsOf(name.name)
        val named = words.indices.flatMapTo(mutableSetOf()) { at -> (1..LONGEST_NAME).mapNotNull { countryAt(words, at, it) } }
        val coded = LogoCountries.of(name.countries, null)
        val code = coded.ifEmpty { name.countries.firstNotNullOfOrNull(::code).orEmpty() }
        return Category(
            // "روتانا" names no country, but is written for viewers of the Arab ones.
            code = if (code.isEmpty() && named.isEmpty() && name.name.any { it in ARABIC_LETTERS }) LogoCountries.ARABIC else code,
            named = named,
            language = words.flatMapTo(mutableSetOf()) { index.countriesOf(LANGUAGE, it) },
            wide = code.size > 1 && (coded.isEmpty() || named.isNotEmpty()),
        )
    }

    fun of(name: LiveName, category: Category?, epgId: String?): List<LogoPlace> {
        val all = name.name
        val found = LinkedHashSet<LogoPlace>()
        fun add(countries: Set<String>?, rest: String = all, wide: Boolean = false) {
            if (!countries.isNullOrEmpty() && rest.isNotBlank()) found += LogoPlace(rest, countries, wide)
        }

        add(LogoCountries.of(name.countries, null))
        if (found.isEmpty()) {
            add(category?.named)
            add(category?.code, wide = category?.wide == true)
            add(LogoCountries.of(emptyList(), epgId))
        }
        val bare = LogoKeys.withoutLabel(all) ?: all
        if (bare != all) label(all.substringBefore(':')).let { add(it, bare, wide = it.size > MANY) }
        // The country can belong to the name: "Iran Press" is no "Press" from Iran, so the whole name is asked first.
        fun addBoth(countries: Set<String>?, rest: String) { add(countries, bare); add(countries, rest) }
        CODE_IN_FRONT.find(bare)?.let { addBoth(LogoCountries.of(listOf(it.groupValues[1]), null), bare.substring(it.range.last + 1)) }
        val words = bare.split(' ')
        for (count in 1..minOf(LONGEST_IN_NAME, words.size - 1)) {
            addBoth(countryAt(words, 0, count)?.let(::setOf), words.drop(count).joinToString(" "))
            addBoth(countryAt(words, words.size - count, count)?.let(::setOf), words.dropLast(count).joinToString(" "))
        }
        add(category?.named)
        add(category?.code, wide = category?.wide == true)
        add(category?.language)
        return found.toList()
    }

    /** "GHA", "AFR", "HINDI", "MALI". */
    private fun label(word: String): Set<String> = LogoKeys.fold(word).let { fold ->
        code(fold) ?: index.countriesOf(LANGUAGE, fold).ifEmpty { index.countriesOf(COUNTRY, fold) }
    }

    private fun code(word: String): Set<String>? = index.countriesOf(CODE, LogoKeys.fold(word)).ifEmpty { null }

    private fun countryAt(words: List<String>, from: Int, count: Int): String? =
        if (from + count > words.size) null
        else index.countriesOf(COUNTRY, words.subList(from, from + count).joinToString("", transform = LogoKeys::fold)).firstOrNull()

    private fun wordsOf(name: String): List<String> = name.split(NO_WORD).map(LogoKeys::fold).filter { it.isNotEmpty() }

    private companion object {
        const val COUNTRY = "c"
        const val LANGUAGE = "l"
        const val CODE = "a"

        /** "United Arab Emirates" and "South Africa": the words of a country's name in a category's and in a channel's. */
        const val LONGEST_NAME = 4
        const val LONGEST_IN_NAME = 2

        /** A label's countries are a region from here on; a language has fewer. */
        const val MANY = 12

        /** Everything but letters with their marks, digits and the line that only stretches an Arabic word. */
        val NO_WORD = Regex("""[^\p{L}\p{M}\p{N}\u0640]+""")
        val ARABIC_LETTERS = '\u0621'..'\u064A'
        val CODE_IN_FRONT = Regex("""^([A-Z]{2})(?:\s?-\s?|\s)(?=\S)""")
    }
}
