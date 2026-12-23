package tv.own.owntv.core.metadata

import java.net.URLEncoder
import java.time.LocalDate

/** The TMDB lists behind the extra rows of the Movies and Series hubs, in the order the hub shows them. */
enum class TmdbList(val type: MetadataType) {
    MOVIE_POPULAR(MetadataType.MOVIE),
    MOVIE_IN_THEATRES(MetadataType.MOVIE),
    MOVIE_NEW_STREAMING(MetadataType.MOVIE),
    MOVIE_NEW_NETFLIX(MetadataType.MOVIE),
    SERIES_POPULAR(MetadataType.TV),
    SERIES_AIRING(MetadataType.TV),
    SERIES_NEW_STREAMING(MetadataType.TV),
    SERIES_NEW_NETFLIX(MetadataType.TV),
    ;

    /**
     * The request for one [page], most popular first. [region] is the two-letter country whose cinemas and
     * streaming services count. "New" is a window up to [today]: without one, popularity alone would fill
     * these rows with old titles.
     */
    internal fun url(baseUrl: String, apiKey: String?, language: String, region: String, page: Int, today: LocalDate): String {
        val path = when (this) {
            MOVIE_POPULAR -> "movie/popular"
            MOVIE_IN_THEATRES -> "movie/now_playing"
            else -> if (type == MetadataType.TV) "discover/tv" else "discover/movie"
        }
        val params = listOf("page" to page.toString()) + filters(region, today) +
            listOf("language" to language, "api_key" to apiKey.orEmpty()).filter { it.second.isNotBlank() }
        return baseUrl.trimEnd('/') + "/3/" + path + "?" +
            params.joinToString("&") { (key, value) -> key + "=" + URLEncoder.encode(value, "UTF-8") }
    }

    private fun filters(region: String, today: LocalDate): List<Pair<String, String>> = when (this) {
        MOVIE_POPULAR, MOVIE_IN_THEATRES -> listOf("region" to region)
        MOVIE_NEW_STREAMING -> BY_POPULARITY + streaming(region) + since("primary_release_date", today, NEW_FILM_DAYS)
        MOVIE_NEW_NETFLIX -> BY_POPULARITY + streaming(region) + since("primary_release_date", today, NEW_FILM_DAYS) +
            ("with_watch_providers" to NETFLIX_PROVIDER)
        SERIES_POPULAR -> BY_POPULARITY + NO_DAILY_SHOWS + WELL_KNOWN
        SERIES_AIRING -> BY_POPULARITY + NO_DAILY_SHOWS + WELL_KNOWN + since("air_date", today, AIRING_DAYS)
        SERIES_NEW_STREAMING -> BY_POPULARITY + NO_DAILY_SHOWS + streaming(region) + since("first_air_date", today, NEW_SHOW_DAYS)
        // Netflix's own shows with a new episode, so a new season counts too.
        SERIES_NEW_NETFLIX -> BY_POPULARITY + NO_DAILY_SHOWS + since("air_date", today, NEW_SEASON_DAYS) +
            ("with_networks" to NETFLIX_NETWORK)
    }

    companion object {
        fun of(type: MetadataType): List<TmdbList> = entries.filter { it.type == type }

        private const val NEW_FILM_DAYS = 180L
        private const val NEW_SHOW_DAYS = 180L
        private const val NEW_SEASON_DAYS = 60L
        private const val AIRING_DAYS = 7L

        /** TMDB's own ids: Netflix as a streaming service, and as the network that made a show. */
        private const val NETFLIX_PROVIDER = "8"
        private const val NETFLIX_NETWORK = "213"

        private val BY_POPULARITY = listOf("sort_by" to "popularity.desc")

        /** News, reality, soap and talk shows air daily for decades and lead TMDB's popularity in many countries. */
        private val NO_DAILY_SHOWS = listOf("without_genres" to "10763,10764,10766,10767")

        /** Leaves out shows known in one country alone; not for new ones, which have few votes yet. */
        private val WELL_KNOWN = listOf("vote_count.gte" to "50")

        private fun streaming(region: String) =
            listOf("watch_region" to region, "with_watch_monetization_types" to "flatrate")

        private fun since(field: String, today: LocalDate, days: Long) =
            listOf("$field.gte" to today.minusDays(days).toString(), "$field.lte" to today.toString())
    }
}
