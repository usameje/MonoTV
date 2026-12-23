package tv.own.owntv.core.metadata

import android.util.Log
import org.json.JSONObject
import tv.own.owntv.core.home.mono.TrailerCandidate
import tv.own.owntv.core.home.mono.TrailerLanguages
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.settings.SettingsRepository
import java.net.URLEncoder

/**
 * TMDB-backed [MetadataProvider]. Calls api.themoviedb.org directly with the user's own key, or the
 * built-in key when none is set ([resolveEndpoint]). [backoff] pauses a key TMDB refuses or throttles.
 *
 * Only small JSON calls go through here. Images load directly from image.tmdb.org (no key).
 */
class TmdbProvider(
    private val http: HttpClient,
    private val settings: SettingsRepository,
    private val backoff: TmdbBackoff,
) : MetadataProvider {

    /** Resolved base URL + key + content language for one call; [language] is blank when none is chosen. */
    internal data class Endpoint(
        val baseUrl: String,
        val apiKey: String?,
        val language: String,
        val source: TmdbBackoff.Source,
    )

    private suspend fun resolveEndpoint(): Endpoint? = resolveEndpoint(settings.metadataConfig(), backoff)

    /**
     * Every TMDB call goes through here, so the backoff cannot be bypassed by adding an endpoint later.
     *
     * Returns null when the call fails and when the key is paused. Callers treat null as offline: provider
     * data still shows and nothing is negative-cached. A 401/403/429 is recorded in [backoff]; there is no
     * retry (`getText` makes one attempt), so a refused key is never hammered.
     */
    private suspend fun fetch(ep: Endpoint, url: String, label: String): String? =
        (executeFetch(ep, url, label, backoff, http::getText) as? FetchResult.Ok)?.body

    /** `&language=<code>`, or "" when no language is configured (TMDB falls back to en-US). */
    private fun Endpoint.langParam(): String =
        if (language.isBlank()) "" else "&language=" + enc(language)

    override suspend fun trendingPage(type: MetadataType, page: Int): TrendingFeedPage? {
        require(type == MetadataType.MOVIE || type == MetadataType.TV)
        require(page > 0)
        val endpoint = resolveEndpoint() ?: return null
        val url = buildTrendingUrl(endpoint.baseUrl, endpoint.apiKey, endpoint.language, type, page)
        val body = fetch(endpoint, url, "Trending type=$type page=$page") ?: return null
        return TmdbTrendingParser.parsePage(type, page, body).also {
            if (it == null) Log.w(TAG, "TMDB Trending parse failed type=$type page=$page")
        }
    }

    override suspend fun listPage(list: TmdbList, page: Int, region: String): TrendingFeedPage? {
        val endpoint = resolveEndpoint() ?: return null
        val url = list.url(endpoint.baseUrl, endpoint.apiKey, endpoint.language, region, page, java.time.LocalDate.now())
        val body = fetch(endpoint, url, "List ${list.name} page=$page") ?: return null
        return TmdbTrendingParser.parsePage(list.type, page, body)
    }

    override suspend fun searchMovie(
        title: String,
        year: Int?,
        includeAdult: Boolean,
        languageOverride: String?,
    ): List<MetadataSearchResult>? =
        search(MetadataType.MOVIE, title, year, includeAdult, languageOverride)

    override suspend fun searchTv(
        title: String,
        year: Int?,
        includeAdult: Boolean,
        languageOverride: String?,
    ): List<MetadataSearchResult>? =
        search(MetadataType.TV, title, year, includeAdult, languageOverride)

    private suspend fun search(
        type: MetadataType,
        title: String,
        year: Int?,
        includeAdult: Boolean,
        languageOverride: String? = null,
    ): List<MetadataSearchResult>? {
        val query = title.trim()
        if (query.isEmpty()) return emptyList()
        val ep = resolveEndpoint() ?: return null
        val effectiveLang = languageOverride?.trim() ?: ep.language
        val url = buildSearchUrl(ep.baseUrl, ep.apiKey, effectiveLang, type, query, year, includeAdult)
        // Transport failure (network down, HTTP 429 rate limit, proxy/Worker error) → null, NOT empty:
        // an empty list means "TMDB said no results" and gets negative-cached for 7 days upstream.
        val json = fetch(ep, url, "search type=$type") ?: return null

        return parseResults(type, json, includeAdult)
    }

    override suspend fun movieDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? =
        (fetchMovieDetails(tmdbId, originalLanguage) as? DetailsOutcome.Found)?.details

    override suspend fun tvDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? =
        (fetchTvDetails(tmdbId, originalLanguage) as? DetailsOutcome.Found)?.details

    override suspend fun fetchMovieDetails(tmdbId: Int, originalLanguage: String?): DetailsOutcome =
        fetchDetailsOutcome(resolveEndpoint(), MetadataType.MOVIE, tmdbId, originalLanguage) { ep, url, label ->
            executeFetch(ep, url, label, backoff, http::getText)
        }

    override suspend fun fetchTvDetails(tmdbId: Int, originalLanguage: String?): DetailsOutcome =
        fetchDetailsOutcome(resolveEndpoint(), MetadataType.TV, tmdbId, originalLanguage) { ep, url, label ->
            executeFetch(ep, url, label, backoff, http::getText)
        }

    suspend fun externalImdbId(tmdbId: Int, type: MetadataType): String? {
        if (tmdbId <= 0 || type !in setOf(MetadataType.MOVIE, MetadataType.TV)) return null
        val cfg = settings.metadataConfig()
        if (cfg.tmdbApiKey.isBlank()) return null
        val endpoint = resolveEndpoint(cfg, backoff)?.takeIf { it.source == TmdbBackoff.Source.OWN_KEY } ?: return null
        val path = if (type == MetadataType.TV) "tv" else "movie"
        val url = buildString {
            append(endpoint.baseUrl.trimEnd('/')).append("/3/").append(path).append('/').append(tmdbId).append("/external_ids")
            endpoint.apiKey?.takeIf { it.isNotBlank() }?.let { append("?api_key=").append(enc(it)) }
        }
        val json = fetch(endpoint, url, "external-ids-$tmdbId") ?: return null
        return runCatching {
            JSONObject(json).optString("imdb_id").takeIf { it.isNotBlank() && it != "null" }
        }.getOrNull()
    }

    override suspend fun tvSeasonBundle(tvId: Int, seasons: List<Int>): List<SeasonEpisode>? {
        if (tvId <= 0 || seasons.isEmpty()) return null
        val ep = resolveEndpoint() ?: return null
        // TMDB rejects the WHOLE request with status_code 27 past 20 appended parts, so this must clamp
        // rather than rely on the server to trim. Verified against the Worker: 20 parts pass, 21 fails.
        val wanted = seasons.distinct().sorted().take(MAX_BUNDLED_SEASONS)
        val url = buildString {
            append(ep.baseUrl).append("/3/tv/").append(tvId)
            append("?append_to_response=").append(wanted.joinToString(",") { "season/$it" })
            append(ep.langParam())
            ep.apiKey?.takeIf { it.isNotBlank() }?.let { append("&api_key=").append(enc(it)) }
        }
        val json = fetch(ep, url, "season bundle tv=$tvId seasons=${wanted.firstOrNull()}..${wanted.lastOrNull()}")
            ?: return null
        return runCatching {
            val root = JSONObject(json)
            val out = mutableListOf<SeasonEpisode>()
            for (season in wanted) {
                // Absent = that season does not exist. Not an error, and not worth logging per show.
                val episodes = root.optJSONObject("season/$season")?.optJSONArray("episodes") ?: continue
                for (i in 0 until episodes.length()) {
                    val o = episodes.optJSONObject(i) ?: continue
                    val number = o.optInt("episode_number", -1)
                    if (number < 0) continue
                    // season_number is echoed per episode; trust it over the key for specials ordering.
                    out += SeasonEpisode(o.optInt("season_number", season), number, parseEpisode(o))
                }
            }
            out.takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    /** Shared by the single-episode endpoint and the bundled season payload — identical field shapes. */
    private fun parseEpisode(o: JSONObject): EpisodeDetails =
        EpisodeDetails(
            name = o.optString("name").takeIf { it.isNotBlank() },
            overview = o.optString("overview").takeIf { it.isNotBlank() },
            stillPath = o.optString("still_path").takeIf { it.isNotBlank() && it != "null" },
            airDate = o.optString("air_date").takeIf { it.isNotBlank() && it != "null" },
            rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
        )

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

    internal sealed interface FetchResult {
        data class Ok(val body: String) : FetchResult
        data object NotFound : FetchResult
        data object TransportFailure : FetchResult
    }

    companion object {
        private const val TAG = "TmdbProvider"

        internal suspend fun executeFetch(
            ep: Endpoint,
            url: String,
            label: String,
            backoff: TmdbBackoff,
            getText: suspend (String) -> String,
        ): FetchResult {
            val ownKey = ep.apiKey.takeIf { ep.source == TmdbBackoff.Source.OWN_KEY }.orEmpty()
            return try {
                FetchResult.Ok(getText(url).also { backoff.onSuccess(ep.source) })
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val code = (e as? HttpClient.HttpStatusException)?.code
                if (code == 404) {
                    Log.w(TAG, "TMDB $label failed: 404")
                    FetchResult.NotFound
                } else {
                    if (code != null) backoff.onFailure(ep.source, ownKey, code)
                    val reason = code?.toString() ?: e.javaClass.simpleName
                    Log.w(TAG, "TMDB $label failed: $reason")
                    FetchResult.TransportFailure
                }
            }
        }

        internal suspend fun fetchDetailsOutcome(
            ep: Endpoint?,
            type: MetadataType,
            tmdbId: Int,
            originalLanguage: String?,
            fetchCall: suspend (Endpoint, String, String) -> FetchResult,
        ): DetailsOutcome {
            if (tmdbId <= 0) return DetailsOutcome.NotFound
            if (ep == null) return DetailsOutcome.TransportFailure
            val preferredLang = ep.language.substringBefore('-')
            val labelPrefix = if (type == MetadataType.TV) "tv" else "movie"
            val url = buildDetailsUrl(ep.baseUrl, ep.apiKey, ep.language, type, tmdbId, originalLanguage)
            val json = when (val res = fetchCall(ep, url, "$labelPrefix-details-$tmdbId")) {
                is FetchResult.Ok -> res.body
                FetchResult.NotFound -> return DetailsOutcome.NotFound
                FetchResult.TransportFailure -> return DetailsOutcome.TransportFailure
            }
            val details = runCatching {
                if (type == MetadataType.TV) parseTvDetails(json, preferredLang, originalLanguage)
                else parseMovieDetails(json, preferredLang, originalLanguage)
            }.getOrNull() ?: return DetailsOutcome.NotFound
            val resolved = if (needsOriginalLanguageVideoFetch(originalLanguage, ep.language, details)) {
                attachOriginalLanguageExtras(ep, type, tmdbId, originalLanguage, preferredLang, details, json, fetchCall)
            } else {
                attachOriginalLanguageLogo(ep, type, tmdbId, originalLanguage, preferredLang, details, fetchCall)
            }
            return DetailsOutcome.Found(resolved)
        }

        private suspend fun attachOriginalLanguageLogo(
            ep: Endpoint,
            type: MetadataType,
            tmdbId: Int,
            originalLanguage: String?,
            preferredLang: String,
            details: MovieDetails,
            fetchCall: suspend (Endpoint, String, String) -> FetchResult,
        ): MovieDetails {
            if (!needsOriginalLanguageLogoFetch(originalLanguage, ep.language, details)) return details
            val origLang = TmdbImageSelector.normalizeLanguageTag(details.originalLanguage) ?: return details
            val imagesUrl = buildImagesUrl(ep.baseUrl, ep.apiKey, type, tmdbId, origLang)
            val imagesResult = try {
                fetchCall(ep, imagesUrl, "images-$tmdbId")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return details
            }
            val imagesJson = (imagesResult as? FetchResult.Ok)?.body ?: return details
            val origLogo = runCatching {
                parseLogoPathFromImagesPayload(imagesJson, preferredLang, origLang)
            }.getOrNull()
            return if (origLogo != null) details.copy(logoPath = origLogo) else details
        }

        /**
         * The original language was not known when the details were asked for, and it is neither the
         * metadata language nor English, so its trailers were not in the reply. One follow-up brings them,
         * together with the original-language logo when that is missing too (it replaces the logo follow-up,
         * never adds to it). Titles in the metadata language or English, and any title whose language was
         * known (a search hit, a cached row), never make it.
         */
        private suspend fun attachOriginalLanguageExtras(
            ep: Endpoint,
            type: MetadataType,
            tmdbId: Int,
            originalLanguage: String?,
            preferredLang: String,
            details: MovieDetails,
            firstBody: String,
            fetchCall: suspend (Endpoint, String, String) -> FetchResult,
        ): MovieDetails {
            val origLang = TmdbImageSelector.normalizeLanguageTag(details.originalLanguage) ?: return details
            val wantLogo = needsOriginalLanguageLogoFetch(originalLanguage, ep.language, details)
            val url = buildOriginalLanguageExtrasUrl(ep.baseUrl, ep.apiKey, type, tmdbId, origLang, wantLogo)
            val result = try {
                fetchCall(ep, url, "orig-videos-$tmdbId")
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                return details
            }
            val extra = (result as? FetchResult.Ok)?.body?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return details
            val candidates = runCatching { parseTrailerCandidates(JSONObject(firstBody)) }.getOrDefault(emptyList()) +
                parseTrailerCandidates(extra)
            var out = details.copy(trailerKey = TrailerLanguages.encode(candidates, preferredLang, origLang) ?: details.trailerKey)
            if (wantLogo) {
                val logo = extra.optJSONObject("images")?.let { images ->
                    runCatching { parseLogoPathFromImagesPayload(images.toString(), preferredLang, origLang) }.getOrNull()
                }
                if (logo != null) out = out.copy(logoPath = logo)
            }
            return out
        }

        /** True when the reply could not hold the original language's trailers (see [attachOriginalLanguageExtras]). */
        internal fun needsOriginalLanguageVideoFetch(
            requestedOriginalLanguage: String?,
            uiLanguage: String,
            details: MovieDetails,
        ): Boolean {
            val actualOrig = TmdbImageSelector.normalizeLanguageTag(details.originalLanguage) ?: return false
            if (actualOrig == "en") return false
            if (actualOrig == TmdbImageSelector.normalizeLanguageTag(uiLanguage)) return false
            if (actualOrig == TmdbImageSelector.normalizeLanguageTag(requestedOriginalLanguage)) return false
            return true
        }

        /** The details path again, asking only for [originalLanguage]'s videos (and logos when [withImages]). */
        internal fun buildOriginalLanguageExtrasUrl(
            baseUrl: String,
            apiKey: String?,
            type: MetadataType,
            tmdbId: Int,
            originalLanguage: String,
            withImages: Boolean,
        ): String {
            require(type == MetadataType.MOVIE || type == MetadataType.TV)
            require(tmdbId > 0)
            val mediaPath = if (type == MetadataType.TV) "tv" else "movie"
            val lang = URLEncoder.encode(originalLanguage, "UTF-8")
            return buildString {
                append(baseUrl.trimEnd('/')).append("/3/").append(mediaPath).append("/").append(tmdbId)
                append("?append_to_response=").append(if (withImages) "videos,images" else "videos")
                append("&include_video_language=").append(lang)
                if (withImages) append("&include_image_language=").append(lang)
                apiKey?.takeIf { it.isNotBlank() }
                    ?.let { append("&api_key=").append(URLEncoder.encode(it, "UTF-8")) }
            }
        }

        private const val CAST_LIMIT = 15

        /**
         * Seasons bundled into one `append_to_response`. TMDB's hard ceiling is 20 appended parts in
         * total and this endpoint spends none of them on anything else, so 16+ would fit — but 16
         * seasons of a long-running show measured 834 KB, which is a lot to pull before an episode grid
         * can draw. 10 keeps the worst case near half that while still covering almost every show in one
         * request; anything longer costs a second request only if the user actually browses that far.
         */
        const val MAX_BUNDLED_SEASONS = 10

        /** Direct TMDB API base. */
        const val TMDB_DIRECT_BASE = "https://api.themoviedb.org"

        /**
         * The endpoint for the next call: the user's own key unless TMDB rejected that exact text or it is
         * paused, then the built-in key unless paused; null when nothing usable is left or TMDB is off.
         */
        internal fun resolveEndpoint(cfg: MetadataConfig, backoff: TmdbBackoff): Endpoint? {
            if (cfg.tier == MetadataConfig.Tier.DISABLED) return null
            val lang = cfg.resolvedLanguage
            val own = cfg.tmdbApiKey.trim()
            if (own.isNotEmpty() && !backoff.isRejected(own) && !backoff.isPaused(TmdbBackoff.Source.OWN_KEY)) {
                return Endpoint(TMDB_DIRECT_BASE, own, lang, TmdbBackoff.Source.OWN_KEY)
            }
            val builtIn = cfg.builtInKey.trim()
            if (builtIn.isNotEmpty() && !backoff.isPaused(TmdbBackoff.Source.BUILT_IN)) {
                return Endpoint(TMDB_DIRECT_BASE, builtIn, lang, TmdbBackoff.Source.BUILT_IN)
            }
            return null
        }

        /** TMDB image CDN — poster/backdrop paths render straight from here, no key. */
        const val IMAGE_BASE = "https://image.tmdb.org/t/p"

        internal fun buildSearchUrl(
            baseUrl: String,
            apiKey: String?,
            language: String,
            type: MetadataType,
            query: String,
            year: Int?,
            includeAdult: Boolean,
        ): String {
            require(type == MetadataType.MOVIE || type == MetadataType.TV)
            val path = if (type == MetadataType.TV) "/3/search/tv" else "/3/search/movie"
            val yearParam = when {
                year == null -> ""
                type == MetadataType.TV -> "&first_air_date_year=$year"
                else -> "&year=$year"
            }
            return buildString {
                append(baseUrl.trimEnd('/')).append(path)
                append("?query=").append(URLEncoder.encode(query.trim(), "UTF-8"))
                append(yearParam)
                append("&include_adult=").append(includeAdult)
                if (language.isNotBlank()) append("&language=").append(URLEncoder.encode(language, "UTF-8"))
                apiKey?.takeIf { it.isNotBlank() }
                    ?.let { append("&api_key=").append(URLEncoder.encode(it, "UTF-8")) }
            }
        }

        internal fun buildTrendingUrl(
            baseUrl: String,
            apiKey: String?,
            language: String,
            type: MetadataType,
            page: Int,
        ): String {
            require(type == MetadataType.MOVIE || type == MetadataType.TV)
            require(page > 0)
            val mediaPath = if (type == MetadataType.TV) "tv" else "movie"
            return buildString {
                append(baseUrl.trimEnd('/')).append("/3/trending/").append(mediaPath).append("/day")
                append("?page=").append(page)
                if (language.isNotBlank()) append("&language=").append(URLEncoder.encode(language, "UTF-8"))
                apiKey?.takeIf { it.isNotBlank() }
                    ?.let { append("&api_key=").append(URLEncoder.encode(it, "UTF-8")) }
            }
        }

        internal fun parseResults(type: MetadataType, body: String, includeAdult: Boolean): List<MetadataSearchResult> {
            val results = runCatching { JSONObject(body).optJSONArray("results") }.getOrNull() ?: return emptyList()
            val out = ArrayList<MetadataSearchResult>(results.length())
            for (i in 0 until results.length()) {
                val o = results.optJSONObject(i) ?: continue
                if (!includeAdult && o.optBoolean("adult", false)) continue
                val id = o.optInt("id", 0)
                if (id == 0) continue
                val name = if (type == MetadataType.TV) o.optString("name") else o.optString("title")
                val date = if (type == MetadataType.TV) o.optString("first_air_date") else o.optString("release_date")
                // Language-independent title: `name`/`title` above is translated when &language= is set, so
                // the matcher needs the original alongside it (see MetadataSearchResult.originalTitle).
                val original =
                    if (type == MetadataType.TV) o.optString("original_name") else o.optString("original_title")
                out += MetadataSearchResult(
                    tmdbId = id,
                    type = type,
                    title = name.ifBlank { "?" },
                    originalTitle = original.takeIf { it.isNotBlank() && it != "null" },
                    year = date.take(4).toIntOrNull(),
                    overview = o.optString("overview").takeIf { it.isNotBlank() },
                    posterPath = o.optString("poster_path").takeIf { it.isNotBlank() && it != "null" },
                    popularity = o.optDouble("popularity", 0.0),
                    originalLanguage = o.optString("original_language").takeIf { it.isNotBlank() && it != "null" },
                )
            }
            // TMDB already sorts by relevance; keep its order but drop obvious empties.
            return out
        }

        internal fun buildDetailsUrl(
            baseUrl: String,
            apiKey: String?,
            language: String,
            type: MetadataType,
            tmdbId: Int,
            originalLanguage: String? = null,
        ): String {
            require(type == MetadataType.MOVIE || type == MetadataType.TV)
            require(tmdbId > 0)
            val mediaPath = if (type == MetadataType.TV) "tv" else "movie"
            val base = language.substringBefore('-').takeIf { it.isNotBlank() && !it.equals("en", ignoreCase = true) }
            val mediaLangs = buildVideoLanguages(language, originalLanguage)
            val imageLangs = TmdbImageSelector.buildIncludeImageLanguage(language, originalLanguage)
            return buildString {
                append(baseUrl.trimEnd('/')).append("/3/").append(mediaPath).append("/").append(tmdbId)
                append("?append_to_response=credits,external_ids,videos,images")
                append(if (type == MetadataType.TV) ",content_ratings" else ",release_dates")
                if (base != null) append(",translations")
                // Always keeps `en,null` (null = textless art, which is what most posters/backdrops are),
                // prepends the chosen language, and adds validated original_language for native logos.
                // Uses the base language only — TMDB indexes images/videos by ISO 639-1, not by region.
                append("&include_image_language=").append(imageLangs)
                append("&include_video_language=").append(mediaLangs)
                if (language.isNotBlank()) append("&language=").append(URLEncoder.encode(language, "UTF-8"))
                apiKey?.takeIf { it.isNotBlank() }
                    ?.let { append("&api_key=").append(URLEncoder.encode(it, "UTF-8")) }
            }
        }

        internal fun buildImagesUrl(
            baseUrl: String,
            apiKey: String?,
            type: MetadataType,
            tmdbId: Int,
            imageLanguage: String,
        ): String {
            require(type == MetadataType.MOVIE || type == MetadataType.TV)
            require(tmdbId > 0)
            val mediaPath = if (type == MetadataType.TV) "tv" else "movie"
            return buildString {
                append(baseUrl.trimEnd('/')).append("/3/").append(mediaPath).append("/").append(tmdbId).append("/images")
                append("?include_image_language=").append(URLEncoder.encode(imageLanguage, "UTF-8"))
                apiKey?.takeIf { it.isNotBlank() }
                    ?.let { append("&api_key=").append(URLEncoder.encode(it, "UTF-8")) }
            }
        }

        internal fun needsOriginalLanguageLogoFetch(
            requestedOriginalLanguage: String?,
            uiLanguage: String,
            details: MovieDetails,
        ): Boolean {
            if (details.logoPath != null) return false
            val actualOrig = TmdbImageSelector.normalizeLanguageTag(details.originalLanguage) ?: return false
            if (actualOrig == "en") return false
            if (actualOrig == TmdbImageSelector.normalizeLanguageTag(uiLanguage)) return false
            if (actualOrig == TmdbImageSelector.normalizeLanguageTag(requestedOriginalLanguage)) return false
            return true
        }

        internal fun parseLogoPathFromImagesPayload(
            body: String,
            preferredLang: String,
            originalLanguage: String?,
        ): String? {
            val logos = JSONObject(body).optJSONArray("logos")
            return TmdbImageSelector.selectLogoPath(
                TmdbImageSelector.parseCandidates(logos),
                preferredLang,
                originalLanguage,
            )
        }

        internal fun parseTvDetails(
            body: String,
            preferredLang: String,
            originalLanguageHint: String? = null,
        ): MovieDetails? {
            val o = JSONObject(body)
            val id = o.optInt("id", 0)
            if (id == 0) return null
            val genres = o.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
            }.orEmpty()
            val imdb = o.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.isNotBlank() && it != "null" }
            val parsedOrigLang = o.optString("original_language").takeIf { it.isNotBlank() && it != "null" }
            val artwork = selectArtwork(o, preferredLang, parsedOrigLang ?: originalLanguageHint)
            return MovieDetails(
                tmdbId = id,
                imdbId = imdb,
                title = o.optString("name").ifBlank { "?" },
                year = o.optString("first_air_date").take(4).toIntOrNull(),
                overview = parseOverview(o),
                posterPath = artwork.posterPath,
                backdropPath = artwork.backdropPath,
                rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
                genres = genres,
                cast = parseCast(o),
                trailerKey = TrailerLanguages.encode(parseTrailerCandidates(o), preferredLang, parsedOrigLang ?: originalLanguageHint),
                logoPath = artwork.logoPath,
                originalLanguage = parsedOrigLang,
                originalTitle = o.optString("original_name").takeIf { it.isNotBlank() && it != "null" },
                adult = o.optBoolean("adult", false),
                translatedTitles = parseTranslatedTitles(o, "name"),
                seasonCount = o.optInt("number_of_seasons", 0).takeIf { it > 0 },
                certification = parseTvCertification(o, java.util.Locale.getDefault().country),
                voteCount = o.optInt("vote_count", 0),
            )
        }

        internal fun parseMovieDetails(
            body: String,
            preferredLang: String,
            originalLanguageHint: String? = null,
        ): MovieDetails? {
            val o = JSONObject(body)
            val id = o.optInt("id", 0)
            if (id == 0) return null
            val genres = o.optJSONArray("genres")?.let { arr ->
                (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.optString("name")?.takeIf { n -> n.isNotBlank() } }
            }.orEmpty()
            val imdb = o.optJSONObject("external_ids")?.optString("imdb_id")?.takeIf { it.isNotBlank() && it != "null" }
                ?: o.optString("imdb_id").takeIf { it.isNotBlank() && it != "null" }
            val parsedOrigLang = o.optString("original_language").takeIf { it.isNotBlank() && it != "null" }
            val artwork = selectArtwork(o, preferredLang, parsedOrigLang ?: originalLanguageHint)
            return MovieDetails(
                tmdbId = id,
                imdbId = imdb,
                title = o.optString("title").ifBlank { "?" },
                year = o.optString("release_date").take(4).toIntOrNull(),
                overview = parseOverview(o),
                posterPath = artwork.posterPath,
                backdropPath = artwork.backdropPath,
                rating = o.optDouble("vote_average", 0.0).takeIf { it > 0.0 },
                genres = genres,
                cast = parseCast(o),
                trailerKey = TrailerLanguages.encode(parseTrailerCandidates(o), preferredLang, parsedOrigLang ?: originalLanguageHint),
                logoPath = artwork.logoPath,
                originalLanguage = parsedOrigLang,
                originalTitle = o.optString("original_title").takeIf { it.isNotBlank() && it != "null" },
                adult = o.optBoolean("adult", false),
                translatedTitles = parseTranslatedTitles(o, "title"),
                runtimeMin = o.optInt("runtime", 0).takeIf { it > 0 },
                certification = parseMovieCertification(o, java.util.Locale.getDefault().country),
                voteCount = o.optInt("vote_count", 0),
            )
        }

        private data class SelectedArtwork(
            val posterPath: String?,
            val backdropPath: String?,
            val logoPath: String?,
        )

        private fun selectArtwork(
            details: JSONObject,
            preferredLang: String,
            originalLanguage: String?,
        ): SelectedArtwork {
            val images = details.optJSONObject("images")
            return SelectedArtwork(
                posterPath = TmdbImageSelector.selectPosterPath(
                    posters = TmdbImageSelector.parseCandidates(images?.optJSONArray("posters")),
                    fallbackPath = details.optString("poster_path"),
                    preferredLang = preferredLang,
                    originalLanguage = originalLanguage,
                ),
                backdropPath = TmdbImageSelector.selectBackdropPath(
                    backdrops = TmdbImageSelector.parseCandidates(images?.optJSONArray("backdrops")),
                    fallbackPath = details.optString("backdrop_path"),
                    preferredLang = preferredLang,
                    originalLanguage = originalLanguage,
                ),
                logoPath = TmdbImageSelector.selectLogoPath(
                    logos = TmdbImageSelector.parseCandidates(images?.optJSONArray("logos")),
                    preferredLang = preferredLang,
                    originalLanguage = originalLanguage,
                ),
            )
        }

        private fun JSONObject.nonBlankString(key: String): String? =
            if (isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

        /**
         * Primary localized overview, or the English translation bundled via `append_to_response=translations`
         * when a non-English TMDB entry has no localized overview. Prefers `en-US` when multiple English
         * entries exist, otherwise the first `en` entry with a non-blank overview.
         */
        private fun parseOverview(details: JSONObject): String? {
            details.nonBlankString("overview")?.let { return it }
            val translations = details.optJSONObject("translations")?.optJSONArray("translations") ?: return null
            var fallback: String? = null
            for (i in 0 until translations.length()) {
                val entry = translations.optJSONObject(i) ?: continue
                if (!entry.optString("iso_639_1").equals("en", ignoreCase = true)) continue
                val overview = entry.optJSONObject("data")?.nonBlankString("overview") ?: continue
                if (entry.optString("iso_3166_1").equals("US", ignoreCase = true)) return overview
                if (fallback == null) fallback = overview
            }
            return fallback
        }

        private fun parseTranslatedTitles(details: JSONObject, field: String): List<String> {
            val translations = details.optJSONObject("translations")?.optJSONArray("translations") ?: return emptyList()
            val out = LinkedHashSet<String>()
            for (i in 0 until translations.length()) {
                translations.optJSONObject(i)?.optJSONObject("data")?.nonBlankString(field)?.let { out += it }
            }
            return out.toList()
        }

        /**
         * `include_video_language`: the metadata language, the original language (when known), English and
         * no-language, each once. TMDB indexes videos by ISO 639-1, so region suffixes are dropped.
         */
        internal fun buildVideoLanguages(language: String, originalLanguage: String?): String {
            val langs = LinkedHashSet<String>(4)
            TmdbImageSelector.normalizeLanguageTag(language)?.let { langs.add(it) }
            TmdbImageSelector.normalizeLanguageTag(originalLanguage)?.let { langs.add(it) }
            langs.add("en")
            langs.add("null")
            return langs.joinToString(",")
        }

        /**
         * YouTube trailers and teasers from an `append_to_response=videos` payload (or a `/videos` body), with
         * their language and tier. [TrailerLanguages.encode] orders and stores them; several are kept because
         * an owner can block a video from embedded players and the player then tries the next one.
         */
        internal fun parseTrailerCandidates(details: JSONObject): List<TrailerCandidate> {
            val arr = (details.optJSONObject("videos") ?: details).optJSONArray("results") ?: return emptyList()
            val videos = ArrayList<TrailerCandidate>()
            for (i in 0 until arr.length()) {
                val v = arr.optJSONObject(i) ?: continue
                if (!v.optString("site").equals("YouTube", ignoreCase = true)) continue
                val key = v.optString("key").takeIf { it.isNotBlank() && it != "null" } ?: continue
                val tier = TrailerLanguages.tier(v.optString("type"), v.optBoolean("official")) ?: continue
                // Android's org.json reads a JSON null as the text "null": that is no language, never "null".
                val lang = if (v.isNull("iso_639_1")) null else v.optString("iso_639_1").takeIf { it.isNotBlank() && it != "null" }
                videos += TrailerCandidate(key, lang, tier)
            }
            return videos
        }

        /**
         * Top-billed cast with their profile photo paths. `credits` is already part of the details request,
         * so the photo path costs nothing extra — it was previously parsed and dropped.
         */
        private fun parseCast(details: JSONObject): List<CastMember> {
            val arr = details.optJSONObject("credits")?.optJSONArray("cast") ?: return emptyList()
            val out = ArrayList<CastMember>(minOf(arr.length(), CAST_LIMIT))
            for (i in 0 until minOf(arr.length(), CAST_LIMIT)) {
                val c = arr.optJSONObject(i) ?: continue
                val name = c.optString("name").takeIf { it.isNotBlank() } ?: continue
                val path = c.optString("profile_path").takeIf { it.isNotBlank() && it != "null" }
                out += CastMember(name, path)
            }
            return out
        }
    }
}
