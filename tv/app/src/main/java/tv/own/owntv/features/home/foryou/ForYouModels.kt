package tv.own.owntv.features.home.foryou

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.EffectiveRatingSource
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.ui.shared.components.RatingSource

/** Resolved metadata shown in the browse info panel (and cached hero fallback). */
@Immutable
data class PanelMetadata(
    val title: String? = null,
    val backdropUrl: String? = null,
    val heroBackdropUrl: String? = null,
    val logoUrl: String? = null,
    val posterUrl: String? = null,
    val overview: String? = null,
    val year: Int? = null,
    val rating: Double? = null,
    val providerRating: Double? = null,
    val localImdbRating: Double? = null,
    val ratingSource: RatingSource = RatingSource.TMDB,
    val mode: MetadataMode = MetadataMode.TMDB_ONLY,
    /** The title's stored rating, when the panel is the only place that knows the title (Continue watching). */
    val storedRatingX10: Int? = null,
    val storedRatingSource: String = EffectiveRatingSource.NONE.name,
    val durationSecs: Int? = null,
    val genres: List<String> = emptyList(),
    /** The age rating (TMDB release dates / content ratings), from the metadata cache. */
    val certification: String? = null,
    /** The slide's YouTube trailer key ("trailer" button data), best key first when several. */
    val trailerKey: String? = null,
    /** The catalogue title behind a Continue watching card, whose badges are read from it. */
    val watched: WatchedTitle? = null,
    val metadataResolved: Boolean = false,
) {
    val tmdbWins: Boolean get() = mode.tmdbWins
}

/** What a Continue watching card plays, as the catalogue has it. */
@Immutable
sealed interface WatchedTitle {
    data class Movie(val movie: MovieEntity) : WatchedTitle
    data class Episode(val series: SeriesEntity, val episode: EpisodeEntity) : WatchedTitle
}

internal fun needsFullPanelMetadata(
    panelMeta: Map<String, PanelMetadata>,
    key: String,
): Boolean = panelMeta[key]?.metadataResolved != true

internal fun mergeResolvedPanelMetadata(
    current: PanelMetadata?,
    resolved: PanelMetadata,
): PanelMetadata = resolved.copy(
    localImdbRating = current?.localImdbRating ?: resolved.localImdbRating,
    metadataResolved = true,
)

internal fun PanelMetadata?.withLocalImdbRating(rating: Double?): PanelMetadata =
    (this ?: PanelMetadata()).copy(localImdbRating = rating)

/** Per-row async load state so each row populates independently. */
@Immutable
data class ForYouRowState<T>(
    val items: List<T> = emptyList(),
    val loading: Boolean = true,
)

/** Last focused position on "For you", restored when returning from details or the player. */
sealed interface ForYouFocusTarget {
    data object Hero : ForYouFocusTarget
    data class Card(val rowId: ForYouRowId, val cardKey: Any) : ForYouFocusTarget
}

/** Item queued for metadata resolution after focus rests 300ms (or background top-8 prefetch). */
sealed interface ForYouResolveTarget {
    val metaKey: String

    data class Movie(val movie: MovieEntity) : ForYouResolveTarget {
        override val metaKey: String = movieMetaKey(movie.id)
    }

    data class Series(val series: SeriesEntity) : ForYouResolveTarget {
        override val metaKey: String = seriesMetaKey(series.id)
    }

    data class Continue(val item: LauncherContinuationItem) : ForYouResolveTarget {
        override val metaKey: String = continueMetaKey(item.stableKey)
    }

    data class Trending(val item: TrendingHomeItem) : ForYouResolveTarget {
        override val metaKey: String = trendingMetaKey(item)
    }
}
