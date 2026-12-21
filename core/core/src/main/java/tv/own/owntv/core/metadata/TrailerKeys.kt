package tv.own.owntv.core.metadata

/**
 * A title's YouTube trailer keys, best first, as stored in the single `trailerKey` column: joined by
 * commas (a YouTube key never contains one). Older rows hold one key, which reads as a list of one, so
 * no migration is needed. Several are kept because an owner can block a video from embedded players.
 */
object TrailerKeys {
    /** At most this many: enough backups, without a long row of retries before the "open in YouTube" offer. */
    const val MAX = 4

    fun join(keys: List<String>): String? =
        keys.map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(MAX).takeIf { it.isNotEmpty() }?.joinToString(",")

    /**
     * The bare keys in stored order. An entry may carry its language (`key|lang`, `key|`, see
     * [tv.own.owntv.core.home.mono.TrailerLanguages]); the tag is dropped here, so every reader gets keys only.
     */
    fun split(stored: String?): List<String> =
        stored?.split(',')?.map { it.substringBefore('|').trim() }?.filter { it.isNotEmpty() }?.distinct().orEmpty()

    /** Language order inside a trailer type: the app's language first, then English, then any other. */
    fun languageRank(videoLang: String?, preferredLang: String): Int = when {
        videoLang.equals(preferredLang, ignoreCase = true) -> 0
        videoLang.equals(FALLBACK_LANG, ignoreCase = true) -> 1
        else -> 2
    }

    private const val FALLBACK_LANG = "en"
}
