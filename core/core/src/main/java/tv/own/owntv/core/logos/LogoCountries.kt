package tv.own.owntv.core.logos

/** The countries, in iptv-org's codes, that a channel can belong to. Empty when nothing names one. */
object LogoCountries {
    /**
     * [codes] are the ones written in front of the channel's name or its category's. In playlists "AR" means Arabic, so
     * it stands for the Arab countries; Argentina stays in the list, so that a name both have finds nothing.
     */
    fun of(codes: List<String>, epgId: String?): Set<String> {
        val named = codes.flatMapTo(mutableSetOf()) { code ->
            val low = code.lowercase()
            if (low == "ar" || low == "ara") ARABIC else listOfNotNull(LONG[low] ?: low.takeIf { it.length == 2 })
        }
        if (named.isNotEmpty()) return named
        val end = epgId?.trim()?.lowercase()?.substringBefore('@')?.substringAfterLast('.', "").orEmpty()
        return if (end.length == 2 && end.all { it in 'a'..'z' }) setOf(LONG[end] ?: end) else emptySet()
    }

    internal val ARABIC = "ae bh dj dz eg iq jo km kw lb ly ma mr om ps qa sa sd so sy tn ye ar".split(' ').toSet()

    private val LONG = mapOf(
        "gb" to "uk", "usa" to "us", "ger" to "de", "deu" to "de", "fra" to "fr", "ita" to "it", "esp" to "es",
        "tur" to "tr", "swe" to "se", "nld" to "nl", "pol" to "pl",
    )
}
