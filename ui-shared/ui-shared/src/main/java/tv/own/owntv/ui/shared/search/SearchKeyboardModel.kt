package tv.own.owntv.ui.shared.search

/** On-screen keyboard layouts supported by MonoTV Search. */
enum class SearchKeyboardLayout {
    ENGLISH,
    ARABIC,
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
 * Deterministic physical key order for the EN/AR search keyboard.
 *
 * Rows are always laid out left-to-right regardless of active app [LayoutDirection] so neither
 * QWERTY nor standard Arabic keyboard positions mirror in RTL mode.
 */
object SearchKeyboardLayouts {
    private val digits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")

    private val englishRows = listOf(
        digits,
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("z", "x", "c", "v", "b", "n", "m"),
    )

    private val arabicRows = listOf(
        digits,
        listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج", "د"),
        listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط"),
        listOf("ذ", "ئ", "ء", "ؤ", "ر", "أ", "ى", "ة", "و", "ز", "ظ"),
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
    }

    /** Action buttons shown in the side column of the keyboard. */
    fun actions(): List<SearchKeyAction> = actionsOrder

    /** Chooses the initial keyboard layout from a BCP-47/ISO language tag. */
    fun defaultForLanguage(languageCode: String): SearchKeyboardLayout {
        val primary = languageCode.trim().substringBefore('-').substringBefore('_').lowercase()
        return if (primary == "ar") SearchKeyboardLayout.ARABIC else SearchKeyboardLayout.ENGLISH
    }

    /** Switches between English and Arabic keyboard layouts. */
    fun toggle(layout: SearchKeyboardLayout): SearchKeyboardLayout = when (layout) {
        SearchKeyboardLayout.ENGLISH -> SearchKeyboardLayout.ARABIC
        SearchKeyboardLayout.ARABIC -> SearchKeyboardLayout.ENGLISH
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
