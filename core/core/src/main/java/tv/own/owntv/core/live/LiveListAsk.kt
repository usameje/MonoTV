package tv.own.owntv.core.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.nameKeyOf
import tv.own.owntv.core.settings.SettingsRepository

/** One list of the Live page, with all that decides its rows. */
data class LiveListAsk(
    val key: LiveKey,
    val profileId: Long,
    val sourceIds: List<Long>,
    val query: String,
    val sort: SettingsRepository.SortMode,
    val cust: SectionCustomizations,
    val hiddenCats: Set<Long>,
    /** Entries that are no channels: the playlist's headings. They are no rows of the timetable. */
    val headings: Set<Long>,
    /** The headings stand among this list's cards. */
    val headingsShown: Boolean,
    /** A folder's own customization key; null for any other list. */
    val contextKey: String?,
    /** The user moved channels in this folder. */
    val manualOrder: Boolean,
)

/** What decides the rows of every list of the Live page; [of] tells it for one of them. */
data class LiveAsks(
    val profileId: Long,
    val sourceIds: List<Long>,
    val sort: SettingsRepository.SortMode,
    val cust: SectionCustomizations,
    val hiddenCats: Set<Long>,
    val headings: Set<Long>,
    /** The folders' own customization keys, by category id. */
    val folders: Map<Long, String>,
    /** The lists the user moved channels in. */
    val ordered: Set<String>,
) {
    fun of(key: LiveKey, query: String = "", headingsShown: Boolean = false): LiveListAsk {
        val folder = (key as? LiveKey.Folder)?.let { folders[it.id] }
        return LiveListAsk(key, profileId, sourceIds, query, sort, cust, hiddenCats, headings, headingsShown, folder, folder in ordered)
    }

    /** The same with every locked category closed, also one the PIN has opened: for what never shows anything of them. */
    fun allClosed(): LiveAsks {
        val locked = cust.lockedCategories.ifEmpty { return this }
        val ids = folders.filterValues { it in locked }.keys
        return copy(cust = cust.copy(sealedCategories = cust.sealedCategories + locked, sealedCategoryIds = cust.sealedCategoryIds + ids))
    }
}

/** The rows of [ask] in the order [livePagingSource] has them, before the profile's customizations. */
fun LiveRowDao.rows(ask: LiveListAsk): Flow<List<LiveRow>> {
    val sources = ask.sourceIds.ifEmpty { listOf(-1L) }
    val found = if (ask.query.isBlank()) "" else nameKeyOf(ask.query)
    val searching = ask.query.isNotBlank()
    val alpha = ask.sort != SettingsRepository.SortMode.PLAYLIST
    return when (val key = ask.key) {
        LiveKey.All -> inAll(sources, catchupOnly = false, found, alpha || searching)
        LiveKey.Catchup -> inAll(sources, catchupOnly = true, found, alpha || searching)
        LiveKey.Favorites -> inFavorites(ask.profileId, ContentOrderEntity.FAV_CONTEXT, sources, found)
        LiveKey.History -> inHistory(ask.profileId, sources, found)
        is LiveKey.Custom ->
            if (searching) foundInCustom(found, ask.profileId, key.id, sources) else inCustom(ask.profileId, key.id, sources, alpha)
        is LiveKey.Folder -> when {
            searching -> inFolder(key.id, found, alpha = false)
            ask.manualOrder -> inFolderManual(key.id, ask.profileId, ask.contextKey.orEmpty(), alpha)
            else -> inFolder(key.id, "", alpha)
        }
    }
}

/** Whether the list shows [row]: the rules of [isChannelVisible], without what was moved out of this folder. */
internal fun LiveListAsk.shows(row: LiveRow): Boolean =
    isRowVisible(row.key, row.categoryId, cust, hiddenCats, key) &&
        (contextKey == null || cust.movedFromOrigin[row.key] != contextKey)

/**
 * A list's channels ([ids], in the list's order), without the playlist's headings. [places] are their positions
 * among the cards, where the headings count too.
 */
class LiveListChannels(val ids: LongArray, private val places: IntArray) {
    val isEmpty: Boolean get() = ids.isEmpty()

    /** Where the channel stands among the cards; null when the list does not have it. */
    fun placeOf(channelId: Long): Int? = ids.indexOf(channelId).takeIf { it >= 0 }?.let(places::get)

    /** The channel standing at [place] among the cards, else the next one, else the last. */
    fun nearest(place: Int): Long? = (places.indices.firstOrNull { places[it] >= place } ?: places.indices.lastOrNull())?.let(ids::get)

    /** The channels around [channelId] in the list's order, at most [reach] to each side; none when it is not here. */
    fun around(channelId: Long, reach: Int): List<Long> {
        val at = ids.indexOf(channelId).takeIf { it >= 0 } ?: return emptyList()
        return ids.asList().subList((at - reach).coerceAtLeast(0), (at + reach + 1).coerceAtMost(ids.size))
    }

    override fun equals(other: Any?): Boolean = other is LiveListChannels && ids.contentEquals(other.ids) && places.contentEquals(other.places)

    override fun hashCode(): Int = ids.contentHashCode()
}

/** The channels among [rows] that the list shows. */
suspend fun LiveListAsk.channelsOf(rows: List<LiveRow>): LiveListChannels = withContext(Dispatchers.Default) {
    val listed = rows.filter { shows(it) && (headingsShown || it.id !in headings) }
    val places = listed.indices.filter { listed[it].id !in headings }.toIntArray()
    LiveListChannels(LongArray(places.size) { listed[places[it]].id }, places)
}
