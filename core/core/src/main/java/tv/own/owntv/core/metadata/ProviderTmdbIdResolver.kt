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
    const val MIN_HEAD_SIMILARITY = 0.85
    const val MIN_SINGLE_TOKEN_HEAD_LEN = 8
    const val MAX_YEAR_DIFF = 1

    private val SUBTITLE_DELIMITERS = listOf(" - ", " \u2013 ", " \u2014 ", ": ")

    private data class SplitTitle(val head: String, val subtitle: String?)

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
        val targets = targetTitles(details)
        if (targets.isEmpty()) return null

        var bestCandidate = candidates.first()
        var bestTarget = targets.first()
        var bestSimilarity = 0.0
        for (candidate in candidates) {
            for (target in targets) {
                val sim = TitleMatchScorer.titleSimilarity(candidate, target)
                if (sim > bestSimilarity) {
                    bestSimilarity = sim
                    bestCandidate = candidate
                    bestTarget = target
                }
            }
        }
        if (bestSimilarity >= MIN_SIMILARITY) {
            return TitleMatchScorer
                .score(bestCandidate, itemYear, bestTarget, null, details.year)
                .coerceAtLeast(bestSimilarity)
        }
        return validateHeadFallback(candidates, targets, itemYear, details.year)
    }

    private fun targetTitles(details: MovieDetails): List<String> = buildList {
        details.title.takeIf { it.isNotBlank() }?.let(::add)
        details.originalTitle?.takeIf { it.isNotBlank() }?.let(::add)
        details.translatedTitles.forEach { t -> if (t.isNotBlank()) add(t) }
    }.distinct()

    private fun validateHeadFallback(
        candidates: List<String>,
        targets: List<String>,
        itemYear: Int?,
        detailsYear: Int?,
    ): Double? {
        if (itemYear == null || detailsYear == null || abs(itemYear - detailsYear) > MAX_YEAR_DIFF) {
            return null
        }
        val splitCandidates = candidates.map(::splitOnFirstSubtitleDelimiter)
        val splitTargets = targets.map(::splitOnFirstSubtitleDelimiter)
        var bestHeadSim = 0.0
        var bestItemHead = ""
        var bestTmdbHead = ""
        for (cand in splitCandidates) {
            if (!isSpecificHead(cand.head)) continue
            for (target in splitTargets) {
                if (cand.subtitle == null && target.subtitle == null) continue
                if (!isSpecificHead(target.head)) continue
                val itemNums = numericTokens(cand.subtitle)
                val tmdbNums = numericTokens(target.subtitle)
                if (itemNums.isNotEmpty() && tmdbNums.isNotEmpty() && itemNums.intersect(tmdbNums).isEmpty()) continue
                val sim = TitleMatchScorer.titleSimilarity(cand.head, target.head)
                if (sim >= MIN_HEAD_SIMILARITY && sim > bestHeadSim) {
                    bestHeadSim = sim
                    bestItemHead = cand.head
                    bestTmdbHead = target.head
                }
            }
        }
        if (bestHeadSim < MIN_HEAD_SIMILARITY) return null
        return TitleMatchScorer
            .score(bestItemHead, itemYear, bestTmdbHead, null, detailsYear)
            .coerceAtLeast(bestHeadSim)
    }

    private fun splitOnFirstSubtitleDelimiter(text: String): SplitTitle {
        var bestIdx = -1
        var bestDelimLen = 0
        for (delim in SUBTITLE_DELIMITERS) {
            val idx = text.indexOf(delim)
            if (idx >= 0 && (bestIdx < 0 || idx < bestIdx)) {
                bestIdx = idx
                bestDelimLen = delim.length
            }
        }
        if (bestIdx < 0) return SplitTitle(text.trim(), null)
        val head = text.substring(0, bestIdx).trim()
        val subtitle = text.substring(bestIdx + bestDelimLen).trim().takeIf { it.isNotEmpty() }
        return SplitTitle(head, subtitle)
    }

    private fun isSpecificHead(head: String): Boolean {
        val folded = NameKey.of(head)
        if (folded.isEmpty()) return false
        val tokens = folded.split(' ').filter { it.isNotEmpty() }
        return tokens.size >= 2 || (tokens.size == 1 && tokens[0].length >= MIN_SINGLE_TOKEN_HEAD_LEN)
    }

    private fun numericTokens(text: String?): Set<String> {
        if (text.isNullOrBlank()) return emptySet()
        return NameKey.of(text)
            .split(' ')
            .asSequence()
            .filter { it.isNotEmpty() && it.all(Char::isDigit) }
            .map { it.trimStart('0').ifEmpty { "0" } }
            .toSet()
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
        // As MetadataRepository's own details rows: a row without these showed no runtime or age rating
        // on Details (the hub fetched it again to get them).
        runtimeMin = details.runtimeMin,
        seasonCount = details.seasonCount,
        certification = details.certification ?: NO_CERTIFICATION,
        voteCount = details.voteCount,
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
