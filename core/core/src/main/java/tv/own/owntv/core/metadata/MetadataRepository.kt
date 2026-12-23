package tv.own.owntv.core.metadata

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import tv.own.owntv.core.catalog.ColonPrefixStore
import tv.own.owntv.core.catalog.NormRebuildStore
import tv.own.owntv.core.catalog.ProviderCatalogMetadataParser
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.MediaImdbRatingProjection
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.settings.SettingsRepository

fun profileAllowsAdultMetadata(isKids: Boolean?): Boolean = isKids != true

internal fun mapLocalImdbRatingRows(
    rows: List<MediaImdbRatingProjection>,
    localKeyAliases: Map<String, String>,
): Map<String, Double> = rows.associate {
    (localKeyAliases[it.streamId] ?: it.streamId) to (it.ratingX10 / 10.0)
}

/**
 * On-demand TMDB enrichment orchestrator. Resolves a local content item → TMDB metadata,
 * caching both the resolution (match table) and the metadata (cache table) so a second view is instant
 * and offline. NEVER bulk — callers invoke this lazily when a detail screen opens.
 *
 * Merge rule is applied by the UI at render time (`providerField ?: tmdbField`); this layer only
 * fetches and caches TMDB fields, never mutating the provider content tables.
 */
class MetadataRepository(
    private val provider: MetadataProvider,
    private val dao: MetadataDao,
    private val settings: SettingsRepository,
    private val overrideStore: MetadataOverrideStore,
    private val profileDao: ProfileDao,
    private val sourceDao: tv.own.owntv.core.database.dao.SourceDao,
    private val jellyfin: tv.own.owntv.core.jellyfin.JellyfinClient,
    private val colonPrefixStore: ColonPrefixStore,
    private val normStore: NormRebuildStore,
    private val effectiveRatingScheduler: EffectiveRatingScheduler,
) {
    /** Guards [healNegativeMatchesOnce] so the DataStore read happens once per process, not per resolve. */
    private val healNeeded = java.util.concurrent.atomic.AtomicBoolean(true)

    /** Serialises lazy per-source colon-prefix detection on pre-rebuild rows. */
    private val prefixDetectLock = kotlinx.coroutines.sync.Mutex()

    suspend fun localImdbRatings(
        sourceId: Long,
        contentType: String,
        streamIds: List<String>,
        localKeyAliases: Map<String, String> = emptyMap(),
    ): Map<String, Double> {
        if (streamIds.isEmpty()) return emptyMap()
        val keys = (streamIds + localKeyAliases.keys).distinct()
        val rows = keys.chunked(IMDB_RATING_QUERY_BATCH_SIZE).flatMap { batch ->
            dao.imdbRatingsForStreams(sourceId, contentType, batch)
        }
        return mapLocalImdbRatingRows(rows, localKeyAliases)
    }

    fun localImdbRatingsFlow(
        sourceId: Long,
        contentType: String,
        streamIds: List<String>,
        localKeyAliases: Map<String, String> = emptyMap(),
    ): Flow<Map<String, Double>> {
        val batches = (streamIds + localKeyAliases.keys).distinct().chunked(IMDB_RATING_QUERY_BATCH_SIZE)
        if (batches.isEmpty()) return flowOf(emptyMap())
        return combine(batches.map { batch ->
            dao.observeImdbRatingsForStreams(sourceId, contentType, batch)
        }) { resultBatches ->
            mapLocalImdbRatingRows(resultBatches.flatMap { it }, localKeyAliases)
        }
    }

    /**
     * Serialises [ensureSeasonBundle] so two callers cannot fetch the same season at once.
     *
     * In grid mode two independent flows ask for the same season within ~300 ms of each other — the
     * focused-episode resolve (700 ms debounce) and the whole-season resolve (1 s). The "already
     * fetched" marker is only written once the response lands, which measured 150–590 ms, so without
     * this the second caller sees no marker and fires an identical second request — doubling the cost
     * of the very thing the bundle exists to avoid. The lock is held across the network call and the
     * marker is re-checked inside it, so the second caller simply finds the work already done.
     */
    private val seasonFetchLock = kotlinx.coroutines.sync.Mutex()

    /** The metadata language the cache keys are scoped by; blank keeps the pre-language key format. */
    private suspend fun currentLang(): String = settings.metadataConfig().resolvedLanguage

    /** Search complete TMDB unless the active profile is explicitly marked as Kids. */
    private suspend fun currentProfileAllowsAdult(): Boolean {
        // activeProfileIdNow() reads a warm snapshot; collecting the flow here cost 70-120 ms per call,
        // and this runs on every resolve. The profile row itself stays a live read — the Kids flag must
        // never be served stale.
        val profileId = settings.activeProfileIdNow()
        return profileAllowsAdultMetadata(profileDao.getById(profileId)?.isKids)
    }

    /**
     * A cached row is only usable if its cast is in the current format. Rows written before cast photos
     * existed hold names only and can never render a photo, so they are treated as stale and re-fetched
     * the next time that title is opened — once each, spread across normal browsing.
     */
    private fun MetadataCacheEntity.isUsable(): Boolean = !MetadataCast.isLegacyFormat(castJson) &&
        !certificationNeedsBackfill(type == TYPE_MOVIE || type == TYPE_TV, certification, updatedAt, System.currentTimeMillis())

    /**
     * Resolve TMDB metadata for a movie. Returns the cached row (fresh or freshly fetched), or null when
     * enrichment is off, no confident match exists, or the network failed. Cheap on repeat calls.
     */
    suspend fun resolveMovie(movie: MovieEntity): MetadataCacheEntity? {
        val result = resolveMovieMetadata(movie)
        persistResolvedImdbId(
            sourceId = movie.sourceId,
            contentType = tv.own.owntv.core.model.MediaType.MOVIE.name,
            streamId = movie.remoteId?.takeIf(String::isNotBlank) ?: movieLocalKey(movie),
            tmdbId = result?.tmdbId ?: movie.providerTmdbId,
            imdbId = result?.imdbId,
        )
        return result
    }

    /**
     * [resolveMovie] for the screens that show runtime, age rating and vote count (the hub, the grid and
     * Details): a row stored without them is fetched again, once ([completeDetails]).
     */
    suspend fun browseDetails(movie: MovieEntity): MetadataCacheEntity? {
        val row = resolveMovie(movie) ?: return null
        return completeDetails(row, withTrailers = false) ?: row
    }

    /** Series counterpart to [browseDetails]. */
    suspend fun browseDetails(series: tv.own.owntv.core.database.entity.SeriesEntity): MetadataCacheEntity? {
        val row = resolveSeries(series) ?: return null
        return completeDetails(row, withTrailers = false) ?: row
    }

    /**
     * What this device already holds of [movie], or null when it would have to be asked for: no match yet, an
     * expired one, a known "no match", or a row [resolveMovie] would fetch again. Reads the database only and
     * writes nothing, under the same mode, language and Kids rules, so it may run long before a request may.
     */
    suspend fun storedDetails(movie: MovieEntity): MetadataCacheEntity? = storedDetails(movieLocalKey(movie), ::cacheKey)

    /** Series counterpart to [storedDetails]. */
    suspend fun storedDetails(series: tv.own.owntv.core.database.entity.SeriesEntity): MetadataCacheEntity? =
        storedDetails(seriesLocalKey(series), ::tvCacheKey)

    private suspend fun storedDetails(localKey: String, keyOf: (Int, String) -> String): MetadataCacheEntity? {
        if (!settings.metadataConfig().enabled) return null
        val match = dao.getMatch(maturityMatchKey(localKey, currentProfileAllowsAdult())) ?: return null
        val tmdbId = match.tmdbId ?: return null
        if (System.currentTimeMillis() - match.updatedAt >= POSITIVE_TTL_MS) return null
        return dao.getCache(keyOf(tmdbId, currentLang()))?.takeIf { it.isUsable() }
    }

    private suspend fun resolveMovieMetadata(movie: MovieEntity): MetadataCacheEntity? {
        if (!settings.metadataConfig().enabled) return null
        healNegativeMatchesOnce()

        val localKey = movieLocalKey(movie)
        val includeAdult = currentProfileAllowsAdult()
        val matchKey = maturityMatchKey(localKey, includeAdult)
        val lang = currentLang()
        val now = System.currentTimeMillis()
        // A Jellyfin title carries its own TMDB id, so it is never searched for by name — unless the
        // user typed a name to search with, which wins as it does for every other playlist.
        if (tv.own.owntv.core.jellyfin.isJellyfinCatalogItem(movie.streamUrl) && overrideStore.get(localKey) == null) {
            val id = dao.getMatch(matchKey)?.tmdbId
                ?: jellyfinTmdbId(movie.sourceId, movie.remoteId, matchKey, TYPE_MOVIE) ?: return null
            dao.getCache(cacheKey(id, lang))?.takeIf { it.isUsable() }?.let { return it }
            return fetchAndCache(id, lang, matchKey)
        }

        // 1. Consult the local→tmdb mapping (incl. negative cache) before hitting the network.
        dao.getMatch(matchKey)?.let { match ->
            val ttl = if (match.tmdbId == null) NEGATIVE_TTL_MS else POSITIVE_TTL_MS
            if (now - match.updatedAt < ttl) {
                val tmdbId = match.tmdbId ?: return null // fresh negative cache
                dao.getCache(cacheKey(tmdbId, lang))?.takeIf { it.isUsable() }?.let { return it }
                // Match known but cache row missing/evicted → re-fetch details below.
                return fetchAndCache(tmdbId, lang, matchKey, match.confidence)
            }
        }

        // 2. Build the search query: a user override wins over the auto-normalizer.
        val q = resolveQuery(
            localKey = localKey,
            sourceId = movie.sourceId,
            rawName = movie.name,
            providerYear = movie.year,
            canonicalTitle = movie.canonicalTitle,
            parsedYear = movie.parsedYear,
            normVersion = movie.normVersion,
        )
        if (q.query.isBlank()) return null

        return resolveWithProviderIdOrSearch(
            type = MetadataType.MOVIE,
            matchKey = matchKey,
            lang = lang,
            now = now,
            includeAdult = includeAdult,
            query = q,
            providerTmdbId = movie.providerTmdbId,
            providerOriginalTitle = movie.providerOriginalTitle,
        )
    }

    /**
     * Resolve TMDB metadata for a series (show-level). Same lazy resolve + cache + negative-cache as
     * [resolveMovie], but against TMDB's TV endpoints. Cache/match keyed with the "tv" type.
     */
    suspend fun resolveSeries(series: tv.own.owntv.core.database.entity.SeriesEntity): MetadataCacheEntity? {
        val result = resolveSeriesMetadata(series)
        persistResolvedImdbId(
            sourceId = series.sourceId,
            contentType = tv.own.owntv.core.model.MediaType.SERIES.name,
            streamId = series.remoteId?.takeIf(String::isNotBlank) ?: seriesLocalKey(series),
            tmdbId = result?.tmdbId ?: series.providerTmdbId,
            imdbId = result?.imdbId,
        )
        return result
    }

    private suspend fun resolveSeriesMetadata(series: tv.own.owntv.core.database.entity.SeriesEntity): MetadataCacheEntity? {
        if (!settings.metadataConfig().enabled) return null
        healNegativeMatchesOnce()

        val localKey = seriesLocalKey(series)
        val includeAdult = currentProfileAllowsAdult()
        val matchKey = maturityMatchKey(localKey, includeAdult)
        val lang = currentLang()
        val now = System.currentTimeMillis()
        if (sourceDao.getById(series.sourceId)?.type == tv.own.owntv.core.model.SourceType.JELLYFIN &&
            overrideStore.get(localKey) == null
        ) {
            val id = dao.getMatch(matchKey)?.tmdbId
                ?: jellyfinTmdbId(series.sourceId, series.remoteId, matchKey, TYPE_TV) ?: return null
            dao.getCache(tvCacheKey(id, lang))?.takeIf { it.isUsable() }?.let { return it }
            return fetchAndCacheTv(id, lang, null)
        }

        dao.getMatch(matchKey)?.let { match ->
            val ttl = if (match.tmdbId == null) NEGATIVE_TTL_MS else POSITIVE_TTL_MS
            if (now - match.updatedAt < ttl) {
                val tmdbId = match.tmdbId ?: return null
                dao.getCache(tvCacheKey(tmdbId, lang))?.takeIf { it.isUsable() }?.let { return it }
                return fetchAndCacheTv(tmdbId, lang, null)
            }
        }

        val q = resolveQuery(
            localKey = localKey,
            sourceId = series.sourceId,
            rawName = series.name,
            providerYear = series.year,
            canonicalTitle = series.canonicalTitle,
            parsedYear = series.parsedYear,
            normVersion = series.normVersion,
        )
        if (q.query.isBlank()) return null

        return resolveWithProviderIdOrSearch(
            type = MetadataType.TV,
            matchKey = matchKey,
            lang = lang,
            now = now,
            includeAdult = includeAdult,
            query = q,
            providerTmdbId = series.providerTmdbId,
            providerOriginalTitle = series.providerOriginalTitle,
        )
    }

    private suspend fun persistResolvedImdbId(
        sourceId: Long,
        contentType: String,
        streamId: String,
        tmdbId: Int?,
        imdbId: String?,
    ): Boolean {
        val numericImdbId = imdbId?.let(ImdbRatingsParser::parseImdbId)
        if (tmdbId == null && numericImdbId == null) return false
        val existing = dao.externalIds(sourceId, contentType, listOf(streamId)).firstOrNull()
        val idsChanged =
            (tmdbId != null && tmdbId != existing?.tmdbId) ||
                (numericImdbId != null && numericImdbId != existing?.imdbId)
        if (!idsChanged) return false
        dao.mergeExternalIds(
            listOf(
                MediaExternalIdEntity(
                    sourceId = sourceId,
                    contentType = contentType,
                    streamId = streamId,
                    tmdbId = tmdbId,
                    imdbId = numericImdbId,
                    updatedAt = System.currentTimeMillis(),
                ),
            ),
        )
        return true
    }

    private suspend fun resolveWithProviderIdOrSearch(
        type: MetadataType,
        matchKey: String,
        lang: String,
        now: Long,
        includeAdult: Boolean,
        query: ResolvedQuery,
        providerTmdbId: Int?,
        providerOriginalTitle: String?,
    ): MetadataCacheEntity? = ProviderTmdbIdResolver.resolveWithFallback(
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
        positiveTtlMs = POSITIVE_TTL_MS,
        isUsable = { it.isUsable() },
    ) { result ->
        if (type == MetadataType.TV) {
            fetchAndCacheTv(result.tmdbId, lang, result)
        } else {
            val confidence = dao.getMatch(matchKey)?.confidence ?: 1.0
            fetchAndCache(result.tmdbId, lang, matchKey, confidence, fallback = result)
        }
    }

    private data class KnownMetadataResolution(
        val cache: MetadataCacheEntity?,
        val matchChanged: Boolean,
    )

    /** Resolve a provider movie against the exact TMDB id already confirmed by Trending. */
    suspend fun resolveKnownMovie(movie: MovieEntity, tmdbId: Int): MetadataCacheEntity? {
        val resolved = resolveKnownMovieMetadata(movie, tmdbId)
        val externalIdsChanged = persistResolvedImdbId(
            movie.sourceId,
            tv.own.owntv.core.model.MediaType.MOVIE.name,
            movie.remoteId?.takeIf(String::isNotBlank) ?: movieLocalKey(movie),
            tmdbId,
            resolved.cache?.imdbId,
        )
        if (externalIdsChanged || resolved.matchChanged) {
            effectiveRatingScheduler.enqueueItem(tv.own.owntv.core.model.MediaType.MOVIE, movie.id)
        }
        return resolved.cache
    }

    private suspend fun resolveKnownMovieMetadata(movie: MovieEntity, tmdbId: Int): KnownMetadataResolution {
        if (!settings.metadataConfig().enabled) return KnownMetadataResolution(null, false)
        healNegativeMatchesOnce()
        val localKey = movieLocalKey(movie)
        val matchKey = maturityMatchKey(localKey, currentProfileAllowsAdult())
        val lang = currentLang()
        val now = System.currentTimeMillis()
        val matchChanged = dao.getMatch(matchKey)?.tmdbId != tmdbId
        dao.upsertMatch(MetadataMatchEntity(matchKey, TYPE_MOVIE, tmdbId, confidence = 1.0, updatedAt = now))
        dao.getCache(cacheKey(tmdbId, lang))?.let { cached ->
            if (now - cached.updatedAt < POSITIVE_TTL_MS && cached.isUsable()) {
                return KnownMetadataResolution(cached, matchChanged)
            }
        }
        return KnownMetadataResolution(fetchAndCache(tmdbId, lang, matchKey, confidence = 1.0), matchChanged)
    }

    /** Series counterpart to [resolveKnownMovie], using the exact Trending TV id. */
    suspend fun resolveKnownSeries(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        tmdbId: Int,
    ): MetadataCacheEntity? {
        val resolved = resolveKnownSeriesMetadata(series, tmdbId)
        val externalIdsChanged = persistResolvedImdbId(
            series.sourceId,
            tv.own.owntv.core.model.MediaType.SERIES.name,
            series.remoteId?.takeIf(String::isNotBlank) ?: seriesLocalKey(series),
            tmdbId,
            resolved.cache?.imdbId,
        )
        if (externalIdsChanged || resolved.matchChanged) {
            effectiveRatingScheduler.enqueueItem(tv.own.owntv.core.model.MediaType.SERIES, series.id)
        }
        return resolved.cache
    }

    private suspend fun resolveKnownSeriesMetadata(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        tmdbId: Int,
    ): KnownMetadataResolution {
        if (!settings.metadataConfig().enabled) return KnownMetadataResolution(null, false)
        healNegativeMatchesOnce()
        val localKey = seriesLocalKey(series)
        val matchKey = maturityMatchKey(localKey, currentProfileAllowsAdult())
        val lang = currentLang()
        val now = System.currentTimeMillis()
        val matchChanged = dao.getMatch(matchKey)?.tmdbId != tmdbId
        dao.upsertMatch(MetadataMatchEntity(matchKey, TYPE_TV, tmdbId, confidence = 1.0, updatedAt = now))
        dao.getCache(tvCacheKey(tmdbId, lang))?.let { cached ->
            if (now - cached.updatedAt < POSITIVE_TTL_MS && cached.isUsable()) {
                return KnownMetadataResolution(cached, matchChanged)
            }
        }
        return KnownMetadataResolution(fetchAndCacheTv(tmdbId, lang, fallback = null), matchChanged)
    }

    private suspend fun fetchAndCacheTv(
        tmdbId: Int,
        lang: String,
        fallback: MetadataSearchResult?,
        force: Boolean = false,
    ): MetadataCacheEntity? {
        val now = System.currentTimeMillis()
        // Details are keyed by TMDB id, not by the local item, so a second playlist entry for the same
        // show already has them. IPTV catalogs list the same show in several categories routinely, and
        // without this each duplicate paid for an identical download. Still bypassed for a row that is
        // not usable, so the legacy-cast refresh keeps working.
        val existing = dao.getCache(tvCacheKey(tmdbId, lang))
        if (!force && existing != null && now - existing.updatedAt < POSITIVE_TTL_MS && existing.isUsable()) {
            return existing
        }
        val originalLangHint = fallback?.originalLanguage ?: existing?.originalLanguage
        val details = provider.tvDetails(tmdbId, originalLangHint)
        val entity = when {
            details != null -> MetadataCacheEntity(
                key = tvCacheKey(tmdbId, lang), tmdbId = tmdbId, imdbId = details.imdbId, type = TYPE_TV,
                title = details.title, year = details.year ?: fallback?.year,
                overview = details.overview ?: fallback?.overview,
                posterPath = details.posterPath ?: fallback?.posterPath,
                backdropPath = details.backdropPath, rating = details.rating,
                genresJson = details.genres.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() },
                castJson = details.cast.takeIf { it.isNotEmpty() }?.let { MetadataCast.serialize(it) },
                trailerKey = details.trailerKey,
                logoPath = details.logoPath,
                originalLanguage = details.originalLanguage,
                updatedAt = now,
                runtimeMin = details.runtimeMin,
                seasonCount = details.seasonCount,
                certification = details.certification ?: NO_CERTIFICATION,
                voteCount = details.voteCount,
            )
            fallback != null -> MetadataCacheEntity(
                key = tvCacheKey(tmdbId, lang), tmdbId = tmdbId, imdbId = null, type = TYPE_TV,
                title = fallback.title, year = fallback.year, overview = fallback.overview,
                posterPath = fallback.posterPath, backdropPath = null, rating = null,
                genresJson = null, castJson = null, trailerKey = null, logoPath = null,
                originalLanguage = fallback.originalLanguage, updatedAt = now,
            )
            else -> return existing
        }
        dao.upsertCache(entity)
        return entity
    }

    /**
     * Cached details for a TMDB id the caller has ALREADY resolved — Now Trending confirms the id while
     * matching, so no search is needed. A hit inside [POSITIVE_TTL_MS] costs nothing, which is the point:
     * a Trending rebuild and the Home detail path ([resolveKnownMovie] / [resolveKnownSeries]) now share
     * one copy of the payload instead of each downloading it.
     *
     * [allowNetwork] false means cache or nothing. Now Trending re-matches on every sync but only
     * downloads on its own multi-day schedule, and a cold cache (a metadata language change wipes it)
     * would otherwise turn one of those free rebuilds into ten detail calls per playlist.
     *
     * Writes no `metadata_match` row — the caller owns the local item → tmdbId link. Returns null for
     * [MetadataType.EPISODE] (use [resolveEpisode]) and when the fetch fails with nothing cached.
     */
    suspend fun cachedDetails(tmdbId: Int, type: MetadataType, allowNetwork: Boolean): MetadataCacheEntity? {
        if (tmdbId <= 0) return null
        val lang = currentLang()
        val key = when (type) {
            MetadataType.MOVIE -> cacheKey(tmdbId, lang)
            MetadataType.TV -> tvCacheKey(tmdbId, lang)
            MetadataType.EPISODE -> return null
        }
        dao.getCache(key)?.let {
            if (System.currentTimeMillis() - it.updatedAt < POSITIVE_TTL_MS && it.isUsable()) return it
        }
        if (!allowNetwork) return null
        return when (type) {
            MetadataType.MOVIE -> fetchAndCache(tmdbId, lang)
            MetadataType.TV -> fetchAndCacheTv(tmdbId, lang, fallback = null)
            MetadataType.EPISODE -> null
        }
    }

    /**
     * TMDB's original language (ISO 639-1) of a film or show, for the "Original language" audio choice
     * null when enrichment is off, the title has no match, or TMDB could not be reached.
     *
     * A row cached before v45 has no language yet, so its details are fetched again — once, now that
     * the title is being played, rather than for the whole cache (the Worker's quota is shared).
     */
    suspend fun originalLanguageOfMovie(movie: MovieEntity): String? {
        val row = resolveMovie(movie) ?: return null
        return row.originalLanguage
            ?: fetchAndCache(row.tmdbId, currentLang(), force = true)?.originalLanguage
    }

    /** Series counterpart to [originalLanguageOfMovie]; every episode plays in the show's language. */
    suspend fun originalLanguageOfSeries(series: tv.own.owntv.core.database.entity.SeriesEntity): String? {
        val row = resolveSeries(series) ?: return null
        return row.originalLanguage
            ?: fetchAndCacheTv(row.tmdbId, currentLang(), fallback = null, force = true)?.originalLanguage
    }

    /**
     * Fetches [row]'s details again when they are incomplete ([needsDetailsFetch]): stored without runtime,
     * age rating and vote count, or, [withTrailers], with trailer keys cached before their languages were.
     * One request brings all of it. Returns the new row, or null when nothing was needed or the fetch failed
     * (nothing is written then). TMDB's "none" is an answer: no age rating is stored as checked-none and the
     * vote count as 0, so a title without them is never asked again. When TMDB now lists no trailer the old
     * keys stay, marked as having no known language. Callers that ask on every open keep it to once per
     * title (see `MonoDetailsEnricher`).
     */
    suspend fun completeDetails(row: MetadataCacheEntity, withTrailers: Boolean): MetadataCacheEntity? {
        if (!needsDetailsFetch(row, withTrailers)) return null
        val lang = currentLang()
        val fresh = when (row.type) {
            TYPE_MOVIE -> fetchAndCache(row.tmdbId, lang, force = true)
            TYPE_TV -> fetchAndCacheTv(row.tmdbId, lang, fallback = null, force = true)
            else -> null
        } ?: return null
        // A failed fetch hands back the stored row unchanged.
        if (needsDetailsFetch(fresh, withTrailers)) return null
        val oldKeys = row.trailerKey
        if (fresh.trailerKey != null || oldKeys == null) return fresh
        val kept = fresh.copy(trailerKey = tv.own.owntv.core.home.mono.TrailerLanguages.markUntaggedAsNoLanguage(oldKeys))
        dao.upsertCache(kept)
        return kept
    }

    /**
     * Resolve per-episode TMDB metadata (still, plot, air date, rating). First resolves the show
     * (cached) to get its TMDB id, then makes sure the whole season is cached. Returns null when
     * enrichment is off, the show has no match, or that episode isn't on TMDB.
     */
    suspend fun resolveEpisode(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        episode: tv.own.owntv.core.database.entity.EpisodeEntity,
    ): MetadataCacheEntity? = withContext(Dispatchers.IO) {
        if (!settings.metadataConfig().enabled) return@withContext null
        // Off the main thread: this runs on every episode focus, and resuming a coroutine on a main
        // thread that is busy laying out an episode grid added ~100 ms per database round trip. The
        // queries were never slow — waiting to be resumed was.
        val show = resolveSeries(series) ?: return@withContext null // no show match → no episode lookup
        val lang = currentLang()
        ensureSeasonBundle(show.tmdbId, episode.seasonNumber, lang)
        dao.getCache(episodeCacheKey(show.tmdbId, episode.seasonNumber, episode.episodeNumber, lang))
    }

    /**
     * Guarantee this season's episodes are cached, fetching the season — and the next few, since they
     * ride along free — in ONE request when they are not.
     *
     * The season marker, not the presence of any single episode row, is the authority on whether the
     * work has been done. Older builds cached episodes one at a time, so a user who scrolled episode 3
     * in the list has exactly one row: keying off "is this episode cached" would leave the rest of the
     * grid permanently empty for them. Keying off the marker heals those installs on first open.
     *
     * A transport failure writes no marker, so it retries next time rather than caching the failure.
     */
    private suspend fun ensureSeasonBundle(tvId: Int, season: Int, lang: String) = seasonFetchLock.withLock {
        val now = System.currentTimeMillis()
        // Re-checked INSIDE the lock: a caller that queued behind the fetch must see its result.
        dao.getCache(seasonMarkerKey(tvId, season, lang))?.let {
            if (now - it.updatedAt < POSITIVE_TTL_MS) return@withLock
        }
        // Aligned to fixed blocks (0-9, 10-19, …) rather than starting at the season asked for, so every
        // install requesting anything in the same block builds the IDENTICAL URL. The Worker caches by
        // URL, so alignment is what lets one user's fetch serve everyone else's; a window starting
        // wherever the user happened to open would splinter the edge cache into near-duplicate entries.
        // Blocks start at 0, which also means opening season 1 pulls the specials along with it.
        // Over-requesting is safe: seasons that do not exist come back absent, not as an error.
        val blockStart = (season / TmdbProvider.MAX_BUNDLED_SEASONS) * TmdbProvider.MAX_BUNDLED_SEASONS
        val window = (blockStart until blockStart + TmdbProvider.MAX_BUNDLED_SEASONS).toList()
        val bundle = provider.tvSeasonBundle(tvId, window) ?: return@withLock

        // One transaction for the whole season, not ~60 separate inserts.
        val rows = bundle.map { item ->
            val d = item.details
            MetadataCacheEntity(
                key = episodeCacheKey(tvId, item.seasonNumber, item.episodeNumber, lang),
                tmdbId = tvId, imdbId = null, type = TYPE_EPISODE,
                // Blank is fine: every screen falls back to the provider's own episode title.
                title = d.name?.takeIf { it.isNotBlank() } ?: "",
                year = d.airDate?.take(4)?.toIntOrNull(),
                // The whole day, not just its year: on a show with a thousand episodes the year is
                // shared by hundreds of them and settles nothing.
                airDate = d.airDate,
                overview = d.overview,
                posterPath = d.stillPath, // 16:9 still, rendered via MetadataImages.backdrop sizing
                backdropPath = d.stillPath,
                rating = d.rating,
                genresJson = null, castJson = null, trailerKey = null, updatedAt = now,
                logoPath = null,
            )
        }
        // Mark every season ASKED for, not just those that came back — an absent season is a real answer
        // ("does not exist") and must not be re-requested on the next episode focus.
        val markers = window.map { s ->
            MetadataCacheEntity(
                key = seasonMarkerKey(tvId, s, lang), tmdbId = tvId, imdbId = null,
                type = TYPE_SEASON_MARKER, title = "", year = null, overview = null,
                posterPath = null, backdropPath = null, rating = null, genresJson = null,
                castJson = null, trailerKey = null, updatedAt = now, logoPath = null,
            )
        }
        dao.upsertCaches(rows + markers)
    }

    /**
     * Cache-only counterpart to [resolveSeasonEpisodes]: what is already known, with no network and no
     * waiting. The grid shows this the instant a season is selected, so switching back to a season you
     * have already viewed is immediate instead of blanking while a dwell timer runs.
     *
     * Reads the match id straight from the DAO rather than via [resolveSeries], which may go to network.
     */
    suspend fun cachedSeasonEpisodes(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        episodes: List<tv.own.owntv.core.database.entity.EpisodeEntity>,
    ): Map<Long, MetadataCacheEntity> = withContext(Dispatchers.IO) {
        val cfg = settings.metadataConfig() // read once; each call is a DataStore round trip
        if (!cfg.enabled || episodes.isEmpty()) return@withContext emptyMap()
        val pid = settings.activeProfileIdNow()
        val allowsAdult = profileAllowsAdultMetadata(profileDao.getById(pid)?.isKids)
        val matchKey = maturityMatchKey(seriesLocalKey(series), allowsAdult)
        val tvId = dao.getMatch(matchKey)?.tmdbId ?: return@withContext emptyMap()
        episodesByCacheKey(tvId, episodes, cfg.resolvedLanguage)
    }

    /**
     * Poster URLs already held in the cache for a page of movies, keyed by LOCAL movie id. Cache-only:
     * no network, no search, no negative-cache write — a title nothing is known about is simply absent.
     *
     * Providers ship plenty of items with no artwork at all, and those tiles show a placeholder even
     * after the detail pane has resolved and cached a TMDB poster for the very same title. This is what
     * lets the grid reuse that. It is a lookup, not a resolve, so it never costs TMDB quota.
     */
    suspend fun cachedMoviePosters(movies: List<MovieEntity>): Map<Long, String> =
        cachedPosters(movies.map { it.id to movieLocalKey(it) }, tv = false)

    /** Series counterpart to [cachedMoviePosters], against the `tv` cache keys. */
    suspend fun cachedSeriesPosters(
        series: List<tv.own.owntv.core.database.entity.SeriesEntity>,
    ): Map<Long, String> = cachedPosters(series.map { it.id to seriesLocalKey(it) }, tv = true)

    /** Cached TMDB backdrop + logo URLs for movies, keyed by LOCAL movie id (cache-only, no network). */
    suspend fun cachedMovieArtwork(movies: List<MovieEntity>): Map<Long, CachedArtwork> =
        cachedArtwork(movies.map { it.id to movieLocalKey(it) }, tv = false)

    /** Series counterpart to [cachedMovieArtwork], against the `tv` cache keys. */
    suspend fun cachedSeriesArtwork(
        series: List<tv.own.owntv.core.database.entity.SeriesEntity>,
    ): Map<Long, CachedArtwork> = cachedArtwork(series.map { it.id to seriesLocalKey(it) }, tv = true)

    private suspend fun cachedPosters(items: List<Pair<Long, String>>, tv: Boolean): Map<Long, String> =
        cachedRows(items, tv).mapNotNull { (id, row) ->
            MetadataImages.poster(row.posterPath)?.let { id to it }
        }.toMap()

    private suspend fun cachedArtwork(items: List<Pair<Long, String>>, tv: Boolean): Map<Long, CachedArtwork> =
        cachedRows(items, tv).mapNotNull { (id, row) -> row.toCachedArtwork()?.let { id to it } }.toMap()

    private suspend fun cachedRows(
        items: List<Pair<Long, String>>,
        tv: Boolean,
    ): Map<Long, MetadataCacheEntity> = withContext(Dispatchers.IO) {
        val cfg = settings.metadataConfig() // read once; each call is a DataStore round trip
        if (!cfg.enabled || items.isEmpty()) return@withContext emptyMap()
        val pid = settings.activeProfileIdNow()
        val allowsAdult = profileAllowsAdultMetadata(profileDao.getById(pid)?.isKids)
        // Several local rows can share one TMDB id — the same film listed once per quality by the same
        // provider, which is exactly the case that makes a run of blank tiles — so ids are a list.
        val matchKeyToIds = items.groupBy({ maturityMatchKey(it.second, allowsAdult) }, { it.first })
        val cacheKeyToIds = dao.getMatches(matchKeyToIds.keys.toList())
            .mapNotNull { m -> m.tmdbId?.let { id -> m.localKey to (if (tv) tvCacheKey(id, cfg.resolvedLanguage) else cacheKey(id, cfg.resolvedLanguage)) } }
            .groupBy({ it.second }, { it.first })
            .mapValues { (_, localKeys) -> localKeys.flatMap { matchKeyToIds[it].orEmpty() } }
        if (cacheKeyToIds.isEmpty()) return@withContext emptyMap()
        dao.getCaches(cacheKeyToIds.keys.toList())
            .flatMap { row -> cacheKeyToIds[row.key].orEmpty().map { it to row } }
            .toMap()
    }

    /** One batched query for a season's rows, mapped back onto the local episode ids the UI keys by. */
    private suspend fun episodesByCacheKey(
        tvId: Int,
        episodes: List<tv.own.owntv.core.database.entity.EpisodeEntity>,
        lang: String,
    ): Map<Long, MetadataCacheEntity> {
        val keyToEpisodeId = episodes.associate { episodeCacheKey(tvId, it.seasonNumber, it.episodeNumber, lang) to it.id }
        return dao.getCaches(keyToEpisodeId.keys.toList())
            .mapNotNull { row -> keyToEpisodeId[row.key]?.let { it to row } }
            .toMap()
    }

    /**
     * Cached TMDB rows for a whole season, keyed by LOCAL episode id — what the episode grid needs,
     * since every tile is on screen at once rather than one focused row.
     *
     * Costs at most ONE network request: resolving the first episode pulls the season bundle that
     * covers all the rest, and every other lookup here is a cache read. Returns whatever is known,
     * so a show TMDB has never heard of yields an empty map rather than failing.
     */
    suspend fun resolveSeasonEpisodes(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        episodes: List<tv.own.owntv.core.database.entity.EpisodeEntity>,
    ): Map<Long, MetadataCacheEntity> = withContext(Dispatchers.IO) {
        if (!settings.metadataConfig().enabled || episodes.isEmpty()) return@withContext emptyMap()
        val show = resolveSeries(series) ?: return@withContext emptyMap()
        val lang = currentLang()
        // Straight to the bundle rather than via resolveEpisode, which would resolve the show a second time.
        ensureSeasonBundle(show.tmdbId, episodes.first().seasonNumber, lang)
        episodesByCacheKey(show.tmdbId, episodes, lang)
    }

    /**
     * Drop every cached TMDB detail row so the next resolve re-fetches. Used when the metadata language
     * changes: cached rows hold language-specific text (overview, genres, title) but the cache key is only
     * `<type>:<tmdbId>`, so without this users would keep seeing the old language until the 60-day TTL.
     *
     * Deliberately leaves POSITIVE `metadata_match` rows intact — a title→tmdbId match is
     * language-independent, and keeping it avoids re-running a search for every item in a ~220k catalog.
     * Negative rows do go: a miss can be an artefact of the language the search ran under, and leaving it
     * meant a bad language choice kept metadata (and the OpenSubtitles tmdb_id lookup) dead for 7 days
     * even after the user switched back.
     */
    /**
     * One-shot drop of the "no match" rows written by an older matcher generation. Installs that ran
     * with a non-English metadata language cached a miss for every title they opened (the search hit's
     * title came back translated and scored ~0), and those rows outlive both the language change and the
     * app upgrade — so without this the fix wouldn't reach the affected users for 7 days.
     *
     * Deliberately lazy: it rides the first detail-screen resolve, never cold start, and only the cheap
     * negative rows go. Failures are swallowed and simply re-tried on the next resolve.
     */
    private suspend fun healNegativeMatchesOnce() {
        if (!healNeeded.get()) return
        runCatching {
            if (settings.metadataMatchHealVersion() < MATCH_HEURISTICS_VERSION) {
                dao.clearNegativeMatches()
                settings.setMetadataMatchHealVersion(MATCH_HEURISTICS_VERSION)
            }
            if (settings.metadataLogoHealVersion() < LOGO_HEAL_VERSION) {
                dao.clearNonEnglishMissingLogoCache()
                settings.setMetadataLogoHealVersion(LOGO_HEAL_VERSION)
            }
        }.onSuccess { healNeeded.set(false) }
            .onFailure { Log.w(TAG, "negative-match heal failed: ${it.message}") }
    }

    /**
     * Called when the metadata language changes.
     *
     * Deliberately does NOT wipe the details cache any more. Cache keys now carry the language
     * ([cacheKey]), so rows for the old language stop being read on their own and age out — the new
     * language simply misses and fetches. The old `dao.clearCache()` here was the direct cause of a
     * traffic spike on every language change: it re-downloaded details for every title the user had
     * ever opened, with no search calls, because the positive matches were (correctly) kept.
     *
     * Negative matches still go: a miss can be an artefact of the language the search ran under, and
     * leaving them meant a bad language choice kept metadata dead for 7 days even after switching back.
     */
    suspend fun clearCacheForLanguageChange() {
        dao.clearNegativeMatches()
    }

    /**
     * Clear a movie's TMDB match (negative OR positive) and its cached details so the next [resolveMovie]
     * re-searches from scratch (manual "Refetch TMDB details"). Does NOT resolve; the caller
     * re-triggers [resolveMovie] afterwards.
     */
    /**
     * Asks the Jellyfin server again for a title's TMDB id — after "Refetch details" cleared the match
     * the sync wrote — and stores it as that match. Null when the server lists none or is unreachable.
     */
    private suspend fun jellyfinTmdbId(sourceId: Long, remoteId: String?, matchKey: String, type: String): Int? {
        val source = sourceDao.getById(sourceId) ?: return null
        val item = remoteId ?: return null
        val tmdb = try {
            jellyfin.itemsByIds(source, listOf(item)).firstOrNull()?.tmdbId
        } catch (_: java.io.IOException) {
            return null
        } ?: return null
        dao.upsertMatch(MetadataMatchEntity(matchKey, type, tmdbId = tmdb, confidence = 1.0, updatedAt = System.currentTimeMillis()))
        return tmdb
    }

    suspend fun clearMovie(movie: MovieEntity) {
        val localKey = movieLocalKey(movie)
        val lang = currentLang()
        val matchKeys = listOf(localKey, maturityMatchKey(localKey, includeAdult = false))
        matchKeys.mapNotNull { dao.getMatch(it)?.tmdbId }.distinct().forEach {
            dao.deleteCache(cacheKey(it, lang))
            if (lang.isNotBlank()) dao.deleteCache(cacheKey(it)) // pre-language row
        }
        matchKeys.forEach { dao.deleteMatch(it) }
    }

    /**
     * Clear a series' match + cached show details. Per-episode cache rows for the old tmdbId
     * are left in place — they're orphaned but harmless (episode resolve looks them up by tmdbId, so stale
     * rows under an old id are simply never read). Caller re-triggers [resolveSeries].
     */
    suspend fun clearSeries(series: tv.own.owntv.core.database.entity.SeriesEntity) {
        val localKey = seriesLocalKey(series)
        val lang = currentLang()
        val matchKeys = listOf(localKey, maturityMatchKey(localKey, includeAdult = false))
        matchKeys.mapNotNull { dao.getMatch(it)?.tmdbId }.distinct().forEach {
            dao.deleteCache(tvCacheKey(it, lang))
            if (lang.isNotBlank()) dao.deleteCache(tvCacheKey(it)) // pre-language row
        }
        matchKeys.forEach { dao.deleteMatch(it) }
    }

    /**
     * Clear an episode's cache AND its show's match + show cache. Episodes inherit the show's
     * match, so an episode whose show was negative-cached can only recover by clearing the show match too.
     * Caller re-triggers [resolveEpisode].
     */
    suspend fun clearEpisode(
        series: tv.own.owntv.core.database.entity.SeriesEntity,
        episode: tv.own.owntv.core.database.entity.EpisodeEntity,
    ) {
        val localKey = seriesLocalKey(series)
        val lang = currentLang()
        val matchKeys = listOf(localKey, maturityMatchKey(localKey, includeAdult = false))
        matchKeys.mapNotNull { dao.getMatch(it)?.tmdbId }.distinct().forEach { tid ->
            dao.deleteCache(tvCacheKey(tid, lang)) // show details
            dao.deleteCache(episodeCacheKey(tid, episode.seasonNumber, episode.episodeNumber, lang))
            // The marker outlives the row it guards, so a refresh would otherwise be refused as
            // "already fetched, TMDB has nothing" and never hit the network again.
            dao.deleteCache(seasonMarkerKey(tid, episode.seasonNumber, lang))
            if (lang.isNotBlank()) { // pre-language rows
                dao.deleteCache(tvCacheKey(tid))
                dao.deleteCache(episodeCacheKey(tid, episode.seasonNumber, episode.episodeNumber))
                dao.deleteCache(seasonMarkerKey(tid, episode.seasonNumber))
            }
        }
        matchKeys.forEach { dao.deleteMatch(it) } // show match (negative OR positive)
    }

    // --- TMDB name overrides ---
    // Stored in DataStore (no Room schema change) and keyed by the same stable local key as matching, so
    // they survive re-sync. Setting/clearing also drops the cached match+details so the next resolve
    // re-searches under the new query (caller bumps the meta-refresh tick to trigger it).

    /** The saved override for this movie, if any (used to prefill the dialog). */
    suspend fun movieOverride(movie: MovieEntity): TmdbOverride? = overrideStore.get(movieLocalKey(movie))

    /** The saved override for this series, if any. */
    suspend fun seriesOverride(series: tv.own.owntv.core.database.entity.SeriesEntity): TmdbOverride? =
        overrideStore.get(seriesLocalKey(series))

    /** Save a movie's override and drop its cached match so the next resolve uses the new query. */
    suspend fun setMovieOverride(movie: MovieEntity, title: String, year: Int?) {
        overrideStore.set(movieLocalKey(movie), title, year)
        clearMovie(movie)
    }

    /** Save a series' override and drop its cached match so the next resolve uses the new query. */
    suspend fun setSeriesOverride(series: tv.own.owntv.core.database.entity.SeriesEntity, title: String, year: Int?) {
        overrideStore.set(seriesLocalKey(series), title, year)
        clearSeries(series)
    }

    /** Remove a movie's override and drop its cached match so the next resolve re-normalizes the provider title. */
    suspend fun clearMovieOverride(movie: MovieEntity) {
        overrideStore.clear(movieLocalKey(movie))
        clearMovie(movie)
    }

    /** Remove a series' override and drop its cached match so the next resolve re-normalizes the provider title. */
    suspend fun clearSeriesOverride(series: tv.own.owntv.core.database.entity.SeriesEntity) {
        overrideStore.clear(seriesLocalKey(series))
        clearSeries(series)
    }

    /**
     * Build the TMDB search query + year for [localKey]: user override wins, else stored
     * [canonicalTitle] when built at the current [ProviderCatalogMetadataParser.NORM_VERSION], else
     * fallback normalization using per-playlist detected colon prefixes.
     */
    private suspend fun resolveQuery(
        localKey: String,
        sourceId: Long,
        rawName: String,
        providerYear: Int?,
        canonicalTitle: String,
        parsedYear: Int?,
        normVersion: Int,
    ): ResolvedQuery = resolveQuery(
        localKey = localKey,
        sourceId = sourceId,
        rawName = rawName,
        providerYear = providerYear,
        canonicalTitle = canonicalTitle,
        parsedYear = parsedYear,
        normVersion = normVersion,
        lookupOverride = overrideStore::get,
        colonPrefixStore = colonPrefixStore,
        normStore = normStore,
        prefixDetectLock = prefixDetectLock,
    )

    /** Fetch full details for [tmdbId] and cache them; falls back to the search hit if details fail. */
    private suspend fun fetchAndCache(
        tmdbId: Int,
        lang: String,
        localKey: String = cacheKey(tmdbId, lang),
        confidence: Double = 1.0,
        fallback: MetadataSearchResult? = null,
        force: Boolean = false,
    ): MetadataCacheEntity? {
        val now = System.currentTimeMillis()
        // Same as fetchAndCacheTv: two local entries for one film share its TMDB details.
        val existing = dao.getCache(cacheKey(tmdbId, lang))
        if (!force && existing != null && now - existing.updatedAt < POSITIVE_TTL_MS && existing.isUsable()) {
            return existing
        }
        val originalLangHint = fallback?.originalLanguage ?: existing?.originalLanguage
        val details = provider.movieDetails(tmdbId, originalLangHint)
        val entity = when {
            details != null -> MetadataCacheEntity(
                key = cacheKey(tmdbId, lang),
                tmdbId = tmdbId,
                imdbId = details.imdbId,
                type = TYPE_MOVIE,
                title = details.title,
                year = details.year ?: fallback?.year,
                overview = details.overview ?: fallback?.overview,
                posterPath = details.posterPath ?: fallback?.posterPath,
                backdropPath = details.backdropPath,
                rating = details.rating,
                genresJson = details.genres.takeIf { it.isNotEmpty() }?.let { JSONArray(it).toString() },
                castJson = details.cast.takeIf { it.isNotEmpty() }?.let { MetadataCast.serialize(it) },
                trailerKey = details.trailerKey,
                logoPath = details.logoPath,
                originalLanguage = details.originalLanguage,
                updatedAt = now,
                runtimeMin = details.runtimeMin,
                seasonCount = details.seasonCount,
                certification = details.certification ?: NO_CERTIFICATION,
                voteCount = details.voteCount,
            )
            fallback != null -> MetadataCacheEntity(
                key = cacheKey(tmdbId, lang), tmdbId = tmdbId, imdbId = null, type = TYPE_MOVIE,
                title = fallback.title, year = fallback.year, overview = fallback.overview,
                posterPath = fallback.posterPath, backdropPath = null, rating = null,
                genresJson = null, castJson = null, trailerKey = null, logoPath = null,
                originalLanguage = fallback.originalLanguage, updatedAt = now,
            )
            else -> return existing // nothing to write; return existing if any
        }
        dao.upsertCache(entity)
        return entity
    }

    internal data class Scored(val result: MetadataSearchResult, val score: Double)

    internal data class ResolvedQuery(val query: String, val year: Int?, val isOverride: Boolean)

    internal sealed interface SearchOutcome {
        data object TransportFailure : SearchOutcome
        data class Resolved(val best: Scored?) : SearchOutcome
    }

    companion object {
        private const val TAG = "MetadataRepository"
        private const val TYPE_MOVIE = "movie"
        private const val TYPE_TV = "tv"
        private const val TYPE_EPISODE = "episode"

        /**
         * A film or show row stored without its vote count lacks runtime and age rating as well (they are
         * written together); [withTrailers], one whose trailer keys carry no language counts too.
         */
        fun needsDetailsFetch(row: MetadataCacheEntity, withTrailers: Boolean): Boolean =
            (row.type == TYPE_MOVIE || row.type == TYPE_TV) &&
                (row.voteCount == null || (withTrailers && tv.own.owntv.core.home.mono.TrailerLanguages.isLegacy(row.trailerKey)))

        /** Not real metadata — a "this season has been fetched" flag, so a season TMDB does not have
         *  (or an episode it is missing) cannot re-trigger the bundle on every focus. */
        private const val TYPE_SEASON_MARKER = "season_fetched"

        /**
         * Bump when a matcher change makes previously cached misses wrong — existing installs then drop
         * their negative rows once ([healNegativeMatchesOnce]). 1 = scoring against `original_title`;
         * 2 = a trailing " - CAM" (and kin) stripped from the search title; 3 = hyphenated provider
         * tags + en-US fallback search + translations overview fallback;
         * 4 = Task 24b: title rules (years, colon tags, `IT`, Arabic/Turkish/German tags) and the scorer's
         * whole-word match, so misses such as "Origins" (from "NCIS: Origins") are searched again.
         * 5 = Task 24b-fix-1: per-playlist statistical colon prefix stripping, so prior `NF:`/`AMZ:` misses retry.
         * 6 = Task 24b-fix-3: mixed-script (bilingual) TMDB retry fallback, so prior bilingual misses retry.
         * 7 = Task 24b-fix-5: Arabic hamza TMDB retry fallback, so prior hamza-less Arabic misses retry.
         * 8 = Task 24b-fix-5b: pure algorithmic 2-stage Arabic TMDB fallback (anchor-token + orthographic substitution), so v7 misses retry.
         * 9 = Task 24d: validated providerTmdbId direct lookup, so prior misses carrying a valid providerTmdbId retry.
         * 10 = Task 24d-fix: TMDB translations titles + guarded head-title cross-validation fallback, so prior subtitle-mismatch misses retry.
         * 11 = the look-alikes of "|" ([BarLookalikes]) end a tag, so misses searched with their prefix retry.
         */
        internal const val MATCH_HEURISTICS_VERSION = 11
        private const val LOGO_HEAL_VERSION = 1

        internal suspend fun resolveColonPrefixes(
            sourceId: Long,
            colonPrefixStore: ColonPrefixStore,
            normStore: NormRebuildStore,
            lock: kotlinx.coroutines.sync.Mutex,
        ): Set<String> {
            colonPrefixStore.getOrNull(sourceId)?.let { return it }
            return lock.withLock {
                colonPrefixStore.getOrNull(sourceId)?.let { return@withLock it }
                val detected = normStore.detectColonPrefixes(sourceId)
                colonPrefixStore.set(sourceId, detected)
                detected
            }
        }

        internal suspend fun resolveQuery(
            localKey: String,
            sourceId: Long,
            rawName: String,
            providerYear: Int?,
            canonicalTitle: String,
            parsedYear: Int?,
            normVersion: Int,
            lookupOverride: suspend (String) -> TmdbOverride?,
            colonPrefixStore: ColonPrefixStore,
            normStore: NormRebuildStore,
            prefixDetectLock: kotlinx.coroutines.sync.Mutex = kotlinx.coroutines.sync.Mutex(),
        ): ResolvedQuery {
            lookupOverride(localKey)?.let {
                return ResolvedQuery(it.title, it.year ?: providerYear, isOverride = true)
            }
            if (normVersion >= ProviderCatalogMetadataParser.NORM_VERSION && canonicalTitle.isNotBlank()) {
                return ResolvedQuery(canonicalTitle, providerYear ?: parsedYear, isOverride = false)
            }
            val extraColonTags = resolveColonPrefixes(sourceId, colonPrefixStore, normStore, prefixDetectLock)
            val norm = TitleNormalizer.normalize(rawName, providerYear, extraColonTags = extraColonTags)
            return ResolvedQuery(norm.query, providerYear ?: norm.year, isOverride = false)
        }

        internal fun needsEnglishFallbackSearch(lang: String): Boolean =
            MetadataSearchResolver.needsEnglishFallbackSearch(lang)

        internal fun pickBest(query: String, year: Int?, hits: List<MetadataSearchResult>): Scored? =
            MetadataSearchResolver.pickBest(query, year, hits)

        /**
         * Runs the primary search, `en-US` fallback for non-English locales, colon-prefix retry
         * fallback when a rare leading provider tag survived statistical stripping, and
         * mixed-script (bilingual) fallback on misses.
         */
        internal suspend fun resolveSearchMatch(
            query: String,
            year: Int?,
            isOverride: Boolean,
            lang: String,
            search: suspend (query: String, languageOverride: String?) -> List<MetadataSearchResult>?,
        ): SearchOutcome = MetadataSearchResolver.resolve(query, year, isOverride, lang, search)

        /**
         * Focus debounce for on-demand metadata resolves, shared by the movie / series / episode panes.
         *
         * 700 ms rather than the original 350: at 350 ms a sustained D-pad scroll fired a lookup for
         * almost every card it passed over, which made browsing the single largest source of metadata
         * traffic. At 700 ms a scroll costs nothing and only settling on a title resolves it.
         *
         * It is the wait before the network. What is stored already ([storedDetails]) is read earlier.
         */
        const val FOCUS_DEBOUNCE_MS = 700L
        private const val IMDB_RATING_QUERY_BATCH_SIZE = 400

        // 180 days, not 60: TMDB details for a released title barely change, and a shorter TTL just buys
        // a re-download of identical JSON. Negative stays at 7 days — a miss is worth retrying sooner.
        private const val POSITIVE_TTL_MS = 180L * 24 * 3600 * 1000 // 180 days
        private const val NEGATIVE_TTL_MS = 7L * 24 * 3600 * 1000   // 7 days

        /** Stable, re-sync-proof local key (mirrors CustomizeKeys): sourceId + remoteId, or name fallback. */
        fun movieLocalKey(movie: MovieEntity): String = "$TYPE_MOVIE:${movie.sourceId}:${movie.remoteId ?: movie.name}"

        /**
         * Cache keys carry the metadata language.
         *
         * Cached rows hold language-specific text (title, overview, genres), so the key must distinguish
         * them — otherwise switching language means either showing stale text or wiping the whole cache.
         * Wiping is what used to happen, and it re-downloaded details for every title the user had ever
         * opened, with no search calls: a large, entirely avoidable traffic spike on every language change.
         *
         * With the language in the key, rows for the old language simply stop being read and age out on
         * their own, while remaining available as a fallback. Deliberately a key-format change and NOT a
         * schema change — no `language` column, no Room migration, no DB version bump.
         *
         * [lang] blank (no language configured) keeps the original `<type>:<id>` form, so every row cached
         * before this change stays readable for the default-language user.
         */
        fun cacheKey(tmdbId: Int, lang: String = ""): String =
            if (lang.isBlank()) "$TYPE_MOVIE:$tmdbId" else "$TYPE_MOVIE:$lang:$tmdbId"

        fun seriesLocalKey(series: tv.own.owntv.core.database.entity.SeriesEntity): String =
            "$TYPE_TV:${series.sourceId}:${series.remoteId ?: series.name}"

        fun tvCacheKey(tmdbId: Int, lang: String = ""): String =
            if (lang.isBlank()) "$TYPE_TV:$tmdbId" else "$TYPE_TV:$lang:$tmdbId"

        fun episodeCacheKey(tvId: Int, season: Int, episode: Int, lang: String = ""): String =
            if (lang.isBlank()) "$TYPE_TV:$tvId:s${season}e$episode"
            else "$TYPE_TV:$lang:$tvId:s${season}e$episode"

        /** Companion flag to [episodeCacheKey]; shares its shape so a language change scopes both. */
        fun seasonMarkerKey(tvId: Int, season: Int, lang: String = ""): String =
            if (lang.isBlank()) "$TYPE_TV:$tvId:s$season:fetched"
            else "$TYPE_TV:$lang:$tvId:s$season:fetched"

        internal fun maturityMatchKey(localKey: String, includeAdult: Boolean): String =
            if (includeAdult) localKey else "$localKey:kids"
    }
}
