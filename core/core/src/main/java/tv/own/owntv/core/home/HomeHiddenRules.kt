package tv.own.owntv.core.home

import kotlinx.coroutines.flow.first
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType

/**
 * One profile's hide customizations across all three sections, with category keys resolved to ids:
 * what the user hid, plus the adult categories a kids profile may not see. Every Home reader applies
 * the same rules.
 */
internal data class HomeHiddenState(
    val live: SectionCustomizations,
    val movie: SectionCustomizations,
    val series: SectionCustomizations,
    val liveCats: Set<Long>,
    val movieCats: Set<Long>,
    val seriesCats: Set<Long>,
) {
    val isEmpty: Boolean
        get() = live.hiddenItems.isEmpty() && movie.hiddenItems.isEmpty() && series.hiddenItems.isEmpty() &&
            liveCats.isEmpty() && movieCats.isEmpty() && seriesCats.isEmpty()

    fun hides(ch: ChannelEntity): Boolean =
        CustomizeKeys.channel(ch) in live.hiddenItems || (ch.categoryId != null && ch.categoryId in liveCats)

    fun hides(m: MovieEntity): Boolean =
        CustomizeKeys.movie(m) in movie.hiddenItems || (m.categoryId != null && m.categoryId in movieCats)

    fun hides(s: SeriesEntity): Boolean =
        CustomizeKeys.series(s) in series.hiddenItems || (s.categoryId != null && s.categoryId in seriesCats)
}

/** Reads [HomeHiddenState] for [profileId] over the playlists [sourceIds]. */
internal suspend fun readHomeHiddenState(
    customize: CustomizationStore,
    categoryDao: CategoryDao,
    profileDao: ProfileDao,
    profileId: Long,
    sourceIds: List<Long>,
): HomeHiddenState {
    val live = customize.observeVisible(profileId, MediaType.LIVE).first()
    val movie = customize.observeVisible(profileId, MediaType.MOVIE).first()
    val series = customize.observeVisible(profileId, MediaType.SERIES).first()
    val isKidsProfile = profileDao.getById(profileId)?.isKids == true
    suspend fun catIds(type: MediaType, hiddenKeys: Set<String>): Set<Long> {
        if ((hiddenKeys.isEmpty() && !isKidsProfile) || sourceIds.isEmpty()) return emptySet()
        return AdultCategoryClassifier.hiddenCategoryIds(
            categoryDao.observe(sourceIds, type).first(),
            hiddenKeys,
            isKidsProfile,
        )
    }
    return HomeHiddenState(
        live = live, movie = movie, series = series,
        liveCats = catIds(MediaType.LIVE, live.hiddenCategories),
        movieCats = catIds(MediaType.MOVIE, movie.hiddenCategories),
        seriesCats = catIds(MediaType.SERIES, series.hiddenCategories),
    )
}
