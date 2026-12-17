package tv.own.owntv.core.metadata

import java.text.Normalizer

/**
 * A title folded for matching only; it is never shown. Two spellings of one name give one key:
 * Arabic letter variants (أ إ آ ٱ → ا, ة → ه, ى → ي), tashkeel and tatweel removed, Arabic-Indic digits as
 * ASCII, Turkish `ı İ I` → `i`, Latin/Greek/Cyrillic diacritics removed, case ignored, punctuation as single
 * spaces. `ؤ` and `ئ` stay as they are. Hindi, Hebrew, CJK and other scripts keep their marks.
 *
 * One object for everything that compares titles (the scorer now; Trending, search and the guide matcher
 * in Task 24e), so a rule is fixed once.
 */
object NameKey {
    fun of(text: String): String {
        if (text.isEmpty()) return ""
        val nfkc = if (text.all { it.code < 128 }) text else Normalizer.normalize(text, Normalizer.Form.NFKC)
        val out = StringBuilder(nfkc.length)
        var pendingSpace = false
        fun emit(c: Char) {
            if (c == ' ') {
                pendingSpace = out.isNotEmpty()
            } else {
                if (pendingSpace) out.append(' ')
                pendingSpace = false
                out.append(c)
            }
        }
        for (c in nfkc) {
            when {
                c.code < 128 -> asciiChar(c, ::emit)
                c in '\u0600'..'\u06FF' -> arabicChar(c, ::emit)
                c == '\u0130' || c == '\u0131' -> emit('i')
                else -> foldOther(c, ::emit)
            }
        }
        return out.toString()
    }

    /** The key without its spaces; what a stored signature compares. */
    fun squashed(text: String): String = of(text).replace(" ", "")

    private fun asciiChar(c: Char, emit: (Char) -> Unit) {
        when {
            c in 'a'..'z' || c in '0'..'9' -> emit(c)
            c in 'A'..'Z' -> emit(if (c == 'I') 'i' else c + 32)
            c == '\'' -> Unit // "Ocean's" and "Oceans" are one name
            else -> emit(' ')
        }
    }

    private fun arabicChar(c: Char, emit: (Char) -> Unit) {
        when (c) {
            '\u0640' -> Unit // tatweel
            in '\u064B'..'\u065F', '\u0670' -> Unit // tashkeel and the dagger alef
            in '\u0660'..'\u0669' -> emit('0' + (c - '\u0660'))
            in '\u06F0'..'\u06F9' -> emit('0' + (c - '\u06F0'))
            '\u0623', '\u0625', '\u0622', '\u0671' -> emit('\u0627')
            '\u0629' -> emit('\u0647')
            '\u0649' -> emit('\u064A')
            else -> if (Character.isLetterOrDigit(c)) emit(c) else emit(' ')
        }
    }

    private fun foldOther(c: Char, emit: (Char) -> Unit) {
        val script = Character.UnicodeScript.of(c.code)
        val foldable = script == Character.UnicodeScript.LATIN || script == Character.UnicodeScript.CYRILLIC ||
            script == Character.UnicodeScript.GREEK
        if (foldable) {
            for (d in Normalizer.normalize(c.toString(), Normalizer.Form.NFD)) {
                if (Character.getType(d).let { it == Character.NON_SPACING_MARK.toInt() }) continue
                emit(Character.toLowerCase(d))
            }
        } else if (Character.isLetterOrDigit(c) || Character.getType(c).let {
                it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt()
            }
        ) {
            emit(Character.toLowerCase(c))
        } else if (c == '\u2019' || c == '\u02BC') {
            Unit
        } else {
            emit(' ')
        }
    }
}
