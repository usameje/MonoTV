package tv.own.owntv.features.details.series

import tv.own.owntv.features.vod.mono.seasonCountLabel
import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.details.SimilarSeriesItem
import tv.own.owntv.features.details.SimilarSeriesReader
import tv.own.owntv.features.details.resolveRatingForDisplay
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.vod.mono.rememberEpisodeQualityRank
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.DetailsFacts
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits

/** The show as the page draws it, merged once from the provider row, TMDB's cache and local state. */
@Immutable
internal data class SeriesDetailsUi(
    val title: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val year: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    /** "3 seasons": the ones the provider has, as every header shows them; null until they are stored. */
    val seasonsLabel: String?,
    val facts: DetailsFacts,
    val cast: List<CastMember>,
    val trailerKey: String?,
    val metadataMode: MetadataMode,
    val isFavorite: Boolean,
    val externalPlayerOn: Boolean,
    val downloadsAllowed: Boolean,
    val similar: List<SimilarSeriesItem>,
)

/** The show's episodes: the season on screen, what to play next, and each episode's state. */
@Immutable
internal data class SeriesEpisodesUi(
    val all: List<EpisodeEntity>,
    val loading: Boolean,
    val failure: String?,
    val seasons: List<Int>,
    val season: Int,
    /** The season's episodes in the chosen order, without the watched ones while they are hidden. */
    val strip: List<EpisodeEntity>,
    val order: SeriesViewModel.SeriesOrder,
    val hideWatched: Boolean,
    /** What the hero's Play plays; the first episode again once the whole show is finished. */
    val playNext: EpisodeEntity?,
    /** The shown season's own next-up episode. */
    val seasonNext: EpisodeEntity?,
    val lastPlayedId: Long?,
    val progress: Map<Long, PlaybackProgressEntity>,
    val completed: Set<Long>,
    val meta: Map<Long, MetadataCacheEntity>,
    val focusedMeta: SeriesViewModel.EpisodeMeta?,
    val downloads: Map<Long, DownloadEntity>,
) {
    val manySeasons: Boolean get() = seasons.size > 1

    fun metaOf(episode: EpisodeEntity): MetadataCacheEntity? =
        meta[episode.id] ?: focusedMeta?.takeIf { it.episodeId == episode.id }?.cache

    /** Where [episode] resumes, or 0 to play it from the start (never started, or finished). */
    fun resumeAt(episode: EpisodeEntity): Long {
        val saved = progress[episode.id] ?: return 0L
        return if (canResume(saved.positionMs, saved.durationMs, episode.id in completed)) saved.positionMs else 0L
    }

    /** The provider's length, else the player's, else TMDB's. */
    fun lengthSecs(episode: EpisodeEntity): Int? =
        episode.durationSecs?.takeIf { it > 0 }
            // Under a minute it is the mark of an episode set as watched by hand, not a length.
            ?: progress[episode.id]?.durationMs?.takeIf { it >= 60_000L }?.let { (it / 1000L).toInt() }
            ?: metaOf(episode)?.runtimeMin?.takeIf { it > 0 }?.let { it * 60 }
}

@Composable
internal fun rememberSeriesEpisodesUi(vm: SeriesViewModel): SeriesEpisodesUi {
    val all by vm.episodes.collectAsStateWithLifecycle()
    val loading by vm.episodesLoading.collectAsStateWithLifecycle()
    val failure by vm.episodesFailure.collectAsStateWithLifecycle()
    val selected by vm.selectedSeason.collectAsStateWithLifecycle()
    val order by vm.seriesOrder.collectAsStateWithLifecycle()
    val hideWatched by vm.hideWatched.collectAsStateWithLifecycle()
    val completed by vm.completedEpisodeIds.collectAsStateWithLifecycle()
    val nextUpId by vm.nextUpEpisodeId.collectAsStateWithLifecycle()
    val lastPlayedId by vm.lastPlayedEpisodeId.collectAsStateWithLifecycle()
    val progress by vm.episodeProgress.collectAsStateWithLifecycle()
    val meta by vm.seasonEpisodeMeta.collectAsStateWithLifecycle()
    val focusedMeta by vm.selectedEpisodeMeta.collectAsStateWithLifecycle()
    val downloads by vm.episodeDownloads.collectAsStateWithLifecycle()
    val seasons = remember(all, order.seasonsDescending) { seasonsInOrder(all, order.seasonsDescending) }
    val season = if (selected in seasons) selected else EpisodeOrder.openingSeason(seasons) ?: selected
    val hidden = if (hideWatched) completed else emptySet()
    val strip = remember(all, season, order.episodesDescending, hidden) { stripEpisodes(all, season, order.episodesDescending, hidden) }
    val playNext = remember(all, nextUpId) { all.firstOrNull { it.id == nextUpId } ?: all.minWithOrNull(EpisodeOrder.episodes) }
    val seasonNext = remember(strip, nextUpId, completed) { seasonNextUp(strip, nextUpId, completed) }
    return SeriesEpisodesUi(
        all = all, loading = loading, failure = failure, seasons = seasons, season = season, strip = strip,
        order = order, hideWatched = hideWatched, playNext = playNext, seasonNext = seasonNext,
        lastPlayedId = lastPlayedId, progress = progress, completed = completed, meta = meta,
        focusedMeta = focusedMeta, downloads = downloads,
    )
}

@Composable
internal fun rememberSeriesDetailsUi(series: SeriesEntity, episodes: SeriesEpisodesUi, vm: SeriesViewModel): SeriesDetailsUi {
    val selectedMeta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val mode by vm.metadataMode.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val externalPlayerOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val downloadsAllowed by vm.downloadsAllowed.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val sourceNames by vm.sourceNames.collectAsStateWithLifecycle()
    val mine = selectedMeta?.takeIf { it.seriesId == series.id }
    val meta = mine?.cache
    val categoryName = series.categoryId?.let { id -> railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_series)).name }
    // The real size of the episode Play names, once it was played; it changes the badge in place.
    val qualityRank = rememberEpisodeQualityRank(series, episodes.playNext)
    val title = remember(series, meta, mode) {
        resolveDetailsTitle(meta?.title, TitleNormalizer.cleanTitle(series.canonicalTitle, series.name), series.name, mode.tmdbWins)
    }
    val cast = remember(meta?.castJson) { MetadataCast.parse(meta?.castJson).distinctBy { it.name } }
    val language = currentMetadataLanguage()
    val facts = remember(series, meta, mode, language, title, cast, sourceNames, categoryName, qualityRank) {
        DetailsFactsResolver.resolve(factsInput(series, meta, mode, title, cast, sourceNames[series.sourceId], categoryName, qualityRank, language))
    }
    val genres = remember(meta?.genresJson) { parseJsonStringList(meta?.genresJson) }
    val (rating, ratingSource) = resolveRatingForDisplay(mine?.localImdbRating, series.rating, meta?.rating, mode)
    return SeriesDetailsUi(
        title = title,
        logoUrl = MetadataImages.logo(meta?.logoPath),
        backdropUrl = MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        year = releaseYear(series, meta, mode)?.toString()?.westernDigits(),
        genres = genres, rating = rating, ratingSource = ratingSource,
        seasonsLabel = seasonCountLabel(episodes.seasons.count { it > 0 }),
        facts = facts, cast = cast,
        trailerKey = if (mode.enrich) meta?.trailerKey?.takeIf { it.isNotBlank() } else null,
        metadataMode = mode, isFavorite = series.id in favoriteIds,
        externalPlayerOn = externalPlayerOn, downloadsAllowed = downloadsAllowed,
        similar = rememberSimilar(series, genres),
    )
}

@Composable
private fun rememberSimilar(series: SeriesEntity, genres: List<String>): List<SimilarSeriesItem> {
    val reader = koinInject<SimilarSeriesReader>()
    var similar by remember(series.id) { mutableStateOf<List<SimilarSeriesItem>>(emptyList()) }
    LaunchedEffect(series.id, genres) { reader.observe(series, genres).collect { similar = it } }
    return similar
}

private fun releaseYear(series: SeriesEntity, meta: MetadataCacheEntity?, mode: MetadataMode): Int? =
    (if (mode.tmdbWins) meta?.year else null)
        ?: effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear)
        ?: meta?.year

private fun factsInput(
    series: SeriesEntity,
    meta: MetadataCacheEntity?,
    mode: MetadataMode,
    title: String,
    cast: List<CastMember>,
    sourceName: String?,
    categoryName: String?,
    qualityRank: Int,
    language: String,
) = DetailsFactsInput(
    rawName = series.name,
    tmdbWins = mode.tmdbWins,
    language = language,
    providerPlot = series.plot,
    tmdbPlot = meta?.overview?.takeIf { mode.enrich },
    certification = meta?.certification?.takeIf { mode.enrich },
    qualityRank = qualityRank,
    advertisedCapabilities = series.advertisedCapabilities,
    audioKind = series.audioKind,
    providerLanguage = series.providerLanguage,
    originalLanguage = meta?.originalLanguage,
    subtitleLang = series.subtitleLang,
    cast = cast.map { it.name },
    providerOriginalTitle = series.providerOriginalTitle,
    displayTitle = title,
    releaseDate = series.releaseDate,
    sourceName = sourceName,
    categoryName = categoryName,
)

/** "Season 2", or "Specials" for season 0. */
@Composable
internal fun seasonLabel(season: Int): String =
    if (season == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, season).westernDigits()
