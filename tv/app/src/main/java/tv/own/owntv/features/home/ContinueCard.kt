package tv.own.owntv.features.home

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.launcher.LauncherDeepLink
import tv.own.owntv.core.settings.SettingsRepository

/**
 * What one Continue watching card stands for, on For you and on the Movies and Series hubs: what OK plays, from
 * where, and the code the card shows. One value for all three, so the code always names the episode that plays.
 */
@Immutable
internal data class ContinueCard(
    /** The film's id, or the id of the episode to play. */
    val playId: Long,
    /** The show of an episode; null for a film. */
    val showId: Long?,
    val positionMs: Long,
    val durationMs: Long,
    val season: Int? = null,
    val episode: Int? = null,
) {
    val isEpisode: Boolean get() = showId != null

    /** Season and number of the episode that [playId] names, for the card's badge; null for a film. */
    val episodeCode: Pair<Int, Int>?
        get() = if (isEpisode && season != null && episode != null) season to episode else null

    /** 0 to 1 while there is a resume point; a next episode has none. */
    val progress: Float?
        get() = if (positionMs > 0L && durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else null
}

/** The feed's item as a card: its target is the episode in progress, or the one after a finished one. */
internal fun LauncherContinuationItem.toContinueCard(): ContinueCard? = when (kind) {
    LauncherContinuationKind.MOVIE -> ContinueCard(sourceItemId, showId = null, positionMs, durationMs)
    LauncherContinuationKind.EPISODE -> (LauncherDeepLink.parse(playbackUri) as? LauncherDeepLink.Episode)?.seriesItemId?.let { show ->
        ContinueCard(targetItemId, show, positionMs, durationMs, seasonNumber, episodeNumber)
    }
    LauncherContinuationKind.LIVE -> null
}

/** What happens on OK. */
internal sealed interface ContinueOutcome {
    data class PlayMovie(val movie: MovieEntity) : ContinueOutcome
    data class PlayEpisode(val show: SeriesEntity, val episode: EpisodeEntity) : ContinueOutcome

    /** The episode left the playlist but its show is there: its Details open. */
    data class OpenShow(val show: SeriesEntity) : ContinueOutcome

    /** Its category is behind the PIN, or not for this (kids) profile. */
    data object Locked : ContinueOutcome
    data object Gone : ContinueOutcome
}

/** The reads [continueOutcome] needs. */
internal interface ContinueLookup {
    suspend fun movie(id: Long): MovieEntity?
    suspend fun episode(id: Long): EpisodeEntity?
    suspend fun show(id: Long): SeriesEntity?

    /** Whether the active profile may play from this category now: kids filter and PIN lock. */
    suspend fun allowed(categoryId: Long?): Boolean
}

/** Looked up when OK is pressed: the card may be older than the last sync or the last lock. */
internal suspend fun continueOutcome(card: ContinueCard, lookup: ContinueLookup): ContinueOutcome {
    val showId = card.showId
    if (showId == null) {
        val movie = lookup.movie(card.playId) ?: return ContinueOutcome.Gone
        return if (lookup.allowed(movie.categoryId)) ContinueOutcome.PlayMovie(movie) else ContinueOutcome.Locked
    }
    val show = lookup.show(showId) ?: return ContinueOutcome.Gone
    if (!lookup.allowed(show.categoryId)) return ContinueOutcome.Locked
    val episode = lookup.episode(card.playId)?.takeIf { it.seriesId == show.id }
    return if (episode == null) ContinueOutcome.OpenShow(show) else ContinueOutcome.PlayEpisode(show, episode)
}

internal class DaoContinueLookup(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val customize: CustomizationStore,
    private val settings: SettingsRepository,
) : ContinueLookup {
    override suspend fun movie(id: Long) = movieDao.getById(id)
    override suspend fun episode(id: Long) = seriesDao.getEpisodeById(id)
    override suspend fun show(id: Long) = seriesDao.getSeriesById(id)
    override suspend fun allowed(categoryId: Long?): Boolean {
        val profile = settings.activeProfileIdNow()
        return AdultCategoryClassifier.allows(profile, categoryId, profileDao, categoryDao) && !customize.sealsCategory(profile, categoryId)
    }
}

/** The card a restore of focus lands on: the one left, or the row's first when that one is no longer there. */
internal fun continueRestoreKey(wanted: Any?, keys: List<Any>): Any? = wanted?.let { if (it in keys) it else keys.firstOrNull() }
