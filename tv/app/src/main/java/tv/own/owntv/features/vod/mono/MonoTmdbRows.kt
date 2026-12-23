package tv.own.owntv.features.vod.mono

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TmdbList

/** A hub row of one TMDB list: the titles of it that the playlists hold, best rank first. */
internal data class MonoTmdbRow<T>(val list: TmdbList, val items: List<T>) {
    val key: String get() = "hub_tmdb_${list.name}"

    @get:StringRes
    val titleRes: Int
        get() = when (list) {
            TmdbList.MOVIE_POPULAR, TmdbList.SERIES_POPULAR -> R.string.browse_row_popular
            TmdbList.MOVIE_IN_THEATRES -> R.string.browse_row_in_theatres
            TmdbList.SERIES_AIRING -> R.string.browse_row_airing
            TmdbList.MOVIE_NEW_STREAMING, TmdbList.SERIES_NEW_STREAMING -> R.string.browse_row_new_streaming
            TmdbList.MOVIE_NEW_NETFLIX, TmdbList.SERIES_NEW_NETFLIX -> R.string.browse_row_new_netflix
        }
}

/** Every row of [type], in the hub's order, with the titles [found] for it; a row without any stays, empty and unseen. */
internal fun <T> tmdbRows(type: MetadataType, found: Map<TmdbList, List<T>> = emptyMap()): List<MonoTmdbRow<T>> =
    TmdbList.of(type).map { MonoTmdbRow(it, found[it].orEmpty()) }

/** The hero's slides: [trending] alone, however few, and [rated] only without any. */
internal suspend fun <T> trendingSlides(trending: List<T>, count: Int, rated: suspend () -> List<T>): List<T> =
    trending.ifEmpty { rated() }.take(count)
