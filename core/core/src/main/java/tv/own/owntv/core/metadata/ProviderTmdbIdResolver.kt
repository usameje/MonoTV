package tv.own.owntv.core.metadata

import android.util.Log
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import kotlin.math.abs

/**
 * Direct TMDB lookup and cross-validation for provider-supplied `providerTmdbId` values.
 * Runs ahead of title search when no user override or fresh cached match exists.
 */
internal object ProviderTmdbIdResolver {
    private const val TAG = "ProviderTmdbIdResolver"

    const val SOURCE_PROVIDER_ID = "provider-id"
    const val SOURCE_OVERRIDE = "override"
    const val SOURCE_SEARCH = "search"

    const val MIN_SIMILARITY = 0.5
    const val MAX_YEAR_DIFF = 1

    internal sealed interface DirectLookupOutcome {
        data class Matched(val entity: MetadataCacheEntity) : DirectLookupOutcome
        data object FallbackToSearch : DirectLookupOutcome
        data object TransportFailure : DirectLookupOutcome
    }

    internal fun validProviderTmdbId(id: Int?): Int? = id?.takeIf { it > 0 }

    internal fun candidateTitles(
        query: String,
        itemYear: Int?,
        providerOriginalTitle: String?,
    ): List<String> {
        val out = LinkedHashSet<String>()
        addTitleVariants(out, query.trim())
        if (!providerOriginalTitle.isNullOrBlank()) {
            val normalizedOriginal = TitleNormalizer.normalize(
                raw = providerOriginalTitle,
                providerYear = itemYear,
            ).query
            addTitleVariants(out, normalizedOriginal.trim())
        }
        return out.toList()
    }

    private fun addTitleVariants(out: MutableSet<String>, base: String) {
        if (base.isBlank()) return
        out += base
        val colonRetry = TitleNormalizer.stripLeadingColonPrefixForRetry(base)
        if (colonRetry != null) {
            out += colonRetry
            out.addAll(TitleNormalizer.splitMixedScriptFallbackQueries(colonRetry))
        }
        out.addAll(TitleNormalizer.splitMixedScriptFallbackQueries(base))
    }

    internal fun validateDetails(
        query: String,
        itemYear: Int?,
        providerOriginalTitle: String?,
        includeAdult: Boolean,
        details: MovieDetails,
    ): Double? {
        if (!includeAdult && details.adult) return null
        if (itemYear != null && details.year != null && abs(itemYear - details.year) > MAX_YEAR_DIFF) {
            return null
        }
        val candidates = candidateTitles(query, itemYear, providerOriginalTitle)
        if (candidates.isEmpty()) return null
        val targets = listOfNotNull(
            details.title.takeIf { it.isNotBlank() },
            details.originalTitle?.takeIf { it.isNotBlank() },
        )
        if (targets.isEmpty()) return null

        var bestCandidate = candidates.first()
        var bestSimilarity = 0.0
        for (candidate in candidates) {
            for (target in targets) {
                val sim = TitleMatchScorer.titleSimilarity(candidate, target)
                if (sim > bestSimilarity) {
                    bestSimilarity = sim
                    bestCandidate = candidate
                }
            }
        }
        if (bestSimilarity < MIN_SIMILARITY) return null
        return TitleMatchScorer
            .score(bestCandidate, itemYear, details.title, details.originalTitle, details.year)
            .coerceAtLeast(bestSimilarity)
    }

    internal fun cacheEntityFromDetails(
        key: String,
        type: String,
        details: MovieDetails,
        now: Long,
    ): MetadataCacheEntity = MetadataCacheEntity(
        key = key,
        tmdbId = details.tmdbId,
        imdbId = details.imdbId,
        type = type,
        title = details.title,
        year = details.year,
        overview = details.overview,
        posterPath = details.posterPath,
        backdropPath = details.backdropPath,
        rating = details.rating,
        genresJson = details.genres.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() },
        castJson = details.cast.takeIf { it.isNotEmpty() }?.let { MetadataCast.serialize(it) },
        trailerKey = details.trailerKey,
        logoPath = details.logoPath,
        originalLanguage = details.originalLanguage,
        updatedAt = now,
    )

    internal suspend fun resolveDirect(
        provider: MetadataProvider,
        dao: MetadataDao,
        type: MetadataType,
        providerTmdbId: Int?,
        matchKey: String,
        lang: String,
        now: Long,
        query: MetadataRepository.ResolvedQuery,
        providerOriginalTitle: String?,
        includeAdult: Boolean,
        positiveTtlMs: Long,
        isUsable: (MetadataCacheEntity) -> Boolean,
    ): DirectLookupOutcome {
        if (query.isOverride || query.query.isBlank()) return DirectLookupOutcome.FallbackToSearch
        val tmdbId = validProviderTmdbId(providerTmdbId) ?: return DirectLookupOutcome.FallbackToSearch
        val isTv = type == MetadataType.TV
        val typeStr = if (isTv) "tv" else "movie"
        val cacheKey = if (isTv) MetadataRepository.tvCacheKey(tmdbId, lang) else MetadataRepository.cacheKey(tmdbId, lang)
        val existing = dao.getCache(cacheKey)

        if (includeAdult && existing != null && now - existing.updatedAt < positiveTtlMs && isUsable(existing)) {
            val cachedConfidence = validateDetails(
                query = query.query,
                itemYear = query.year,
                providerOriginalTitle = providerOriginalTitle,
                includeAdult = true,
                details = minimalDetails(existing),
            )
            if (cachedConfidence != null) {
                dao.upsertMatch(
                    MetadataMatchEntity(
                        localKey = matchKey,
                        type = typeStr,
                        tmdbId = tmdbId,
                        confidence = cachedConfidence,
                        updatedAt = now,
                        source = SOURCE_PROVIDER_ID,
                    ),
                )
                return DirectLookupOutcome.Matched(existing)
            }
        }

        val outcome = safeDetails(isTv) {
            if (isTv) provider.fetchTvDetails(tmdbId, existing?.originalLanguage)
            else provider.fetchMovieDetails(tmdbId, existing?.originalLanguage)
        }
        return when (outcome) {
            DetailsOutcome.TransportFailure -> DirectLookupOutcome.TransportFailure
            DetailsOutcome.NotFound -> DirectLookupOutcome.FallbackToSearch
            is DetailsOutcome.Found -> handleFoundDetails(
                dao = dao,
                typeStr = typeStr,
                cacheKey = cacheKey,
                matchKey = matchKey,
                tmdbId = tmdbId,
                now = now,
                query = query,
                providerOriginalTitle = providerOriginalTitle,
                includeAdult = includeAdult,
                details = outcome.details,
            )
        }
    }

    internal suspend fun resolveWithFallback(
        provider: MetadataProvider,
        dao: MetadataDao,
        type: MetadataType,
        providerTmdbId: Int?,
        matchKey: String,
        lang: String,
        now: Long,
        query: MetadataRepository.ResolvedQuery,
        providerOriginalTitle: String?,
        includeAdult: Boolean,
        positiveTtlMs: Long,
        isUsable: (MetadataCacheEntity) -> Boolean,
        fetchDetailsFromSearch: suspend (MetadataSearchResult) -> MetadataCacheEntity?,
    ): MetadataCacheEntity? {
        when (
            val direct = resolveDirect(
                provider = provider,
                dao = dao,
                type = type,
                providerTmdbId = providerTmdbId,
                matchKey = matchKey,
                lang = lang,
                now = now,
                query = query,
                providerOriginalTitle = providerOriginalTitle,
                includeAdult = includeAdult,
                positiveTtlMs = positiveTtlMs,
                isUsable = isUsable,
            )
        ) {
            is DirectLookupOutcome.Matched -> return direct.entity
            DirectLookupOutcome.TransportFailure -> return null
            DirectLookupOutcome.FallbackToSearch -> Unit
        }

        val searchOutcome = if (type == MetadataType.TV) {
            MetadataSearchResolver.resolveSeriesSearch(provider, query.query, query.year, includeAdult, query.isOverride, lang)
        } else {
            MetadataSearchResolver.resolveMovieSearch(provider, query.query, query.year, includeAdult, query.isOverride, lang)
        }
        val best = when (searchOutcome) {
            is MetadataRepository.SearchOutcome.TransportFailure -> return null
            is MetadataRepository.SearchOutcome.Resolved -> searchOutcome.best
        }
        val typeStr = if (type == MetadataType.TV) "tv" else "movie"
        val source = if (query.isOverride) SOURCE_OVERRIDE else SOURCE_SEARCH
        if (best == null) {
            dao.upsertMatch(MetadataMatchEntity(matchKey, typeStr, tmdbId = null, confidence = 0.0, updatedAt = now, source = source))
            return null
        }
        dao.upsertMatch(
            MetadataMatchEntity(matchKey, typeStr, tmdbId = best.result.tmdbId, confidence = best.score, updatedAt = now, source = source),
        )
        return fetchDetailsFromSearch(best.result)
    }

    private suspend fun handleFoundDetails(
        dao: MetadataDao,
        typeStr: String,
        cacheKey: String,
        matchKey: String,
        tmdbId: Int,
        now: Long,
        query: MetadataRepository.ResolvedQuery,
        providerOriginalTitle: String?,
        includeAdult: Boolean,
        details: MovieDetails,
    ): DirectLookupOutcome {
        val confidence = validateDetails(
            query = query.query,
            itemYear = query.year,
            providerOriginalTitle = providerOriginalTitle,
            includeAdult = includeAdult,
            details = details,
        )
        if (confidence == null) {
            Log.i(
                TAG,
                "Rejected providerTmdbId=$tmdbId type=$typeStr for '${query.query}' (${query.year}) vs '${details.title}'/${details.originalTitle} (${details.year})",
            )
            return DirectLookupOutcome.FallbackToSearch
        }
        val entity = cacheEntityFromDetails(cacheKey, typeStr, details, now)
        dao.upsertCache(entity)
        dao.upsertMatch(
            MetadataMatchEntity(
                localKey = matchKey,
                type = typeStr,
                tmdbId = tmdbId,
                confidence = confidence,
                updatedAt = now,
                source = SOURCE_PROVIDER_ID,
            ),
        )
        return DirectLookupOutcome.Matched(entity)
    }

    private fun minimalDetails(cached: MetadataCacheEntity) = MovieDetails(
        tmdbId = cached.tmdbId,
        imdbId = cached.imdbId,
        title = cached.title,
        year = cached.year,
        overview = cached.overview,
        posterPath = cached.posterPath,
        backdropPath = cached.backdropPath,
        rating = cached.rating,
        genres = emptyList(),
        cast = emptyList(),
        trailerKey = cached.trailerKey,
        logoPath = cached.logoPath,
        originalLanguage = cached.originalLanguage,
    )

    private suspend fun safeDetails(
        isTv: Boolean,
        block: suspend () -> DetailsOutcome,
    ): DetailsOutcome = try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        val kind = if (isTv) "tv" else "movie"
        Log.w(TAG, "Direct $kind details lookup failed: ${e.message}")
        DetailsOutcome.TransportFailure
    }
}
