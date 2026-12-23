package tv.own.owntv.ui.shared.search

import kotlin.math.roundToInt

/**
 * On-screen keyboard layouts covering every language shipped by MonoTV. [isoCode] is the language key's single
 * code; [codes] names every language the layout serves, in the order of [endonym]. Codes are never translated.
 */
enum class SearchKeyboardLayout(val isoCode: String, val endonym: String, val codes: String = isoCode) {
    ENGLISH("EN", "English"),
    ARABIC("AR", "العربية"),
    KURDISH("KU", "کوردیی ناوەندی"),
    GERMAN("DE", "Deutsch"),
    FRENCH("FR", "Français"),
    SPANISH("ES", "Español"),
    PORTUGUESE("PT", "Português"),
    TURKISH("TR", "Türkçe"),
    NORDIC("NO", "Dansk / Norsk", "DA / NO"),
    SWEDISH("SV", "Svenska"),
    POLISH("PL", "Polski"),
    QWERTZ("CS", "Čeština / Magyar", "CS / HU"),
    RUSSIAN("RU", "Русский"),
    UKRAINIAN("UK", "Українська"),
}

/** Non-character action buttons shown alongside the search keyboard character grid. */
enum class SearchKeyAction {
    SWITCH_LANGUAGE,
    SPACE,
    BACKSPACE,
    CLEAR,
}

/** Single interactive key in the TV on-screen search keyboard. */
sealed interface SearchKey {
    data class CharKey(val value: String) : SearchKey
    data class ActionKey(val action: SearchKeyAction) : SearchKey
}

/**
 * Deterministic physical key order for all MonoTV search keyboard layouts.
 *
 * Rows are always laid out left-to-right regardless of active app [LayoutDirection] so physical key
 * positions never mirror in RTL mode.
 */
object SearchKeyboardLayouts {
    private val digits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val punctuation = listOf(".", ",", ":", "-", "'", "&", "?", "/", "(", ")")

    private val englishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val arabicRows = listOf(
        digits,
        listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
        listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
        listOf("ذ", "ئ", "ء", "ؤ", "ر", "أ", "ى", "ة", "و", "ز", "ظ"),
        punctuation,
    )

    private val kurdishRows = listOf(
        digits,
        listOf("ق", "و", "ە", "ر", "ت", "ی", "ئ", "ح", "ۆ", "پ", "چ"),
        listOf("ا", "س", "د", "ف", "گ", "ه", "ج", "ک", "ل", "ڵ", "ڕ"),
        listOf("ز", "خ", "ع", "ڤ", "ب", "ن", "م", "ش", "غ", "ژ", "ێ"),
        punctuation,
    )

    private val germanRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p", "ü"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä"),
        listOf("y", "x", "c", "v", "b", "n", "m", "ß"),
        punctuation,
    )

    private val frenchRows = listOf(
        digits,
        listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("q", "s", "d", "f", "g", "h", "j", "k", "l", "m"),
        listOf("w", "x", "c", "v", "b", "n", "é", "è", "ç", "à"),
        punctuation,
    )

    private val spanishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ñ"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val portugueseRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ç"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val turkishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "ı", "o", "p", "ğ", "ü"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ş", "i"),
        listOf("z", "x", "c", "v", "b", "n", "m", "ö", "ç"),
        punctuation,
    )

    private val nordicRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "å"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ø", "æ"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val swedishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p", "å"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ö", "ä"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val polishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l", "ł"),
        listOf("z", "x", "c", "v", "b", "n", "m", "ó", "ż"),
        punctuation,
    )

    private val qwertzRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "z", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("y", "x", "c", "v", "b", "n", "m"),
        punctuation,
    )

    private val russianRows = listOf(
        digits,
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ъ"),
        listOf("ф", "ы", "в", "а", "п", "р", "о", "л", "д", "ж", "э"),
        listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ё"),
        punctuation,
    )

    private val ukrainianRows = listOf(
        digits,
        listOf("й", "ц", "у", "к", "е", "н", "г", "ш", "щ", "з", "х", "ї"),
        listOf("ф", "і", "в", "а", "п", "р", "о", "л", "д", "ж", "є"),
        listOf("я", "ч", "с", "м", "и", "т", "ь", "б", "ю", "ґ"),
        punctuation,
    )

    private val actionsOrder = listOf(
        SearchKeyAction.SWITCH_LANGUAGE,
        SearchKeyAction.SPACE,
        SearchKeyAction.BACKSPACE,
        SearchKeyAction.CLEAR,
    )

    /** Character rows for [layout] in physical left-to-right key order. */
    fun rowsFor(layout: SearchKeyboardLayout): List<List<String>> = when (layout) {
        SearchKeyboardLayout.ENGLISH -> englishRows
        SearchKeyboardLayout.ARABIC -> arabicRows
        SearchKeyboardLayout.KURDISH -> kurdishRows
        SearchKeyboardLayout.GERMAN -> germanRows
        SearchKeyboardLayout.FRENCH -> frenchRows
        SearchKeyboardLayout.SPANISH -> spanishRows
        SearchKeyboardLayout.PORTUGUESE -> portugueseRows
        SearchKeyboardLayout.TURKISH -> turkishRows
        SearchKeyboardLayout.NORDIC -> nordicRows
        SearchKeyboardLayout.SWEDISH -> swedishRows
        SearchKeyboardLayout.POLISH -> polishRows
        SearchKeyboardLayout.QWERTZ -> qwertzRows
        SearchKeyboardLayout.RUSSIAN -> russianRows
        SearchKeyboardLayout.UKRAINIAN -> ukrainianRows
    }

    /** Action buttons shown in the bottom row of the keyboard. */
    fun actions(): List<SearchKeyAction> = actionsOrder

    /** Chooses the initial keyboard layout from a BCP-47/ISO language tag. */
    fun defaultForLanguage(languageCode: String): SearchKeyboardLayout {
        val primary = languageCode.trim().substringBefore('-').substringBefore('_').lowercase()
        return when (primary) {
            "ar" -> SearchKeyboardLayout.ARABIC
            "ckb" -> SearchKeyboardLayout.KURDISH
            "de" -> SearchKeyboardLayout.GERMAN
            "fr" -> SearchKeyboardLayout.FRENCH
            "es" -> SearchKeyboardLayout.SPANISH
            "pt" -> SearchKeyboardLayout.PORTUGUESE
            "tr" -> SearchKeyboardLayout.TURKISH
            "da", "nb", "no" -> SearchKeyboardLayout.NORDIC
            "sv" -> SearchKeyboardLayout.SWEDISH
            "pl" -> SearchKeyboardLayout.POLISH
            "cs", "hu" -> SearchKeyboardLayout.QWERTZ
            "ru" -> SearchKeyboardLayout.RUSSIAN
            "uk" -> SearchKeyboardLayout.UKRAINIAN
            else -> SearchKeyboardLayout.ENGLISH
        }
    }

    /** Fast two-layout toggle pair for normal taps based on the active app locale. */
    fun cycleForLanguage(languageCode: String): List<SearchKeyboardLayout> {
        val primary = defaultForLanguage(languageCode)
        return if (primary == SearchKeyboardLayout.ENGLISH) {
            listOf(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayout.ARABIC)
        } else {
            listOf(primary, SearchKeyboardLayout.ENGLISH)
        }
    }

    /** Advances within the fast two-layout cycle for [languageCode], or resets to its first entry. */
    fun nextForLanguage(layout: SearchKeyboardLayout, languageCode: String): SearchKeyboardLayout {
        val cycle = cycleForLanguage(languageCode)
        val idx = cycle.indexOf(layout)
        return if (idx >= 0) cycle[(idx + 1) % cycle.size] else cycle.first()
    }

    /** Cycles through every available keyboard layout and wraps back to [SearchKeyboardLayout.ENGLISH]. */
    fun next(layout: SearchKeyboardLayout): SearchKeyboardLayout {
        val entries = SearchKeyboardLayout.entries
        return entries[(entries.indexOf(layout) + 1) % entries.size]
    }

    /** Switches between English and Arabic keyboard layouts. */
    fun toggle(layout: SearchKeyboardLayout): SearchKeyboardLayout = nextForLanguage(layout, "")

    /** Maps [col] proportionally from a row of [fromCount] keys to a row of [toCount] keys. */
    fun adjacentColumn(col: Int, fromCount: Int, toCount: Int): Int {
        if (toCount <= 1 || fromCount <= 1) return 0
        val ratio = col.coerceIn(0, fromCount - 1).toFloat() / (fromCount - 1)
        return (ratio * (toCount - 1)).roundToInt().coerceIn(0, toCount - 1)
    }
}

/** Pure query editing operations shared by on-screen TV and remote search keyboards. */
object SearchQueryEditor {
    const val MAX_QUERY_LENGTH = 80

    fun appendChar(query: String, value: String, maxLength: Int = MAX_QUERY_LENGTH): String {
        if (value.isEmpty() || query.length + value.length > maxLength) return query
        return query + value
    }

    fun appendSpace(query: String, maxLength: Int = MAX_QUERY_LENGTH): String {
        if (query.isEmpty() || query.endsWith(' ') || query.length >= maxLength) return query
        return "$query "
    }

    fun deleteLast(query: String): String {
        if (query.isEmpty()) return query
        val codePoint = Character.codePointBefore(query, query.length)
        val count = Character.charCount(codePoint)
        return query.substring(0, (query.length - count).coerceAtLeast(0))
    }

    fun clear(): String = ""

    fun apply(query: String, key: SearchKey, maxLength: Int = MAX_QUERY_LENGTH): String = when (key) {
        is SearchKey.CharKey -> appendChar(query, key.value, maxLength)
        is SearchKey.ActionKey -> when (key.action) {
            SearchKeyAction.SPACE -> appendSpace(query, maxLength)
            SearchKeyAction.BACKSPACE -> deleteLast(query)
            SearchKeyAction.CLEAR -> clear()
            SearchKeyAction.SWITCH_LANGUAGE -> query
        }
    }
}
