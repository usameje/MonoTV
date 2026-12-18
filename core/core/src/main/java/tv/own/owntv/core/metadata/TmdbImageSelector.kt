package tv.own.owntv.core.metadata

import org.json.JSONArray
import java.util.Locale

internal data class TmdbImageCandidate(
    val path: String,
    val language: String?,
    val voteAverage: Double = 0.0,
    val width: Int = 0,
)

/**
 * Pure TMDB `include_image_language` builder and artwork selection helpers for logos, backdrops,
 * and posters. Keeps `original_language` available for title logos without regressing textless
 * backdrops or poster preference.
 */
internal object TmdbImageSelector {

    private val INVALID_TAGS = setOf("null", "xx", "und")

    fun normalizeLanguageTag(raw: String?): String? {
        val base = raw
            ?.trim()
            ?.substringBefore('-')
            ?.substringBefore('_')
            ?.lowercase(Locale.ROOT)
            ?: return null
        if (base.isEmpty() || base in INVALID_TAGS || base.length !in 2..3) return null
        if (!base.all { it in 'a'..'z' }) return null
        return base
    }

    fun buildIncludeImageLanguage(uiLanguage: String, originalLanguage: String? = null): String {
        val langs = LinkedHashSet<String>(4)
        normalizeLanguageTag(uiLanguage)?.takeIf { it != "en" }?.let { langs.add(it) }
        langs.add("en")
        normalizeLanguageTag(originalLanguage)?.let { langs.add(it) }
        langs.add("null")
        return langs.joinToString(",")
    }

    fun parseCandidates(arr: JSONArray?): List<TmdbImageCandidate> {
        if (arr == null || arr.length() == 0) return emptyList()
        val out = ArrayList<TmdbImageCandidate>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val path = o.optString("file_path").takeIf { it.isNotBlank() && it != "null" } ?: continue
            val rawLang = if (o.isNull("iso_639_1")) null else o.optString("iso_639_1").takeIf { it.isNotBlank() && it != "null" }
            val language = rawLang
                ?.trim()
                ?.substringBefore('-')
                ?.substringBefore('_')
                ?.lowercase(Locale.ROOT)
                ?.takeIf { it.isNotEmpty() }
            val voteAverage = o.optDouble("vote_average", 0.0).takeIf { it.isFinite() } ?: 0.0
            out += TmdbImageCandidate(
                path = path,
                language = language,
                voteAverage = voteAverage,
                width = o.optInt("width", 0),
            )
        }
        return out
    }

    fun selectLogoPath(
        logos: List<TmdbImageCandidate>,
        preferredLang: String,
        originalLanguage: String?,
    ): String? {
        val uiLang = normalizeLanguageTag(preferredLang)
        val origLang = normalizeLanguageTag(originalLanguage)
        return selectBest(
            candidates = logos.filter { !it.path.endsWith(".svg", ignoreCase = true) },
            rankOf = { cand -> standardLanguageRank(cand.language, uiLang, origLang) },
        )
    }

    fun selectBackdropPath(
        backdrops: List<TmdbImageCandidate>,
        fallbackPath: String?,
        preferredLang: String,
        originalLanguage: String?,
    ): String? {
        val fallback = cleanPath(fallbackPath)
        if (backdrops.isEmpty()) return fallback
        val fallbackIsTitled = fallback != null && backdrops.any { it.path == fallback && it.language != null }
        if (fallback != null && !fallbackIsTitled) return fallback

        val uiLang = normalizeLanguageTag(preferredLang)
        val origLang = normalizeLanguageTag(originalLanguage)
        val selected = selectBest(
            candidates = backdrops,
            rankOf = { cand ->
                when (cand.language) {
                    null -> 0
                    uiLang -> 1
                    "en" -> 2
                    origLang -> 3
                    else -> null
                }
            },
        )
        return selected ?: fallback
    }

    fun selectPosterPath(
        posters: List<TmdbImageCandidate>,
        fallbackPath: String?,
        preferredLang: String,
        originalLanguage: String?,
    ): String? {
        val fallback = cleanPath(fallbackPath)
        if (fallback != null) return fallback
        val uiLang = normalizeLanguageTag(preferredLang)
        val origLang = normalizeLanguageTag(originalLanguage)
        return selectBest(
            candidates = posters,
            rankOf = { cand -> standardLanguageRank(cand.language, uiLang, origLang) },
        )
    }

    private fun standardLanguageRank(lang: String?, uiLang: String?, origLang: String?): Int? = when {
        lang != null && lang == uiLang -> 0
        lang == "en" -> 1
        lang != null && lang == origLang -> 2
        lang == null -> 3
        else -> null
    }

    private data class RankedCandidate(val candidate: TmdbImageCandidate, val rank: Int)

    private fun selectBest(
        candidates: List<TmdbImageCandidate>,
        rankOf: (TmdbImageCandidate) -> Int?,
    ): String? {
        val ranked = ArrayList<RankedCandidate>(candidates.size)
        for (cand in candidates) {
            val path = cleanPath(cand.path) ?: continue
            val rank = rankOf(cand) ?: continue
            ranked += RankedCandidate(cand.copy(path = path), rank)
        }
        return ranked.minWithOrNull(
            compareBy<RankedCandidate> { it.rank }
                .thenByDescending { it.candidate.voteAverage }
                .thenByDescending { it.candidate.width },
        )?.candidate?.path
    }

    private fun cleanPath(path: String?): String? =
        path?.takeIf { it.isNotBlank() && it != "null" }
}
