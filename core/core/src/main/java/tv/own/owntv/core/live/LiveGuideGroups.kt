package tv.own.owntv.core.live

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.nameKeyOf
import tv.own.owntv.core.epg.EpgShift
import tv.own.owntv.core.settings.SettingsRepository

/** Guide keys are asked for in chunks, to stay inside SQLite's variable limit. */
private const val KEY_CHUNK = 400

/** One list of the Live page, with all that decides its rows. */
data class LiveListAsk(
    val key: LiveKey,
    val profileId: Long,
    val sourceIds: List<Long>,
    val query: String,
    val sort: SettingsRepository.SortMode,
    val cust: SectionCustomizations,
    val hiddenCats: Set<Long>,
    /** Entries that are no channels: the playlist's headings. They are in no group. */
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
 * A list's channels ([ids], in the list's order) by whether they have a guide. [places] are their positions among
 * the cards, where the playlist's headings count too.
 */
class LiveGuideGroups(val ids: LongArray, private val guided: BooleanArray, private val places: IntArray) {
    val withGuide: LongArray = side(true)
    val withoutGuide: LongArray = side(false)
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

    /** These channels, each that [shown] has too on the side it has there: no row changes sides while the user walks. */
    fun keeping(shown: LiveGuideGroups): LiveGuideGroups {
        val before = HashMap<Long, Boolean>(shown.ids.size * 2)
        shown.ids.forEachIndexed { at, id -> before[id] = shown.guided[at] }
        return LiveGuideGroups(ids, BooleanArray(ids.size) { before[ids[it]] ?: guided[it] }, places)
    }

    private fun side(guide: Boolean) = ids.filterIndexed { at, _ -> guided[at] == guide }.toLongArray()

    override fun equals(other: Any?): Boolean = other is LiveGuideGroups && ids.contentEquals(other.ids) &&
        guided.contentEquals(other.guided) && places.contentEquals(other.places)

    override fun hashCode(): Int = 31 * ids.contentHashCode() + guided.contentHashCode()
}

/** Sorts a list by whether its channels have a guide or can still get one, from ids and guide keys alone. */
class LiveGuideGrouping(private val dao: LiveRowDao) {
    /**
     * [rows] of [ask] in two groups. A channel has a guide when at least one programme between [from] and [to]
     * can be believed (see [GuidePlausibility]); times are the user's, so each channel's shift counts. A channel
     * without one stands with them as long as [mayFill] says its provider's short guide can fill its row. [hidden] are
     * the guides left out ([tv.own.owntv.core.epg.GuideSourceFilter]).
     */
    suspend fun split(
        ask: LiveListAsk, rows: List<LiveRow>, globalShiftMinutes: Int, from: Long, to: Long, hidden: Set<Long>, mayFill: (LiveRow) -> Boolean = { false },
    ): LiveGuideGroups =
        withContext(Dispatchers.Default) {
            val listed = rows.filter { ask.shows(it) && (ask.headingsShown || it.id !in ask.headings) }
            val places = listed.indices.filter { listed[it].id !in ask.headings }.toIntArray()
            val shown = places.map(listed::get)
            val keyed = shown.map { row -> guideKeyOf(row, ask.cust)?.let { GuideKey(it, EpgShift.forKey(ask.cust, row.key, globalShiftMinutes)) } }
            val known = HashSet<GuideKey>()
            for ((shift, group) in keyed.filterNotNull().distinct().groupBy { it.shift }) {
                for (keys in group.map { it.key }.chunked(KEY_CHUNK)) {
                    believed(keys, EpgShift.toStored(from, shift), EpgShift.toStored(to, shift), hidden).forEach { known += GuideKey(it, shift) }
                }
            }
            LiveGuideGroups(LongArray(shown.size) { shown[it].id }, BooleanArray(shown.size) { keyed[it] in known || mayFill(shown[it]) }, places)
        }

    /** Which of [keys] have a programme that says something. */
    private suspend fun believed(keys: List<String>, from: Long, to: Long, hidden: Set<Long>): Set<String> {
        val shortest = GuidePlausibility.MIN_LENGTH_MS
        val longest = GuidePlausibility.MAX_LENGTH_MS
        val (good, fillers) = dao.oneTitleEach(keys, from, to, shortest, longest, hidden).partition { GuidePlausibility.saysSomething(it.title) }
        val found = good.mapTo(HashSet()) { it.epgChannelId }
        if (fillers.isNotEmpty()) {
            dao.allTitles(fillers.map { it.epgChannelId }, from, to, shortest, longest, hidden)
                .forEach { if (GuidePlausibility.saysSomething(it.title)) found += it.epgChannelId }
        }
        return found
    }

    private data class GuideKey(val key: String, val shift: Int)
}
