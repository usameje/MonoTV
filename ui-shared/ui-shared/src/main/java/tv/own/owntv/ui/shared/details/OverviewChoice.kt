package tv.own.owntv.ui.shared.details

import java.util.Locale

/** The scripts that tell a language apart from the Latin ones, by language code. */
private val SCRIPT_OF_LANGUAGE: Map<String, Set<Character.UnicodeScript>> = buildMap {
    fun put(script: Character.UnicodeScript, vararg languages: String) = languages.forEach { put(it, setOf(script)) }
    put(Character.UnicodeScript.ARABIC, "ar", "fa", "ur", "ckb", "ps", "sd", "ug")
    put(Character.UnicodeScript.CYRILLIC, "ru", "uk", "be", "bg", "mk", "kk", "ky", "mn", "tg")
    put(Character.UnicodeScript.GREEK, "el")
    put(Character.UnicodeScript.HEBREW, "he", "iw", "yi")
    put(Character.UnicodeScript.DEVANAGARI, "hi", "mr", "ne")
    put(Character.UnicodeScript.BENGALI, "bn", "as")
    put(Character.UnicodeScript.GURMUKHI, "pa")
    put(Character.UnicodeScript.GUJARATI, "gu")
    put(Character.UnicodeScript.TAMIL, "ta")
    put(Character.UnicodeScript.TELUGU, "te")
    put(Character.UnicodeScript.KANNADA, "kn")
    put(Character.UnicodeScript.MALAYALAM, "ml")
    put(Character.UnicodeScript.SINHALA, "si")
    put(Character.UnicodeScript.THAI, "th")
    put(Character.UnicodeScript.LAO, "lo")
    put(Character.UnicodeScript.KHMER, "km")
    put(Character.UnicodeScript.MYANMAR, "my")
    put(Character.UnicodeScript.GEORGIAN, "ka")
    put(Character.UnicodeScript.ARMENIAN, "hy")
    put(Character.UnicodeScript.HANGUL, "ko")
    put(Character.UnicodeScript.HAN, "zh")
    put("ja", setOf(Character.UnicodeScript.HAN, Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA))
}

private val KANA = setOf(Character.UnicodeScript.HIRAGANA, Character.UnicodeScript.KATAKANA)

/**
 * Whether [text] is written in [language] (a tag such as `ar` or `ar-EG`), judged by its script: more than
 * half of its letters. Null when the script cannot tell: a Latin-script language, or none set.
 */
internal fun isWrittenIn(text: String, language: String): Boolean? {
    val code = language.substringBefore('-').substringBefore('_').lowercase(Locale.ROOT)
    val scripts = SCRIPT_OF_LANGUAGE[code] ?: return null
    var letters = 0
    var mine = 0
    var kana = 0
    var i = 0
    while (i < text.length) {
        val point = text.codePointAt(i)
        i += Character.charCount(point)
        if (!Character.isLetter(point)) continue
        letters++
        val script = Character.UnicodeScript.of(point)
        if (script in scripts) mine++
        if (script in KANA) kana++
    }
    if (mine * 2 <= letters) return false
    // Japanese and Chinese share the Han characters: only Japanese has kana.
    return if (code == "ja") kana > 0 else true
}

/**
 * The one choice of an overview, on every screen. [candidates] come in the metadata mode's order; the first
 * one written in the user's metadata [language] wins, whichever source it is from (TMDB's row holds English
 * when TMDB has no text in that language). When none is, or the script cannot tell (a Latin-script
 * language), the order decides, as the mode says.
 */
fun pickOverview(candidates: List<String?>, language: String): String? {
    val texts = candidates.mapNotNull { text -> text?.trim()?.takeIf { it.isNotEmpty() && it != "null" } }
    return texts.firstOrNull { isWrittenIn(it, language) == true } ?: texts.firstOrNull()
}

/** [pickOverview] of the provider's and TMDB's text; [tmdbWins] is the metadata mode's order. */
fun pickOverview(provider: String?, tmdb: String?, language: String, tmdbWins: Boolean): String? =
    pickOverview(if (tmdbWins) listOf(tmdb, provider) else listOf(provider, tmdb), language)
