package tv.own.owntv.core.metadata

/**
 * The one list of tags a provider puts around a title: language codes and words, quality, audio and
 * release markers, and the Arabic, Turkish and German words for "subtitled" and "dubbed". [TitleNormalizer]
 * and the catalogue parser both read it, so a tag is added in one place.
 *
 * Nothing here names a provider. Ambiguous codes (`IT`, `NO`, `UK`…) are real words as well, so they count
 * as a tag only where a tag is certain: between pipes or inside brackets, never as a bare word at the end
 * and never before a colon ("IT: Chapter Two" is a title).
 */
internal object TitleTags {
    /** ISO-639-1 codes a provider is known to use as a tag. */
    const val LANGUAGE_CODES =
        "DE|EN|FR|ES|PT|AR|NL|PL|TR|RU|BG|ZH|HR|CS|DA|ET|FI|EL|HE|HI|HU|ID|JA|KO|LV|LT|MS|NO|FA|RO|SR|SK|SL|SV|TH|UK|VI|" +
            "IT|AF|SQ|HY|AZ|BN|BS|CA|GA|KA|KK|MK|SW|UR|UZ|BE"

    /** Codes that are also real words ("IT", "NO", "HI"): a tag only between pipes or inside brackets. */
    val AMBIGUOUS_CODES = setOf("IT", "NO", "UK", "HI", "ID", "ET", "HE", "CA", "BE")

    private val LANGUAGES = LANGUAGE_CODES.split('|').toSet()

    /** Codes that may open a title and be followed by a colon or dash: every language but the ambiguous ones. */
    val UNAMBIGUOUS_CODES = LANGUAGES - AMBIGUOUS_CODES

    /** `UNAMBIGUOUS_CODES` as a regex alternation, plus the provider spellings of a trailing tag. */
    val UNAMBIGUOUS_PATTERN: String = UNAMBIGUOUS_CODES.joinToString("|")

    private val COUNTRY_CODES = setOf(
        "AU", "NZ", "BR", "MX", "EG", "SA", "AE", "PK", "IR", "IQ", "KW", "QA", "DZ", "MA", "TN", "AT", "CH", "GR",
    )

    private val QUALITY_CODES = setOf(
        "4K", "8K", "UHD", "FHD", "QHD", "HD", "SD", "VIP", "HDR", "SUB", "DUB", "MULTI", "LAT", "1080P", "720P", "2160P",
    )

    fun isLanguage(code: String) = code in LANGUAGES

    /**
     * Whether `TAG:` at the start of a title is a provider tag. Only known language/country/quality codes
     * and compounds that carry one, or a provider-style mix of letters and digits or a `+` ("4K-OSN+:").
     * A plain word of capitals ("NCIS:", "CSI:", "FBI:", "IT:") is part of the title.
     */
    fun isColonTag(parts: List<String>): Boolean = parts.any { part ->
        part in UNAMBIGUOUS_CODES || part in COUNTRY_CODES || part in QUALITY_CODES || '+' in part ||
            (part.any(Char::isDigit) && part.any(Char::isLetter))
    }

    /** A single token before " - " that the provider uses as a prefix; ambiguous words stay in the title. */
    fun isDashPrefixToken(token: String) = token !in AMBIGUOUS_CODES && token != "US"

    /**
     * Quality, HDR, audio and release markers anywhere in a title. The boundary is "no letter or digit
     * next to it" instead of `\b`, so the result does not depend on the regex engine's idea of a word.
     * `[257]\.1` needs its separator, so "Area 51" and "Formula 51" are never touched.
     */
    private const val B = """(?<![\p{L}\p{N}])"""
    private const val E = """(?![\p{L}\p{N}])"""
    val NOISE = Regex(
        "(?i)$B(?:" +
            "8k|4k|uhd|fhd|hd|sd|2160p|3840p|1080p|720p|" +
            "dolby\\s*vision|dovi|dv|hdr10\\+|hdr10|hdr|" +
            "(?:dolby\\s*)?atmos|ddp?\\s*[57][._ ]1|ac-?3\\s*5[._ ]1|[257][._ ]0|[57][._ ]1|[257]\\.1|" +
            "hevc|h\\.?26[45]|x26[45]|remux|web[- ]?dl|webrip|bluray|bdrip|dvdrip|hdrip|imax|extended|uncut|" +
            "remastered|vip|vostfr|vost|vf|subbed|dubbed|dublado|legendado|castellano|truefrench|hdlight|" +
            "multi[- ]?sub|multisub|dual[- ]?audio|10bit|8bit|60fps|50fps|aac|e?ac-?3|dts|ddp?|hdtc|hdcam|camrip" +
            ")$E",
    )

    /** Text one of the noise words can only match if the title holds one of these (cheap gate before the regex). */
    val NOISE_FRAGMENTS = listOf(
        "4k", "8k", "uhd", "hd", "sd", "2160p", "3840p", "1080p", "720p", "dolby", "dovi", "dv", "hdr", "atmos", "dd", "ac3", "ac-3", "5.1", "5_1", "5 1",
        "7.1", "7_1", "7 1", "2.0", "2_0", "2 0", "5.0", "5_0", "5 0", "7.0", "7_0", "7 0", "2.1", "hevc", "h26", "h.26", "x26", "remux", "web", "bluray",
        "bdrip", "dvdrip", "hdrip", "imax", "extended", "uncut", "remastered", "vip", "vost", "vf", "sub", "dub",
        "legendado", "castellano", "truefrench", "hdlight", "multi", "dual", "bit", "fps", "aac", "dts", "hdtc",
        "hdcam", "camrip",
    )

    /** A word that ends a title ("Movie مترجم", "Film OmU"): only peeled from the end, never from the middle. */
    val TAIL_WORDS = Regex(
        "(?iu)(?<![\\p{L}\\p{N}])(?:" +
            "مترجم[ةه]?|مدبلج[ةه]?|عربي|[اأ]جنبي|" +
            "t[üu]rk[çc]e\\s+dublaj|t[üu]rk[çc]e|altyaz[ıi]l[ıi]|dublaj(?:l[ıi])?|" +
            "deutsch|synchronisiert|omu|untertitel" +
            ")\\s*$",
    )

    /** Upper-case language words and codes at the end ("Movie GERMAN", "Show FR"); case-sensitive on purpose. */
    val TAIL_UPPER = Regex(
        "\\s+(?:$UNAMBIGUOUS_PATTERN|LAT|SUB|DUB|MULTI|GERMAN|FRENCH|ENGLISH|SPANISH|ITALIAN|ARABIC|TURKISH|RUSSIAN)$",
    )

    /** The language a word or code stands for, null for the ones that only mark the kind of audio. */
    fun languageOfWord(word: String): String? = when (word) {
        "GERMAN" -> "DE"
        "FRENCH", "TRUEFRENCH" -> "FR"
        "ENGLISH" -> "EN"
        "SPANISH" -> "ES"
        "ITALIAN" -> "IT"
        "ARABIC" -> "AR"
        "TURKISH" -> "TR"
        "RUSSIAN" -> "RU"
        else -> if (word in UNAMBIGUOUS_CODES) word else null
    }

    /** What a tag word says about the audio of the file. */
    data class AudioTag(val kind: String?, val subtitleLang: String?, val language: String?)

    /** Reads a tag word the way a provider means it; null when the word says nothing about audio or language. */
    fun audioTagOf(text: String): AudioTag? {
        val t = text.trim().lowercase().replace(Regex("[\\s-]"), "")
        return when {
            t.startsWith("مترجم") -> AudioTag(SUBTITLED, "AR", null)
            t.startsWith("مدبلج") -> AudioTag(DUBBED, null, null)
            t == "عربي" -> AudioTag(null, null, "AR")
            t.startsWith("altyaz") -> AudioTag(SUBTITLED, "TR", null)
            t.startsWith("türkçedublaj") || t.startsWith("turkcedublaj") || t.startsWith("dublaj") ->
                AudioTag(DUBBED, null, "TR")
            t == "türkçe" || t == "turkce" -> AudioTag(null, null, "TR")
            t == "deutsch" -> AudioTag(null, null, "DE")
            t == "synchronisiert" -> AudioTag(DUBBED, null, "DE")
            t == "omu" || t == "untertitel" -> AudioTag(SUBTITLED, "DE", null)
            t == "multisub" || t == "subbed" || t == "vost" || t == "sub" -> AudioTag(SUBTITLED, null, null)
            t == "vostfr" -> AudioTag(SUBTITLED, "FR", null)
            t == "legendado" -> AudioTag(SUBTITLED, "PT", null)
            t == "dubbed" || t == "dublado" || t == "dub" || t == "vf" -> AudioTag(DUBBED, null, null)
            t == "truefrench" -> AudioTag(null, null, "FR")
            else -> null
        }
    }

    const val SUBTITLED = "SUBTITLED"
    const val DUBBED = "DUBBED"
}
