package tv.own.owntv.core.customize

import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

/**
 * What a profile's own changes make of a list of films or shows: which titles it leaves out, and the names
 * the user gave. One rule for the grid and for every row over it.
 *
 * A title moved out of a playlist folder leaves only that folder: it stays in All, in Favourites and in the rows.
 */
data class TitleRules(
    private val hidden: Set<String>,
    private val names: Map<String, String>,
    /** Item key to the folder it was moved out of. */
    private val movedOutOf: Map<String, String>,
    /** Hidden by the user, not for a kids profile, or behind the PIN. */
    private val closedCategoryIds: Set<Long>,
) {
    /** Every title is shown as the playlist has it. */
    val changeNothing: Boolean
        get() = hidden.isEmpty() && names.isEmpty() && movedOutOf.isEmpty() && closedCategoryIds.isEmpty()

    /** [folderKey]: the playlist folder the list is of; null for a list that is not one folder. */
    fun shows(movie: MovieEntity, folderKey: String? = null): Boolean =
        shows(CustomizeKeys.movie(movie), movie.categoryId, folderKey)

    fun shows(series: SeriesEntity, folderKey: String? = null): Boolean =
        shows(CustomizeKeys.series(series), series.categoryId, folderKey)

    private fun shows(key: String, categoryId: Long?, folderKey: String?): Boolean =
        key !in hidden && (categoryId == null || categoryId !in closedCategoryIds) &&
            (folderKey == null || movedOutOf[key] != folderKey)

    fun named(movie: MovieEntity): MovieEntity =
        names[CustomizeKeys.movie(movie)]?.let { own -> movie.copy(name = own).also { it.ownName = own } } ?: movie

    fun named(series: SeriesEntity): SeriesEntity =
        names[CustomizeKeys.series(series)]?.let { own -> series.copy(name = own).also { it.ownName = own } } ?: series
}

/** The rules of this section, with [hiddenCategoryIds] as its hidden categories. */
fun SectionCustomizations.titleRules(hiddenCategoryIds: Set<Long>) =
    TitleRules(hiddenItems.keys, itemNames, movedFromOrigin, hiddenCategoryIds + sealedCategoryIds)
