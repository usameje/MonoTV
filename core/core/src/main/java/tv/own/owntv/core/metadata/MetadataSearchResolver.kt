package tv.own.owntv.core.metadata

import android.util.Log
import kotlinx.coroutines.CancellationException

/**
 * Executes TMDB search matching with `en-US` fallback for non-English locales, a single
 * colon-prefix retry fallback when a rare leading provider tag survived statistical stripping,
 * a mixed-script (bilingual) retry fallback, and a 2-stage algorithmic Arabic retry fallback
 * (anchor-token search + orthographic substitution) on misses.
 */
internal object MetadataSearchResolver {
    private const val TAG = "MetadataSearchResolver"
    private const val ACCEPT_THRESHOLD = 0.6
    private const val ENGLISH_FALLBACK_LANG = "en-US"

    internal fun needsEnglishFallbackSearch(lang: String): Boolean =
        lang.isNotBlank() && !lang.startsWith("en", ignoreCase = true)

    internal fun pickBest(query: String, year: Int?, hits: List<MetadataSearchResult>): MetadataRepository.Scored? {
        if (hits.isEmpty()) return null
        return hits.asSequence()
            .map { MetadataRepository.Scored(it, TitleMatchScorer.score(query, year, it.title, it.originalTitle, it.year)) }
            .filter { it.score >= ACCEPT_THRESHOLD }
            .maxByOrNull { it.score }
    }

    internal suspend fun resolveMovieSearch(
        provider: MetadataProvider,
        query: String,
        year: Int?,
        includeAdult: Boolean,
        isOverride: Boolean,
        lang: String,
    ): MetadataRepository.SearchOutcome = resolve(query, year, isOverride, lang) { q, langOverride ->
        safeSearch("resolveMovie") { provider.searchMovie(q, year, includeAdult, languageOverride = langOverride) }
    }

    internal suspend fun resolveSeriesSearch(
        provider: MetadataProvider,
        query: String,
        year: Int?,
        includeAdult: Boolean,
        isOverride: Boolean,
        lang: String,
    ): MetadataRepository.SearchOutcome = resolve(query, year, isOverride, lang) { q, langOverride ->
        safeSearch("resolveSeries") { provider.searchTv(q, year, includeAdult, languageOverride = langOverride) }
    }

    private suspend fun safeSearch(
        label: String,
        block: suspend () -> List<MetadataSearchResult>?,
    ): List<MetadataSearchResult>? = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.w(TAG, "$label search failed: ${e.message}")
        null
    }

    internal suspend fun resolve(
        query: String,
        year: Int?,
        isOverride: Boolean,
        lang: String,
        search: suspend (query: String, languageOverride: String?) -> List<MetadataSearchResult>?,
    ): MetadataRepository.SearchOutcome {
        val primary = searchForQuery(query, year, isOverride, lang, search)
        if (primary !is MetadataRepository.SearchOutcome.Resolved || primary.best != null || isOverride) {
            return primary
        }
        val colonRetry = TitleNormalizer.stripLeadingColonPrefixForRetry(query)
        val effectiveQuery = if (colonRetry != null) {
            val retryHits = search(colonRetry, null) ?: return MetadataRepository.SearchOutcome.TransportFailure
            pickBest(colonRetry, year, retryHits)?.let { return MetadataRepository.SearchOutcome.Resolved(it) }
            colonRetry
        } else {
            query
        }
        return resolveScriptAndArabicFallbacks(effectiveQuery, year, search)
    }

    private suspend fun resolveScriptAndArabicFallbacks(
        query: String,
        year: Int?,
        search: suspend (query: String, languageOverride: String?) -> List<MetadataSearchResult>?,
    ): MetadataRepository.SearchOutcome {
        val mixedCandidates = TitleNormalizer.splitMixedScriptFallbackQueries(query)
        if (mixedCandidates.isNotEmpty()) {
            for (candidate in mixedCandidates) {
                val hits = search(candidate, null) ?: return MetadataRepository.SearchOutcome.TransportFailure
                pickBest(candidate, year, hits)?.let { return MetadataRepository.SearchOutcome.Resolved(it) }
                val arabic = resolveArabicFallback(candidate, year, search)
                if (arabic !is MetadataRepository.SearchOutcome.Resolved || arabic.best != null) return arabic
            }
            return MetadataRepository.SearchOutcome.Resolved(null)
        }
        return resolveArabicFallback(query, year, search)
    }

    private suspend fun resolveArabicFallback(
        originalQuery: String,
        year: Int?,
        search: suspend (query: String, languageOverride: String?) -> List<MetadataSearchResult>?,
    ): MetadataRepository.SearchOutcome {
        val anchorQuery = TitleNormalizer.arabicAnchorFallbackQuery(originalQuery)
        if (anchorQuery != null) {
            val anchorHits = search(anchorQuery, null) ?: return MetadataRepository.SearchOutcome.TransportFailure
            pickBest(originalQuery, year, anchorHits)?.let { return MetadataRepository.SearchOutcome.Resolved(it) }
        }
        for (rewritten in TitleNormalizer.arabicOrthographicFallbackQueries(originalQuery)) {
            val hits = search(rewritten, null) ?: return MetadataRepository.SearchOutcome.TransportFailure
            pickBest(originalQuery, year, hits)?.let { return MetadataRepository.SearchOutcome.Resolved(it) }
        }
        return MetadataRepository.SearchOutcome.Resolved(null)
    }

    private suspend fun searchForQuery(
        query: String,
        year: Int?,
        isOverride: Boolean,
        lang: String,
        search: suspend (query: String, languageOverride: String?) -> List<MetadataSearchResult>?,
    ): MetadataRepository.SearchOutcome {
        val hits = search(query, null) ?: return MetadataRepository.SearchOutcome.TransportFailure
        if (isOverride) {
            return MetadataRepository.SearchOutcome.Resolved(hits.firstOrNull()?.let { MetadataRepository.Scored(it, 1.0) })
        }
        pickBest(query, year, hits)?.let { return MetadataRepository.SearchOutcome.Resolved(it) }
        if (needsEnglishFallbackSearch(lang)) {
            val enHits = search(query, ENGLISH_FALLBACK_LANG) ?: return MetadataRepository.SearchOutcome.TransportFailure
            return MetadataRepository.SearchOutcome.Resolved(pickBest(query, year, enHits))
        }
        return MetadataRepository.SearchOutcome.Resolved(null)
    }
}
